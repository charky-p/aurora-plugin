#!/usr/bin/env python3
"""
OUT OF DATE (2026-12-01): written before tool levels, the Efficiency-vs-density mining
speed, XP paced by playtime and prestige tokens, so its numbers no longer match the game.
Use price_zones.py (prices and mining speed) and xp_pace.py (XP and levels) instead.

Aurora Balance Calculator & Auditor.

Simulates the Overworld progression line (Origin Isles -> Verdant -> Marsh -> Peaks -> Quarry)
and Prestige lines using the exact Java formulas:
  - Levels.java: xpForNext(L) = round(1 + 0.3 * L^3 / (L + 5))
  - MineListener.java: XP = block.xp, Coins = 0.05 * XP
  - MobDeathListener.java: XP = max(5, round(sqrt(hp) * 2)), Coins = 0.05 * XP
  - Fortune.java: 1 + 0.5 * fortune
  - Density: effective_eff = max(0, eff - density), gated if eff < density
"""
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import balance_sim as sim
import price_zones as pz

COINS_PER_XP = 0.08
MIN_KILL_XP = 5


def xp_for_next(level: int) -> int:
    if level < 0:
        return 1
    return max(1, round(1 + 0.3 * (level ** 3) / (level + 5)))


def level_up_coins(level: int) -> float:
    return 0.0 if level <= 0 else 0.01 * level


def level_up_essence(level: int) -> int:
    if level <= 0:
        return 0
    if level % 100 == 0:
        return 50
    return 10 if level % 10 == 0 else 1


def add_xp(level: int, xp: int, gained: int):
    total = xp + max(0, gained)
    coins = 0.0
    essence = 0
    while total >= xp_for_next(level):
        total -= xp_for_next(level)
        level += 1
        coins += level_up_coins(level)
        essence += level_up_essence(level)
    return level, total, coins, essence


def main():
    zones = sim.rows("zones")
    regions = {r["id"]: r for r in sim.rows("regions")}
    block_xp = {r["id"]: int(r["xp"]) for r in sim.rows("blocks")}
    wisp = sim.rows("wisp")

    print("=== 1. PRICING & ZONE AUDIT ===")
    try:
        priced_all = pz.price_all()
    except Exception as e:
        print(f"ERROR running price_all(): {e}")
        return

    # Track Overworld (prestige == 0) progression
    level, xp_into = 0, 0
    total_coins = 0.0
    total_essence = 0
    total_mins = 0.0

    region_stats = {}

    for zone, priced in priced_all:
        zid = zone["id"]
        reg_id = zone["region"]
        reg = regions[reg_id]
        prestige = int(reg["prestige"] or 0)

        target_min = pz.target_seconds(zone, zones) / 60.0
        actual_s = sum(r["seconds"] for r in priced)

        # Estimate blocks mined & mobs killed in this zone
        # Using average resource cost vs average drop per block/kill
        avg_block_xp = 0.0
        if zone["mine"]:
            m_ids = zone["mine"].split("|")
            xps = [block_xp[bid] for mid in m_ids for bid in sim.MINES[mid]]
            avg_block_xp = sum(xps) / len(xps) if xps else 0.0

        # Rough blocks/kills from step seconds * 2.5 blocks/s (avg) and kills
        mine_s = sum(r["seconds"] for r in priced if any(
            res in {d[0] for mid in (zone["mine"] or "").split("|") if mid for bid in sim.MINES[mid] for d in sim.BLOCKS[bid]["drops"]}
            for res in r["cost"]
        ))
        mob_s = actual_s - mine_s

        # Better: blocks_per_sec ~ 2.0 to 4.0 depending on eff/blast, ~2.5 avg early, ~4 late
        est_blocks = round(mine_s * 2.5)
        est_kills = round(mob_s / 6.0) if zone["mob"] else 0
        avg_mob_xp = 0.0
        if zone["mob"]:
            mobs = zone["mob"].split("|")
            avg_mob_xp = sum(max(MIN_KILL_XP, round(math.sqrt(sim.MOBS[m]["hp"]) * 2)) for m in mobs) / len(mobs)

        zone_xp = round(est_blocks * avg_block_xp + est_kills * avg_mob_xp)
        zone_coins = zone_xp * COINS_PER_XP

        if prestige == 0:
            prev_lvl = level
            level, xp_into, lvl_coins, lvl_ess = add_xp(level, xp_into, zone_xp)
            total_coins += zone_coins + lvl_coins
            total_essence += lvl_ess
            total_mins += target_min

            rs = region_stats.setdefault(reg_id, {"mins": 0.0, "xp": 0, "coins": 0.0, "req_lvl": int(reg["level"] or 0), "end_lvl": 0})
            rs["mins"] += target_min
            rs["xp"] += zone_xp
            rs["coins"] += zone_coins + lvl_coins
            rs["end_lvl"] = level

            print(f"[P0] {zid:16s} ({reg_id:12s}) | {target_min:5.1f}m | ~{est_blocks:4d} blk ({avg_block_xp:4.1f} xp) + ~{est_kills:3d} kills ({avg_mob_xp:5.1f} xp) = {zone_xp:6d} XP | lvl {prev_lvl:3d}->{level:3d} | coins={total_coins:8.1f} | ess={total_essence:4d}")

    print("\n=== 2. OVERWORLD REGION LEVEL CHECK ===")
    for reg_id, rs in region_stats.items():
        status = "OK" if rs["end_lvl"] >= rs["req_lvl"] else "SHORT!"
        print(f"  {reg_id:14s} | {rs['mins']:5.1f}m | {rs['xp']:7d} XP | end_lvl={rs['end_lvl']:3d} (gate={rs['req_lvl']:3d}) | cum_coins={rs['coins']:8.1f} | {status}")

    print("\n=== 3. LEVEL CURVE REFERENCE (Levels.java) ===")
    cum_xp = 0
    for target in (5, 10, 25, 50, 100, 150, 200, 250, 300, 350):
        while len(range(target)) and cum_xp >= 0:
            break
        tot = sum(xp_for_next(l) for l in range(target))
        print(f"  Level {target:3d}: total XP = {tot:>9,d} | next lvl = {xp_for_next(target):>6,d} XP | coins@0.05 = {tot*COINS_PER_XP:>8,.1f}")

    print("\n=== 4. WISP UPGRADE COSTS (wisp.csv) ===")
    for r in wisp:
        print(f"  {r['id']:8s} ({r['kind']:5s}={r['value']:>3s}): {int(r['cost']):>6,d} Coins")


if __name__ == "__main__":
    main()
