package com.watcherrelations;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Things that happen to whole factions because an admin wants them to: somebody new in charge, a town that changes sides by itself, giving up. */
public final class Events {
	private static final String[] FIRST = {"Edda", "Tomas", "Ruth", "Anselm", "Vera", "Kasimir", "Ines", "Holt", "Marla", "Osric", "Petra", "Lucan", "Sabine", "Dorian", "Agnes", "Viktor", "Nell", "Casper", "Yelena", "Bram"};
	private static final String[] LAST = {"Voss", "Harrow", "Lindqvist", "Marsh", "Okafor", "Reuter", "Calder", "Stroud", "Varga", "Penhallow", "Dray", "Ilves", "Quist", "Tarrant", "Moreau", "Ashby", "Kessler", "Rowe", "Szabo", "Thorne"};

	private Events() {}

	// ---------------------------------------------------------------- who is in charge

	public static String leader(Faction f) {
		String s = Relations.data().leaders.get(f.id);
		if (s != null) return s;
		long k = War.get() == null ? 0 : War.get().world.getSeed() * 31 + f.ordinal() * 7919L + War.get().save.sides[f.ordinal()].rebirths * 104729L;
		return named(new java.util.Random(k));
	}

	private static String named(java.util.Random r) {
		r.nextInt();
		return FIRST[r.nextInt(FIRST.length)] + " " + LAST[r.nextInt(LAST.length)];
	}

	public static List<WarMap.Site> towns(War war, Faction f) {
		List<WarMap.Site> l = new ArrayList<>();
		for (WarMap.Site s : war.map.sites) if (war.owner(s) == f && !war.town(s).overrun) l.add(s);
		return l;
	}

	/** Their biggest town, and of those the one they started in. */
	public static WarMap.Site capital(War war, Faction f) {
		return towns(war, f).stream().max(Comparator.comparingInt((WarMap.Site s) -> s.size().ordinal() * 2 + (s.home() == f ? 1 : 0)).thenComparing(s -> -s.id())).orElse(null);
	}

	private static List<ServerPlayerEntity> near(War war, WarMap.Site s, double beyond) {
		return war.world.getPlayers(p -> s.distance(p.getX(), p.getZ()) < s.size().radius + beyond);
	}

	private static void title(War war, String big, String small, int color) {
		for (ServerPlayerEntity p : war.world.getPlayers()) Scenes.text(p, big, small, 150, color);
	}

	private static void sound(War war, WarMap.Site s, String id, float volume, float pitch) {
		for (ServerPlayerEntity p : near(war, s, 100)) Net.sound(p, id, square(war, s).add(0, 6, 0), volume, pitch);
	}

	private static Vec3d square(War war, WarMap.Site s) {
		return new Vec3d(s.x() + 0.5, war.map.height(war.world, s), s.z() + 8.5);
	}

	private static List<SoldierEntity> people(War war, WarMap.Site s) {
		int r = s.size().radius + 40;
		return war.world.getEntitiesByClass(SoldierEntity.class, new Box(s.x() - r, -64, s.z() - r, s.x() + r, 320, s.z() + r), e -> e.isAlive() && e.site == s.id());
	}

	// ---------------------------------------------------------------- a coup

	static String noCoup(War war, Faction f) {
		return capital(war, f) == null ? War.title(f) + " have no town left, so there is nobody to throw out." : null;
	}

