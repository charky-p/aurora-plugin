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
    if args.csv:
        write_csvs(args.csv, minutes, events)


if __name__ == "__main__":
    main()
