# Aurora

![Build](https://github.com/charky-p/aurora-plugin/actions/workflows/build.yml/badge.svg)

A sky-mining RPG plugin for Paper 26.3. Mine resources, spend them on upgrades for tools that stay with you, and fight custom mobs across the islands.

## Features

- **Mines** that reset on a timer, gated by Fortune against each block's density
- **Custom mobs and spawners** with their own health, attack levels and drops
- **Upgrades, not items**: each zone's trader sells levels for the pick, axe, sword, shield and armour, priced by a formula from a time target per zone
- **Twelve regions built**, three released at launch: the Origin Isles, then two branches that add up, Gormak for fighting and Verdant Groves for gathering
- **Tutorial and questline**: new players are walked through their first upgrade, then led zone by zone through the Origin Isles with a particle trail
- **Backpack** that holds mined resources outside the inventory
- **Collections** of every resource, with a Gear tab where weapons dropped by mobs are unlocked for good
- **Levels and Essence**, playtime ranks, an Essence shop with mounts, Dash and Double Jump, and cosmetics in `/customise`
- **Bosses** summoned with a key, some with phases or abilities
- **Fishing**, a side quest with one spot a realm and its own rod upgrades
- **The Gauntlet**, a mode of its own in its own world: fast runs up a 100 floor tower, alone or in a co-op party of up to 4 (open parties anyone can join, the fallen back on their feet when the floor is cleared), a board of the day's best runs, with elites and their affixes, mutators, bosses with abilities, kill combos, a bonus Shard Hoarder and heat levels, boons (and legendary ones that evolve from two) and care packages during a run; gear and perks from a forge, a starting kit, talents, a Shard Shop, altars mid-run, checkpoints, daily challenges, achievements, a bestiary, run history, stats and weekly boards between runs; a timed sprint to floor 10, leaderboards standing in the lobby, spectating; milestones that pay into the main game; a PvP zone with vanilla's damage and the Gauntlet's levels on top, loot to pick up, kill rewards, streaks and bounties; and rated 1v1 duels
- **PvP** everywhere but safe zones, with nothing lost on death
- **Staff tools**: ranks that carry their permissions, mutes, kicks, bans and a punishment history
- **Player menu** with `/aurora` or `/a`

## Requirements

- Java 25
- Maven
- Python 3 with PyYAML, for the game data

## Commands

Every command, and the order to build a region in, is in [docs/COMMANDS.md](docs/COMMANDS.md). How the game progresses and how it is tuned is in [docs/PROGRESSION.md](docs/PROGRESSION.md), selling donor ranks through a store in [docs/STORE.md](docs/STORE.md), and moving a map in and setting it up in [docs/MAP.md](docs/MAP.md).

## Game data

All game data lives in CSVs under `scripts/data/`, sorted into folders. The scripts find a file by its name, so a file can move between folders freely.

| Folder | Holds |
|---|---|
| `world/` | Where the game happens: `zones.csv` (each zone's time target, mines, mobs and price scales), `realms.csv` (which worlds share tool levels), `warps.csv`, `blocks.csv` (what every block drops and its density) |
| `items/` | Everything a player can hold: `resources.csv` and `resources_special.csv` (keys), `tools.csv` (the tools that level up), `enchants.csv`, and the `gear_*.csv` files for what mobs wear and drop, food, rods and the backpack |
| `mobs/` | One file per region: health, defence, attack, equipment and drops |
| `shops/` | What traders offer: `upgrades.csv` (every upgrade step and what it costs in), `traders.csv`, the menu layouts in `guis_shops*.csv` and their `icons.csv` |
| `fishing/` | The fishing spots, their fish and the rod's upgrades |
| `gauntlet/` | The Gauntlet: its mobs, floors, gear and gear levels, boons, care packages and milestones |

Some numbers are filled in by the balance scripts in `scripts/balance/` (zone prices, collection tiers, Essence values, fishing and Gauntlet numbers); [docs/PROGRESSION.md](docs/PROGRESSION.md) says which. Edit the CSVs, then generate the YAML:

```bash
python scripts/generate.py
```

Never edit the generated YAML in `src/main/resources/`.

## Architecture

The code is laid out by feature: `core/` wires everything together and holds the data layer, `common/` holds what features share, and each folder under `features/` is one part of the game with its own manager, listeners and menus.

```mermaid
flowchart TD
    Aurora["Aurora<br/>the plugin: builds everything on enable"]

    subgraph Events["Events"]
        Commands["Commands<br/>/a and its subcommands,<br/>/backpack, /customise, /ranks ..."]
        Listeners["Listeners<br/>mining, combat, traders,<br/>menus, joins, chat"]
    end

    subgraph Managers["Managers, one per feature"]
        M1["Mine, Spawner,<br/>Trader, Portal, World"]
        M2["Tool, Backpack,<br/>Armory, Collection"]
        M3["Player, Level, Rank,<br/>Perk, Cosmetic"]
        M4["Tutorial, Quest,<br/>Fishing, Gauntlet"]
    end

    subgraph Objects["Objects"]
        Trader["Trader<br/>Trader, TraderMenu,<br/>UpgradeZone"]
        Mining["Mining<br/>Mine, blocks,<br/>LootPool"]
        Spawners["Spawners<br/>Spawner, mobs,<br/>bosses"]
        PlayerData["Player Data<br/>PlayerData, BackpackData,<br/>tool levels"]
    end

    subgraph Data["Data"]
        Registry["Registry<br/>DataRegistry: every item, block,<br/>mob, menu and upgrade"]
        Models["Models<br/>one class per YAML shape"]
        YAML["YAML<br/>src/main/resources,<br/>generated from scripts/data"]
        Database["Database<br/>SQLite, one Store per table"]
    end

    Aurora --> Events
    Aurora --> Managers
    Aurora --> Data
    Commands --> Managers
    Listeners --> Managers
    Managers --> Objects
    Managers --> Registry
    Managers --> Database
    Registry --> Models
    Models --> YAML
    CSV["CSV files in scripts/data"] -.->|"generate.py"| YAML
```

| Group | Where | What it is |
|---|---|---|
| Aurora | `core/Aurora.java` | Creates the database, the registry and every manager, then registers commands and listeners |
| Commands | `features/system/commands/`, and beside each feature | Parse what was typed and call a manager |
| Listeners | beside each feature | Turn Bukkit events into manager calls |
| Managers | `features/<feature>/*Manager.java` | The rules of one feature and its state in memory |
| Objects | `features/trader`, `features/mine`, `features/spawner`, `features/player` | What managers hold: a mine, a spawner, a trader, a player's data |
| Registry | `core/DataRegistry.java`, `core/data/` | Loads the YAML once and answers every lookup |
| Models | `core/models/` | The shape of each YAML file |
| YAML | `src/main/resources/` | Generated from the CSVs, never edited by hand |
| Database | `core/database/` | SQLite: one Store class per table, everything players and admins change |

Logic with no Bukkit in it (level curve, price of perks, collection tiers, tool levels, loot rolls) sits in small classes of its own so it can be unit tested.

## Build and run

First time: put the Paper 26.3 jar in `LocalServer/versions/26.3/`, run the server once, set `eula=true` in `LocalServer/eula.txt`, and set `log-named-deaths: false` in `spigot.yml` so named mobs dying don't fill the console.

`scripts/server.sh` builds the plugin and runs the local test server in `LocalServer/` (`LocalServer/start.bat` also runs it in a window). Join `127.0.0.1` from Minecraft.

```bash
scripts/server.sh build     # build, copies the jar and YAML into LocalServer
scripts/server.sh start     # start in the background
scripts/server.sh stop      # stop cleanly
scripts/server.sh restart   # stop, build, start
scripts/server.sh status
scripts/server.sh cmd "<command>"   # run a console command
```

Player health is real, mob health is not (Aurora keeps its own); `/data get entity @s Health` shows a player's.

With the server running, data-only changes can be loaded live with `python scripts/generate.py --live` then `/refresh` in game.

## Deploying

```bash
scripts/server.sh build
python scripts/deploy.py bundle      # target/aurora-deploy.zip
```

Stop the live server, unzip `aurora-deploy.zip` over its folder, start it. The zip holds the jar and the game data YAML: the plugin only writes its YAML when a file is missing, so copying the jar alone keeps the old data.

Or send it straight to the host over SFTP, with the login in `scripts/deploy.ini` (gitignored, written on the first run). The host's server stays up while files go up, and is down only for the swap:

```
python scripts/deploy.py stage --all         # build, then send what changed to a staging folder, server running
                                             # stop the host's server
python scripts/deploy.py swap                # move it in and merge the database, takes seconds
                                             # start the host's server
python scripts/deploy.py stage --dry-run     # list what changed here since the last deploy
```

`stage` sends the jar, the game data YAML and, with `--worlds`, the game world files that differ from the host's: changed since the last deploy (a hash in `target/deploy-uploaded.json`) or another size there. Nothing live is touched until `swap`, so a server started or restarted meanwhile breaks nothing, and a dropped connection is resumed by running `stage` again. `swap` moves the files in, removes world files LocalServer does not have and every world not named in `deploy.ini` (never the vanilla overworld, nether or end, nor the worlds under `keep`), and with `--db` merges LocalServer's game data (mines, spawners, traders, portals) into the host's `mines.db`, keeping its players, after saving the host's copy to `LocalServer/aurora-backups/`. `upload` with the same flags does both in one go, for a host that is already stopped.

Back up before every deploy. On the live server's host, after `save-off` and `save-all flush` in the console (then `save-on`):

```bash
python scripts/deploy.py backup <server folder>
```

This writes the database and worlds to `<server folder>/aurora-backups/` and keeps the newest 14. For the local server, `scripts/server.sh backup` does the saving steps itself. To restore, stop the server and unzip a backup over its folder.

## Tests

```bash
mvn test
```

CI runs the data check, build and tests on every push.

## Play metrics

The plugin records how the game is really played into `plugins/Aurora/metrics.db`, a file of its own that deploys never send or merge. Players see nothing of it. Everything has a timestamp (minutes, or milliseconds for events); players are kept by their ID, with the name in `metric_players`; never chat or addresses.

- `metric_minutes`: the main game, one row a player, minute and zone with something done in it: active seconds (5 second slots with a swing, hit, catch or purchase, so idle time is left out), blocks, kills, deaths, gated swings and kills (too little Fortune or Looting), what went into the backpack, and the level, XP, Essence balance and every tool stat the player had. The Gauntlet is left out of these rows.
- `metric_essence`: Essence in and out, one row a player, minute and source (level up, selling, fish, collection, quest, tutorial, found, Gauntlet milestones and achievements, crates, perks, ranks, cosmetics, mounts).
- `metric_server`: one row a minute: TPS, average tick time, players online, loaded chunks, entities, memory in use and the heap's size.
- `metric_mines`: one row a mine refill: why (emptied, threshold, timer, manual), blocks broken of its size, seconds since the last refill and the last block broken, and players within 16 blocks.
- `metric_players`: one row a player: the name they last joined with, first and last seen, joins, Bedrock or Java (Floodgate IDs) and their client's brand.
- `metric_presence`: once a minute, where every online player is, busy or not: `main`, `gauntlet_lobby`, `gauntlet_run`, `gauntlet_pvp`, `gauntlet_duel`, `gauntlet_spectate` or `build`, their world and zone, whether they had been still for two minutes (AFK), and who was within 32 blocks. This is where main game against Gauntlet time comes from.
- `metric_events`: moments, `key=value` details. Main game: join (first or not), quit (session seconds, active seconds, level, Essence, world, what they were doing, the last thing they did, the menu they had open, first session or not), upgrade (step, cost, active seconds in the zone and anywhere since the previous upgrade), menu (which, seconds open, clicks, bought or not), zone maxed, death (mob or cause), level up, Essence found, collection tier, portal, shop opened, tutorial and quest steps, boss fight start and end (killed or not, seconds, players), cosmetic, perk, rank and crate purchases, mount rides and mount levels. Gauntlet (`gauntlet_` kinds): run start, downs (and what did it), boon picks with what was offered, rerolls, altars, merchant buys, abilities used, treasure vaults and chests, secret floors, champions, relics and pets found, pet levels, forge upgrades, unlocks, talents, ability ranks, infusions, care package, starting kit, charms, prestige, PvP kills and deaths (weapon, streak), King of the Hill wins, the Arena Elytra and duels (mode, result, seconds, rating).
- `gauntlet_runs`: one row a player and run: start and end time, start floor, floor and floors cleared, best before, heat, Hard Mode, party, how it ended and what killed them, the pot and what they banked, Cores, kills, elites, bosses, fast clears, best combo, downs, damage taken, merchant spending, and everything they ran it with (boons, relics, pet, charms, prestige, gear levels, talents, ability ranks, infusions).
- `gauntlet_floors`: one row a floor fought: its theme, mutator, boss or secret, the floor it played as, party, heat, mobs, elites, champion, seconds, fast or not, downs, damage taken, and cleared or the run ended on it.

A block or mob is credited to the zone whose mine or mob list in `upgrades.yml` has it (generated from `zones.csv` and `mines.csv`); fishing goes under `fishing_<spot>`.

```bash
python scripts/metrics/report.py                       # LocalServer's metrics.db
python scripts/metrics/report.py <copy of metrics.db>  # one downloaded from the host
python scripts/metrics/report.py --days 7 --csv out/   # last week, plus minutes.csv and upgrades.csv
```

The report shows each released zone's median active minutes to max against its real-play target, income per active minute, deaths an hour, the gated share, where players who stopped coming were last, where time goes (main game against each part of the Gauntlet, and AFK), Gauntlet runs (floors, length, Shards, how they end and what ends them, each theme's floor times and runs lost), how often each event happens, each player by name, how long each upgrade took to afford, where Essence comes from and goes, new players' first 10 minutes and where their first session ended, online minutes to each first (upgrade, death, Gauntlet run, boss, crate...), menus opened and left without buying, mine refills and waits, who plays together (near each other, Gauntlet parties, duel pairs) and the server's TPS, tick time and memory. The CSVs are flat tables for fitting prices later: `upgrades.csv` has the active seconds each step took to afford.

## Planning

Ideas not built yet are in [DESIGN.md](DESIGN.md).
