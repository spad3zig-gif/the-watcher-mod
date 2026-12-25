package com.watcherrelations;

import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.campaign.Realm;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;

/** How two factions get along, and an admin's word in it. */
public final class Pacts {
	public enum Kind {
		TRUCE("Truce", "They stop shooting at each other for a while"), TRADE("Trade", "They let each other through, and sell to each other"), ALLIANCE("Alliance", "They fight for each other"),
		WAR("War", "Nothing holds between them any more"), BETRAYAL("Betrayal", "The first one turns on the second, and everybody hears of it");

		public final String title, about;

		Kind(String title, String about) {
			this.title = title;
			this.about = about;
		}
	}

	private Pacts() {}

	/** @return why it does not work here, or null */
	static String off() {
		return Campaign.get() == null || !DnConfig.get().campaign.enabled ? "The campaign is turned off in The Watcher's settings, and without it factions do not talk to each other." : null;
	}

	private static Realm realm(Faction f) {
		return Campaign.get().save.realms[f.ordinal()];
	}

	public static String now(Faction a, Faction b) {
		if (off() != null) return "War";
		Realm r = realm(a);
		int i = b.ordinal();
		long c = Campaign.get().save.clock;
		return r.ally[i] ? "Alliance" : r.trade[i] > c ? "Trade" : r.truce[i] > c ? "Truce" : "War";
	}

	public static int feeling(Faction a, Faction b) {
		return off() != null ? 0 : realm(a).feeling[b.ordinal()];
	}

	static String feels(int n) {
		return n >= 60 ? "trust each other" : n >= 25 ? "like each other" : n > -25 ? "do not think much about each other" : n > -60 ? "do not like each other" : "hate each other";
	}

	static String key(Faction a, Faction b) {
		return a.ordinal() < b.ordinal() ? a.id + " " + b.id : b.id + " " + a.id;
	}

	public static boolean held(Faction a, Faction b) {
		return Relations.data().held.containsKey(key(a, b));
	}

	static Data.Pact before(Faction a, Faction b) {
		Data.Pact p = new Data.Pact();
		p.a = a.id;
		p.b = b.id;
		p.held = Relations.data().held.get(key(a, b));
		if (off() != null) return p;
		p.ally = realm(a).ally[b.ordinal()];
		p.truce = realm(a).truce[b.ordinal()];
		p.trade = realm(a).trade[b.ordinal()];
		p.ab = realm(a).feeling[b.ordinal()];
		p.ba = realm(b).feeling[a.ordinal()];
		return p;
	}

	static void restore(Data.Pact p) {
		Faction a = Faction.byId(p.a), b = Faction.byId(p.b);
		if (off() != null || a == null || b == null) return;
		put(a, b, p.ally, p.truce, p.trade);
		realm(a).feeling[b.ordinal()] = p.ab;
		realm(b).feeling[a.ordinal()] = p.ba;
		if (p.held == null) Relations.data().held.remove(key(a, b));
		else Relations.data().held.put(key(a, b), p.held);
		Relations.changed();
	}

	private static void put(Faction a, Faction b, boolean ally, long truce, long trade) {
		int i = a.ordinal(), j = b.ordinal();
		realm(a).ally[j] = realm(b).ally[i] = ally;
		realm(a).truce[j] = realm(b).truce[i] = truce;
		realm(a).trade[j] = realm(b).trade[i] = trade;
	}

	static void feel(Faction a, Faction b, int to) {
		if (off() != null) return;
		int k = Math.max(-100, Math.min(100, to));
		realm(a).feeling[b.ordinal()] = realm(b).feeling[a.ordinal()] = k;
	}

	/** The Watcher does it itself, news and all; afterwards only one thing holds between them. */
	static void make(Faction a, Faction b, Kind k) {
		put(a, b, k == Kind.BETRAYAL && realm(a).ally[b.ordinal()], 0, 0);
		var s = War.get().server.getCommandSource().withSilent();
		War.get().server.getCommandManager().parseAndExecute(s, "campaign pact " + a.id + " " + b.id + " " + k.name().toLowerCase(java.util.Locale.ROOT));
		int n = feeling(a, b);
		feel(a, b, switch (k) { // or they would break it again the next morning
			case ALLIANCE -> Math.max(n, 65);
			case TRADE -> Math.max(n, 35);
			case TRUCE -> Math.max(n, 5);
			case WAR -> Math.min(n, -45);
			case BETRAYAL -> Math.min(n, -85);
		});
		if (held(a, b)) Relations.data().held.put(key(a, b), now(a, b));
		Relations.changed();
	}

	static void hold(Faction a, Faction b, boolean yes) {
		if (yes) Relations.data().held.put(key(a, b), now(a, b));
		else Relations.data().held.remove(key(a, b));
		Relations.changed();
	}

	/** Every few seconds: what an admin wants to stay that way does. */
	static void keep() {
		if (War.get() == null || off() != null) return;
		for (var e : Relations.data().held.entrySet()) {
			String[] w = e.getKey().split(" ");
			Faction a = Faction.byId(w[0]), b = w.length < 2 ? null : Faction.byId(w[1]);
			if (a == null || b == null) continue;
			long far = Campaign.get().save.clock + 3600;
			switch (e.getValue()) {
				case "Alliance" -> put(a, b, true, 0, 0);
				case "Trade" -> put(a, b, false, 0, far);
				case "Truce" -> put(a, b, false, far, 0);
				default -> put(a, b, false, 0, 0);
			}
		}
	}
}