	/** Somebody new in the big chair. Old promises are worth nothing, old enemies are worth talking to, and nobody owes anybody. */
	static String coup(War war, Faction f, String by) {
		Data.Entry e = History.begin(by);
		WarMap.Site at = capital(war, f);
		String old = leader(f);
		Random r = war.world.getRandom();
		String now = old;
		while (now.equals(old)) now = named(new java.util.Random(r.nextLong()));
		e.leaders.put(f.id, Relations.data().leaders.getOrDefault(f.id, ""));
		Relations.data().leaders.put(f.id, now);
		if (Pacts.off() == null) for (Faction o : Faction.ALL) if (o != f) {
			Data.Pact p = Pacts.before(f, o);
			e.pacts.add(p);
			if (Pacts.held(f, o)) continue; // an admin has said how that is
			Data.Pact q = Pacts.before(f, o);
			q.ally = false;
			q.truce = q.trade = 0;
			q.ab = q.ba = Math.max(-100, Math.min(100, (int) Math.round(-0.6 * p.ab) + r.nextInt(21) - 10));
			Pacts.restore(q);
		}
		for (String k : new ArrayList<>(war.save.people.keySet())) {
			WarSave.Person p = war.save.people.get(k);
			int s = p.standing.getOrDefault(f.id, 0);
			if (s == 0 && !p.wanted.containsKey(f.id)) continue;
			History.pair(e, new Who(UUID.fromString(k), ""), f);
			p.standing.put(f.id, f.id.equals(p.faction) ? Math.min(s, 25) : s >= 30 ? 0 : s <= -50 ? -20 : s / 2);
			p.wanted.remove(f.id);
		}
		String name = now;
		war.news(name + " has taken over " + War.title(f) + ". Nobody has seen " + old + " since.");
		scene(war, f, at, name, old);
		History.done(e, name + " took over " + War.title(f) + " from " + old);
		return name + " is in charge of " + War.title(f) + " now, instead of " + old + ". All of their treaties are off, and they have forgotten who their friends were.";
	}

	/** In the capital it can be heard. Everywhere else it is a line on the radio. */
	private static void scene(War war, Faction f, WarMap.Site at, String now, String old) {
		boolean seen = !near(war, at, 100).isEmpty();
		if (!seen) {
			title(war, "A coup", now + " has taken over " + War.title(f), 0xC0392B);
			return;
		}
		Random r = war.world.getRandom();
		for (ServerPlayerEntity p : near(war, at, 100)) p.sendMessage(Text.literal("The guards at the town hall have been sent home. New ones have come.").formatted(Formatting.GOLD), false);
		for (int i = 0; i < 9; i++) Roads.later(120 + i * (6 + r.nextInt(16)), () -> sound(war, at, "gun_rifle", 2.2F, 0.75F));
		Roads.later(100, () -> {
			for (SoldierEntity s : people(war, at)) if (s.role() == Role.CIVILIAN) s.orders = square(war, at).add(r.nextInt(50) - 25, 0, r.nextInt(50) - 25);
		});
		Roads.later(330, () -> sound(war, at, "bells", 6F, 0.8F));
		Roads.later(360, () -> {
			title(war, "A coup", now + " has taken over " + War.title(f), 0xC0392B);
			for (ServerPlayerEntity p : near(war, at, 100)) p.sendMessage(Text.literal("Somebody is taking the picture of " + old + " down from the wall.").formatted(Formatting.GRAY), false);
			for (SoldierEntity s : people(war, at)) if (s.role() == Role.OFFICER || s.role() == Role.OFFICIAL) {
				s.say("hi", 1.8F);
				break;
			}
		});
	}

	// ---------------------------------------------------------------- changing sides

	/** @return what is in the way, or null */
	static String noSwitch(War war, WarMap.Site s, Faction to) {
		if (war.town(s).overrun) return "Nobody is left in " + s.name() + ". The monsters have it.";
		if (war.owner(s) == to) return War.title(to) + " already have " + s.name() + ".";
		if (war.battles.containsKey(s.id())) return s.name() + " is being fought over just now.";
		if (Rebellion.at(s.id()) != null) return "They are rebelling in " + s.name() + ". Wait for the end of it.";
		return null;
	}

	/** One town, and whoever is standing in it. */
	static int hand(War war, WarMap.Site s, Faction to) {
		Quiet q = (Quiet) (Object) war;
		Faction from = war.owner(s);
		int n = 0;
		q.watcherRelations$noBattle(s.id());
		q.watcherRelations$take(s, to);
		n += q.watcherRelations$coats(s, to);
		if (towns(war, from).isEmpty()) q.watcherRelations$destroyed(from, to);
		war.write();
		return n;
	}

