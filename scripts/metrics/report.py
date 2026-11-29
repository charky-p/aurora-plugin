"""Reads the play metrics the plugin writes to metrics.db and reports how long players
really take in each zone against its target, what they earn there and where they stop.

    python scripts/metrics/report.py                     LocalServer's metrics.db
    python scripts/metrics/report.py path/to/metrics.db  a copy, say one from Minefort
    python scripts/metrics/report.py --days 7            only the last 7 days
    python scripts/metrics/report.py --csv out/          also writes minutes.csv and upgrades.csv

The CSVs are flat tables for a model later: minutes.csv is one row a player, minute
and zone with the gear spread into columns, upgrades.csv one row an upgrade bought with
the active seconds the player spent in that zone since their previous one there (how
long the step took to afford). Standard library only.
"""
import argparse
import csv
import os
import sqlite3
import statistics
import sys
import time
from collections import defaultdict

ROOT = os.path.normpath(os.path.join(os.path.dirname(__file__), "..", ".."))
DEFAULT_DB = os.path.join(ROOT, "LocalServer", "plugins", "Aurora", "metrics.db")
ZONES_CSV = os.path.join(ROOT, "scripts", "data", "world", "zones.csv")
REGIONS_CSV = os.path.join(ROOT, "scripts", "data", "world", "regions.csv")
# A player not seen for this long has stopped, for where players stop
STOPPED_DAYS = 7


def read_csv(path):
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def parse_pairs(text, sep):
    """'a:1|b:2' (sep ':') or 'pick.fortune=1|...' and 'seconds=60 level=5' (sep '=') as a dict,
    repeats added up."""
    out = defaultdict(int)
    for part in (text or "").replace(" ", "|").split("|"):
        if sep in part:
            key, value = part.rsplit(sep, 1)
            try:
                out[key] += int(value)
            except ValueError:
                pass
    return out


def median(values):
    return statistics.median(values) if values else None


def fmt(value, digits=1):
    return "-" if value is None else f"{value:.{digits}f}"


def load(db_path, since_ms):
    conn = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
    conn.row_factory = sqlite3.Row
    minutes = conn.execute("SELECT * FROM metric_minutes WHERE minute * 60000 >= ? ORDER BY minute",
                           (since_ms,)).fetchall()
    events = conn.execute("SELECT * FROM metric_events WHERE time >= ? ORDER BY time", (since_ms,)).fetchall()
    conn.close()
    return minutes, events


def real_minutes(zone, zones):
    """The minutes a zone is meant to take in real play: its target_seconds turned into
    real time with the price model's pace (as PROGRESSION.md's ladder shows), else its minutes."""
    known = [z for z in zones if z.get("target_seconds") and z.get("minutes")]
    model = sum(int(z["target_seconds"]) for z in known)
    real = sum(float(z["minutes"]) * 60 for z in known)
    pace = model / real if real else 1.0
    if zone.get("target_seconds"):
        return int(zone["target_seconds"]) / 60 / pace
    return float(zone["minutes"]) if zone.get("minutes") else None


