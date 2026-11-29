# Aurora

Paper 26.3 sky-mining RPG plugin (Java 25, Maven, SQLite).

## Game data
- The CSVs under `scripts/data/` (folders `world`, `items`, `mobs`, `shops`) are the source of truth for all game data (gear, mobs, blocks, shops).
- `scripts/generate.py` generates the YAML in `src/main/resources/` from it. Edit the CSV, never the YAML.

## Build and run
- Use `scripts/server.sh build|start|stop|restart|cmd "<command>"|status` (Git Bash), it has the Maven and JDK paths.
- `mvn package` builds and copies the jar to `LocalServer/plugins/` and the YAML to `LocalServer/plugins/Aurora/`.
- With the server running, use `python scripts/generate.py --live` then `/refresh` for data-only changes.
- `LocalServer/start.bat` runs the local test server (gitignored). Check its logs to verify changes; I test in-game.

## Rules
- I own design and features: ask before changing how the game plays (mechanics, balance targets, new features).
- Claude implements the code, core systems included. Match my style; explain non-obvious changes.
- Local commits are fine without asking, keep them small and tell me what was committed.
- Never push, tag, delete, or rewrite history that is already pushed without my go-ahead.
- Never touch the Minefort server without my approval in that message: no deploys, power changes (start, stop, restart, sleep), console commands, or file transfers, reads included. Develop and test locally.
- Claude's commits: prefix the subject with `[C] `. No Co-Authored-By or other trailers.
