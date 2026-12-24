# What was tested in 0.16.0

Everything here ran in real Minecraft 1.21.11 with Fabric on GitHub's machines (4 processors, 4 GB for the game, **no graphics card**: the picture is drawn by the processor). Tests: `src/gametest`, results on the `ci-results` branch. The numbers are from those runs and not from a gaming PC.

## Implemented and tested
| What | How | Result |
|---|---|---|
| Armies of 24, 120, 400 and 1,000 | Raised, checked squad by squad, cut to a third, organized again | 3, 12, 40 and 100 squads; 0, 3, 13 and 31 commands above them; nobody lost by organizing |
| Commanders | 400 decisions each by a fierce and a careful one in the same place | Even fight: the fierce one attacks at once 46% of the time, the careful one 0%; the careful one forms a line 59% of the time, the fierce one 2% |
| Losing a commander | Taken away | Somebody else takes over |
| Seven formations | Geometry for 1 to 12 people, and eight real soldiers in each | Everybody in their place in all seven. A line is 6 wide and 3 deep, a column 1.5 wide and 6 deep, a skirmish line 25 wide |
| Battles as numbers | 24 even ones, 40 to 316 a side | 12 against 12 won, 1 to 17 minutes, 657 changes of formation, never anybody missing. 180 beat 70 at least 10 times in 12 |
| A battle in the open with people | 70 against 70, 85 on the ground | Every second all 140 were accounted for, none twice. About 7 ms a tick (50 is the limit) |
| Numbers to people and back | 160 against 150, walked away and back six times | Same people, same commanders, same counts every time. Twelve quick steps in and out of range changed it at most twice |
| Giving way when it is slow | Detail turned down in the middle of a battle | 78 on the ground became 21, nobody lost |
| Marching | 60 people between two towns, met on the road | They walk in a column; none are left behind when you leave |
| Help | 70 against a city, 90 more next door | They ask, and the others come |
| A siege somebody walks into, out of and back into | A city | Goes on without you, comes back with you, numbers add up |
| Three players | One real client and two more connections: start a side, invite, join, refuse, lead soldiers, disconnect while leading, hand over, disband | All as it should be; soldiers of somebody who leaves go home |
| Off by default | The commands before anything was switched on | Refused |
| Only admins change settings | Command source without rights | Refused |
| Saving | Closed in the middle of two battles and opened again | Same armies, squads, people, commanders and battles, and they go on |
| A damaged save | Half a file | Starts over, keeps the old file as `.broken` |
| Two hours of war | All at once | 123 battles, 43 of 361 towns changed hands, 114 things learned, 6 commanders killed and replaced, populations hold |
| Settings | Nonsense in every kind of field | Put right |
| Everything from before | The older war tests (31 parts) and horror tests | All passed |
| All 152 mods of the pack together with it | A new world, a battle in the open, walking away and back, formations, three players, the map | It loads and runs; 5 to 6 ms a tick in the battle |
| A crash found on the way | A commander killed inside a town while his people were being counted brought the server down | Fixed, and run again |
| Relations 1.1 and Big Battles 1.1.1 | Their own full tests with this version | Passed |

## Speed
| Battle | Cost |
|---|---|
| 200 against 200, as numbers | 5 to 11 microseconds for two seconds of battle |
| 1,000 against 1,000, as numbers | 14 to 48 microseconds for two seconds of battle |
| Ten of 200 against 200 at once, as numbers | 0.002 ms a tick |
| 1,000 against 1,000 in front of you, at most 70 on the ground, ten more battles elsewhere | 3.6 ms a tick, 4.6 at worst |
| The same with at most 150 on the ground | 5.5 ms a tick, 8.7 at worst |
| The same with at most 250 on the ground | 7.5 ms a tick, 12.8 at worst |

Memory in use was between 780 and 1,080 MB. The save file has about 200 kB.

## Implemented, but not fully tested
- **Real people on a real server.** The two other players in the test are connections, not people with a game of their own.
- **Frames a second.** Nothing here has a graphics card.
- The three switches for players together over days of play, and promotions earned by playing.
- Relations and Big Battles both installed at once.
- Long sessions: the longest test is about half an hour, plus the two hours at once above.

## Partly there
- Cities: people, food, building and recruits are real numbers with effects. Buildings in the world do not change.
- Diplomacy: feelings and alliances exist and count, but sides do not negotiate.
- Player factions: everything in the table above, no banners or bases.

## Planned
See "What is next" in [CAMPAIGN.md](CAMPAIGN.md).
