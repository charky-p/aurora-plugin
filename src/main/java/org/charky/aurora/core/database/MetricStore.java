package org.charky.aurora.core.database;

import java.io.File;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

// The play metrics, in a file of their own (metrics.db) so deploys that merge mines.db
// never carry them and the file can be downloaded or wiped on its own. Write only:
// scripts/metrics/ reads it
//
// metric_minutes: one row a player, minute and zone they did something in, what they did
//   that minute and the gear, level, XP and Essence they did it with
// metric_events: one row a moment worth a timestamp: join, quit, upgrade, zone maxed,
//   death, level up, collection tier, portal, trader opened, boss fights, purchases,
//   crates, mounts, the tutorial and quest, and every Gauntlet choice (gauntlet_*)
// gauntlet_runs: one row a player and Gauntlet run: how far, how it ended and what
//   killed them, what it paid, and everything they ran it with
// gauntlet_floors: one row a floor a run fought: how long, how many mobs and elites,
//   the downs and damage taken, cleared or not
// metric_presence: one row a player a minute online: mode, world, zone, AFK, who was near
// metric_players: one row a player: name, first and last seen, joins, Bedrock, client
// metric_essence: Essence in and out, one row a player, minute and source
// metric_server: one row a minute: TPS, tick time, players, chunks, entities, memory
// metric_mines: one row a mine refill: why, how much was mined, how long since the last
//   refill and the last block broken, and how many players were near
// metric_versions: one row a version of the plugin, from when it first ran. Every other
//   row's time or minute falls after the version it was played on, so 0.4's rows are
//   the ones before 0.5's start (minute is time / 60,000)
public class MetricStore {
    private static final List<String> TABLES = List.of(
            "CREATE TABLE IF NOT EXISTS metric_minutes (" +
                    "uuid TEXT NOT NULL, " +
                    // Minutes since 1970 (UTC), so * 60 is a unix time
                    "minute INTEGER NOT NULL, " +
                    "zone TEXT NOT NULL, " +
                    // Seconds of the minute with an action in them, counted in 5 second slots
                    "active_seconds INTEGER, " +
                    "blocks INTEGER, " +
                    "kills INTEGER, " +
                    "deaths INTEGER, " +
                    // Swings at a block, or kills of a mob, with too little Fortune or Looting
                    "gated INTEGER, " +
                    // What went into the backpack: id:amount|id:amount, an id can repeat
                    "gained TEXT, " +
                    "level INTEGER, " +
                    "realm TEXT, " +
                    // Every tool stat the player has in that realm: pick.fortune=12|sword.looting=3
                    "gear TEXT, " +
                    "PRIMARY KEY (uuid, minute, zone))",

            "CREATE TABLE IF NOT EXISTS metric_events (" +
                    // Milliseconds since 1970
                    "time INTEGER NOT NULL, " +
                    "uuid TEXT NOT NULL, " +
                    "kind TEXT NOT NULL, " +
                    "zone TEXT, " +
                    // key=value pairs, space separated
                    "detail TEXT)",

            "CREATE TABLE IF NOT EXISTS gauntlet_runs (" +
                    // One id a run, shared by everyone in it
                    "run TEXT NOT NULL, " +
                    "uuid TEXT NOT NULL, " +
                    "started INTEGER, " +
                    "ended INTEGER, " +
                    "start_floor INTEGER, " +
                    "floor INTEGER, " +
                    "cleared INTEGER, " +
                    "best_before INTEGER, " +
                    "heat INTEGER, " +
                    "hard_floor INTEGER, " +
                    "party INTEGER, " +
                    // died, timed_out, left or quit
                    "end_reason TEXT, " +
                    // The mob (base id) or cause of the blow that downed or ended them
                    "killer TEXT, " +
                    // The pot when they left, and what they banked of it
                    "pot INTEGER, " +
                    "banked INTEGER, " +
                    "cores INTEGER, " +
                    "kills INTEGER, " +
                    "elite_kills INTEGER, " +
                    "boss_kills INTEGER, " +
                    "fast_clears INTEGER, " +
                    "best_combo INTEGER, " +
                    "downs INTEGER, " +
                    "damage_taken REAL, " +
                    "merchant_spent INTEGER, " +
                    // What they ran it with
                    "boons TEXT, " +
                    "relics TEXT, " +
                    "pet TEXT, " +
                    "charms TEXT, " +
                    "prestige INTEGER, " +
                    "gear TEXT, " +
                    "talents TEXT, " +
                    "abilities TEXT, " +
                    "infusions TEXT, " +
                    "PRIMARY KEY (run, uuid))",

            "CREATE TABLE IF NOT EXISTS gauntlet_floors (" +
                    "run TEXT NOT NULL, " +
                    "floor INTEGER NOT NULL, " +
                    // When it ended, ms
                    "ended INTEGER NOT NULL, " +
                    // Hard Mode's floor it played as, its theme and mutator
                    "stat_floor INTEGER, " +
                    "theme TEXT, " +
                    "mutator TEXT, " +
                    "boss INTEGER, " +
                    "secret INTEGER, " +
                    "party INTEGER, " +
                    "heat INTEGER, " +
                    "mobs INTEGER, " +
                    "elites INTEGER, " +
                    "champion INTEGER, " +
                    "seconds REAL, " +
                    "fast INTEGER, " +
                    "downs INTEGER, " +
                    "damage_taken REAL, " +
                    // 1 cleared, 0 the run ended on it
                    "cleared INTEGER, " +
                    "PRIMARY KEY (run, floor, ended))",

            // Where every online player is, once a minute, busy or not: the main game, the
            // Gauntlet (lobby, run, pvp, duel, spectating) or a build world, and whether
            // they had been still for two minutes
            "CREATE TABLE IF NOT EXISTS metric_presence (" +
                    "uuid TEXT NOT NULL, " +
                    "minute INTEGER NOT NULL, " +
                    "mode TEXT, " +
                    "world TEXT, " +
                    "zone TEXT, " +
                    "afk INTEGER, " +
                    "PRIMARY KEY (uuid, minute))",

            // Who each ID is: the name they last joined with, when they were first and last
            // seen, how many times they joined, Bedrock or Java, and their client's brand
            "CREATE TABLE IF NOT EXISTS metric_players (" +
                    "uuid TEXT PRIMARY KEY, " +
                    "name TEXT, " +
                    "first_seen INTEGER, " +
                    "last_seen INTEGER, " +
                    "joins INTEGER, " +
                    "bedrock INTEGER, " +
                    "brand TEXT)",

            // Essence by where it came from or went: gained and spent are both positive
            "CREATE TABLE IF NOT EXISTS metric_essence (" +
                    "uuid TEXT NOT NULL, " +
                    "minute INTEGER NOT NULL, " +
                    "source TEXT NOT NULL, " +
                    "gained INTEGER, " +
                    "spent INTEGER, " +
                    "PRIMARY KEY (uuid, minute, source))",

            // The server's health each minute, to line lag up with what was going on
            "CREATE TABLE IF NOT EXISTS metric_server (" +
                    "minute INTEGER PRIMARY KEY, " +
                    "tps REAL, " +
                    "mspt REAL, " +
                    "online INTEGER, " +
                    "chunks INTEGER, " +
                    "entities INTEGER, " +
                    "memory_mb INTEGER, " +
                    "max_mb INTEGER)",

            // Each mine refill: cause is mined (emptied), threshold, timer or manual
            "CREATE TABLE IF NOT EXISTS metric_mines (" +
                    "time INTEGER NOT NULL, " +
                    "mine TEXT NOT NULL, " +
                    "cause TEXT, " +
                    "broken INTEGER, " +
                    "volume INTEGER, " +
                    "since_reset REAL, " +
                    "since_break REAL, " +
                    "players INTEGER)",

            "CREATE TABLE IF NOT EXISTS metric_versions (" +
                    "version TEXT PRIMARY KEY, " +
                    "started INTEGER NOT NULL)",

            "CREATE INDEX IF NOT EXISTS metric_events_kind ON metric_events (kind, time)",
            "CREATE INDEX IF NOT EXISTS metric_mines_mine ON metric_mines (mine, time)",
            "CREATE INDEX IF NOT EXISTS metric_events_player ON metric_events (uuid, time)",
            "CREATE INDEX IF NOT EXISTS gauntlet_runs_player ON gauntlet_runs (uuid, ended)"
    );

