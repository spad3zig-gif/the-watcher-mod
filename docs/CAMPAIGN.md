# The campaign (0.16.0)

Every side in the war has real armies now. This page is for players and for whoever runs the server.

## What happens by itself
- **Towns** have people, food, materials, homes, workshops, farms, markets, barracks and offices. They grow when they are fed and safe, and shrink when they are hungry, crowded or fought over. Some of the people become recruits.
- **Armies** are raised from those recruits, up to 1,000 people. A small one is a few squads. A larger one has companies, then divisions, then a second in command. When it loses people it is organized again.
- **Soldiers** have a name, a face, a trade, experience, skill, gear and wounds of their own. They keep them, whether you are looking or not.
- **Commanders** have ten traits: intelligence, experience, confidence, bravery, caution, loyalty, discipline, aggression, adaptability and morale. A careful one holds a line where a fierce one attacks. The ones below them sometimes refuse and do it their own way. When one dies, somebody takes over.
- **Formations**: defensive line, wedge, flanking, encirclement, skirmish line, reserve and marching column. They change where people stand and walk, how hard they hit, how well they hold and how much shells hurt them.
- **Battles** start when two armies meet on a road or when one reaches a town. Officers move up, hold, attack, keep people back, send them in, call for help and fall back. Armies that are near enough come.
- **Near and far**: within 112 blocks of a player the front of a battle is fought by people, and the rest of both armies goes on behind them as numbers. When everybody walks away, those people go back into the records with their wounds, and the battle goes on. The same battle in a town is the kind of town battle there already was.
- **Factions** spend what their towns make on arms, armor, medicine, supply, fortification, industry and farming.
- **The map** shows armies you could know about as small flags, and battles as crossed blades. Hover over one to read about it.

## Commands
| Command | Who | What |
|---|---|---|
| `/campaign` | anyone | How many armies, battles and people there are, and what it costs the server |
| `/campaign armies`, `/campaign army <number>` | anyone | The nearest armies, and who is in one |
| `/campaign battles` | anyone | Every battle that is going on |
| `/campaign city` | anyone | The nearest town |
| `/campaign faction <side>`, `/campaign history` | anyone | How a side is doing, and what has happened |
| `/campaign fight <side> <people> <side> <people>` | op | Two armies in front of you. The quickest way to see all of this |
| `/campaign raise <side> <people>`, `/campaign send <number> <town>` | op | Make an army, and send it somewhere |
| `/campaign skip <minutes>` | op | Lets the war go on for that long at once |
| `/campaign detail <1-5>`, `/campaign save` | op | Less or more on the ground, and save now |
| `/campaign set <setting> <value>` | op | Any setting below |

## Ranks, leading soldiers and player factions
All three are **off** until an admin switches them on:
```
/campaign set playerRanks on
/campaign set playerCommand on
/campaign set playerFactions on
```
- **Ranks**: Recruit to General, earned in the army you have joined by fighting well and being in battles. Shooting your own costs you.
- **Leading**: `/army call [people]`, then `/army follow`, `hold`, `attack`, `back`, `/army formation <name>`, `/army dismiss`. How many come depends on your rank (a Sergeant leads 8, a Captain 60). With ranks off, everybody who has joined a side may lead 8. From Captain up: `/army battle <formation|advance|hold|press|withdraw|reserves>` and `/army send <town>`. Log off and they go home.
- **Player factions**: `/faction create <name>`, `invite`, `join`, `leave`, `kick`, `promote`, `color`, `emblem`, `claim`, `ally`, `war`, `disband`. Up to six on a server. You start with 16 people. `/faction claim` takes a town that has been overrun once it is clear; any other has to be taken in a battle. `/army raise <people>` in a town of yours makes an army.

## Settings
Under **J**, pages "Armies and battles" and "Cities and players in charge", or `/campaign set`, or `campaign` in `config/doctor_nowhere.json`. Nonsense is put right when it is read.

| Setting | At first | From - to | What |
|---|---|---|---|
| `enabled` | on | | The whole campaign. Off gives you the wars of 0.15 |
| `maxArmySize` | 300 | 10 - 1000 | The most people in one army |
| `maxActiveSoldiers` | 70 | 8 - 400 | The most campaign soldiers on the ground at once |
| `armiesPerFaction` | 2 | 0 - 12 | |
| `recruitment` | 1 | 0 - 10 | How fast towns train people |
| `reinforcements` | 0.8 | 0 - 1 | How likely others are to come and help |
| `marchSpeed` | 1 | 0.2 - 4 | |
| `aggression` | 1 | 0 - 4 | How readily sides attack |
| `battlePace` | 1 | 0.1 - 10 | How fast battles nobody sees go |
| `formations` | auto | auto, line, wedge, flank, encircle, skirmish | One formation for everybody, or let officers choose |
| `announcements` | all | all, few, off | |
| `showFormations`, `battleReport` | on | | Names over squad leaders, and the numbers above the hotbar |
| `liveDistance` | 112 | 48 - 256 | How near you have to be for people to fight it |
| `aiInterval` | 10 | 4 - 60 | Ticks between two decisions of a squad |
| `backgroundMicros` | 1500 | 100 - 20000 | The most time one tick may spend on battles nobody sees |
| `adaptive` | on | | Fewer people and fewer decisions while the server is slow |
| `cityGrowth`, `researchSpeed` | 1 | 0 - 20 | |
| `maxPopulation` | 60000 | 100 - 500000 | |
| `playerRanks`, `playerCommand`, `playerFactions` | **off** | | |
| `promotionSpeed` | 1 | 0.1 - 50 | |
| `playerFactionLimit` | 6 | 1 - 6 | |

For a weak PC: `maxActiveSoldiers 40`, `liveDistance 88`, `aiInterval 16`. For a strong one: `maxActiveSoldiers 150`, `maxArmySize 600`.

## Saved worlds
Old worlds work: towns, owners and people you know stay as they were, and cities and armies start from there. The campaign has a file of its own in the world folder, `doctor_nowhere_campaign.json`, written every minute and when the server stops. Going back to 0.15.1 only loses the campaign. If the file cannot be read it is kept as `.broken` and the campaign starts over.

## Known limits
- Cities grow in numbers and on the map. Their **buildings do not change yet**.
- In battles in the open there are soldiers on foot. Tanks and aircraft still only come to battles in towns.
- A battle in the open shows its front line, up to the number of soldiers you allow. The others are numbers until there is room for them.
- Sides do not make treaties with each other by themselves. Alliances are only for sides that players started.
- Player emblems are kept and listed, but not drawn on anything yet.
- Officers speak in chat. They have no recorded voice lines of their own yet.
- Soldiers cross rough land and water as well as Minecraft's own pathfinding lets them; in steep hills a formation is ragged.
- The server decides everything, so only the server's settings count.

## What is next (stage 2)
1. Officers who read the land: high ground, cover, crossings, night.
2. Sides that make and break treaties, trade and hold grudges by themselves.
3. Towns that build what the numbers say, without touching anything players have built.
4. An economy you can take part in: goods, prices, supply lines that can be cut.
5. Training, promotions and veterans you get to know.
6. Better equipment you can see as a side learns to make it.
7. Longer sieges: walls, breaches, repairs and what is left afterwards.
8. Vehicles with crews that belong to an army, in the open too.
9. Player factions: banners, bases, diplomacy between them.
10. A command screen in place of commands, and more for several players at once.
11. Spoken orders and radio traffic for officers.
12. A history of the war you can read in the game.
13. More speed, and checks with other mods.
