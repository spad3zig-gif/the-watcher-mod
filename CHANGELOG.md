# Changes

## 0.29.2 - prisons that let go of you
**In a prison camp**
- **The cell always ends.** After two and a half minutes at the most, or in the morning, they take you out themselves: onto the square by day, into the hut at night. Before, the door stood open for thirty seconds in the morning, and whoever missed it was locked in, counted as missing and locked up for that. A cell that nobody has to be in stays open now.
- **If you are brought in at night you wake up in the hut**, not out in the light, and for the first 45 seconds nobody looks for you.
- **Caught in the light once** means back into the hut and a warning. The second time in a night is the cell.
- **Dying in there is not an offence.** They bandage you, bleeding stops, and your time in the cell goes on instead of starting again. Only being caught on the way out counts.
- Missing a roll call once: they fetch you to the square. Your name moves down the exchange list only for trying to get away, and by three days at the most.
- **The exchange puts you on firm ground.** In a town that nobody had been to yet it could drop you under the world, with everything you had.

**Everywhere**
- Turning the clock back with `/time set` no longer puts off the day you are let go.
- For one day after a camp or the cult has let go of you, neither takes you again.
- `/dn free` and `/dn free <player>`: out of a camp or away from the cult at once, with everything you had. For whoever runs the server.
- "Seconds in the cell, at most" under J.

## 0.29.1 - friendly fire
- **In a battle your own side no longer turns on you** when you hit or kill one of them, or one of their vehicles: no lost standing, nobody shoots you on sight for it, and no grudges. "That was one of yours." is all you hear.
- In a town that is everybody who holds it, unless you have said that you are against them. If you belong to a side, it is that side and its friends, wherever they fight. In the open a stranger counts as being with whoever he shoots at less.
- It holds for fifteen seconds after the battle is over. Outside of battles everything is as it was.
- "Your side forgives you in a battle" under J turns it off.

## 0.29.0 - bodies have weight
**Whoever dies falls the way a body falls**
- **Soldiers, townspeople, survivors, guards, Collectors, the Forsaken and players** go limp in the pose they were in. Knees give way, arms trail behind, and they stay the way they land: over a fence, down a flight of stairs, slumped against a wall, half off a roof.
- **What killed them shows.** A bullet pushes the part that it hits, a sniper rifle harder than a pistol. An explosion throws people away from it.
- **Monsters fall on their own bones**: long arms fold up, the ones with many legs go down leg by leg, the tall ones come down from high up. Only the Widow Machine and the giants still die the way they did.
- Bodies feel later shots and explosions, move when somebody walks through them, float in water, and fall when the ground under them is dug away.

**Dragging a body**
- Crouch and use a body to take hold of the nearest hand or foot. It hangs from your hand, trails after you around corners and up steps, scrapes over the ground and leaves its trail. You are slow while you do it.
- You can walk backwards and keep an eye on it. Do the same again, or hit something, to let go; it keeps its momentum and slumps.
- Others see your arm reach for it.
- Wounded friends are still picked up and carried, as before.

**What it costs**
- Every computer works it out for itself, so nothing goes over the network. A body that has come to rest costs nothing. At most 6, 14, 26 or 44 fall at the same time on Low, Medium, High and Ultra, and half of that when the game is slow; whoever is over that lies down the old way.
- "Bodies fall with weight (ragdolls)" on the second graphics page under J turns it off.
- Two people can see the same body lie a little differently. Where you can search it is where you see it.

## 0.28.0 - looks more real, and costs less
**It runs faster**
- Bodies, monsters, guns and vehicles go to the graphics card with half the corners and look exactly the same. What is smaller than a pixel from where you stand is not drawn, and monsters far away get a simpler shape.
- Mist and light shafts are worked out for a quarter of the pixels and laid over the full picture. High and Ultra cost about half of what they did.
- **Automatic quality.** Fewer pictures a second than you want? The costly parts of the look go one by one, and come back when there is room for them again. Only on your own screen. J, "Graphics", "Turn effects down below (FPS)"; 60 to begin with, or off.

