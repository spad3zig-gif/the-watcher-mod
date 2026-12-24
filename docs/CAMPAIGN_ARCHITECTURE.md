# The campaign: how it is put together (0.16)

What was found in 0.15.1, and what is kept: `War` already owns 300-odd towns (`WarMap.Site`), their owners and strength (`WarSave.Town`), garrisons that exist only while somebody is near, and `Battle`, a battle for one town fought by `SoldierEntity`. Far battles were a single roll of the dice, and there were no armies. The full source is in this repository, so everything is changed at the source.

## Layers

| Layer | Classes | Knows about Minecraft |
|---|---|---|
| Records | `Trooper` (one `long` a soldier), `Roster`, `Squad`, `Group`, `Officer`, `Army`, `City`, `Realm`, `CampaignSave` | no |
| Rules | `Organizer`, `Formation`, `Mind`, `Engagement`, `Economy` | no |
| Engine | `Campaign` (strategy, marching, contact, autosave), `Load` (performance) | server only |
| Presentation | `Detachment` (some squads of one army as people), `Field` (a battle in the open), `Battle` (a battle for a town, as before) | yes |
| Players | `Ranks`, `PlayerFactions`, `ArmyCommand`, `CampaignCommand` | yes |

The records are the truth. A soldier on the screen is a loan: he has an army number and a soldier number, his death takes the record away, and when nobody is watching he goes back into it. Soldier entities are never saved, so a restart cannot make two of anybody.

## Far and near

`Engagement` fights with numbers, a step every two seconds. When a player comes within `liveDistance` the front of it is put on the ground: a battle in the open as a `Field`, one for a town as the existing `Battle`. Whoever does not fit under the active limit goes on fighting by the numbers beside them, and steps in as people fall. The distance to go back is a good deal longer than the one to come forward, and neither happens twice within ten seconds.

## Time

One faction thinks every ten seconds. One squad in ten chooses its places each tick. Battles far away share a budget in microseconds a tick, and what does not fit waits for the next one. `Load` watches the tick time and memory and steps through five levels, quickly down and slowly up.

## Saving

`doctor_nowhere_campaign.json`, with a version number, separate from `doctor_nowhere_war.json`, so a world can go back to 0.15.1 and lose nothing but the campaign. Written once a minute off the server thread, and at once when the server stops.
