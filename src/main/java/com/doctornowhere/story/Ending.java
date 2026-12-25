package com.doctornowhere.story;

import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.campaign.Realm;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.mission.Missions;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Life;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.war.Battle;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Notes;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.WrittenBookContentComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.RawFilteredPair;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * How the war ends. There is nobody to kill at the end of it. A side can win it, by taking the capitals of the four it has
 * always fought; enough of them can be brought to one table; or somebody finds out what it was about, and is asked a
 * question. Afterwards it is quiet for a while, and everybody may go on living there.
 */
public final class Ending {
	/** How well a side has to know somebody before it listens to him. */
	static final int TRUST = 40, FRIEND = 20;
	private static final Set<UUID> ASKED = new HashSet<>();
	private static final Map<UUID, Integer> WAITS = new java.util.HashMap<>();
	private static boolean still, asleep, risen;

	private Ending() {}

	static void clear() {
		ASKED.clear();
		WAITS.clear();
		still = asleep = risen = false;
	}

	private static DnConfig.Ending cfg() {
		return DnConfig.get().ending;
	}

	private static WarSave.Ending save(War war) {
		return war.save.ending;
	}

	// ---------------------------------------------------------------- after it

	private static boolean wicked(Faction f) {
		return f.attitude == Faction.Attitude.HUNT || f.attitude == Faction.Attitude.KIDNAP;
	}

	/** Whether these two have stopped, because everybody has. */
	public static boolean quiet(Faction a, Faction b) {
		return still && !wicked(a) && !wicked(b);
	}

	/** Whether no battle begins by itself any more. */
	public static boolean still() {
		return still;
	}

	/** Whether what is under the hill has lain down, and all that belongs to it. */
	public static boolean asleep() {
		return asleep;
	}

	/** Whether it has been asked to get up. */
	public static boolean risen() {
		return risen;
	}

	private static void state(War war) {
		WarSave.Ending e = save(war);
		still = cfg().enabled && !e.over.isEmpty() && !e.over.equals("rise");
		asleep = cfg().enabled && e.over.equals("quiet");
		risen = cfg().enabled && e.risen;
	}

	static String standing(War war) {
		WarSave.Ending e = save(war);
		long left = e.quietUntil - war.day();
		return switch (e.over) {
			case "won" -> War.title(Faction.at(e.by)) + " have won the war.";
			case "peace" -> "They have signed.";
			case "quiet" -> "It is asleep.";
			default -> "It is up.";
		} + (e.over.equals("rise") ? "" : left > 900 ? " It is quiet, and it stays that way." : " It is quiet for another " + Math.max(1, left) + (left <= 1 ? " day." : " days."));
	}

	// ---------------------------------------------------------------- winning it

	/** The big city a side comes from, or its largest town if it has none. -1 if it has nothing at all. */
	public static int capital(War war, Faction f) {
		int best = -1, size = -1;
		for (WarMap.Site s : war.map.sites) if (s.home() == f && s.size().ordinal() > size) {
			size = s.size().ordinal();
			best = s.id();
		}
		return best;
	}

	/** The four a side has always fought. For a side that players have made it is the four nearest. */
	public static List<Faction> enemies(War war, Faction f) {
		List<Faction> out = new ArrayList<>();
		if (f.players()) {
			WarMap.Site home = null;
			for (WarMap.Site s : war.map.sites) if (war.owner(s) == f && (home == null || s.size().ordinal() > home.size().ordinal())) home = s;
			double x = home == null ? 0 : home.x(), z = home == null ? 0 : home.z();
			for (Faction o : Faction.ALL) if (capital(war, o) >= 0) out.add(o);
			out.sort(Comparator.comparingDouble(o -> war.map.byId(capital(war, o)).distance(x, z)));
			return out.subList(0, Math.min(4, out.size()));
		}
		for (Faction o : Faction.ALL) {
			int d = Math.floorMod(f.ordinal() - o.ordinal(), 15);
			if ((d == 1 || d == 14 || d == 4 || d == 11) && capital(war, o) >= 0) out.add(o);
		}
		return out;
	}

	private static Set<Integer> beaten(War war, Faction f) {
		return save(war).beaten.computeIfAbsent(f.ordinal(), k -> new TreeSet<>());
	}

	private static String pair(Faction by, Faction foe) {
		return by.ordinal() + ">" + foe.ordinal();
	}

	private static int need(War war, Faction f) {
		return Math.min(cfg().capitals, enemies(war, f).size());
	}

