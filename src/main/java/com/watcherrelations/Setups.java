package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** How all of the factions treat somebody, under one name, to be put on anybody else. */
public final class Setups {
	private Setups() {}

	/** Always there. */
	private static Data.Setup ready(String about, java.util.function.Function<Faction, Relations.Level> how) {
		Data.Setup s = new Data.Setup();
		s.from = about;
		for (Faction f : Faction.ALL) {
			Relations.Level l = how.apply(f);
			s.standing.put(f.id, l.standing);
			if (l == Relations.Level.ALLY) s.rules.put(f.id, Relations.Rule.ALLY);
			else if (l == Relations.Level.ENEMY) s.rules.put(f.id, Relations.Rule.ENEMY);
			else if (l != Relations.Level.HOSTILE && f.hostileToStrangers()) s.rules.put(f.id, Relations.Rule.PASS);
		}
		return s;
	}

	static Map<String, Data.Setup> all() {
		Map<String, Data.Setup> m = new LinkedHashMap<>();
		m.put("hated", ready("Every faction shoots on sight", f -> Relations.Level.ENEMY));
		m.put("hero", ready("Every faction likes them", f -> Relations.Level.FRIENDLY));
		m.put("nobody", ready("Every faction leaves them alone, even the raiders and the cult", f -> Relations.Level.NEUTRAL));
		m.put("outlaw", ready("Only the raiders and the cult will have them", f -> f.hostileToStrangers() ? Relations.Level.FRIENDLY : Relations.Level.HOSTILE));
		m.putAll(Relations.data().setups);
		return m;
	}

	static boolean builtIn(String name) {
		return !Relations.data().setups.containsKey(name) && all().containsKey(name);
	}

	static String clean(String s) {
		return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.+-]", "_");
	}

	static void save(String name, Who from) {
		Data.Setup s = new Data.Setup();
		for (Faction f : Faction.ALL) {
			Data.Pair b = Relations.before(from, f);
			if (b.standing != null) s.standing.put(f.id, b.standing);
			if (b.rule != null) s.rules.put(f.id, b.rule);
			if (b.doors != null) s.doors.put(f.id, new HashMap<>(b.doors));
		}
		s.from = "Saved from " + from.name();
		Relations.data().setups.put(clean(name), s);
		Relations.changed();
	}

	static void load(Data.Setup s, Who on, Faction f) {
		Data.Pair b = Relations.before(on, f);
		b.standing = s.standing.get(f.id);
		b.wanted = 0;
		b.rule = s.rules.get(f.id);
		b.doors = s.doors.get(f.id);
		boolean hated = b.rule == Relations.Rule.ENEMY || b.standing != null && b.standing <= -50;
		if (hated && Relations.member(on, f)) War.get().save.person(on.id()).faction = null;
		b.member = false;
		Relations.restore(b);
	}
}