**It looks more real**
- **People have weight.** They lean into a run and into a turn, swing their shoulders against their hips, shift from leg to leg and look about when nothing is happening, breathe hard after running, limp when they are badly hurt, jerk when something hits them, and take the kick of their gun. Nobody flashes red any more.
- **Bullets leave holes**: chips out of stone, splinters in wood, dents in iron, little craters in earth, and dust that comes off the wall. Shells burn the ground around the crater. All of it fades after a few minutes.
- **War on the horizon.** Smoke stands over towns where there is fighting, in the true direction, and the sky lights up when something goes off there.
- **The hour and the weather have colors**: cold blue mornings, dusty afternoons, grey rain, dark storms.
- **Your eyes need a moment.** Out of a cellar into the sun it is too bright for a second; into the dark you see almost nothing for two or three. "No extra darkness" and "Disable flashing" keep it small.
- Smoke from a gun is pale now, and comes out of the barrel.
- Four new settings, on the two graphics pages under J.

## 0.27.0 - a gun in your hands
- **Guns are held, not floated.** All 21 have new shapes, and two gloved hands on them, with sleeves in the colour of what you wear. They lag a little when you turn, move when you walk and breathe, go across your chest when you run and come up when you stand against a wall.
- **The buttons are new.** The left button shoots, the right button aims, R loads. You are told once.
- **You aim with the sights** on the gun. From the hip a shot goes roughly where you want it. Long rifles have glass, and you look through it while you aim, without crouching.
- **They kick.** The gun jumps in your hands, the slide and the bolt move, brass flies out, and there is fire at the muzzle. Pump guns are pumped and bolt rifles are worked by hand.
- **Magazines.** Pistols, submachine guns, rifles, sniper rifles and machine guns take one: five kinds, from 5 rounds to 100. What was still in the old one comes back with it, and the round in the barrel stays there.
  - *Fill one* by holding the right button with it in your hand, as long as you have loose rounds. Crouch and use it to empty it.
  - *No magazine?* Loose rounds still go in, one by one, and that takes far longer.
  - They are in soldiers' pouches, in chests, at gun traders and in the prizes of missions. Empty ones can be made from iron.
- **Everything else is loaded one by one**: shotguns shell by shell, and you can stop in the middle to shoot. Launchers, flares, harpoons and the bow take one at a time and load themselves again.
- **Loading makes noise.** Whoever stands near hears it.
- **Others see it as well**: at the shoulder when you aim, low when you do not, and a hand that goes down to the pouch while you load. The other hand is always on the gun.
- What you fit to a gun is on it now: red dot, scope, suppressor, grip and light.
- The cross in the middle is gone while you hold a gun. A small dot is there until you aim, and what is left in the gun shows for a moment after each shot. Both can be turned off under J, "Guns".

## 0.26.0 - how it ends, and how it begins
- **The war can end now**, in three ways, and there is nobody to kill at the end of any of them. `/goals`, or the notice board in any town, shows how far you are.
  - **Win it.** Your side wins when the capitals of its four old enemies have fallen. Do three missions against one of them for your own side, give the word, and the army marches. It does not begin without you.
  - **Stop it.** Get seven sides to one table. A side listens to somebody it trusts, so work for it, then ask in one of its towns. Then go to where they meet.
  - **Understand it.** Find all forty papers and tapes. After that it asks you something, at night, and the answer decides how it goes on.
- **What is left.** At the end you read what became of you, of the towns and of the sides, and it depends on what you did. You keep it as a book.
- **Afterwards it is quiet** for ten days, and you go on living there. Then somebody fires a shot. How long, and whether for good, is a setting.
- **When your side loses its last town**, that is an end for you as well, and you hear about it.
- **The first hour.** One line in the corner says what to do next, ten steps from the bandage to your first battle, with an arrow to where it is. It goes away when you know your way about, or with one click on the `/goals` page.
- **42 advancements**, from "Still here" to "It stood up".
- The war map shows a crown over the capitals your side is after.
- In the middle of a battle your own side picks you up again. Since 0.24 you could be dragged off to a prison camp from between your own soldiers.
- New page under J: "How it ends".