    // Columns added after a table first shipped
    private static final List<String[]> ADDED_COLUMNS = List.<String[]>of(
            // The Essence balance and the XP into the level as the minute started
            new String[]{"metric_minutes", "essence", "INTEGER"},
            new String[]{"metric_minutes", "xp", "INTEGER"},
            // How many other players were within 32 blocks, and their IDs
            new String[]{"metric_presence", "near", "INTEGER"},
            new String[]{"metric_presence", "near_ids", "TEXT"}
    );

    public record Minute(UUID uuid, long minute, String zone, int activeSeconds, int blocks, int kills, int deaths,
                         int gated, String gained, int level, String realm, String gear, long essence, long xp) {
    }

    public record Event(long time, UUID uuid, String kind, String zone, String detail) {
    }

    public record GauntletRunRow(String run, UUID uuid, long started, long ended, int startFloor, int floor, int cleared,
                                 int bestBefore, int heat, int hardFloor, int party, String endReason, String killer, int pot,
                                 int banked, int cores, int kills, int eliteKills, int bossKills, int fastClears, int bestCombo,
                                 int downs, double damageTaken, int merchantSpent, String boons, String relics, String pet,
                                 String charms, int prestige, String gear, String talents, String abilities, String infusions) {
    }

    public record GauntletFloorRow(String run, int floor, long ended, int statFloor, String theme, String mutator, boolean boss,
                                   boolean secret, int party, int heat, int mobs, int elites, boolean champion, double seconds,
                                   boolean fast, int downs, double damageTaken, boolean cleared) {
    }

