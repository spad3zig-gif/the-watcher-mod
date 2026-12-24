package com.doctornowhere.campaign;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * What sides say to each other when they are not shooting. Everybody starts out at war. From there it goes by what they
 * have done to one another, who else is coming for them, and what they are like: truces first, then trade, then an
 * alliance, and sometimes a knife in the back.
 */
public final class Diplomacy {
	/** Seconds of the campaign's own clock. */
	private static final int TRUCE = 60 * 35, TRADE = 60 * 60;
	private final Campaign c;

	Diplomacy(Campaign c) {
		this.c = c;
	}

	/** Those nobody can make a promise to for long. */
	private static boolean wicked(Faction f) {
		return switch (f.attitude) {
			case HUNT, KIDNAP -> true;
			default -> false;
		};
	}

	/** How two sides feel about each other when nothing has happened for a long time. */
	private static int nature(Faction a, Faction b) {
		int k = War.rivals(a, b) ? -34 : 14;
		if (a.hostileToStrangers() || b.hostileToStrangers()) k -= 14;
		if (wicked(a) || wicked(b)) k -= 26;
		return k + Math.floorMod(a.ordinal() * 13 + b.ordinal() * 13, 17) - 8;
	}

	private void feel(int a, int b, int by) {
		Realm r = c.realm(a), q = c.realm(b);
		r.feeling[b] = Math.max(-100, Math.min(100, r.feeling[b] + by));
		q.feeling[a] = Math.max(-100, Math.min(100, q.feeling[a] + by));
	}

	void fought(int a, int b, int dead) {
		feel(a, b, -Math.min(14, 2 + dead / 12));
		for (int h = 0; h < Faction.ALL.length; h++) if (h != a && h != b) { // whoever fights the same enemy is not so bad
			if (c.realm(h).feeling[b] < -45 && c.realm(h).feeling[a] < 60) feel(h, a, 1);
			if (c.realm(h).feeling[a] < -45 && c.realm(h).feeling[b] < 60) feel(h, b, 1);
		}
	}

	/** Everybody they share a road with. */
	private Set<Integer> beside(Faction f) {
		Set<Integer> out = new HashSet<>();
		for (WarMap.Road r : c.war.map.roads) {
			Faction a = c.war.owner(r.a()), b = c.war.owner(r.b());
			if (a == b) continue;
			if (a == f) out.add(b.ordinal());
			if (b == f) out.add(a.ordinal());
		}
		return out;
	}

	double strength(Faction f) {
		double n = 0;
		for (Army a : c.save.armies) if (a.faction == f.ordinal() && a.fights()) n += a.fit() + a.tanks * 9 + a.trucks * 4;
		for (WarMap.Site s : c.war.map.sites) if (c.war.owner(s) == f && !c.war.town(s).overrun) n += 14 + s.size().ordinal() * 26;
		return n + 1;
	}

	private int allies(int f) {
		int n = 0;
		for (int g = 0; g < Faction.EVERY.length; g++) if (g != f && c.realm(f).ally[g]) n++;
		return n;
	}

	private boolean fighting(int a, int b) {
		for (Engagement e : c.save.fights) if (!e.over && (e.a.faction == a && e.b.faction == b || e.a.faction == b && e.b.faction == a)) return true;
		for (com.doctornowhere.war.Battle o : c.war.battles.values()) if (o.attacker.ordinal() == a && c.war.owner(o.site).ordinal() == b || o.attacker.ordinal() == b && c.war.owner(o.site).ordinal() == a) return true; // nobody signs anything in the middle of it
		return false;
	}