## 0.25.0 - what comes over the water
- **Harbors.** Cities that lie on a coast get one: a pier, a shed, a crane, crates and an office with a board that says which ship leaves when. In old worlds too, and never through anything somebody has built.
- **Steamers** go from harbor to harbor with goods, people or soldiers. A passage costs 3 emeralds and nothing for the people of the side that owns the ship. They blow their horn, leave slowly, and take a while to turn into anything fast.
- **Blockades.** Sides that are at war lay two or three patrol boats off each other's harbors. No food comes in, prices go up, people go hungry. Merchant ships turn round, and some are sunk. Break the blockade and the city pays you.
- **Armies land on beaches.** One that wants a city by the sea may go around the front instead of through it, and its men come out of the water where nobody has looked.
- **Ships can be sunk.** A steamer takes a lot, then she lists and goes down over half a minute, with creaking and fire, and some of what she carried floats about in boats.
- **Wooden bridges open** when a ship comes, and close again behind her.
- **A boat of your own**: 70 emeralds at the harbor office. It is quick, takes four, needs fuel, and has a gun in front.
- **The war map** shows the harbors, the ships and the blockades.
- New page under J: "Ships".

## 0.24.0 - behind the wire, and under the hill
- **Prison camps.** When soldiers bring you down they often take you along instead of leaving you to die. A camp has huts, two fences with wire between them, four towers with searchlights, dogs, and a day with a timetable: roll call, work, soup, lights out. Your things wait in a box in the office with your name on it.
- **Getting out is hard**, the way it was. The fence is nearly hopeless. What works: a tunnel under the stove in the first hut, dug at night with boards from the beds while the earth has to go somewhere; walking away from a work party; waiting for your name on the exchange list after three days; friends who pay (`/ransom <name>`); or friends who come and clear the camp.
- **After you are out they come looking**, with dogs that lose a trail in water. Twice they bring you back to a cell of your own.
- **Deep bunkers.** Two floors and twenty rooms behind a steel door on a hillside, rarely more than one in 1,900 blocks. It is dark until you get the generator running, the vault opens from the command room, and somebody or something has been living there. People in towns know rumors.
- **A helicopter you can fly.** Super rare: about one bunker in nine has a hangar beside it, with one under a net. It needs scrap and fuel first, carries four, and the second seat has the gun. It falls out of the sky when it is shot to pieces.
- New under J: the prison camps, and on "The war" big old bunkers and how often a helicopter stands beside one.

## 0.23.0 - trains, and wars that have been fought before
- **Somebody you know in the backrooms.** When you are alone in there and others are on the server, one of them can turn up: his skin, his name over his head, and a sign, "my vc broke, just follow". He knows a room. What happens in that room is a film made of shadows. Hit him and he stops pretending; ignore him and he gives up. It is only a figure in the game: it never writes in the chat or talks as your friend, and the end says that it was not him. Off under J, page "Dream". Try it with `/dn dream` and `/dn friend`.
- **Railways** between the cities, in old worlds too. They climb gently, go through hills and over water on timber bridges, and stop where you have built something.
- **Trains** with a steam engine, coal, cars, coaches and people in them. They leave stations with a board that says when, whistle, slow down uphill and need a long way to stop. Get in anywhere, or drive one yourself.
- **Armies take the train.** One that rides is at the front in minutes. One whose train goes off the rails loses people.
- **The war about the lines.** Loosen a rail, blow up a bridge, or bury a charge and wait with the exploder. By day the driver can see a gap in time, at night he usually cannot. Some trains push an empty car in front of them because of people like you. Repair crews come out, and so do armored trains with guns.
- **Raid a goods train** and take what is in it. It is not free: you can hear where they are.
- **Armies think in campaigns.** Nine plans that real generals have used: closing in from two sides, cutting off food, a false camp, digging under the wall, attacking at dawn, taking a piece and holding it, fighting on two sides with short roads, burning what they leave behind, and three lines of defense. The war room (K) shows what your side has in mind, and rumors tell you about the others.
- **Officers know old battles.** Eight of them, from Cannae in 216 BC to Kursk in 1943. Clever officers use them when the ground is right, and each can go wrong the way it could go wrong then.
- **The war map** shows the lines, the gaps and the trains.
- New pages and switches under J: "Trains", and "War plans" and "Old tricks" for the armies.

