#!/usr/bin/env python3
"""
Aurora Combat & Zone Balance Auditor.
Checks every zone in zones.csv for:
  - Any gated/inf mine or mob times
  - Mob TTK (hits & seconds) and incoming DPS vs regen
"""
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import balance_sim as sim
import price_zones as pz


def main():
    zones = sim.rows("zones")
    states = pz.zone_states()

    issues = 0
    for z in zones:
        zid = z["id"]
        entry, end_state = states[zid]
        if z["mine"]:
            for mid in z["mine"].split("|"):
                inc = pz.mine_income(end_state, mid)
                if inc <= 0:
                    print(f"[MINE ISSUE] {zid} ({mid}): income={inc} at end_state")
                    issues += 1
        if z["mob"]:
            for mob_id in z["mob"].split("|"):
                s = pz.kill_seconds(end_state, mob_id)
                mob = sim.MOBS[mob_id]
                hit = max(0, round(10 + sim.sharpness_bonus(pz.level(end_state, "sword", "sharpness")) - mob["def"]))
                hits = math.ceil(mob["hp"] / hit) if hit > 0 else math.inf
                prot = sum(pz.level(end_state, sl, "protection") for sl in sim.SLOTS) / len(sim.SLOTS)
                defn = sum(pz.level(end_state, sl, "protection") for sl in sim.SLOTS) + pz.level(end_state, "shield", "protection")
                scale = sim.MOB_DAMAGE_SCALE * mob["dmg"] * (sim.RANGED_SCALE if mob["entity"] in sim.RANGED else 1.0)
                taken = sim.hearts((mob["atk"] - defn) / sim.LEVELS_PER_TIER) * sim.protection_multiplier(prot) * scale if mob["atk"] > 0 else 0.0
                if s == math.inf or hits > 40 or taken > 4.0:
                    print(f"[COMBAT] {zid:16s} | {mob_id:20s} | hp={mob['hp']:7.0f} hit={hit:4.0f} ({hits} hits) | taken={taken:.2f} hearts/hit | kill_s={s:.1f}s")
                    issues += 1
    print(f"Audit complete. Total flagged issues: {issues}")


if __name__ == "__main__":
    main()
