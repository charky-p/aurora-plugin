# Aurora design ideas

Ideas not built yet. What is built is described in [docs/PROGRESSION.md](docs/PROGRESSION.md) and the CSVs under `scripts/data/`; how to build and run is in the [README](README.md).

## Ideas

- Enchants: feather = speed, blind = 1, sunder?
- Player scoreboard under the name: health | mana | PvP on/off
- Talismans, crates, coins?
- Mirage Finder: an item that tells you which Gormak zone the Mirage is in
- Event worlds (Christmas, Halloween) with a Fortune of their own that only applies there and adds to the base Fortune (Winter Fortune, Spooky Fortune), capped by a threshold: at 50, event Fortune raises it no further
- World themes: space, farm, void, twilight, candy, wasteland, sakura, volcano, mushroom, winter (ice caves, yetis)
- Runes (after 0.5): tools and armour get rune slots; a rune is an item placed in a slot that adds stats (a Fortune rune `☘ +0.5`). Found from mining, mobs or Campaign, more slots unlocked later. Fills the role enchantment slots have on other servers, without enchants
- Pet auction house, and selling pets to other players (after 0.5)

## Later regions

The full plan for later regions, worlds and mini worlds is in [docs/PLANNING.md](docs/PLANNING.md).

**Caverns** (after the Overworld Core, which already gives the `caverns` tag): calcite and amethyst live here, cobalt too.

**Storm Citadel** (a later sky region): a darker castle in the storm clouds.

| Zone | Mine | Mob |
|---|---|---|
| Storm Gate | deepslate bricks, polished blackstone | storm knight |
| Lightning Forge | storm copper, copper bulb | forge golem |
| Citadel Keep | tinted glass, obsidian | crossbowman |
| The Eye | none | Storm Tyrant (boss) |

For any new region: only use mobs that melee, shoot arrows, throw potions (witches; leave their `attack_cooldown` empty) or cast fangs (evokers, which summon no vexes). Creepers and slimes aren't handled by the combat system.

## Wheat farming

A side game mode like fishing, apart from the zones and never needed by one. A farm is a set of wheat plots. Breaking ripe wheat harvests it: the crop drops back to a seedling and regrows on its own, and unripe wheat can't be broken. The wheat goes to the backpack and collections. One hoe is levelled farm by farm, like the fishing rod:
- **Fortune:** more wheat per crop.
- **Growth:** faster regrowth.
- **Sweep:** also harvests the ripe wheat around the crop you break.

A Farmer sells the hoe upgrades for wheat and buys wheat for Essence. Carrots, potatoes, beetroot and pumpkins could come later as more farms. The Farmstead region in PLANNING.md could hold the first farm.

A scaffold is in `features/farming/` (`FarmingManager`, `FarmPlot`): harvest and regrowth only. It isn't registered, saved or read from the CSVs yet; its comment lists what's left.

## When building

- Gormak's Dunes: obstacles and parkour across the dunes, so it plays differently from the Abandoned City.
