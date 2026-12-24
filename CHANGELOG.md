# Changes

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
