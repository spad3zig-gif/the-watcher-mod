# The Watcher

Slow-burn psychological horror for **Minecraft Java 1.21.11 (Fabric)**. Mod id `doctor_nowhere`. Unofficial, original creatures, art and sound.

**Status: version 0.1.0.** GitHub builds it and tests it in a real client and a dedicated server on every push (`.github/workflows/build.yml`; results land on the `ci-results` branch). Not yet tested: sound playback by ear, several players at once, long play sessions.

## Building
Push to `main` and GitHub does it, or with Java 21: `./gradlew build`. The jar appears in `build/libs`.
If the yarn version is not found, use the newest for 1.21.11 from https://fabricmc.net/develop in `gradle.properties` (the workflow does this automatically).

## Installing
Fabric Loader for 1.21.11, Fabric API, and the jar in `mods`. **The server and every player both need it.**
It is a Fabric mod: it does not run on Paper, and Bedrock players cannot join with it.

## Playing
At default speed nothing much happens for about an hour. To see things sooner: `/dn corruption 60`, or press **K** and raise the speed.

| Command | Who | What |
|---|---|---|
| `/dn status`, `/dn debug` | op | Progress, active creatures, next event |
| `/dn event <id>` | op | Run an event now |
| `/dn spawn <entity>` | op | pale_witness, hollow_swarm, the_remnant, skybound, daystar |
| `/dn corruption <0-100>` | op | Stages start at 10, 30, 55 and 80 |
| `/dn stop`, `/dn reset`, `/dn reload` | op | Stop everything, restart progression, reload config |
| `/dn safe` | anyone | Nothing happens to you; run again to turn off |
| `/dn kick <player>` | admin | A real kick. No horror event ever calls it |

## The five
- **Pale Witness** - does not move while you watch it.
- **Hollow Swarm** - skitters, freezes, bolts. Withers crops. Hunts late in the game.
- **Remnant** - stands in rooms you have used, facing the wall, until it notices you.
- **Skybound** - follows at a distance, only when you are not looking.
- **Daystar** - daylight only. Looking at it washes out your sight.

## World safety
Horror block changes are sent to one player's screen only and are never written to the world. The exceptions that affect everyone: `wrong_storm` starts a real thunderstorm, stares briefly turn nearby animals and villagers, and hunting creatures deal damage. Creatures are never saved to disk.

## Phases
| Phase | State |
|---|---|
| 1 Foundation, config, commands | Built and tested |
| 2 Five creatures, models, animation, sounds | Built and tested |
| 3 Director, 60 events (5 are multi-step stories), saves, per-player events | Built and tested |
| 4 Abandoned villages, eight structures, lore books | Not started |
| 5 Fake kick, disconnect, error and loading screens, title screen | Not started |
| 6 Testing with several players at once | Not started |
| 7 Optional AI microphone | Not started |
| 8 Balance and performance pass | Not started |

## Editing the art
`blockbench/*.bbmodel` open in Blockbench with textures embedded. The game geometry comes from `tools/gen_models.py`, so carry changes over there and run it. Sounds: `tools/gen_sounds.py`. Your original prototypes are in `prototypes/`.