	/** Somebody has finished a job for his own side against another. Three of those, and its capital is ripe. */
	public static void job(ServerPlayerEntity p, Faction side, Faction foe) {
		War war = War.get();
		if (war == null || foe == null || !cfg().enabled || !side.id.equals(war.person(p).faction) || !enemies(war, side).contains(foe) || beaten(war, side).contains(foe.ordinal())) return;
		int n = save(war).ready.merge(pair(side, foe), 1, Integer::sum), of = cfg().jobs;
		WarMap.Site s = war.map.byId(capital(war, foe));
		if (n < of) p.sendMessage(Text.literal(s.name() + ", their capital, is weaker for it: " + n + " of " + of + ".").formatted(Formatting.GRAY), false);
		else if (n == of) p.sendMessage(Text.literal(s.name() + " is ripe. Say the word, and they march on it: /goals").formatted(Formatting.GOLD), false);
	}

	/** A town has changed hands. */
	public static void taken(War war, WarMap.Site s, Faction by, Faction from) {
		if (!cfg().enabled || by == from) return;
		for (Faction foe : enemies(war, by)) {
			if (capital(war, foe) != s.id() || !beaten(war, by).add(foe.ordinal())) continue;
			save(war).ready.remove(pair(by, foe));
			war.news("The capital of " + War.title(foe) + " has fallen. They have laid down their arms before " + War.title(by) + ".");
			Campaign.surrender(foe, by);
			int have = beaten(war, by).size(), need = need(war, by);
			boolean ours = false;
			for (ServerPlayerEntity p : war.server.getPlayerManager().getPlayerList()) {
				if (!by.id.equals(war.person(p).faction)) continue;
				ours = true;
				Story.did(p, "capital");
				p.sendMessage(Text.literal(War.title(foe) + " have given up. " + (have >= need ? "That was the last of them." : have + " of " + need + " capitals.")).formatted(Formatting.GOLD), false);
			}
			if (have >= need && ours) Roads.later(20 * 14, () -> finish(war, "won", by.ordinal(), null)); // after the film of the city itself
			return;
		}
	}

	/** They march when one of their own says so, and it begins when he is there. */
	private static void push(War war, ServerPlayerEntity p, int foe) {
		Faction side = Faction.byId(war.person(p).faction), them = Faction.at(foe);
		WarSave.Ending e = save(war);
		if (side == null || them == null || !enemies(war, side).contains(them) || beaten(war, side).contains(foe) || !e.over.isEmpty() || e.ready.getOrDefault(pair(side, them), 0) < cfg().jobs) return;
		WarMap.Site s = war.map.byId(capital(war, them));
		if (war.owner(s) == side) { // it is ours already
			taken(war, s, side, them);
			return;
		}
		e.push = s.id();
		e.pushBy = side.ordinal();
		war.person(p).heard.add(s.id());
		war.person(p).pointAt = s.id();
		war.news(War.title(side) + " are marching on " + s.name() + ".");
		p.sendMessage(Text.literal("They are on their way to " + s.name() + ". They will not begin without you. It is on your map.").formatted(Formatting.GOLD), false);
	}

