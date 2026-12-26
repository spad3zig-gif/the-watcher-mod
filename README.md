# The Watcher

Open-world horror and war for **Minecraft Java 1.21.11 (Fabric)**. Mod id `doctor_nowhere`. Unofficial, original creatures, art, voices and sound.

Fifteen factions fight a war that never stops, and the monsters are winning ground in between. You wake up in a wrecked convoy at dusk with a pistol, one half-full magazine and a torn map.

**Status: version 0.29.2** ([what it does and how to change it](docs/CAMPAIGN.md), [what was tested](docs/TESTING.md), [how it is built](docs/CAMPAIGN_ARCHITECTURE.md), [changes](CHANGELOG.md)). GitHub builds it and tests it in a real client and a dedicated server (`.github/workflows/build.yml`; results land on the `ci-results` branch). Not tested: sound by ear, several real players at once, long play sessions.

**Towns, roads and the convoy only appear in land nobody has explored yet, so start a new world.** Give Minecraft 6 to 8 GB of memory for big battles.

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
| `/dn war goto <village\|city\|big> [faction]` | op | To the nearest town of that kind |
| `/dn war do <what>` | op | battle, win, lose, truce, moon, capture, nest, convoy, refugees, deserters, hitchhiker, opening, dawn, crash, overrun, front, shrine, sing, bunker and more (press tab) |
| `/dn war sky <auto\|clear\|ash\|black\|fog\|snow>` | op | The weather |
| `/dn war sanity <0-100>` | op | Your sanity |
| `/dn status`, `/dn debug` | op | Progress, active creatures, next event |
| `/dn event <id>` | op | Run an event now |
| `/dn spawn <entity>` | op | pale_witness, hollow_swarm, the_remnant, skybound, daystar, the_maw, the_choir, the_tenant |
| `/dn corruption <0-100>` | op | Stages start at 10, 30, 55 and 80 |
| `/dn stop`, `/dn reset`, `/dn reload` | op | Stop everything, restart progression, reload config |
| `/dn home` | op | What it thinks of the place you are standing in, and where it thinks you live |
| `/dn home learn` | op | Tell it you live here, without waiting |
| `/dn dream` | op | Enter or leave the dream |
| `/dn safe` | anyone | Nothing happens to you; run again to turn off |
| `/campaign`, `/campaign armies`, `battles`, `city`, `history`, `faction <side>` | anyone | The state of the war: who marches, who fights, how a town is doing |
| `/campaign set <setting> <value>`, `raise`, `send`, `fight`, `skip`, `detail` | op | Change it. See [docs/CAMPAIGN.md](docs/CAMPAIGN.md) |
| `/army`, `/faction` | anyone, once an admin allows it | Lead soldiers, or a side of your own. Off at first |
| **K** | anyone | The war room: armies, battles, treaties, history and your own orders |
| `/dn kick <player>` | admin | A real kick. No horror event ever calls it |

## The war
- **Towns**: villages, walled cities and big cities, each with its own faction, soldiers, trader, doctor, official and work. Walk in, talk, trade, join, or live there.
- **Battles** are real while you are near them, and decided on the map while you are not. Holding the gate, the radio tower and the hall wins them. Tanks, helicopters, planes and warships join the bigger ones.
- **Armies**: every side raises armies of up to 1,000 people with squads, companies, divisions and officers who each decide in their own way. They march along the roads, meet in the open and besiege towns. Near you they are people; everywhere else they go on as numbers, and nobody is lost in between.
- **Getting shot**: soldiers' bullets take about two and a half hearts from an unarmored chest, one heart during a battle, and rarely break something; other players' bullets hurt far more. Bandage, splint, then find a doctor.
- **Looting**: take what you find. Towns do not mind when you open their chests.
- **Sabotage**: a charge on a parked tank or at a city gate, shears on a radio, something bad in the food.
- **Feelings**: people's faces, bodies and words follow what happens to them. They grieve for somebody who dies beside them, shake when a monster is near, cheer when a town is held, and do not forget who shot one of theirs.
- **Ordinary mobs**: townspeople go after zombies, skeletons and spiders with whatever is by the door, soldiers shoot them, and everybody backs away from creepers unless they have a gun.
- **Injuries**: press N to see what is hurt, what it does to you and what fixes it, and to bandage or splint yourself or a friend next to you. Nobody can use anything while they are down.
- **The cult** (Forsaken) carries you off instead of killing you. Pick the lock, find the keys, loosen the bars over two nights, or wait for your friends. The guards leave you alone in your cell. Outside it they bring you back once; the second time it is the pit.
- **Sanity** falls when you are alone too long. Company, a fire, the radio or a dog brings it back.
- **Maps**: the war map shows the real land (hills, rivers, forests, deserts, snow), roads, towns and borders, and fills in as you visit or hear of places. Every sunrise shows what changed overnight.
- **The look**: the mod has its own light and its own horror shader, on every PC, with parts that can be turned off (J, Graphics). Brightness settings, fullbright mods and night vision do not light the dark. When the game gets slow the costly parts go by themselves and come back later. For strong PCs there is a full shader pack in `shaderpack/` (needs Iris).
- **Tracks**: boots, claws, hands, tires and tank treads leave marks on soft ground; the wounded leave drops, and dragged things leave a trail. They fade, and rain washes them away. Sneaking leaves none. Monsters follow fresh ones.
- **Sound**: gunshots take time to arrive and roll back off the hills, halls and caves echo, walls muffle. Off switch: J, Graphics.
- **Convoys**: an official sells seats on a truck to any town you have been to. Friends can climb on. Some are stopped on the way.
- **Ruins**: ten kinds of small places in the wild, each with a radio still on, a note and a story.
- **People are made of blocks**, like everybody else in Minecraft. The monsters are not.

Everything has a switch under **J**: war, block damage, capture, sanity, injuries, graphics (Low to Ultra) and more.

## The first ten monsters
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
Everybody speaks, in synthesised voices of their own, and sounds the way they feel: shouting in a fight, panicking when something is close, quiet at night, tired after a battle, glad to see somebody they know. Only official broadcasts use the emergency voice. The voices are made with Kyutai's Pocket TTS (weights CC BY 4.0) and Kokoro (Apache 2.0) from made-up speakers; no real person was copied. Type in chat near one and it may answer. Broadcasts can spell out the player's name. The server only checks messages for a few words such as "who" or "leave"; nothing is stored or sent anywhere. The audio contains no real emergency alert tones.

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