def zone_report(minutes, events, zones):
    # Active seconds per player and zone, and the minute rows for income
    active = defaultdict(lambda: defaultdict(int))
    rows_by_zone = defaultdict(list)
    for row in minutes:
        active[row["zone"]][row["uuid"]] += row["active_seconds"]
        rows_by_zone[row["zone"]].append(row)

    maxed_at = {}
    for event in events:
        if event["kind"] == "zone_maxed":
            maxed_at.setdefault((event["uuid"], event["zone"]), event["time"])

    # Active seconds in a zone up to the minute it was maxed
    to_max = defaultdict(list)
    for (uuid, zone), when in maxed_at.items():
        seconds = sum(r["active_seconds"] for r in rows_by_zone[zone] if r["uuid"] == uuid and r["minute"] * 60000 <= when)
        to_max[zone].append(seconds / 60)

    print(f"\n{'Zone':<22}{'Players':>8}{'Maxed':>7}{'Target':>8}{'To max':>8}{'Ratio':>7}{'In zone':>9}"
          f"{'Deaths/h':>9}{'Gated%':>8}  Earned per active minute")
    print("-" * 120)
    for zone in zones:
        zid = zone["id"]
        if zid not in active and zid not in to_max:
            continue
        target = real_minutes(zone, zones)
        med_max = median(to_max[zid])
        ratio = med_max / target if med_max is not None and target else None
        in_zone = median([s / 60 for s in active[zid].values()])
        rows = rows_by_zone[zid]
        total_min = sum(r["active_seconds"] for r in rows) / 60
        deaths = sum(r["deaths"] for r in rows)
        actions = sum(r["blocks"] + r["kills"] for r in rows) + sum(r["gated"] for r in rows)
        gated = sum(r["gated"] for r in rows) / actions * 100 if actions else None
        gained = defaultdict(int)
        for r in rows:
            for item, amount in parse_pairs(r["gained"], ":").items():
                gained[item] += amount
        top = sorted(gained.items(), key=lambda kv: -kv[1])[:3]
        earned = ", ".join(f"{item} {amount / total_min:,.0f}" for item, amount in top) if total_min else ""
        print(f"{zone['name'][:21]:<22}{len(active[zid]):>8}{len(to_max[zid]):>7}{fmt(target):>8}{fmt(med_max):>8}"
              f"{fmt(ratio, 2):>7}{fmt(in_zone):>9}{fmt(deaths / total_min * 60 if total_min else None):>9}"
              f"{fmt(gated, 0):>8}  {earned}")
    print("\nTarget is the zone's real-play minutes (as PROGRESSION.md's ladder). To max and In zone are medians of active minutes (idle time left out);"
          " Ratio is To max / Target, above 1 is slower than planned.")
    others = sorted(z for z in active if z not in {zone["id"] for zone in zones})
    if others:
        print("Also recorded: " + ", ".join(f"{z} ({len(active[z])} players)" for z in others))


def stop_report(minutes, events, now_ms):
    """Where players who stopped playing were last, and how long their last session was."""
    last_seen = {}
    last_zone = {}
    for event in events:
        last_seen[event["uuid"]] = max(last_seen.get(event["uuid"], 0), event["time"])
        if event["kind"] == "quit" and event["zone"]:
            last_zone[event["uuid"]] = event["zone"]
    for row in minutes:
        last_seen[row["uuid"]] = max(last_seen.get(row["uuid"], 0), row["minute"] * 60000)
    cutoff = now_ms - STOPPED_DAYS * 86400000
    stopped = [uuid for uuid, seen in last_seen.items() if seen < cutoff]
    firsts = sum(1 for e in events if e["kind"] == "join" and e["detail"] == "first")
    print(f"\nPlayers seen: {len(last_seen)}, new in this period: {firsts}, "
          f"not seen for {STOPPED_DAYS}+ days: {len(stopped)}")
    if stopped:
        counts = defaultdict(int)
        for uuid in stopped:
            counts[last_zone.get(uuid, "none")] += 1
        print("Where they stopped: " + ", ".join(f"{z} {n}" for z, n in sorted(counts.items(), key=lambda kv: -kv[1])))
    sessions = [int(parse_pairs(e["detail"], "=").get("seconds", 0)) / 60 for e in events if e["kind"] == "quit"]
    if sessions:
        print(f"Sessions: {len(sessions)}, median {median(sessions):.1f} min")


