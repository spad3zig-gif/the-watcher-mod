package com.doctornowhere.campaign;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The few out of thousands whose names people know: whoever has been through more than most, and whoever has stood next to
 * a player and lived. They are still ordinary soldiers in an ordinary squad, and can be killed like one.
 */
public final class Veterans {
	private static final int MOST = 160;

	/** One of them, dead or alive. */
	public static final class Known {
		public int id, faction, battles, kills, hurt;
		public String name = "", nick = "", army = "", last = "";
		public long since, died = -1;
		/** Players he has fought beside, by uuid, and how often. */
		public Map<String, Integer> beside = new HashMap<>();

		public String title() {
			return name + (nick.isEmpty() ? "" : " " + nick);
		}
	}

	private final Campaign c;
	private final Map<Integer, Known> alive = new HashMap<>();
	private final Map<String, Long> greeted = new HashMap<>();
	/** How often somebody has said hello to somebody. */
	public int hellos;

	Veterans(Campaign c) {
		this.c = c;
		for (Known k : c.save.known) if (k.died < 0) alive.put(k.id, k);
	}

	public Known of(int trooper) {
		return alive.get(trooper);
	}

	private Known meet(long t, Army a) {
		Known k = alive.get(Trooper.id(t));
		if (k != null) return k;
		k = new Known();
		k.id = Trooper.id(t);
		k.faction = a.faction;
		k.name = Trooper.name(t);
		k.since = c.war.day();
		alive.put(k.id, k);
		c.save.known.add(k);
		if (c.save.known.size() > MOST) { // whoever has been dead the longest is forgotten first, and then whoever has done the least
			Known out = c.save.known.stream().filter(o -> o.died >= 0).min(Comparator.comparingLong(o -> o.died)).orElseGet(() -> c.save.known.stream().min(Comparator.comparingInt(o -> o.battles * 2 + o.beside.size() * 6)).get());
			c.save.known.remove(out);
			if (out.died < 0) alive.remove(out.id);
		}
		return k;
	}

	private static String nick(Known k) {
		return k.hurt >= 3 ? "the Lucky" : k.kills >= 8 ? "Dead-Eye" : k.battles >= 8 ? "the Old Hand" : k.battles >= 4 && k.hurt == 0 ? "the Untouched" : k.nick;
	}

