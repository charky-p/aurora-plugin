#!/usr/bin/env python3
"""
XP paced by playtime: how many blocks and kills each zone takes at its time target,
and the XP a block should give so levels follow minutes played, not Fortune or luck.

For every zone the price model (price_zones) already says how its target time splits
between mining and killing. With the real mining speed (MiningSpeed, the tool's
Efficiency against the density) and kill time (price_zones.kill_seconds) that gives
blocks and kills. A kill pays as it does now (sqrt(health) x 2), and the blocks of
each region pay one XP each so that, with the kills, the region covers its level band.
The level a player should reach by the end of each zone comes
from LEVEL_AT (levels against minutes played, straight between the points). A region's
block XP is never below the one before it.

  python scripts/balance/xp_pace.py            the table
  python scripts/balance/xp_pace.py --write    also writes the xp column of blocks.csv
"""
import csv
import io
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import balance_sim as sim   # noqa: E402
import price_zones as pz    # noqa: E402

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / ".." / "src"))

# The level a player should be at after this many minutes on the main line
# (the Overworld, then the Duneworld, Elderwood and Sky World), straight between the points.
# The end of the Overworld (the Quarry) is level 300, the first prestige (Prestige.java)
LEVEL_AT = [(0, 0), (18, 50), (42, 90), (102, 160), (173, 220), (370, 300), (398, 315), (447, 335), (519, 355),
            (568, 375), (641, 395), (714, 415), (824, 435)]
# A kill gives this many blocks' worth of the zone's block XP
MIN_KILL_XP = 10
MAIN_LINE = ["origin_isles", "verdant", "marsh", "peaks", "quarry", "gormak", "khorvath", "duat", "elderwood",
             "elderheart", "skyisles", "kingdom"]

# Levels.java
SQUARE, EASE = 0.3, 5


def xp_for_next(level):
    return max(1, round(1 + SQUARE * level ** 3 / (level + EASE)))


def total_xp(level):
    return sum(xp_for_next(l) for l in range(int(level)))


def level_at(minutes):
    for (m0, l0), (m1, l1) in zip(LEVEL_AT, LEVEL_AT[1:]):
        if minutes <= m1:
            return l0 + (l1 - l0) * (minutes - m0) / (m1 - m0)
    return LEVEL_AT[-1][1]


def zone_work(zone, priced, zones):
    """(blocks, kills) a zone takes: for every resource a step costs, the time to gather
    it at the player's tools then, as blocks mined or mobs killed."""
    where = pz.sources(zones)
    blocks = kills = 0.0
    for row in priced:
        state = row["state"]
        for resource, amount in row["cost"].items():
            if resource not in where:
                continue
            kind, source = where[resource]
            if kind == "mine":
                rate = pz.mine_income(state, source)
                if rate <= 0:
                    continue
                tool = sim.tool_kind(source)
                per = sum(s * pz.dig_seconds(state, b, tool) for b, s in sim.MINES[source].items())
                # Only the block hit pays XP, not the ones Blast breaks around it, so this
                # counts swings
                blocks += amount / rate * sim.MINING_EFFICIENCY / per
            else:
                best = max(source, key=lambda m: pz.mob_income(state, m, resource))
                rate = pz.mob_income(state, best, resource)
                if rate > 0:
                    kills += amount / rate / pz.kill_seconds(state, best)
    return blocks, kills


def kill_xp(mob_id):
    """MobDeathListener: a kill pays sqrt(health) x 2 XP, at least MIN_KILL_XP."""
    return max(MIN_KILL_XP, round(math.sqrt(sim.MOBS[mob_id]["hp"]) * 2))


def main(write):
    zones = sorted(pz.rows("zones"), key=lambda z: int(z["order"]))
    block_xp = {b["id"]: int(b["xp"] or 0) for b in pz.rows("blocks")}
    priced_all = {z["id"]: p for z, p in pz.price_all()}
    # Each region of the main line: its minutes, the XP its level band needs, the XP its
    # kills already pay and its blocks. One block XP a region, never below the one before
    regions, minutes = {}, 0.0
    # Along the line, region by region, each region's zones in zones.csv order
    line = sorted((z for z in zones if z["region"] in MAIN_LINE),
                  key=lambda z: (MAIN_LINE.index(z["region"]), int(z["order"])))
    for zone in line:
        target = pz.target_seconds(zone, zones) / 60
        start, minutes = minutes, minutes + target
        blocks, kills = zone_work(zone, priced_all[zone["id"]], zones)
        mobs = [m for m in (zone["mob"] or "").split("|") if m in sim.MOBS]
        per_kill = sum(kill_xp(m) for m in mobs) / len(mobs) if mobs else 0
        r = regions.setdefault(zone["region"], {"start": start, "blocks": 0.0, "kill_xp": 0.0, "zones": []})
        r["end"] = minutes
        r["blocks"] += blocks
        r["kill_xp"] += kills * per_kill
        r["zones"].append((zone, target, blocks, kills, per_kill))
    print(f"{'region':14}{'minutes':>9}{'levels':>10}{'XP needed':>11}{'from kills':>11}{'blocks':>8}{'xp/block':>9}")
    out, floor = {}, 1
    for region in MAIN_LINE:
        r = regions[region]
        need = total_xp(level_at(r["end"])) - total_xp(level_at(r["start"]))
        xp = max(floor, round(max(0.0, need - r["kill_xp"]) / max(1.0, r["blocks"])))
        floor = xp
        r["xp"] = xp
        print(f"{region:14}{r['start']:4.0f}-{r['end']:<4.0f}{level_at(r['start']):5.0f}-{level_at(r['end']):<4.0f}"
              f"{need:11,.0f}{r['kill_xp']:11,.0f}{r['blocks']:8,.0f}{xp:9}")
        for zone, *_ in r["zones"]:
            for m in [m for m in (zone["mine"] or "").split("|") if m]:
                for b in sim.MINES[m]:
                    out.setdefault(b, xp)
    # What it comes to, zone by zone, with the old block XP beside it
    print()
    print(f"{'zone':16}{'min':>6}{'blocks':>8}{'kills':>7}{'xp/blk old':>11}{'new':>5}{'kill xp':>8}{'level out':>10}")
    level_xp = 0.0
    for region in MAIN_LINE:
        r = regions[region]
        for zone, target, blocks, kills, per_kill in r["zones"]:
            mines = [m for m in (zone["mine"] or "").split("|") if m]
            old = sorted({block_xp.get(b, 0) for m in mines for b in sim.MINES[m]})
            level_xp += blocks * r["xp"] + kills * per_kill
            level = 0
            while total_xp(level + 1) <= level_xp:
                level += 1
            print(f"{zone['id']:16}{target:6.1f}{blocks:8.0f}{kills:7.0f}{'/'.join(map(str, old)) or '-':>11}"
                  f"{r['xp'] if mines else '-':>5}{per_kill:8.0f}{level:10}")
    if write:
        path = sim.data_file("blocks")
        raw = path.read_text(encoding="utf-8")
        nl = "\r\n" if "\r\n" in raw else "\n"
        rows = list(csv.DictReader(io.StringIO(raw)))
        for row in rows:
            if row["id"] in out:
                row["xp"] = str(out[row["id"]])
        buf = io.StringIO()
        writer = csv.DictWriter(buf, fieldnames=list(rows[0].keys()), lineterminator=nl)
        writer.writeheader()
        writer.writerows(rows)
        path.write_text(buf.getvalue(), encoding="utf-8")
        print(f"wrote {len(out)} block xp values")


if __name__ == "__main__":
    main("--write" in sys.argv)