def write_csvs(folder, minutes, events):
    os.makedirs(folder, exist_ok=True)
    stats = sorted({key for r in minutes for key in parse_pairs(r["gear"], "=")})
    with open(os.path.join(folder, "minutes.csv"), "w", encoding="utf-8", newline="") as f:
        out = csv.writer(f)
        out.writerow(["uuid", "minute", "zone", "active_seconds", "blocks", "kills", "deaths", "gated", "gained",
                      "level", "realm"] + stats)
        for r in minutes:
            gear = parse_pairs(r["gear"], "=")
            out.writerow([r["uuid"], r["minute"], r["zone"], r["active_seconds"], r["blocks"], r["kills"], r["deaths"],
                          r["gated"], r["gained"], r["level"], r["realm"]] + [gear.get(s, 0) for s in stats])

    by_player_zone = defaultdict(list)
    for r in minutes:
        by_player_zone[(r["uuid"], r["zone"])].append(r)
    previous = {}
    with open(os.path.join(folder, "upgrades.csv"), "w", encoding="utf-8", newline="") as f:
        out = csv.writer(f)
        out.writerow(["uuid", "time", "zone", "step", "cost", "active_seconds_since_previous"])
        for e in events:
            if e["kind"] != "upgrade":
                continue
            key = (e["uuid"], e["zone"])
            start = previous.get(key, 0)
            seconds = sum(r["active_seconds"] for r in by_player_zone[key] if start <= r["minute"] * 60000 < e["time"])
            previous[key] = e["time"]
            step, _, cost = (e["detail"] or "").partition(" cost=")
            out.writerow([e["uuid"], e["time"], e["zone"], step, cost, seconds])
    print(f"\nWrote {len(minutes)} minutes and the upgrades to {folder}")


def table_exists(conn, name):
    return conn.execute("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", (name,)).fetchone() is not None


def presence_report(db_path, since_ms):
    """Where players spend their time: online minutes by mode (main game, Gauntlet lobby,
    run, PvP, duel, spectating, build), how many players, and how much of it was AFK."""
    conn = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
    if not table_exists(conn, "metric_presence"):
        conn.close()
        return
    rows = conn.execute("SELECT uuid, mode, afk FROM metric_presence WHERE minute * 60000 >= ?", (since_ms,)).fetchall()
    conn.close()
    if not rows:
        print("\nWhere time goes: no presence yet (one row a player a minute, from the plugin with presence)")
        return
    by_mode = defaultdict(lambda: [0, 0, set()])
    for uuid, mode, afk in rows:
        by_mode[mode][0] += 1
        by_mode[mode][1] += afk
        by_mode[mode][2].add(uuid)
    total = len(rows)
    print(f"\nWhere time goes ({total} online player-minutes)")
    print(f"{'Mode':<20}{'Minutes':>9}{'Share':>8}{'AFK':>7}{'Players':>9}")
    for mode, (minutes, afk, players) in sorted(by_mode.items(), key=lambda kv: -kv[1][0]):
        print(f"{mode:<20}{minutes:>9}{minutes / total * 100:>7.0f}%{afk / minutes * 100:>6.0f}%{len(players):>9}")
    main = {u for m, (_, _, p) in by_mode.items() if m == "main" for u in p}
    gauntlet = {u for m, (_, _, p) in by_mode.items() if m.startswith("gauntlet") for u in p}
    print(f"Players in the main game {len(main)}, in the Gauntlet {len(gauntlet)}, both {len(main & gauntlet)}")


def players_report(db_path, since_ms):
    """Each player by name: joins, first and last seen, Bedrock or Java, client, online
    minutes and how they split between the main game and the Gauntlet."""
    conn = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
    if not table_exists(conn, "metric_players"):
        conn.close()
        return
    players = conn.execute("SELECT uuid, name, first_seen, last_seen, joins, bedrock, brand FROM metric_players "
                           "WHERE last_seen >= ? ORDER BY last_seen DESC", (since_ms,)).fetchall()
    online = defaultdict(lambda: [0, 0, 0])
    if table_exists(conn, "metric_presence"):
        for uuid, mode, n in conn.execute("SELECT uuid, mode, COUNT(*) FROM metric_presence WHERE minute * 60000 >= ? "
                                          "GROUP BY uuid, mode", (since_ms,)):
            online[uuid][0] += n
            if mode == "main":
                online[uuid][1] += n
            elif mode.startswith("gauntlet"):
                online[uuid][2] += n
    conn.close()
    if not players:
        return

    def day(ms):
        return time.strftime("%Y-%m-%d %H:%M", time.localtime(ms / 1000))

    print(f"\nPlayers ({len(players)})")
    print(f"{'Name':<18}{'Joins':>6}  {'First seen':<17} {'Last seen':<17}{'Online':>7}{'Main':>6}{'Gauntlet':>9}  Client")
    for uuid, name, first, last, joins, bedrock, brand in players:
        total, main, gauntlet = online[uuid]
        client = ("Bedrock" if bedrock else "Java") + (f" ({brand})" if brand else "")
        print(f"{name or uuid[:8]:<18}{joins:>6}  {day(first):<17} {day(last):<17}{total:>7}{main:>6}{gauntlet:>9}  {client}")
    bedrock = sum(1 for p in players if p[5])
    print(f"Java {len(players) - bedrock}, Bedrock {bedrock}")