	private static void march(War war) {
		WarSave.Ending e = save(war);
		if (e.push < 0) return;
		WarMap.Site s = war.map.byId(e.push);
		Faction side = Faction.at(e.pushBy);
		if (s == null || side == null) {
			e.push = -1;
			return;
		}
		Battle b = war.battles.get(s.id());
		if (e.fighting) {
			if (b != null) return;
			e.fighting = false;
			e.push = -1;
			if (war.owner(s) != side) {
				Faction foe = null;
				for (Faction o : enemies(war, side)) if (capital(war, o) == s.id()) foe = o;
				if (foe != null) e.ready.put(pair(side, foe), Math.max(0, cfg().jobs - 2));
				for (ServerPlayerEntity p : war.world.getPlayers()) if (side.id.equals(war.person(p).faction)) p.sendMessage(Text.literal(s.name() + " held. Two more jobs, and they will try again.").formatted(Formatting.GRAY), false);
			}
			return;
		}
		if (war.owner(s) == side) {
			e.push = -1;
			for (Faction o : enemies(war, side)) if (capital(war, o) == s.id()) taken(war, s, side, o);
			return;
		}
		if (b != null || war.truce() || war.town(s).overrun) return;
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			if (!p.isAlive() || p.isSpectator() || !side.id.equals(war.person(p).faction) || s.distance(p.getX(), p.getZ()) > s.size().radius + 150) continue;
			WarSave.Town t = war.town(s);
			t.streakBy = side.ordinal();
			t.streak = s.size().winsNeeded - 1; // everything before this was in those jobs
			Battle now = war.startBattle(s, side);
			e.fighting = now != null && now.attacker == side;
			return;
		}
	}

	// ---------------------------------------------------------------- ending it

	private static boolean talks(War war, Faction f) {
		return !wicked(f) && !f.players() && war.save.sides[f.ordinal()].returns < 0;
	}

	private static int trust(War war, Faction f) {
		for (int o : save(war).table) if (Campaign.friends(Faction.at(o), f)) return FRIEND; // somebody has spoken for you
		return TRUST;
	}

	private static void ask(War war, ServerPlayerEntity p, int side) {
		Faction f = Faction.at(side);
		WarSave.Ending e = save(war);
		WarMap.Site here = war.siteAt(p);
		if (f == null || !talks(war, f) || !e.over.isEmpty() || e.table.contains(side)) return;
		if (here == null || war.owner(here) != f) {
			p.sendMessage(Text.literal("You have to ask them in one of their own towns.").formatted(Formatting.GRAY), true);
			return;
		}
		if (war.person(p).standing.getOrDefault(f.id, 0) < trust(war, f)) {
			p.sendMessage(Text.literal("\"And who are you?\"").formatted(Formatting.GRAY), true);
			return;
		}
		e.table.add(side);
		war.news(War.title(f) + " would come, if the others do.");
		int left = cfg().table - e.table.size();
		Scenes.text(p, War.title(f), left > 0 ? "They will come if " + left + (left == 1 ? " more does" : " more do") : "They will come", 120, War.color(f) | 0x505050);
		if (left > 0) return;
		WarMap.Site best = null;
		for (WarMap.Site s : war.map.sites) if (s.size() != WarMap.Size.VILLAGE && !war.town(s).overrun && e.table.contains(war.town(s).owner) && s.id() != here.id() && (best == null || s.distance(p.getX(), p.getZ()) < best.distance(p.getX(), p.getZ()))) best = s;
		if (best == null) best = here;
		e.place = best.id();
		war.news("They will meet in " + best.name() + ".");
		for (ServerPlayerEntity o : war.world.getPlayers()) {
			war.person(o).heard.add(best.id());
			war.person(o).pointAt = best.id();
			o.sendMessage(Text.literal("Enough of them will come. They meet in " + best.name() + ", and they will not begin without whoever asked them.").formatted(Formatting.GOLD), false);
		}
	}

	private static void meet(War war) {
		WarSave.Ending e = save(war);
		if (e.place < 0 || !e.over.isEmpty()) return;
		WarMap.Site s = war.map.byId(e.place);
		if (s == null || war.town(s).overrun) { // somewhere else, then
			e.place = -1;
			for (WarMap.Site o : war.map.sites) if (e.place < 0 && o.size() != WarMap.Size.VILLAGE && !war.town(o).overrun && e.table.contains(war.town(o).owner)) e.place = o.id();
			return;
		}
		if (war.battles.containsKey(s.id())) return;
		for (ServerPlayerEntity p : war.world.getPlayers()) if (p.isAlive() && !p.isSpectator() && s.distance(p.getX(), p.getZ()) < s.size().radius - 6) {
			finish(war, "peace", war.town(s).owner, p);
			return;
		}
	}

	// ---------------------------------------------------------------- understanding it

	/** It has come all the way to somebody. The night after that it asks him something. */
	private static void question(War war) {
		if (!save(war).over.isEmpty() || !war.world.isNight() || !war.battles.isEmpty()) return;
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			WarSave.Person w = war.person(p);
			if (!w.scenes.contains("arrived") || w.scenes.contains("answered") || p.isCreative() || !p.isAlive() || p.isSpectator() || Story.busy(p)) continue;
			int t = WAITS.merge(p.getUuid(), 1, Integer::sum);
			if (t < 45 || t % 40 != 5) continue; // and again, if he shuts his eyes to it
			question(p);
		}
	}

	static void question(ServerPlayerEntity p) {
		ASKED.add(p.getUuid());
		com.doctornowhere.survival.Survival.safeFor(p, 20 * 40);
		Net.effect(p, "silence", 1);
		Net.effect(p, "dark", 160);
		Net.sound(p, "eye", p.getEyePos(), 0.7F, 0.6F);
		JsonObject o = new JsonObject();
		o.addProperty("text", "Shall I lie still?");
		o.addProperty("a", "Lie still");
		o.addProperty("b", "Get up");
		o.addProperty("ca", "dn act goals still");
		o.addProperty("cb", "dn act goals rise");
		Roads.later(50, () -> {
			if (!p.isRemoved()) Net.data(p, "choice", o.toString());
		});
	}

	private static void answer(War war, ServerPlayerEntity p, boolean lie) {
		if (!ASKED.remove(p.getUuid()) || !save(war).over.isEmpty()) return;
		war.person(p).scenes.add("answered");
		finish(war, lie ? "quiet" : "rise", -1, p);
	}

	// ---------------------------------------------------------------- the end

	/** @param kind won, peace, quiet or rise; by: whose victory, or whose city, or -1; who: whoever did it, if it was one person */
	static void finish(War war, String kind, int by, ServerPlayerEntity who) {
		WarSave.Ending e = save(war);
		if (!cfg().enabled || !e.over.isEmpty()) return;
		e.over = kind;
		e.overDay = war.day();
		e.by = by;
		e.ends++;
		e.how = kind;
		e.quietUntil = kind.equals("rise") ? war.day() : cfg().peaceDays >= 1000 ? Long.MAX_VALUE / 4 : war.day() + (long) cfg().peaceDays;
		e.push = -1;
		e.place = -1;
		e.fighting = false;
		e.ready.clear();
		e.beaten.clear();
		Set<Integer> came = new TreeSet<>(e.table);
		e.table.clear();
		if (kind.equals("rise")) {
			e.risen = true;
			for (WarSave.Nest n : war.save.nests) if (n.alive) {
				n.stage = Math.min(4, n.stage + 1);
				n.quietUntil = -1;
			}
			war.save.moonDay = war.day() + 1; // and tomorrow night it looks
		} else if (kind.equals("quiet")) {
			e.risen = false;
			for (WarSave.Nest n : war.save.nests) if (n.alive) n.stage = 1;
		}
		state(war);
		if (still) Campaign.home(); // everybody turns round
		war.news(switch (kind) {
			case "won" -> War.title(Faction.at(by)) + " have won the war. The bells are ringing, where there are bells.";
			case "peace" -> "They have signed. " + came.size() + " sides, one table. The war is over.";
			case "quiet" -> "Nobody has fired since last night. Nobody gave the order. The war is over.";
			default -> "The ground has moved, everywhere at once. The maps are wrong now.";
		});
		for (ServerPlayerEntity p : war.server.getPlayerManager().getPlayerList()) {
			WarSave.Person w = war.person(p);
			boolean mine = switch (kind) {
				case "won" -> Faction.at(by).id.equals(w.faction);
				case "peace" -> true;
				default -> p == who;
			};
			if (mine) Story.did(p, kind);
			w.sawEnd = e.ends;
			show(war, p, kind, by, who);
			if (mine && kind.equals("won")) Roads.later(60, () -> Life.reward(p, 150));
		}
		war.write();
	}

	/** A short film where he is standing, and then what there is to say. */
	private static void show(War war, ServerPlayerEntity p, String kind, int by, ServerPlayerEntity who) {
		String[] say = switch (kind) {
			case "won" -> new String[]{"The war is over", War.title(Faction.at(by)) + " have won it", "It took eleven years and " + (war.day() + 1) + (war.day() == 0 ? " day" : " days"), "Nobody has told the ground"};
			case "peace" -> new String[]{"The war is over", "They signed it with the same pen", "Nobody could say who had started", "So nobody had to say sorry"};
			case "quiet" -> new String[]{"It has lain down", "You asked it to", "From up here it was never a war", "It was only fidgeting"};
			default -> new String[]{"It is getting up", "You asked it to", "All of the hills at once", "It has your voice now"};
		};
		boolean film = DnConfig.get().survival.cutscenes && p.getEntityWorld() == war.world && !DreamWorld.isElsewhere(p);
		int long_ = 0;
		if (film) {
			long_ = 430;
			double x = p.getX(), y = p.getY(), z = p.getZ(), a = Math.toRadians(p.getYaw());
			double top = Math.max(y + 6, war.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ()) + 6);
			Scenes.Film f = new Scenes.Film();
			WarMap.Site s = war.siteAt(p);
			if (kind.equals("won") || kind.equals("peace")) {
				double cx = s == null ? x : s.x(), cz = s == null ? z : s.z(), r = s == null ? 26 : s.size().radius * 0.8;
				for (int i = 0; i <= 6; i++) {
					double b = a + i * 0.2;
					f.at(i * 70, cx + Math.cos(b) * (r - i * 3), top + 10 + i * 5, cz + Math.sin(b) * (r - i * 3), cx, top - 4, cz);
				}
			} else for (int i = 0; i <= 6; i++) { // straight up, until everything is small
				double h = i * i * 3.4;
				f.at(i * 70, x + Math.cos(a) * (3 + i), top + h, z + Math.sin(a) * (3 + i), x, y + (kind.equals("rise") ? i * 2 : 0), z);
			}
			f.say(20, 210, say[0], say[1]).say(225, 420, say[2], say[3]).sound(4, kind.equals("won") ? "bells" : kind.equals("peace") ? "bells" : kind.equals("quiet") ? "choir" : "eye");
			if (kind.equals("rise")) f.sound(120, "rumble").sound(230, "rumble").sound(330, "forsaken_horn");
			f.play(p);
		} else Scenes.text(p, say[0], say[1], 160, 0xD8C890);
		Roads.later(long_ + 12, () -> {
			if (!p.isRemoved()) epilogue(war, p, kind, by, who);
		});
	}

	/** A side has lost its last town. For those who belonged to it that is an end as well. */
	public static void lost(War war, ServerPlayerEntity p, Faction f, String name, Faction by) {
		if (!cfg().enabled) return;
		Story.did(p, "lost");
		JsonObject o = new JsonObject();
		List<String> all = new ArrayList<>(List.of("They held out for " + (war.day() + 1) + (war.day() == 0 ? " day." : " days."), War.title(by) + " have taken the last town.", fate(war, f, true)));
		all.addAll(yours(war, p));
		all.add("You are still here. That is not nothing.");
		send(p, name + " are gone", "The war is not", all);
	}

	// ---------------------------------------------------------------- what there is to say afterwards

	private static void epilogue(War war, ServerPlayerEntity p, String kind, int by, ServerPlayerEntity who) {
		List<String> all = new ArrayList<>();
		all.add(switch (kind) {
			case "won" -> "They rang every bell they had. In some towns they rang pots.";
			case "peace" -> "The table is still there. People come to look at the ink.";
			case "quiet" -> "The hill does not breathe any more. The children were the first to notice.";
			default -> "The road to the next town is longer than it was. Some of the towns are higher up.";
		});
		if (who != null && !kind.equals("peace")) all.add(who == p ? "Nobody knows that it was you. Nobody would believe it." : "Nobody knows who it asked.");
		int dead = 0;
		Campaign c = Campaign.get();
		if (c != null) for (Realm r : c.save.realms) if (r != null) dead += r.soldiersLost;
		if (dead > 0) all.add(dead + " soldiers died after you woke up beside that road. They stopped counting the ones before.");
		int gone = 0, moved = 0;
		for (WarMap.Site s : war.map.sites) {
			if (war.town(s).overrun) gone++;
			else if (war.owner(s) != s.home()) moved++;
		}
		if (moved > 0) all.add(moved + (moved == 1 ? " town has" : " towns have") + " a different flag. The people in them mostly do not look up.");
		if (gone > 0) all.add("In " + gone + (gone == 1 ? " town" : " towns") + " nobody is left to tell.");
		all.addAll(yours(war, p));
		// what became of the others: his own, the one he knew best, the one that hated him most, and somebody by chance
		WarSave.Person w = war.person(p);
		List<Faction> which = new ArrayList<>();
		Faction own = w.faction == null ? null : Faction.byId(w.faction);
		if (by >= 0) which.add(Faction.at(by));
		if (own != null) which.add(own);
		w.standing.entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(e -> which.add(Faction.byId(e.getKey())));
		w.standing.entrySet().stream().min(Map.Entry.comparingByValue()).ifPresent(e -> which.add(Faction.byId(e.getKey())));
		Random r = new Random(war.world.getSeed() + save(war).ends);
		for (int i = 0; i < 9 && which.size() < 8; i++) which.add(Faction.ALL[r.nextInt(Faction.ALL.length)]);
		int n = 0;
		for (Faction f : new java.util.LinkedHashSet<>(which)) {
			if (f == null || f.players() || n >= 4) continue;
			all.add(fate(war, f, war.save.sides[f.ordinal()].returns >= 0));
			n++;
		}
		if (!kind.equals("quiet") && !kind.equals("rise")) all.add(w.notes.size() >= Notes.COUNT ? "You know what it was about. You have not told them." : "There are " + (Notes.COUNT - w.notes.size()) + " pieces of paper that you never found.");
		all.add(switch (kind) {
			case "won" -> "One of them has already asked who is next.";
			case "peace" -> "They all kept a copy. No two of the copies are the same.";
			case "quiet" -> "Sleep well. It is trying to.";
			default -> "It looks down. It is looking for the one who was kind to it.";
		});
		String[] head = switch (kind) {
			case "won" -> new String[]{"The war is over", War.title(Faction.at(by)) + " have won it"};
			case "peace" -> new String[]{"The war is over", "They have signed"};
			case "quiet" -> new String[]{"The war is over", "It lay down"};
			default -> new String[]{"It stood up", "The war goes on"};
		};
		send(p, head[0], head[1], all);
		book(war, p, head, all);
	}

	/** What he did himself, as somebody else would put it. */
	private static List<String> yours(War war, ServerPlayerEntity p) {
		WarSave.Person w = war.person(p);
		List<String> all = new ArrayList<>();
		int battles = Story.tally(w, "battle"), jobs = w.missions, civilians = Story.tally(w, "civilians"), soldiers = Story.tally(w, "soldiers"), beasts = Story.tally(w, "monster"), camp = Story.tally(w, "jailed"), out = Story.tally(w, "escaped"), halls = Story.tally(w, "halls");
		if (battles > 0) all.add("You were at " + battles + (battles == 1 ? " battle." : " battles.") + (battles >= 5 ? " The ones who stood next to you at the first of them are all dead." : ""));
		if (jobs > 0) all.add("You did " + jobs + (jobs == 1 ? " job" : " jobs") + " for people who mostly did not ask your name.");
		if (soldiers > 0) all.add("You killed " + soldiers + (soldiers == 1 ? " soldier." : " soldiers.") + " Somebody has the tags.");
		if (civilians > 0) all.add("And " + civilians + (civilians == 1 ? " person" : " people") + " who had no gun. Their families know what you look like.");
		else if (soldiers + battles > 0) all.add("You never shot anybody who had no gun. That is rarer than you think.");
		if (beasts > 0) all.add(beasts + (beasts == 1 ? " of the things" : " of the things") + " outside the walls did not get up again.");
		if (Story.tally(w, "siege") > 0) all.add("There is a town that got through the night because you were in it.");
		if (camp > 0) all.add(out > 0 ? "They put you behind wire. You did not stay." : "They put you behind wire, and somebody paid for you.");
		if (halls > 0) all.add("You found the way out of the halls " + (halls == 1 ? "once." : halls + " times.") + " Something in there still says your name.");
		return all;
	}

	private static String fate(War war, Faction f, boolean gone) {
		String t = War.title(f);
		if (gone) return t + ": there is a field where they used to be. Somebody has planted it.";
		return t + ": " + switch (f) {
			case COLLECTORS -> "they are still collecting. They say it is for storage now.";
			case FORSAKEN -> "they sing at the edge of the pit, softer, so as not to wake it.";
			case FREE_CAMPS -> "they took down the fence, and then put half of it up again.";
			case NINTH_DIVISION -> "nobody has relieved them. They have asked again.";
			case LANTERN_GUARD -> "they still count the lamps every night. The number is right.";
			case SALT_REPUBLIC -> "they are selling both sides the wood for the coffins.";
			case HOLLOW_CROWN -> "they still kneel to the empty chair. It has been moved a little.";
			case VESPER_INSTITUTE -> "the sample has asked whether it may go home.";
			case IRONMOUTH_UNION -> "they sealed Shaft Thirteen. Something knocks, and they knock back.";
			case DROWNED_FLEET -> "their ships have come in, all of them, including the ones that sank.";
			case PALE_ROAD -> "they are walking again. They say the road was glad.";
			case HEARTHLESS -> "they have set the table for everybody who did not come back.";
			case BLACK_ORCHARD -> "the harvest was very good this year. They do not say why.";
			case ALDER_RANGERS -> "they cut the last notch, and the trees turned round.";
			case GLASS_EYE -> "they closed your file. The last page was typed before you were born.";
			default -> "they went home, those who could remember where it was.";
		};
	}

	private static void send(ServerPlayerEntity p, String title, String under, List<String> lines) {
		JsonObject o = new JsonObject();
		o.addProperty("title", title);
		o.addProperty("under", under);
		JsonArray a = new JsonArray();
		lines.forEach(a::add);
		o.add("lines", a);
		com.doctornowhere.survival.Survival.safeFor(p, 20 * (6 + lines.size() * 5));
		Net.data(p, "epilogue", o.toString());
	}

	/** The same on paper, to keep. */
	private static void book(War war, ServerPlayerEntity p, String[] head, List<String> lines) {
		List<RawFilteredPair<Text>> pages = new ArrayList<>();
		pages.add(RawFilteredPair.of(Text.literal(head[0] + "\n\n" + head[1] + "\n\nDay " + (war.day() + 1))));
		StringBuilder b = new StringBuilder();
		for (String l : lines) {
			if (b.length() + l.length() > 210) {
				pages.add(RawFilteredPair.of(Text.literal(b.toString().trim())));
				b.setLength(0);
			}
			b.append(l).append("\n\n");
		}
		if (!b.isEmpty()) pages.add(RawFilteredPair.of(Text.literal(b.toString().trim())));
		ItemStack s = new ItemStack(Items.WRITTEN_BOOK);
		s.set(DataComponentTypes.WRITTEN_BOOK_CONTENT, new WrittenBookContentComponent(RawFilteredPair.of("What is left"), p.getGameProfile().name(), 0, pages, true));
		if (!p.giveItemStack(s)) p.dropItem(s, false);
	}

	// ---------------------------------------------------------------- the page and what can be done on it

	static List<Missions.Card> cards(War war, ServerPlayerEntity p, WarSave.Person w) {
		List<Missions.Card> all = new ArrayList<>();
		WarSave.Ending e = save(war);
		if (!cfg().enabled || !e.over.isEmpty()) return all;
		Faction side = w.faction == null ? null : Faction.byId(w.faction);
		if (side == null) all.add(new Missions.Card("Win it", "Join a side with an official. A side wins when the capitals of its four old enemies have fallen.", "", "", -1, false));
		else {
			int need = need(war, side), have = beaten(war, side).size();
			all.add(new Missions.Card("Win it", War.title(side) + " win when " + need + " enemy capitals have fallen. Do " + cfg().jobs + " missions against one of them for your own side, then give the word.", have + " of " + need, "", have / (double) Math.max(1, need), false));
			for (Faction foe : enemies(war, side)) {
				WarMap.Site s = war.map.byId(capital(war, foe));
				boolean done = beaten(war, side).contains(foe.ordinal());
				int n = Math.min(cfg().jobs, e.ready.getOrDefault(pair(side, foe), 0));
				boolean on = e.push == s.id() && e.pushBy == side.ordinal();
				String where = (int) s.distance(p.getX(), p.getZ()) + " blocks away";
				all.add(new Missions.Card("  " + s.name(), War.title(foe) + ". " + (done ? "They have given up." : on ? "They are waiting for you outside, " + where + "." : n >= cfg().jobs ? "It is ripe. Choose this, and they march. " + where + "." : "Missions against them: " + n + " of " + cfg().jobs + "."),
						done ? "fallen" : on ? "marching" : n >= cfg().jobs ? "give the word" : "", done || on || n < cfg().jobs ? "" : "dn act goals push " + foe.ordinal(), done ? -1 : n / (double) cfg().jobs, on));
			}
		}
		if (e.place >= 0) {
			WarMap.Site s = war.map.byId(e.place);
			all.add(new Missions.Card("Stop it", "Enough of them will come. They meet in " + s.name() + ", " + (int) s.distance(p.getX(), p.getZ()) + " blocks away, and they are waiting for you.", "go there", "", 1, true));
		} else {
			StringBuilder in = new StringBuilder();
			for (int f : e.table) in.append(in.isEmpty() ? "" : ", ").append(War.title(Faction.at(f)));
			all.add(new Missions.Card("Stop it", "Get " + cfg().table + " sides to one table. A side listens to somebody it trusts: work for it, then ask in one of its towns." + (in.isEmpty() ? "" : " They would come: " + in + "."), e.table.size() + " of " + cfg().table, "", e.table.size() / (double) cfg().table, false));
			WarMap.Site here = war.siteAt(p);
			Faction f = here == null ? null : war.owner(here);
			if (f != null && talks(war, f) && !e.table.contains(f.ordinal())) {
				int now = w.standing.getOrDefault(f.id, 0), of = trust(war, f);
				all.add(new Missions.Card("  Ask " + War.title(f), now >= of ? "They know you well enough. Choose this to ask them." : "They do not know you well enough yet: " + Math.max(0, now) + " of " + of + ".", now >= of ? "ask" : "", now >= of ? "dn act goals ask " + f.ordinal() : "", Math.max(0, Math.min(1, now / (double) of)), false));
			}
		}
		int notes = w.notes.size();
		all.add(new Missions.Card("Understand it", notes >= Notes.COUNT ? "You have all of them. Wait for the night." : notes == 0 ? "Somebody has written down what this is about, on " + Notes.COUNT + " pieces of paper and tape. They lie where people have died." : "Papers and tapes. Each one brings the mark on your map closer.", notes + " of " + Notes.COUNT, "", notes / (double) Notes.COUNT, false));
		return all;
	}

	/** The capitals his side is after, and the city where they meet: x, z, and 0 to come, 1 ripe, 2 fallen, 3 the table. */
	public static void map(War war, ServerPlayerEntity p, JsonObject o) {
		WarSave.Person w = war.person(p);
		WarSave.Ending e = save(war);
		if (!cfg().enabled || !e.over.isEmpty()) return;
		JsonArray all = new JsonArray();
		Faction side = w.faction == null ? null : Faction.byId(w.faction);
		if (side != null) for (Faction foe : enemies(war, side)) mark(all, war.map.byId(capital(war, foe)), beaten(war, side).contains(foe.ordinal()) ? 2 : e.ready.getOrDefault(pair(side, foe), 0) >= cfg().jobs ? 1 : 0);
		if (e.place >= 0) mark(all, war.map.byId(e.place), 3);
		if (!all.isEmpty()) o.add("aims", all);
	}

	private static void mark(JsonArray all, WarMap.Site s, int how) {
		JsonArray a = new JsonArray();
		a.add(s.x());
		a.add(s.z());
		a.add(how);
		all.add(a);
	}

	static void act(War war, ServerPlayerEntity p, String[] a) {
		if (!cfg().enabled) return;
		try {
			switch (a[0]) {
				case "push" -> push(war, p, Integer.parseInt(a[1]));
				case "ask" -> ask(war, p, Integer.parseInt(a[1]));
				case "still" -> answer(war, p, true);
				case "rise" -> answer(war, p, false);
				default -> { }
			}
		} catch (NumberFormatException | IndexOutOfBoundsException e) {
			Story.page(p);
		}
	}

	// ---------------------------------------------------------------- once a second

	static void second(War war) {
		state(war);
		if (!cfg().enabled) return;
		WarSave.Ending e = save(war);
		if (!e.over.isEmpty()) {
			for (ServerPlayerEntity p : war.world.getPlayers()) { // somebody who was not here when it happened
				WarSave.Person w = war.person(p);
				if (w.sawEnd >= e.ends || p.age < 200 || Story.busy(p) || com.doctornowhere.survival.Opening.waiting(p)) continue;
				w.sawEnd = e.ends;
				if (e.over.equals("peace") || e.over.equals("won") && Faction.at(e.by).id.equals(w.faction)) Story.did(p, e.over);
				epilogue(war, p, e.over, e.by, null);
			}
			if (war.day() >= e.quietUntil && !(e.over.equals("rise") && war.day() == e.overDay)) again(war);
			return;
		}
		march(war);
		meet(war);
		question(war);
	}

	/** It begins again, the way it does. */
	private static void again(War war) {
		WarSave.Ending e = save(war);
		String was = e.over;
		e.over = "";
		state(war);
		if (was.equals("rise")) return;
		List<WarMap.Site> all = new ArrayList<>(war.map.sites);
		WarMap.Site s = all.get(war.world.getRandom().nextInt(all.size()));
		war.news("Somebody has fired a shot near " + s.name() + ". Nobody knows who.");
		for (ServerPlayerEntity p : war.world.getPlayers()) Scenes.text(p, "Somebody has fired a shot", "Nobody knows who", 160, 0x8A1010);
	}

	/** For whoever wants to see it now. */
	public static String test(War war, ServerPlayerEntity p, String what) {
		WarSave.Ending e = save(war);
		switch (what) {
			case "ready" -> {
				Faction side = Faction.byId(war.person(p).faction == null ? "" : war.person(p).faction);
				if (side == null) return "Join a side first.";
				for (Faction f : enemies(war, side)) e.ready.put(pair(side, f), cfg().jobs);
				return "All four capitals are ripe. /goals";
			}
			case "trust" -> {
				for (Faction f : Faction.ALL) if (talks(war, f)) war.person(p).standing.put(f.id, 60);
				return "They all trust you. Ask them in their towns, with /goals.";
			}
			case "won" -> finish(war, "won", war.person(p).faction == null ? 0 : Faction.byId(war.person(p).faction).ordinal(), p);
			case "peace", "quiet", "rise" -> finish(war, what, war.owner(war.map.nearest(p.getX(), p.getZ())).ordinal(), p);
			case "question" -> question(p);
			case "again" -> {
				if (e.over.isEmpty()) return "Nothing has ended.";
				again(war);
			}
			default -> {
				return "ready, trust, won, peace, quiet, rise, question, again";
			}
		}
		return "Done.";
	}

	static String describe(War war, ServerPlayerEntity p) {
		WarSave.Ending e = save(war);
		return "over '" + e.over + "' ready " + e.ready + " beaten " + e.beaten + " table " + e.table + " place " + e.place + " push " + e.push + " fighting " + e.fighting + " ends " + e.ends + " risen " + e.risen + " tally " + war.person(p).tally;
	}
}