	/** One side's turn to look around it. */
	void turn(Faction f, Random r) {
		double keen = c.settings().diplomacy;
		if (keen <= 0 || f.players()) return;
		int me = f.ordinal();
		Realm mine = c.realm(me);
		long now = c.save.clock;
		List<Integer> near = new ArrayList<>(beside(f));
		for (int g = 0; g < Faction.ALL.length; g++) {
			if (g == me) continue;
			int aim = nature(f, Faction.at(g)), at = mine.feeling[g];
			if (mine.ally[g]) aim += 45;
			else if (mine.trade[g] > now) aim += 30;
			else if (mine.truce[g] > now) aim += 15;
			if (at != aim && r.nextInt(3) > 0) feel(me, g, at < aim ? Math.min(3, aim - at) : -1);
			if (mine.trade[g] > now) { // both of them get something out of it
				mine.treasury += 1.5;
				c.realm(g).treasury += 1.5;
			}
		}
		if (near.isEmpty() || r.nextDouble() > 0.55 * keen) return;
		int g = near.get(r.nextInt(near.size()));
		Faction them = Faction.at(g);
		if (them.players() || c.war.save.sides[g].returns >= 0) return;
		Realm theirs = c.realm(g);
		double odds = strength(f) / strength(them);
		int like = mine.feeling[g];
		boolean ally = mine.ally[g], trade = mine.trade[g] > now, truce = mine.truce[g] > now;
		// the ones who were never going to keep it
		if ((ally || trade || truce) && r.nextDouble() < (wicked(f) ? 0.16 : f.hostileToStrangers() ? 0.05 : 0.012) * (odds > 1.8 ? 2.5 : 1) * (like > 40 ? 0.3 : 1)) {
			end(f, them, true);
			return;
		}
		if (ally) {
			if (like < 5) end(f, them, false);
			return;
		}
		if (fighting(me, g)) return;
		if (trade || truce) {
			boolean soon = Math.max(mine.trade[g], mine.truce[g]) - now < 60 * 8;
			if (like > 38 && !wicked(f) && !wicked(them) && allies(me) < 2 && allies(g) < 2 && common(me, g) && r.nextInt(3) == 0) alliance(f, them);
			else if (!trade && like > 8 && !wicked(f) && !wicked(them) && r.nextInt(2) == 0) trade(f, them);
			else if (soon && like > -12) truce(f, them, true);
			return;
		}
		// at war: is it worth it?
		boolean tired = mine.battlesLost - mine.tired > 2 || theirs.battlesLost - theirs.tired > 2, even = odds > 0.5 && odds < 2, busy = near.size() > 3;
		double want = (like + 30) / 90.0 + (tired ? 0.3 : 0) + (even ? 0.1 : -0.15) + (busy ? 0.12 : 0) - (wicked(f) || wicked(them) ? 0.35 : 0);
		if (r.nextDouble() < want * 0.5) truce(f, them, false);
	}

	/** Whether there is somebody both of them would rather see gone. */
	private boolean common(int a, int b) {
		for (int h = 0; h < Faction.ALL.length; h++) if (h != a && h != b && c.realm(a).feeling[h] < -30 && c.realm(b).feeling[h] < -30) return true;
		return false;
	}

	// ---------------------------------------------------------------- what they agree on

	void truce(Faction a, Faction b, boolean again) {
		long until = c.save.clock + TRUCE;
		c.realm(a.ordinal()).truce[b.ordinal()] = c.realm(b.ordinal()).truce[a.ordinal()] = until;
		feel(a.ordinal(), b.ordinal(), 6);
		c.realm(a.ordinal()).tired = c.realm(a.ordinal()).battlesLost;
		c.realm(b.ordinal()).tired = c.realm(b.ordinal()).battlesLost;
		recall(a, b);
		tell(a, b, "truce", again ? War.title(a) + " and " + War.title(b) + " have made their truce longer." : War.title(a) + " and " + War.title(b) + " have stopped shooting at each other, for now.", false);
	}

	void trade(Faction a, Faction b) {
		long until = c.save.clock + TRADE;
		c.realm(a.ordinal()).trade[b.ordinal()] = c.realm(b.ordinal()).trade[a.ordinal()] = until;
		feel(a.ordinal(), b.ordinal(), 8);
		recall(a, b);
		tell(a, b, "trade", "The road between " + War.title(a) + " and " + War.title(b) + " is open: they are trading.", false);
	}

