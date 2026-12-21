# The Watcher

Slow-burn psychological horror for **Minecraft Java 1.21.11 (Fabric)**. Mod id `doctor_nowhere`. Unofficial, original creatures, art and sound.

**Status: version 0.3.0.** GitHub builds it and tests it in a real client and a dedicated server on every push (`.github/workflows/build.yml`; results land on the `ci-results` branch). Not yet tested: sound playback by ear, several players at once, long play sessions.

## Building
Push to `main` and GitHub does it, or with Java 21: `./gradlew build`. The jar appears in `build/libs`.
If the yarn version is not found, use the newest for 1.21.11 from https://fabricmc.net/develop in `gradle.properties` (the workflow does this automatically).

## Installing
Fabric Loader for 1.21.11, Fabric API, and the jar in `mods`. **The server and every player both need it.**
It is a Fabric mod: it does not run on Paper, and Bedrock players cannot join with it.

## Playing
At default speed nothing much happens for about an hour. To see things sooner: `/dn corruption 60`, or press **J** and raise the speed.

| Command | Who | What |
|---|---|---|
| `/dn status`, `/dn debug` | op | Progress, active creatures, next event |
| `/dn event <id>` | op | Run an event now |
| `/dn spawn <entity>` | op | pale_witness, hollow_swarm, the_remnant, skybound, daystar, the_maw, the_choir, the_tenant |
| `/dn corruption <0-100>` | op | Stages start at 10, 30, 55 and 80 |
| `/dn stop`, `/dn reset`, `/dn reload` | op | Stop everything, restart progression, reload config |
| `/dn home` | op | What it thinks of the place you are standing in, and where it thinks you live |
| `/dn home learn` | op | Tell it you live here, without waiting |
| `/dn dream` | op | Enter or leave the dream |
| `/dn safe` | anyone | Nothing happens to you; run again to turn off |
| `/dn kick <player>` | admin | A real kick. No horror event ever calls it |

## The eight
- **Pale Witness** - does not move while you watch it.
- **Hollow Swarm** - skitters, freezes, bolts. Withers crops. Hunts late in the game.
- **Remnant** - stands in rooms you have used, facing the wall, until it notices you.
- **Skybound** - follows at a distance, only when you are not looking.
- **Daystar** - daylight only. Looking at it washes out your sight.

- **Maw** - circles on all fours, then pounces. Its skull opens sideways.
- **Choir** - many people who agreed. Slow, never stops, and its scream slows you.
- **Tenant** - upside-down head. A statue while watched, a sprinter when not.

The last three, and late Swarm and Witness hunts, can kill you. Set a creature's aggression to 0 to stop its attacks.

## Your home
It decides a place is home from what is in it (bed, chests, workstations, doors, windows, lights) and about 90 seconds spent there, or one night's sleep.
After that creatures stand at the windows, on any floor, tap the glass, and move to another window once you have looked at them. They leave hand prints, not blood.

## Outside the game
Off by default. When a player turns it on (J, "Outside the game"), the game may briefly show a figure, notes or a face in its own small windows on the desktop, and nudge or rename its own window.
The windows take no clicks, close themselves within seconds, and never flash repeatedly. Files, settings and other programs are never read or changed. A server cannot turn this on for a player. **End** stops it and switches it off.

## Dying
By default every death sends you to the dream: an endless, repeating set of wrong rooms. Walk far enough and you come back to where you were. You cannot die there; you only start again somewhere else. Follow the humming to a doorway full of light to go home. You also wake up by yourself after 10 minutes, and `/dn safe` always gets you out. Your dropped items stay where you died, as usual.

## Gore
Two switches: "Blood in the world" (the host's setting: stains, remains, writing, particles and the flesh rooms) and "Less gore (just me)" (cleaner creatures, no blood on your screen).

## Voices
Every creature speaks, in a synthesised emergency-broadcast voice. Type in chat near one and it may answer. Broadcasts can spell out the player's name. The server only checks messages for a few words such as "who" or "leave"; nothing is stored or sent anywhere. The audio contains no real emergency alert tones.

## World safety
Horror block changes are sent to one player's screen only and are never written to the world. The exceptions that affect everyone: `wrong_storm` starts a real thunderstorm, stares briefly turn nearby animals and villagers, and hunting creatures deal damage. Creatures are never saved to disk.

## Phases
| Phase | State |
|---|---|
| 1 Foundation, config, commands | Built and tested |
| 2 Eight creatures, models, animation, sounds | Built and tested |
| 3 Director, many events (8 are multi-step stories), saves, per-player events | Built and tested |
| 4 Abandoned villages, eight structures, lore books | Not started |
| 5 Fake kick, disconnect, error and loading screens, title screen | Not started |
| 6 Testing with several players at once | Not started |
| 7 Optional AI microphone | Not started |
| 8 Balance and performance pass | Not started |

## Editing the art
`tools/sculpt.py` sculpts, textures and rigs the creatures (`pip install numba scikit-image fast-simplification xatlas trimesh scipy pillow`). `models/*.obj` open in Blender or Blockbench. `tools/gen_sounds.py` and `tools/gen_voices.py` make the audio. Original prototypes are in `prototypes/`.