def names_of(conn):
    if not table_exists(conn, "metric_players"):
        return {}
    return {u: n for u, n in conn.execute("SELECT uuid, name FROM metric_players")}


def afford_report(events):
    """How long each upgrade took to afford: active minutes in its zone since the last
    upgrade there (only steps counted from a previous upgrade, from=upgrade)."""
    by_zone = defaultdict(list)
    for e in events:
        if e["kind"] != "upgrade":
            continue
        d = parse_pairs(e["detail"], "=")
        if "active" in d and "from=upgrade" in (e["detail"] or ""):
            by_zone[e["zone"]].append(d["active"] / 60)
    if not by_zone:
        return
    print("\nTime to afford an upgrade (active minutes in the zone since the previous upgrade there)")
    print(f"{'Zone':<20}{'Steps':>6}{'Median':>8}{'Longest':>9}")
    for zone, times in sorted(by_zone.items()):
        print(f"{zone:<20}{len(times):>6}{median(times):>8.1f}{max(times):>9.1f}")


def essence_report(conn, since_ms):
    """Where Essence comes from and where it goes."""
    if not table_exists(conn, "metric_essence"):
        return
    rows = conn.execute("SELECT source, SUM(gained), SUM(spent), COUNT(DISTINCT uuid) FROM metric_essence "
                        "WHERE minute * 60000 >= ? GROUP BY source", (since_ms,)).fetchall()
    if not rows:
        return
    gained = sum(r[1] for r in rows)
    spent = sum(r[2] for r in rows)
    print(f"\nEssence: {gained:,} in, {spent:,} out ({gained - spent:+,} kept)")
    print(f"{'Source':<22}{'In':>10}{'Out':>10}{'Players':>9}")
    for source, g, sp, players in sorted(rows, key=lambda r: -(r[1] + r[2])):
        print(f"{source:<22}{g:>10,}{sp:>10,}{players:>9}")


def funnel_report(conn, events, names):
    """New players: what they did in their first 10 minutes, and where their first session ended."""
    firsts = {e["uuid"]: e["time"] for e in events if e["kind"] == "join" and e["detail"] == "first"}
    if not firsts:
        return
    print(f"\nNew players ({len(firsts)}): their first 10 minutes and how the first session ended")
    quick = 0
    for uuid, start in firsts.items():
        mine = [e for e in events if e["uuid"] == uuid and start <= e["time"] <= start + 600000
                and e["kind"] not in ("join", "menu")]
        steps = []
        for e in mine:
            if not steps or steps[-1][0] != e["kind"]:
                steps.append([e["kind"], 1])
            else:
                steps[-1][1] += 1
        quit_event = next((e for e in events if e["uuid"] == uuid and e["kind"] == "quit" and e["time"] >= start), None)
        end = "still on"
        if quit_event:
            d = quit_event["detail"] or ""
            q = dict(part.split("=", 1) for part in d.split() if "=" in part)
            minutes = int(q.get("seconds", 0)) / 60
            quick += minutes < 10
            end = f"left after {minutes:.0f} min ({q.get('mode', '?')}, last {q.get('last', '?')}, menu {q.get('menu', '?')})"
        flow = " > ".join(k if n == 1 else f"{k} x{n}" for k, n in steps[:12]) or "nothing"
        print(f"  {names.get(uuid, uuid[:8])}: {flow}")
        print(f"      {end}")
    print(f"  left inside 10 minutes: {quick} of {len(firsts)}")