## 0.22.0 - work for a squad
- **24 missions.** Ask an official or the board in any town. Blow up a dump, bring prisoners home, take an officer alive, count a camp without being seen, steal a truck, stop mortars, kill a sniper, hold a post for six minutes, clear mines, carry a letter through the lines, spend a night in a trench with three frightened men, and more. They pay 80 to 130 emeralds to each of you, more when nobody noticed or nobody went down.
- **Squads.** `/squad invite` and a name. You see each other in the corner of the screen and share missions. When there are only one or two of you, soldiers of that town come along.
- **Roles.** Medic, engineer, scout, gunner, breacher, leader. Each is good at one thing. Pick one on the squad page.
- **Skills that grow.** Shooting, medicine, stealth, mechanics, endurance and bargaining get better by doing them, ten levels each. `/skills` shows them.
- **Land.** Buy a square inside or outside the walls and build on it whatever you like. Nobody else can touch it, and the war leaves it alone. `/land`.
- **Supply drops**, not often: a plane, a crate on a parachute, and somebody else who has seen it too.
- **Locked armories** in the big cities. Find a key, be somebody they trust, pick the lock and hope nobody hears it, or blow the door.
- **Wrecks can be repaired.** Burnt out trucks and tanks run again with scrap, parts, plates and fuel. The tank is yours to drive, gun included.
- **The backrooms are found footage now.** The places you wake up in look like a tape from an old camcorder: REC, a clock, grain, tearing, a hand that shakes and a focus that hunts. The closer something is, the worse it plays. Switches under J, page "Graphics": off, or with black bars like an old television.
- **The monsters have new skins.** Twice as sharp, with wrinkles, pores, veins, woven cloth, cracked bone and bark, and light that was baked in Blender. The shapes are the same, so they run as fast as before.
- **Tanks, trucks, helicopters, planes and ships look used**: dents, scratches, chipped paint, rust running down the sides and mud at the bottom.
- **Real recordings** for tearing, bones, footsteps, crawling, breathing, scratching, knocking, a heartbeat, crying, creaking, dogs, the Maw, the swarm and the Mourner's scream. Where they come from is in `SOUND-CREDITS.md`.
- People you lead out of a mission catch up when they get stuck behind something.
- **Lists you can click** for missions, roles, skills and land.
- Wounded soldiers beside a road no longer die the moment you see them.
- New page under J: "Missions and squads".

## 0.21.0 - they come for the towns
- **Sieges.** Some nights they come for a whole town. First there are signs: birds, dogs, tracks, lamps, a bell that is not from here. Then the gates shut and they are at the wall.
- **Every kind has a job.** Some scream until the soldiers hold their ears, some break stone, some climb over, some dig under the wall and come up inside, some hunt through the streets, some take people.
- **Giants.** The Steeple, 15 blocks tall, carries a church on its back. The Ditcher pulls itself through walls. They break the wall, step through houses, throw people around and pick them up. Each has one place where bullets count, goes down on its knees when its legs have had enough, and falls for real.
- **Fighting in the streets.** People hide behind doors all over town. Doors hold while somebody stands by them. Lead them to the hall in the middle: every one that lives is money, and a town that falls is gone.
- **Short films** when they arrive, when the wall comes down, when a giant falls and when the town has held. They never start when something is close to you, Space skips them, and there is a switch.
- **Flares work.** They went out the moment they lit up. Now they hang over the battlefield for a quarter of a minute and light the ground under them, everywhere in the mod.
- New under J, page "Monsters": sieges, how often, how many, giants, films.