	static String change(War war, WarMap.Site s, Faction to, String by) {
		Data.Entry e = History.begin(by);
		History.town(e, s, to);
		Faction from = war.owner(s);
		e.never = towns(war, from).size() == 1; // their last one: that is the end of them
		History.done(e, s.name() + " went over from " + War.title(from) + " to " + War.title(to) + " without a shot");
		war.news(s.name() + " has opened its gates to " + War.title(to) + ". Nobody fired a shot.");
		if (near(war, s, 80).isEmpty()) {
			hand(war, s, to);
			title(war, s.name() + " changes sides", "It belongs to " + War.title(to) + " now", 0xC8B070);
			return s.name() + " belongs to " + War.title(to) + " now. Nobody was hurt.";
		}
		Vec3d at = square(war, s);
		sound(war, s, "bells", 5F, 1.1F);
		for (ServerPlayerEntity p : near(war, s, 100)) p.sendMessage(Text.literal("They are taking the flag down in " + s.name() + ". Nobody is stopping them.").formatted(Formatting.GOLD), false);
		Random r = war.world.getRandom();
		for (SoldierEntity x : people(war, s)) if (x.role() == Role.CIVILIAN || x.role() == Role.OFFICIAL) x.orders = at.add(r.nextInt(11) - 5, 0, r.nextInt(9) - 4);
		Roads.later(260, () -> {
			if (War.get() != war || war.owner(s) != from || war.battles.containsKey(s.id())) return;
			hand(war, s, to);
			title(war, s.name() + " changes sides", "It belongs to " + War.title(to) + " now", 0xC8B070);
			int k = 0;
			for (SoldierEntity x : people(war, s)) if (k < 3 && x.role().fights) {
				int i = k++;
				Roads.later(50 + 70 * i, () -> {
					if (x.isAlive()) x.say("win", 1.6F);
				});
			}
		});
		return s.name() + " is about to change sides. Watch the square.";
	}

	// ---------------------------------------------------------------- giving up

	static String noSurrender(War war, Faction f, Faction to) {
		if (f == to) return "They cannot surrender to themselves.";
		if (towns(war, f).isEmpty()) return War.title(f) + " have nothing left to give.";
		if (towns(war, to).isEmpty()) return War.title(to) + " have no town, so there is nobody to surrender to.";
		return null;
	}

	/** Half: the towns nearest to the winner, never the capital, and peace afterwards. All: the end of them, until they come back under another name. */
	static String surrender(War war, Faction f, Faction to, boolean all, String by) {
		List<WarMap.Site> theirs = towns(war, f), mine = towns(war, to);
		WarMap.Site capital = capital(war, f);
		String loser = War.title(f), winner = War.title(to);
		theirs.removeIf(s -> war.battles.containsKey(s.id()) || Rebellion.at(s.id()) != null || !all && s == capital);
		theirs.sort(Comparator.comparingDouble(s -> mine.stream().mapToDouble(m -> Math.hypot(m.x() - s.x(), m.z() - s.z())).min().orElse(0)));
		int n = all ? theirs.size() : (towns(war, f).size() + 1) / 2;
		List<WarMap.Site> given = new ArrayList<>(theirs.subList(0, Math.min(n, theirs.size())));
		if (all) { // the biggest one last
			given.remove(capital);
			given.add(capital);
		}
		Data.Entry e = History.begin(by);
		e.never = all;
		for (WarMap.Site s : given) History.town(e, s, to);
		if (Pacts.off() == null) e.pacts.add(Pacts.before(f, to));
		History.done(e, loser + " surrendered to " + winner + (all ? ", completely" : ", and gave up " + given.size() + " towns"));
		war.news(loser + " have laid down their arms. " + given.size() + (given.size() == 1 ? " town goes" : " towns go") + " to " + winner + ".");
		for (WarMap.Site s : given) if (!war.battles.containsKey(s.id())) hand(war, s, to);
		if (!all && Pacts.off() == null) Pacts.make(f, to, Pacts.Kind.TRUCE);
		title(war, loser, all ? "have surrendered. It is over for them." : "have surrendered to " + winner, 0xC8B070);
		return loser + " surrendered to " + winner + ": " + given.size() + (given.size() == 1 ? " town" : " towns") + " changed hands" + (all ? ", and that was all of them." : ", and there is a truce between them.");
	}
}