def firsts_report(conn, events, since_ms):
    """Play minutes (online, from the presence rows) before each player first did something,
    for players whose first join is in the data."""
    if not table_exists(conn, "metric_presence"):
        return
    new = {e["uuid"] for e in events if e["kind"] == "join" and e["detail"] == "first"}
    if not new:
        return
    online = defaultdict(list)
    for uuid, minute in conn.execute("SELECT uuid, minute FROM metric_presence WHERE minute * 60000 >= ? ORDER BY minute",
                                     (since_ms,)):
        if uuid in new:
            online[uuid].append(minute)
    milestones = {
        "first upgrade": lambda e: e["kind"] == "upgrade",
        "first zone maxed": lambda e: e["kind"] == "zone_maxed",
        "first death": lambda e: e["kind"] == "death",
        "first portal": lambda e: e["kind"] == "portal",
        "first Gauntlet run": lambda e: e["kind"] == "gauntlet_run_start",
        "first boss fight": lambda e: e["kind"] == "boss_start",
        "first crate": lambda e: e["kind"] == "crate_open",
        "first perk": lambda e: e["kind"] == "perk_buy",
        "first mount ride": lambda e: e["kind"] == "mount_ride",
        "tutorial done": lambda e: e["kind"] == "tutorial_step" and "next=finished" in (e["detail"] or ""),
    }
    print(f"\nFirsts ({len(new)} players with their first join recorded): online minutes before each")
    print(f"{'Milestone':<22}{'Reached':>8}{'Median':>8}{'Fastest':>9}")
    for label, test in milestones.items():
        times = []
        for uuid in new:
            hit = next((e for e in events if e["uuid"] == uuid and test(e)), None)
            if hit:
                times.append(sum(1 for m in online[uuid] if m * 60000 <= hit["time"]))
        if times:
            print(f"{label:<22}{len(times):>8}{median(times):>8.0f}{min(times):>9}")
        else:
            print(f"{label:<22}{0:>8}{'-':>8}{'-':>9}")


def server_report(conn, since_ms):
    """The server's health: TPS, tick time, players, chunks, entities and memory."""
    if not table_exists(conn, "metric_server"):
        return
    rows = conn.execute("SELECT minute, tps, mspt, online, chunks, entities, memory_mb, max_mb FROM metric_server "
                        "WHERE minute * 60000 >= ? ORDER BY minute", (since_ms,)).fetchall()
    if not rows:
        return
    tps = [r[1] for r in rows]
    mspt = [r[2] for r in rows]
    print(f"\nServer ({len(rows)} minutes): TPS median {median(tps):.1f}, lowest {min(tps):.1f}; "
          f"tick median {median(mspt):.1f} ms, worst {max(mspt):.1f} ms")
    print(f"  players up to {max(r[3] for r in rows)}, chunks up to {max(r[4] for r in rows)}, "
          f"entities up to {max(r[5] for r in rows)}, memory up to {max(r[6] for r in rows)} of {rows[-1][7]} MB")
    lag = [r for r in rows if r[1] < 18]
    if lag:
        print(f"  minutes under 18 TPS: {len(lag)}, e.g. " + ", ".join(
            time.strftime("%m-%d %H:%M", time.localtime(r[0] * 60)) + f" ({r[1]:.1f} TPS, {r[3]} on, {r[5]} entities)"
            for r in sorted(lag, key=lambda r: r[1])[:5]))