	/** A battle is over, and these are the ones who walked away from it. */
	void after(Engagement e, boolean firstWon) {
		for (boolean first : new boolean[]{true, false}) for (int id : e.side(first).armies) {
			Army a = c.army(id);
			if (a == null || a.garrison || a.carriers) continue;
			// the two who have seen the most
			long[] best = new long[2];
			for (Squad q : a.squads) for (int i = 0; i < q.size(); i++) {
				long t = q.men.get(i);
				if (Trooper.rank(t) < 3 || Trooper.rank(t) > 3 && Trooper.role(t) == 6) continue;
				if (Trooper.xp(t) > Trooper.xp(best[0])) {
					best[1] = best[0];
					best[0] = t;
				} else if (Trooper.xp(t) > Trooper.xp(best[1])) best[1] = t;
			}
			for (long t : best) if (t != 0) meet(t, a);
			// and whoever was standing next to a player
			for (ServerPlayerEntity p : c.world.getPlayers()) {
				if (p.isSpectator() || Math.hypot(p.getX() - e.x, p.getZ() - e.z) > 130 || !Faction.at(a.faction).id.equals(c.war.person(p).faction)) continue;
				List<SoldierEntity> near = new ArrayList<>(c.world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(45), s -> s.isAlive() && s.army == a.id && s.stance() != SoldierEntity.DOWN));
				near.sort(Comparator.comparingDouble(s -> s.squaredDistanceTo(p)));
				int n = 0;
				for (SoldierEntity s : near) {
					Squad q = n < 3 ? a.with(s.trooper) : null;
					if (q == null) continue;
					Known k = meet(q.men.get(q.men.find(s.trooper)), a);
					k.beside.merge(p.getUuidAsString(), 1, Integer::sum);
					n++;
				}
				if (n > 0) {
					StringBuilder b = new StringBuilder();
					for (Known k : alive.values()) if (k.beside.containsKey(p.getUuidAsString()) && a.with(k.id) != null && k.last.isEmpty()) b.append(b.isEmpty() ? "" : ", ").append(k.name);
					if (!b.isEmpty()) p.sendMessage(Text.literal(b + (b.indexOf(",") > 0 ? " were" : " was") + " next to you in that, and will not forget it.").formatted(Formatting.GRAY), false);
				}
			}
			for (Squad q : a.squads) for (int i = 0; i < q.size(); i++) {
				Known k = alive.get(Trooper.id(q.men.get(i)));
				if (k == null) continue;
				k.battles++;
				if (Trooper.wound(q.men.get(i)) > 0) k.hurt++;
				k.army = a.name;
				k.last = e.name;
				k.nick = nick(k);
			}
		}
	}

	void killed(int trooper) {
		Known k = alive.get(trooper);
		if (k == null) return;
		k.kills++;
		k.nick = nick(k);
	}

	/** One of them is not coming back. */
	void fell(long t, String where) {
		Known k = alive.remove(Trooper.id(t));
		if (k == null) return;
		k.died = c.war.day();
		k.last = where;
		if (k.battles > 3 || !k.beside.isEmpty()) c.record("person", k.title() + " of " + War.title(Faction.at(k.faction)) + " was killed at " + where + " after " + k.battles + (k.battles == 1 ? " battle." : " battles."));
		k.beside.forEach((id, n) -> {
			ServerPlayerEntity p = c.war.server.getPlayerManager().getPlayer(UUID.fromString(id));
			if (p != null) p.sendMessage(Text.literal(k.title() + " is dead. You had fought " + (n == 1 ? "a battle" : n + " battles") + " together.").formatted(Formatting.DARK_RED), false);
		});
	}

	/** Once a second: people on the ground who know somebody. */
	void second() {
		if (alive.isEmpty() || c.save.clock % 3 != 0) return;
		for (ServerPlayerEntity p : c.world.getPlayers()) {
			if (p.isSpectator()) continue;
			for (SoldierEntity s : c.world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(7), s -> s.isAlive() && s.army >= 0 && s.getTarget() == null && s.stance() != SoldierEntity.DOWN)) {
				Known k = alive.get(s.trooper);
				if (k == null || !k.beside.containsKey(p.getUuidAsString()) || s.hates(p)) continue;
				String key = p.getUuidAsString() + k.id;
				if (greeted.getOrDefault(key, -100000L) + 900 > c.save.clock) continue;
				greeted.put(key, c.save.clock);
				hellos++;
				s.getLookControl().lookAt(p);
				if (s.getRandom().nextBoolean()) s.stance(SoldierEntity.SALUTE);
				s.say("known", 1F);
				int n = k.beside.get(p.getUuidAsString());
				p.sendMessage(Text.literal(k.title() + " knows you: " + (n == 1 ? "you were at " + k.last + " together." : "you have fought " + n + " battles together, the last at " + k.last + ".")).formatted(Formatting.GRAY, Formatting.ITALIC), false);
				return;
			}
		}
	}

	/** Who this player could have heard of, for the war room. */
	JsonArray list(int faction, String player) {
		JsonArray out = new JsonArray();
		for (Army a : c.save.armies) if (a.faction == faction && a.fights() && out.size() < 5) {
			Officer o = c.officer(a.commander);
			if (o == null) continue;
			JsonObject k = new JsonObject();
			k.addProperty("name", o.name);
			k.addProperty("what", "leads the " + a.name + ", " + o.known() + ". " + o.battles + (o.battles == 1 ? " battle, " : " battles, ") + o.wins + " won");
			k.addProperty("dead", false);
			out.add(k);
		}
		List<Known> l = new ArrayList<>();
		for (Known k : c.save.known) if (k.faction == faction || k.beside.containsKey(player)) l.add(k);
		l.sort(Comparator.comparingInt((Known k) -> -(k.beside.getOrDefault(player, 0) * 20 + k.battles * 2 + k.kills + (k.died >= 0 ? -6 : 0))));
		for (Known k : l) {
			if (out.size() >= 13) break;
			JsonObject j = new JsonObject();
			j.addProperty("name", k.title());
			int n = k.beside.getOrDefault(player, 0);
			j.addProperty("what", (n > 0 ? n == 1 ? "was beside you once, " : "was beside you " + n + " times, " : "") + k.battles + (k.battles == 1 ? " battle" : " battles") + (k.kills > 0 ? ", " + k.kills + " killed" : "") + (k.hurt > 0 ? ", wounded " + (k.hurt == 1 ? "once" : k.hurt + " times") : "") + (k.died >= 0 ? ". Fell at " + k.last + " on day " + (k.died + 1) : ". " + k.army));
			j.addProperty("dead", k.died >= 0);
			out.add(j);
		}
		return out;
	}
}