## 0.20.0 - the monsters
- **Monsters behave like animals that hunt.** They know only what they have seen, heard or smelled. Sneaking, darkness and standing still make you hard to see; running, shooting and bleeding give you away. They turn their heads at a noise and come to look, stalk you from behind cover, lose you, search, sniff at your tracks and look into windows, and give up in the end.
- **They come from somewhere and go somewhere.** No more appearing and dissolving in front of you: they walk in from out of sight or dig themselves out of the ground, and leave on their own feet.
- **New movement, all of it.** Feet stay where they are put down and stand on steps and slopes, bodies lean into turns and have to brake. They crouch, creep on hands and feet through doors and windows, climb walls, hang from ceilings, stagger when they are hit and fall when they die.
- **Every blow can be dodged.** They lift an arm first. Step aside in that moment and it goes past you.
- **They get tired, and they feel pain.** Nobody can run at full speed for ever, and one that is badly hurt breaks off, hides and comes back from another side, or not at all.
- **Killing them is real.** The body stays where it fell for three minutes.
- **Doors do not open for them.** They pound on them until there is no door any more. (With "Shells destroy blocks" off they only push it open.)
- **Packs.** Maws, kennels and swarms come in groups: one shows itself, others go round the sides, and never more than two strike at once. Kill one, and the rest lose their nerve.
- **Different in every country.** Under snow, in swamps, in forests and in deserts they look different and can do different things.
- **Old ones with names.** A few monsters have been around for so long that people have named them. Each keeps to its own country, is bigger and scarred, and has money on its head. Town boards ask for them. A monster that kills enough people gets a name too.
- **Armies go into nests** and take you along: meet them, hold the line while the ground opens, and burn it out. They pay.
- New page under J: "Monsters". "Monsters act like animals" off brings the old behavior back.
- What you only imagine (when your mind is going) still comes and goes the way it did.

## 0.19.0
- **Soldiers who remember you.** Whoever has fought beside you and lived keeps a name and a history. They greet you, tell others where you were together, and you hear about it if one of them falls. Page "People" in the war room (K).
- **You can see what an army has.** Armor learned by a side shows on its soldiers, from bare webbing to full plates with a pack and a radio, and it helps them. Old hands wear a scarf and ribbons. Soldiers in good gear do not go out with a pistol any more.
- **Helicopters belong to armies.** Some sides have one or two. They come in over a battle for a minute, and one that is shot down is gone from that army.
- **Soldiers answer.** 120 new recordings in the voices of all sides: yes, no, people down, there they are.
- **Bases of players get noticed.** A side that hates yours sends people to look for your flag. Fight them off, or lose half of the people and most of the food. Your base gets tents for whoever joins, and they walk around in it. (Player sides are still off until an admin allows them.)
- **Armies drill at home**, up to a point, and hand out better armor there.
- **The villagers of the game itself** ring their bell and go inside when there is shooting nearby, and their golems go for raiders.
- New switches under J: "Soldiers answer", "Their bases get raided", "Tents at their bases", "Villagers hide from battles".

## 0.18.2
- **In a battle each bullet of a soldier does far less to you**: a rifle bullet in an unarmored chest costs one heart instead of two and a half. This counts in and around a town that is being fought over and in battles in the open, with Big Battles too. Outside of battles the damage is the same as in 0.18.1.
- **Far fewer injuries from soldiers**: about 8 of 100 bullets that hit you leave a wound, and about 3 of 100 in a battle. It was 30.
- Players still hurt and injure each other as before.
- All of it is on its own page under J now: "Bullets, wounds and looting".

## 0.18.1
- **Looting is fine.** Nobody in a town minds when you open their chests: no shooting, no warning, no worse standing. Shooting their people and sabotage still make them angry. `lootingAngers` brings the old rule back.
- **Soldiers' bullets hurt players far less**: 15% of what they did, and less than half of the hits leave a wound. Machine guns on vehicles count as well. Players hurt each other exactly as much as before, and so do shells and monsters. `soldierDamage` changes it.
- Both can be changed under J.

## 0.18.0 - stage 2, second part
**New**
- **The ground matters.** Hills, woods, rivers and the dark change how a battle goes, and officers do something about it: they keep a hill when they have one and go round it when they do not, spread out in the woods, wait behind a river. On the ground people who are holding look for a tree or a rock to be behind.
- **Walls have to be broken open.** When an army comes to a city the gates are shut and some of the garrison goes up onto the wall. Shells take stones out of it until a piece comes down, and the attackers go in through the hole. Holes stay, also from battles nobody saw, until masons have filled them in stone by stone. What players have built is left alone. A player's own explosives open a wall as well.
- **Supply columns.** Armies away from home use up bread and rounds and fight worse without them. Towns send a truck and a few guards by road. Enemy armies take them, and so can players: what they carried lies on the road.
- **Trade you can take part in.** Prices go by what a town really has in its cellars. Officials buy food and materials, and pay for somebody to walk beside the next column.
- **People move into the new houses**, and there are streets with lamps to them.
- **Armies in camp** can be seen, sitting round their fires.
- **For sides that players start** (still off until an admin allows it): `/faction banner`, `/faction base` with a flag that people come to, `/faction give`, `/faction truce`, `/faction trade`, `/faction gift`, and buttons for all of it in the war room.
- 180 more recorded orders: the hill, cover, the dark, the wall, the breach, and no supplies.
- The war room (K) shows walls, supplies, columns on the road and prices. A page of settings for all of this.