    public record Presence(UUID uuid, long minute, String mode, String world, String zone, boolean afk, int near,
                           String nearIds) {
        public Presence(UUID uuid, long minute, String mode, String world, String zone, boolean afk) {
            this(uuid, minute, mode, world, zone, afk, 0, "");
        }
    }

    // Essence a player gained (amount above 0) or spent (below 0) from one source in a minute
    public record EssenceFlow(UUID uuid, long minute, String source, long gained, long spent) {
    }

    public record ServerMinute(long minute, double tps, double mspt, int online, int chunks, int entities, long memoryMb,
                               long maxMb) {
    }

    public record MineReset(long time, String mine, String cause, int broken, long volume, double sinceReset,
                            double sinceBreak, int players) {
    }

    // A player seen now: joined adds a join, brand may be null until the client sends it
    public record PlayerSeen(UUID uuid, String name, long time, boolean joined, boolean bedrock, String brand) {
    }

    // Everything one flush writes, in one transaction
    public record Batch(List<Minute> minutes, List<Event> events, List<GauntletRunRow> runs, List<GauntletFloorRow> floors,
                        List<Presence> presence, List<PlayerSeen> players, List<EssenceFlow> essence,
                        List<ServerMinute> server, List<MineReset> mines) {
        public Batch(List<Minute> minutes, List<Event> events, List<GauntletRunRow> runs, List<GauntletFloorRow> floors) {
            this(minutes, events, runs, floors, List.of(), List.of());
        }

        public Batch(List<Minute> minutes, List<Event> events, List<GauntletRunRow> runs, List<GauntletFloorRow> floors,
                     List<Presence> presence) {
            this(minutes, events, runs, floors, presence, List.of());
        }

        public Batch(List<Minute> minutes, List<Event> events, List<GauntletRunRow> runs, List<GauntletFloorRow> floors,
                     List<Presence> presence, List<PlayerSeen> players) {
            this(minutes, events, runs, floors, presence, players, List.of(), List.of(), List.of());
        }

        boolean isEmpty() {
            return minutes.isEmpty() && events.isEmpty() && runs.isEmpty() && floors.isEmpty() && presence.isEmpty()
                    && players.isEmpty() && essence.isEmpty() && server.isEmpty() && mines.isEmpty();
        }
    }

    private final Database db;

    public MetricStore(File folder, Logger logger) {
        this.db = new Database(new File(folder, "metrics.db"), logger);
    }

    public void open() throws SQLException {
        db.connect();
        for (String table : TABLES) db.update(table, pst -> {});
        for (String[] column : ADDED_COLUMNS) {
            boolean[] found = {false};
            db.query("PRAGMA table_info(" + column[0] + ")", pst -> {}, rs -> {
                if (rs.getString("name").equalsIgnoreCase(column[1])) found[0] = true;
            });
            if (!found[0]) db.update("ALTER TABLE " + column[0] + " ADD COLUMN " + column[1] + " " + column[2], pst -> {});
        }
    }

    // Notes the version the server runs, once: the first time it starts
    public void markVersion(String version, long now) {
        db.update("INSERT OR IGNORE INTO metric_versions (version, started) VALUES (?, ?)", pst -> {
            pst.setString(1, version);
            pst.setLong(2, now);
        });
    }