def social_report(conn, since_ms, names):
    """Who plays together: minutes near another player (32 blocks), the pairs most often
    together, Gauntlet parties and duel pairs."""
    pairs = defaultdict(int)
    if table_exists(conn, "metric_presence"):
        cols = [r[1] for r in conn.execute("PRAGMA table_info(metric_presence)")]
        if "near_ids" in cols:
            total = together = 0
            seen = set()
            for uuid, minute, near in conn.execute("SELECT uuid, minute, near_ids FROM metric_presence WHERE minute * 60000 >= ? "
                                                   "AND near_ids IS NOT NULL", (since_ms,)):
                total += 1
                if near:
                    together += 1
                    for other in near.split(","):
                        pair = tuple(sorted((uuid, other)))
                        if (minute, pair) not in seen:
                            seen.add((minute, pair))
                            pairs[pair] += 1
            if total:
                print(f"\nPlaying together: {together / total * 100:.0f}% of online minutes had another player within 32 blocks")
    if pairs:
        print("  most together: " + ", ".join(f"{names.get(a, a[:8])} + {names.get(b, b[:8])} {n} min"
                                               for (a, b), n in sorted(pairs.items(), key=lambda kv: -kv[1])[:8]))
    if table_exists(conn, "gauntlet_runs"):
        sizes = defaultdict(int)
        for (party,) in conn.execute("SELECT COUNT(*) FROM gauntlet_runs WHERE ended >= ? GROUP BY run", (since_ms,)):
            sizes[party] += 1
        if sizes:
            print("  Gauntlet runs by party size: " + ", ".join(f"{k} player{'s' if k > 1 else ''} {v}" for k, v in sorted(sizes.items())))
    # Both players get a duel's event, so a pair's count is halved
    duels = defaultdict(int)
    for uuid, detail in conn.execute("SELECT uuid, detail FROM metric_events WHERE kind = 'gauntlet_duel' AND time >= ?", (since_ms,)):
        other = parse_pairs_text(detail).get("opponent")
        if other:
            duels[tuple(sorted((uuid, other)))] += 1
    if duels:
        print("  duel pairs: " + ", ".join(f"{names.get(a, a[:8])} v {names.get(b, b[:8])} {(n + 1) // 2}"
                                           for (a, b), n in sorted(duels.items(), key=lambda kv: -kv[1])[:8]))


def parse_pairs_text(text):
    return dict(part.split("=", 1) for part in (text or "").split() if "=" in part)


def menu_report(events):
    """Menus: how often each is opened, how long it stays open, and how often it is left
    without buying anything."""
    by = defaultdict(lambda: [0, [], 0, 0])
    for e in events:
        if e["kind"] != "menu":
            continue
        d = parse_pairs_text(e["detail"])
        m = by[d.get("name", "?")]
        m[0] += 1
        m[1].append(int(d.get("seconds", 0)))
        m[2] += d.get("spent") == "yes"
        m[3] += d.get("clicks") == "0"
    if not by:
        return
    print("\nMenus")
    print(f"{'Menu':<34}{'Opens':>6}{'Median s':>9}{'Bought%':>8}{'No click%':>10}")
    for name, (n, secs, bought, idle) in sorted(by.items(), key=lambda kv: -kv[1][0])[:25]:
        print(f"{name[:33]:<34}{n:>6}{median(secs):>9.0f}{bought / n * 100:>7.0f}%{idle / n * 100:>9.0f}%")


def mine_report(conn, since_ms):
    """Mine refills: how often, how much was mined first, and waits (a timer refill with
    players near and nothing broken for 20 seconds, they stood at a picked-over mine)."""
    if not table_exists(conn, "metric_mines"):
        return
    rows = conn.execute("SELECT mine, cause, broken, volume, since_reset, since_break, players FROM metric_mines "
                        "WHERE time >= ?", (since_ms,)).fetchall()
    if not rows:
        return
    by = defaultdict(list)
    for r in rows:
        by[r[0]].append(r)
    print("\nMines")
    print(f"{'Mine':<22}{'Refills':>8}{'Emptied':>8}{'Mined% at refill':>17}{'Median s between':>17}{'Waits':>6}")
    for mine, rs in sorted(by.items(), key=lambda kv: -len(kv[1])):
        mined = [r[2] / r[3] * 100 for r in rs if r[3]]
        between = [r[4] for r in rs]
        waits = sum(1 for r in rs if r[1] == "timer" and r[6] > 0 and (r[5] < 0 or r[5] >= 20))
        emptied = sum(1 for r in rs if r[1] in ("mined", "threshold"))
        print(f"{mine:<22}{len(rs):>8}{emptied:>8}{fmt(median(mined), 0):>17}{fmt(median(between), 0):>17}{waits:>6}")