**Fixed**
- `/campaign fight` and `/campaign raise` give exactly as many people as were asked for, up to 1,000, whatever `maxArmySize` says.
- "Soldiers per side in towns" can be set up to 60 on the settings screen.
- Two sides with a treaty who were ordered to fight by an admin only stood and looked at each other. Now the treaty is off. And nobody signs one in the middle of a battle in a town.

## 0.17.0 - stage 2, first part
**New**
- **Towns build.** What a town finishes in the records goes up outside its walls, block by block, with people at work on it: houses, flats, workshops, fields, barracks, markets, clinics. In the style of whoever holds the town then. Holes from battles are filled in later.
- They only build on wild, dry, level ground. One block that somebody could have put there, a known home nearby, or a square where a player has placed or broken anything since this version, and that square is left alone for good.
- **Sides talk to each other**: truces, trade, alliances, broken promises and grudges. People at peace do not shoot at each other, allies come to each other's battles, and trade opens roads.
- **Tanks and gun trucks belong to armies** and drive onto the field in battles in the open and at the end of a column. Lost ones are gone until a town pays for new ones.
- **Officers speak**: 300 recorded orders, in the voices of all fifteen sides, and calls for help on the radio. The words are in the chat.
- **The war room** under K: your side, the nearest town, armies, battles, treaties, what has happened, and buttons for your own soldiers where players may lead them.
- `/campaign treaties`, `/campaign build`, `/campaign pact`. New settings: `cityBuildings`, `buildingDensity`, `buildingSpeed`, `diplomacy`, `vehiclesPerSide`, `officerVoices`.

**Fixed**
- After closing and opening a world, sides could go without raising new armies for a long time.
- A small village could send more recruits than it had people.
- Tanks and trucks no longer run over players they have nothing against, or people sitting in a truck of their own.
- Less chatter from officers who will not do as they are told.

## 0.16.0 - the warfare overhaul, stage 1
**New**
- Armies of up to 1,000 people for every side: squads, companies, divisions, officers. They are organized by size, and again when they lose people.
- Every soldier has a name, a face, a trade, experience, skill, gear and wounds, and keeps them.
- Commanders with ten traits, who decide on formations, attacks, reserves, calls for help and retreats. Officers below them can refuse. When one dies somebody takes over.
- Seven formations that people really stand and walk in: defensive line, wedge, flanking, encirclement, skirmish line, reserve, marching column.
- Battles in the open between armies that meet on the road, and sieges by armies that arrive at a town.
- Battles turn from numbers into people when a player comes near, and back again when everybody leaves. Nobody is lost or doubled on the way.
- Towns with people, food, materials, building and recruits. Factions with money and seven things to learn.
- Armies, battles and town facts on the war map.
- `/campaign` for everybody to read and for admins to steer, and two new settings pages under J.
- Off until an admin switches them on: player ranks, leading soldiers (`/army`), and factions that players start (`/faction`).
- Limits on how many soldiers are on the ground, how often they decide and how long the war may take in one tick. All of it gives way by itself when the server is slow, and comes back slowly.

**Changed**
- Battles far away are fought by those armies now, and no longer by a single roll of the dice.
- A battle in a town pauses into numbers when nobody has been there for fifteen seconds, and goes on from where it was.

**Kept**
- Worlds from earlier versions, everything in them, and every setting. With `/campaign set enabled off` the war is the one from 0.15.1.

## 0.15.1
- No shooting while you are down, more natural voices, steadier cult, a screen for injuries (N), feelings, and townspeople who deal with ordinary mobs.
