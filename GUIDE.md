# The Watcher: Relations 1.2.0

For admins. Only the host or the server needs it. It needs The Watcher 0.27.0 or newer.

`/relations` opens the menu. Everything in it can also be typed.

## One player and the factions

| What | Command |
|---|---|
| How a faction treats somebody | `/relations set <player> <faction or all> <ally, friendly, neutral, hostile, enemy>` |
| Only for a while | the same, and `for <minutes>` behind it. In the menu, the clock in the corner |
| Points, joining, leaving | `/relations points`, `join`, `leave`, `forgive`, `reset` |
| One thing by itself | `/relations let <player> <faction> <trade, enter, armory, missions> <yes, no, auto>` |

- Names work for people who are not online, too. They only have to have been in this world once.
- When the time is up, everything is as it was before the change.
- "Enter: no" gives them ten seconds to leave a town. After that they are shot at, but only in there.

## The factions among themselves

`/relations between <faction> <faction> <truce, trade, alliance, war, betrayal>`

- `keep yes` behind the two names makes it stay that way, whatever they want. `keep no` leaves it to them again.
- `feeling <-100 to 100>` is how much they like each other.
- The campaign has to be on in The Watcher's settings. It is, unless somebody turned it off.

## Making something happen

| What | Command |
|---|---|
| Rebellion | `/rebellion in <town> <faction> <small, normal, strong, huge> <true if it can spread>` |
| Stop it from spreading | `/rebellion calm` |
| Coup | `/relations event coup <faction>` |
| A town changes sides | `/relations event switch <town> <faction>` |
| Surrender | `/relations event surrender <who> <to whom> <half, everything>` |

- **Rebellion.** Everybody near is asked which side they are on. Whoever helps the side that wins gets emeralds and is remembered. Whoever stood on the wrong side is hunted for three minutes. A rebellion that can spread reaches up to six more towns, each one weaker than the last.
- **Coup.** Somebody new takes over. Their treaties are off, old friends owe them nothing, and old enemies are worth talking to.
- **Surrender, half.** The towns nearest to the winner, never the capital, and a truce afterwards.
- **Surrender, everything.** The end of them, until they come back under another name. Their capital counts for how the war ends. This cannot be taken back.

## Setups and history

- `/relations setup save <name> <player>` keeps how every faction treats somebody. `/relations setup load <name> <player>` puts it on anybody else.
- Four are always there: `hated`, `hero`, `nobody`, `outlaw`.
- `/relations history` shows who changed what. `/relations undo` takes the last thing back, `/relations undo <number>` any other one.
- `/relations tell on` lets players know when an admin changes something about them. It is off.

## For everybody, not only admins

- When a faction thinks better or worse of you, a line in the chat says why.
- `/standing` shows what they all think of you, and what for. `/standing quiet` turns the lines off.
- `/uprising rebels`, `town` or `out` picks a side in a rebellion.