	void alliance(Faction a, Faction b) {
		c.realm(a.ordinal()).ally[b.ordinal()] = c.realm(b.ordinal()).ally[a.ordinal()] = true;
		feel(a.ordinal(), b.ordinal(), 15);
		recall(a, b);
		tell(a, b, "treaty", War.title(a) + " and " + War.title(b) + " are allies. They will fight for each other.", true);
	}

	/** @param stab without a word of warning */
	void end(Faction a, Faction b, boolean stab) {
		Realm r = c.realm(a.ordinal()), q = c.realm(b.ordinal());
		boolean was = r.ally[b.ordinal()];
		r.ally[b.ordinal()] = q.ally[a.ordinal()] = false;
		r.truce[b.ordinal()] = q.truce[a.ordinal()] = r.trade[b.ordinal()] = q.trade[a.ordinal()] = 0;
		feel(a.ordinal(), b.ordinal(), stab ? -48 : -14);
		if (stab) for (int h = 0; h < Faction.ALL.length; h++) if (h != a.ordinal() && h != b.ordinal()) feel(h, a.ordinal(), -8); // everybody hears about it
		tell(a, b, stab ? "betrayal" : "treaty", stab ? War.title(a) + (was ? " have turned on their allies, " : " have broken their word to ") + War.title(b) + "." : War.title(a) + " and " + War.title(b) + " are not allies any more.", true);
	}

	/** Whoever was on the way to fight them turns round. */
	private void recall(Faction a, Faction b) {
		for (Army m : c.save.armies) {
			if (m.garrison || m.engagement >= 0 || m.order != Army.Order.MARCH || m.faction != a.ordinal() && m.faction != b.ordinal()) continue;
			WarMap.Site to = c.war.map.byId(m.target);
			if (to != null && c.war.owner(to).ordinal() == (m.faction == a.ordinal() ? b : a).ordinal()) c.release(m);
		}
	}

	private void tell(Faction a, Faction b, String kind, String text, boolean big) {
		c.record(kind, text);
		if (big) c.war.news(text);
		String how = c.settings().announcements;
		if (how.equals("off")) return;
		for (ServerPlayerEntity p : c.world.getPlayers()) {
			String mine = c.war.person(p).faction;
			if (a.id.equals(mine) || b.id.equals(mine) || big && how.equals("all")) p.sendMessage(Text.literal(text).formatted(big ? Formatting.GOLD : Formatting.GRAY), false);
		}
	}

	/** Who stands how with this side, in words. */
	String about(Faction f) {
		StringBuilder ally = new StringBuilder(), trade = new StringBuilder(), truce = new StringBuilder(), hate = new StringBuilder();
		Realm r = c.realm(f.ordinal());
		for (Faction g : Faction.EVERY) {
			if (g == f || g.players() && PlayerFactions.by(c, g) == null) continue;
			String n = War.title(g).replaceFirst("^The ", "");
			int i = g.ordinal();
			if (r.ally[i]) ally.append(ally.isEmpty() ? "" : ", ").append(n);
			else if (r.trade[i] > c.save.clock) trade.append(trade.isEmpty() ? "" : ", ").append(n);
			else if (r.truce[i] > c.save.clock) truce.append(truce.isEmpty() ? "" : ", ").append(n);
			else if (r.feeling[i] < -60) hate.append(hate.isEmpty() ? "" : ", ").append(n);
		}
		return (ally.isEmpty() ? "No allies" : "Allies: " + ally) + (trade.isEmpty() ? "" : ". Trading with " + trade) + (truce.isEmpty() ? "" : ". A truce with " + truce) + (hate.isEmpty() ? "" : ". They hate " + hate) + ".";
	}
}