def gauntlet_report(db_path, since_ms):
    """Runs: how far, how they end and what ends them; floors: how long each theme takes."""
    conn = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
    conn.row_factory = sqlite3.Row
    if not table_exists(conn, "gauntlet_runs"):
        conn.close()
        return
    runs = conn.execute("SELECT * FROM gauntlet_runs WHERE ended >= ?", (since_ms,)).fetchall()
    floors = conn.execute("SELECT * FROM gauntlet_floors WHERE ended >= ?", (since_ms,)).fetchall()
    events = conn.execute("SELECT kind, COUNT(*) AS n FROM metric_events WHERE kind LIKE 'gauntlet_%' AND time >= ? GROUP BY kind",
                          (since_ms,)).fetchall()
    conn.close()
    print(f"\nGauntlet: {len(runs)} player-runs, {len(floors)} floors fought")
    if runs:
        cleared = [r["cleared"] for r in runs]
        print(f"  floors cleared a run: median {median(cleared):.0f}, best {max(cleared)}")
        print(f"  minutes a run: median {median([(r['ended'] - r['started']) / 60000 for r in runs]):.1f}")
        print(f"  Shards banked a run: median {median([r['banked'] for r in runs]):.0f}")
        reasons = defaultdict(int)
        killers = defaultdict(int)
        for r in runs:
            reasons[r["end_reason"]] += 1
            if r["end_reason"] in ("died", "timed_out") and r["killer"]:
                killers[r["killer"]] += 1
        print("  how runs end: " + ", ".join(f"{k} {v}" for k, v in sorted(reasons.items(), key=lambda kv: -kv[1])))
        if killers:
            print("  what ends them: " + ", ".join(f"{k} {v}" for k, v in sorted(killers.items(), key=lambda kv: -kv[1])[:8]))
    if floors:
        by_theme = defaultdict(list)
        lost = defaultdict(int)
        for f in floors:
            if f["cleared"]:
                by_theme[f["theme"] or "?"].append(f["seconds"])
            else:
                lost[f["theme"] or "?"] += 1
        print(f"  {'Theme':<20}{'Cleared':>8}{'Median s':>10}{'Runs lost':>11}")
        for theme in sorted(set(by_theme) | set(lost)):
            times = by_theme.get(theme, [])
            print(f"  {theme:<20}{len(times):>8}{fmt(median(times)):>10}{lost.get(theme, 0):>11}")
    if events:
        print("  choices and buys: " + ", ".join(f"{e['kind'][9:]} {e['n']}" for e in sorted(events, key=lambda e: -e["n"])))


def main():
    parser = argparse.ArgumentParser(description="Report on Aurora's play metrics")
    parser.add_argument("db", nargs="?", default=DEFAULT_DB)
    parser.add_argument("--days", type=float, help="only the last N days")
    parser.add_argument("--csv", metavar="FOLDER", help="also write minutes.csv and upgrades.csv there")
    args = parser.parse_args()
    if not os.path.exists(args.db):
        sys.exit(f"No metrics database at {args.db}, the plugin makes it on its first start")

    now_ms = int(time.time() * 1000)
    since_ms = now_ms - int(args.days * 86400000) if args.days else 0
    minutes, events = load(args.db, since_ms)
    print(f"{args.db}: {len(minutes)} player-minutes, {len(events)} events")
    released = {r["id"] for r in read_csv(REGIONS_CSV) if (r.get("released") or "").strip().lower() in ("yes", "true", "1")}
    zones = [z for z in read_csv(ZONES_CSV) if z["region"] in released]
    zone_report(minutes, events, zones)
    stop_report(minutes, events, now_ms)
    presence_report(args.db, since_ms)
    players_report(args.db, since_ms)
    gauntlet_report(args.db, since_ms)
    kinds = defaultdict(int)
    for event in events:
        if not event["kind"].startswith("gauntlet_") and event["kind"] != "menu":
            kinds[event["kind"]] += 1
    if kinds:
        print("\nMain game events: " + ", ".join(f"{k} {v}" for k, v in sorted(kinds.items(), key=lambda kv: -kv[1])))
    conn = sqlite3.connect(f"file:{args.db}?mode=ro", uri=True)
    names = names_of(conn)
    afford_report(events)
    essence_report(conn, since_ms)
    funnel_report(conn, events, names)
    firsts_report(conn, events, since_ms)
    menu_report(events)
    mine_report(conn, since_ms)
    social_report(conn, since_ms, names)
    server_report(conn, since_ms)
    conn.close()
    if args.csv:
        write_csvs(args.csv, minutes, events)


if __name__ == "__main__":
    main()