    // Lets the queued writes finish, then closes the file
    public void close() throws SQLException {
        db.close();
    }

    public void writeAsync(List<Minute> minutes, List<Event> events) {
        writeAsync(new Batch(minutes, events, List.of(), List.of()));
    }

    // One transaction on the database thread. A minute already written (a restart inside
    // the minute) adds up, the gained lists are joined
    public void writeAsync(Batch batch) {
        if (batch.isEmpty()) return;
        db.async(() -> db.transaction(conn -> {
            for (Minute row : batch.minutes()) {
                Database.execute(conn, """
                        INSERT INTO metric_minutes (uuid, minute, zone, active_seconds, blocks, kills, deaths, gated,
                            gained, level, realm, gear, essence, xp)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (uuid, minute, zone) DO UPDATE SET
                            active_seconds = MIN(60, active_seconds + excluded.active_seconds),
                            blocks = blocks + excluded.blocks,
                            kills = kills + excluded.kills,
                            deaths = deaths + excluded.deaths,
                            gated = gated + excluded.gated,
                            gained = CASE WHEN gained = '' THEN excluded.gained
                                          WHEN excluded.gained = '' THEN gained
                                          ELSE gained || '|' || excluded.gained END,
                            level = excluded.level,
                            gear = excluded.gear
                        """, pst -> {
                    pst.setString(1, row.uuid().toString());
                    pst.setLong(2, row.minute());
                    pst.setString(3, row.zone());
                    pst.setInt(4, row.activeSeconds());
                    pst.setInt(5, row.blocks());
                    pst.setInt(6, row.kills());
                    pst.setInt(7, row.deaths());
                    pst.setInt(8, row.gated());
                    pst.setString(9, row.gained());
                    pst.setInt(10, row.level());
                    pst.setString(11, row.realm());
                    pst.setString(12, row.gear());
                    pst.setLong(13, row.essence());
                    pst.setLong(14, row.xp());
                });
            }
            for (Event event : batch.events()) {
                Database.execute(conn, "INSERT INTO metric_events (time, uuid, kind, zone, detail) VALUES (?, ?, ?, ?, ?)", pst -> {
                    pst.setLong(1, event.time());
                    pst.setString(2, event.uuid().toString());
                    pst.setString(3, event.kind());
                    pst.setString(4, event.zone());
                    pst.setString(5, event.detail());
                });
            }
            for (GauntletRunRow r : batch.runs()) {
                Database.execute(conn, """
                        INSERT OR REPLACE INTO gauntlet_runs (run, uuid, started, ended, start_floor, floor, cleared, best_before,
                            heat, hard_floor, party, end_reason, killer, pot, banked, cores, kills, elite_kills, boss_kills,
                            fast_clears, best_combo, downs, damage_taken, merchant_spent, boons, relics, pet, charms, prestige,
                            gear, talents, abilities, infusions)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, pst -> {
                    int i = 1;
                    pst.setString(i++, r.run());
                    pst.setString(i++, r.uuid().toString());
                    pst.setLong(i++, r.started());
                    pst.setLong(i++, r.ended());
                    pst.setInt(i++, r.startFloor());
                    pst.setInt(i++, r.floor());
                    pst.setInt(i++, r.cleared());
                    pst.setInt(i++, r.bestBefore());
                    pst.setInt(i++, r.heat());
                    pst.setInt(i++, r.hardFloor());
                    pst.setInt(i++, r.party());
                    pst.setString(i++, r.endReason());
                    pst.setString(i++, r.killer());
                    pst.setInt(i++, r.pot());
                    pst.setInt(i++, r.banked());
                    pst.setInt(i++, r.cores());
                    pst.setInt(i++, r.kills());
                    pst.setInt(i++, r.eliteKills());
                    pst.setInt(i++, r.bossKills());
                    pst.setInt(i++, r.fastClears());
                    pst.setInt(i++, r.bestCombo());
                    pst.setInt(i++, r.downs());
                    pst.setDouble(i++, r.damageTaken());
                    pst.setInt(i++, r.merchantSpent());
                    pst.setString(i++, r.boons());
                    pst.setString(i++, r.relics());
                    pst.setString(i++, r.pet());
                    pst.setString(i++, r.charms());
                    pst.setInt(i++, r.prestige());
                    pst.setString(i++, r.gear());
                    pst.setString(i++, r.talents());
                    pst.setString(i++, r.abilities());
                    pst.setString(i, r.infusions());
                });
            }
            for (PlayerSeen seen : batch.players()) {
                Database.execute(conn, """
                        INSERT INTO metric_players (uuid, name, first_seen, last_seen, joins, bedrock, brand)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (uuid) DO UPDATE SET
                            name = excluded.name,
                            last_seen = MAX(last_seen, excluded.last_seen),
                            joins = joins + excluded.joins,
                            bedrock = excluded.bedrock,
                            brand = COALESCE(excluded.brand, brand)
                        """, pst -> {
                    pst.setString(1, seen.uuid().toString());
                    pst.setString(2, seen.name());
                    pst.setLong(3, seen.time());
                    pst.setLong(4, seen.time());
                    pst.setInt(5, seen.joined() ? 1 : 0);
                    pst.setInt(6, seen.bedrock() ? 1 : 0);
                    pst.setString(7, seen.brand());
                });
            }
            for (Presence p : batch.presence()) {
                Database.execute(conn, "INSERT OR REPLACE INTO metric_presence (uuid, minute, mode, world, zone, afk, near, near_ids) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        pst -> {
                            pst.setString(1, p.uuid().toString());
                            pst.setLong(2, p.minute());
                            pst.setString(3, p.mode());
                            pst.setString(4, p.world());
                            pst.setString(5, p.zone());
                            pst.setInt(6, p.afk() ? 1 : 0);
                            pst.setInt(7, p.near());
                            pst.setString(8, p.nearIds());
                        });
            }
            for (EssenceFlow e : batch.essence()) {
                Database.execute(conn, """
                        INSERT INTO metric_essence (uuid, minute, source, gained, spent) VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT (uuid, minute, source) DO UPDATE SET
                            gained = gained + excluded.gained,
                            spent = spent + excluded.spent
                        """, pst -> {
                    pst.setString(1, e.uuid().toString());
                    pst.setLong(2, e.minute());
                    pst.setString(3, e.source());
                    pst.setLong(4, e.gained());
                    pst.setLong(5, e.spent());
                });
            }
            for (ServerMinute m : batch.server()) {
                Database.execute(conn, "INSERT OR REPLACE INTO metric_server (minute, tps, mspt, online, chunks, entities, memory_mb, max_mb) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", pst -> {
                    pst.setLong(1, m.minute());
                    pst.setDouble(2, m.tps());
                    pst.setDouble(3, m.mspt());
                    pst.setInt(4, m.online());
                    pst.setInt(5, m.chunks());
                    pst.setInt(6, m.entities());
                    pst.setLong(7, m.memoryMb());
                    pst.setLong(8, m.maxMb());
                });
            }
            for (MineReset r : batch.mines()) {
                Database.execute(conn, "INSERT INTO metric_mines (time, mine, cause, broken, volume, since_reset, since_break, players) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", pst -> {
                    pst.setLong(1, r.time());
                    pst.setString(2, r.mine());
                    pst.setString(3, r.cause());
                    pst.setInt(4, r.broken());
                    pst.setLong(5, r.volume());
                    pst.setDouble(6, r.sinceReset());
                    pst.setDouble(7, r.sinceBreak());
                    pst.setInt(8, r.players());
                });
            }
            for (GauntletFloorRow f : batch.floors()) {
                Database.execute(conn, """
                        INSERT OR REPLACE INTO gauntlet_floors (run, floor, ended, stat_floor, theme, mutator, boss, secret, party,
                            heat, mobs, elites, champion, seconds, fast, downs, damage_taken, cleared)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, pst -> {
                    int i = 1;
                    pst.setString(i++, f.run());
                    pst.setInt(i++, f.floor());
                    pst.setLong(i++, f.ended());
                    pst.setInt(i++, f.statFloor());
                    pst.setString(i++, f.theme());
                    pst.setString(i++, f.mutator());
                    pst.setInt(i++, f.boss() ? 1 : 0);
                    pst.setInt(i++, f.secret() ? 1 : 0);
                    pst.setInt(i++, f.party());
                    pst.setInt(i++, f.heat());
                    pst.setInt(i++, f.mobs());
                    pst.setInt(i++, f.elites());
                    pst.setInt(i++, f.champion() ? 1 : 0);
                    pst.setDouble(i++, f.seconds());
                    pst.setInt(i++, f.fast() ? 1 : 0);
                    pst.setInt(i++, f.downs());
                    pst.setDouble(i++, f.damageTaken());
                    pst.setInt(i, f.cleared() ? 1 : 0);
                });
            }
        }));
    }
}
