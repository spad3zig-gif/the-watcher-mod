package com.doctornowhere.campaign;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.survival.Life;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Bread and rounds, and the road between the ones who have them and the ones who do not. A supply column is a very small
 * army that would rather not meet anybody: it goes by the same roads, shows on the same map, and is lost in the same way.
 */
public final class Supply {
	/** What it is carrying: for an army, for a hungry town, or to sell. */
	public static final String ARMY = "supplies", FOOD = "food", GOODS = "goods";

	private Supply() {}

	private static boolean on(Campaign c) {
		return c.settings().supplyLines;
	}

	static int columns(Campaign c, int faction) {
		int n = 0;
		for (Army a : c.save.armies) if (a.cargo != null && a.faction == faction) n++;
		return n;
	}

	/** One side's turn to look at who is short of what. */
	public static void turn(Campaign c, Faction f, List<WarMap.Site> mine, Random r) {
		if (!on(c) || columns(c, f.ordinal()) >= 2) return;
		// armies first
		Army hungry = null;
		for (Army a : c.save.armies) if (a.fights() && a.faction == f.ordinal() && a.order != Army.Order.SERVE && a.order != Army.Order.MARCH && a.order != Army.Order.RETREAT && a.supplies < 62 && !away(c, a) && (hungry == null || a.supplies < hungry.supplies)) hungry = a;
		if (hungry != null) {
			WarMap.Site to = c.war.map.nearest(hungry.x, hungry.z), from = null;
			for (WarMap.Site s : mine) if (s != to && !c.besieged(s.id()) && c.city(s.id()).food > c.city(s.id()).people * 1.5 && c.city(s.id()).recruits >= 6 && (from == null || s.distance(hungry.x, hungry.z) < from.distance(hungry.x, hungry.z))) from = s;
			if (from != null && send(c, f, from, to, ARMY, 70, hungry.id, r) != null) return;
		}
		// then whoever has nothing to eat
		for (WarMap.Site s : mine) {
			City k = c.city(s.id());
			if (k.food > k.people * 2.2 || c.besieged(s.id()) || coming(c, s)) continue;
			WarMap.Site from = null;
			for (WarMap.Site n : mine) if (n != s && !c.besieged(n.id()) && c.city(n.id()).food > c.city(n.id()).people * 5 && c.city(n.id()).recruits >= 6 && n.distance(s.x(), s.z()) < 2600 && (from == null || n.distance(s.x(), s.z()) < from.distance(s.x(), s.z()))) from = n;
			if (from == null) continue;
			City b = c.city(from.id());
			double much = Math.min(b.food * 0.3, k.people * 4);
			if (send(c, f, from, s, FOOD, much, -1, r) == null) continue;
			b.food -= much;
			return;
		}
		// and then there is money to be made
		if (r.nextInt(3) > 0) return;
		List<WarMap.Road> roads = new ArrayList<>();
		for (WarMap.Road k : c.war.map.roads) {
			Faction a = c.war.owner(k.a()), b = c.war.owner(k.b());
			if (a != b && (a == f || b == f) && (Campaign.friends(a, b) || c.realm(a.ordinal()).trade[b.ordinal()] > c.save.clock)) roads.add(k);
		}
		if (roads.isEmpty()) return;
		WarMap.Road k = roads.get(r.nextInt(roads.size()));
		WarMap.Site from = c.war.owner(k.a()) == f ? k.a() : k.b(), to = from == k.a() ? k.b() : k.a();
		if (c.besieged(from.id()) || c.besieged(to.id()) || c.city(from.id()).recruits < 6) return;
		send(c, f, from, to, GOODS, 20 + c.city(from.id()).prosperity * 0.4, -1, r);
	}

	private static boolean coming(Campaign c, WarMap.Site s) {
		for (Army a : c.save.armies) if (a.cargo != null && a.target == s.id()) return true;
		return false;
	}

	/** Whether something is already on its way to this army. */
	private static boolean away(Campaign c, Army to) {
		for (Army a : c.save.armies) if (a.cargo != null && a.feeds == to.id) return true;
		WarMap.Site s = c.war.map.near(to.x, to.z, 40);
		return s != null && Campaign.friends(Faction.at(to.faction), c.war.owner(s)) && !c.war.town(s).overrun && !c.besieged(s.id());
	}

	/** @return the column, or null when there is no road that would let it through */
	public static Army send(Campaign c, Faction f, WarMap.Site from, WarMap.Site to, String what, double load, int feeds, Random r) {
		City k = c.city(from.id());
		int guards = 6 + r.nextInt(5);
		Army a = c.column(f, from, (int) Math.min(guards, Math.max(4, k.recruits)));
		a.cargo = what;
		a.load = load;
		a.feeds = feeds;
		if (c.send(a, to, Army.Order.MARCH) != null) {
			c.disband(a);
			return null;
		}
		k.recruits = Math.max(0, k.recruits - a.size());
		return a;
	}

	/** They have got there. */
	static void arrived(Campaign c, Army a) {
		WarMap.Site to = c.war.map.byId(a.target);
		if (to == null) to = c.war.map.nearest(a.x, a.z);
		City k = c.city(to.id());
		Realm r = c.realm(a.faction);
		switch (a.cargo) {
			case ARMY -> {
				Army m = c.army(a.feeds);
				if (m == null || Math.hypot(m.x - a.x, m.z - a.z) > to.size().radius + 160) { // they have moved on: somebody else will eat it
					k.food += a.load * 6;
				} else {
					m.supplies = (float) Math.min(100, m.supplies + a.load);
					for (Squad q : m.squads) q.morale = Math.min(90, q.morale + 5);
					Engagement e = c.fight(m.engagement);
					if (e != null) c.say(e, e.a.armies.contains(m.id) ? e.a : e.b, "Supplies have come through: bread, and rounds.", true);
				}
			}
			case FOOD -> {
				k.food += a.load;
				k.prosperity = Math.min(100, k.prosperity + 3);
			}
			default -> {
				Realm q = c.realm(c.war.town(to).owner);
				r.treasury += a.load * 0.35;
				q.treasury += a.load * 0.2;
				k.materials += a.load * 2;
				k.prosperity = Math.min(100, k.prosperity + 2);
				WarMap.Site home = c.war.map.byId(a.home);
				if (home != null) c.city(home.id()).prosperity = Math.min(100, c.city(home.id()).prosperity + 2);
			}
		}
		pay(c, a, to);
		if (Campaign.friends(Faction.at(a.faction), c.war.owner(to))) k.recruits += a.fit();
		c.disband(a);
	}

	/** Whoever walked beside them all the way. */
	private static void pay(Campaign c, Army a, WarMap.Site to) {
		if (a.escort == null) return;
		ServerPlayerEntity p = c.war.server.getPlayerManager().getPlayer(UUID.fromString(a.escort));
		if (p == null || p.getEntityWorld() != c.world) return;
		if (to.distance(p.getX(), p.getZ()) > to.size().radius + 90) {
			p.sendMessage(Text.literal("The supply column has reached " + to.name() + " without you. Nobody is paying you for that.").formatted(Formatting.GRAY), false);
			return;
		}
		Faction f = Faction.at(a.faction);
		p.getInventory().offerOrDrop(new ItemStack(Items.EMERALD, a.reward));
		c.war.standing(p, f, 10);
		Ranks.merit(c, p, 30);
		p.sendMessage(Text.literal("The column is through, thanks to you. " + a.reward + " emeralds, and " + War.title(f) + " will remember it.").formatted(Formatting.GOLD), false);
	}

	/** Somebody has taken what they were carrying. @param by the army that did, or null */
	static void taken(Campaign c, Army a, Army by) {
		if (a.cargo == null) return;
		String who = War.title(Faction.at(a.faction));
		if (by != null) {
			by.supplies = (float) Math.min(100, by.supplies + 35);
			c.realm(by.faction).treasury += 6;
			c.record("supply", War.title(Faction.at(by.faction)) + " took a supply column from " + who + ".");
		} else c.record("supply", who + " lost a supply column on the road.");
		if (a.escort != null) {
			ServerPlayerEntity p = c.war.server.getPlayerManager().getPlayer(UUID.fromString(a.escort));
			if (p != null) p.sendMessage(Text.literal("The supply column you were with is lost.").formatted(Formatting.RED), false);
		}
	}

	/** The truck is burning, or the last of the people who carried it is dead: whatever they had lies on the road. */
	static void spilled(Campaign c, Army a, Vec3d at, boolean truck) {
		if (a.cargo == null) return;
		taken(c, a, null);
		if (!truck) War.spill(c.world, at);
		a.cargo = null; // the rest of them are only people on a road now, and go home
		a.escort = null;
		a.load = 0;
		if (a.size() == 0) c.disband(a);
		else if (a.engagement < 0) c.release(a); // they sit down beside the road, and are gone when nobody is looking
	}

	// ---------------------------------------------------------------- players

	/** What a town pays over the usual, or under it. 1 is the usual. */
	public static double dear(WarMap.Site s, boolean food) {
		Campaign c = Campaign.get();
		if (c == null || s == null) return 1;
		City k = c.city(s.id());
		double have = food ? k.food / Math.max(60, k.people * 6) : k.materials / Math.max(40, 40 + k.people / 40);
		double v = Math.max(0.75, Math.min(2.4, 1.55 - have * 0.6));
		if (c.besieged(s.id())) v *= 1.5;
		return v * (1.12 - k.prosperity / 500);
	}

	/** What an official would take off somebody's hands: item, how many, and what comes back for it. */
	private record Want(String key, Item item, int n, double worth, boolean food) {}

	private static final Want[] WANTS = {new Want("bread", Items.BREAD, 16, 4, true), new Want("wheat", Items.WHEAT, 32, 3, true), new Want("beef", Items.COOKED_BEEF, 8, 4, true), new Want("potato", Items.BAKED_POTATO, 16, 4, true),
			new Want("iron", Items.IRON_INGOT, 8, 4, false), new Want("scrap", ModItems.SCRAP_METAL, 16, 3, false), new Want("powder", Items.GUNPOWDER, 12, 4, false), new Want("logs", Items.OAK_LOG, 32, 3, false)};

	private static int price(WarMap.Site s, Want w) {
		return Math.max(1, (int) Math.round(w.worth * dear(s, w.food)));
	}

	/** What they are short of, and what they would pay. */
	public static void goods(ServerPlayerEntity p, SoldierEntity s) {
		Campaign c = Campaign.get();
		WarMap.Site t = War.get().map.near(s.getX(), s.getZ(), 40);
		if (c == null || t == null) return;
		City k = c.city(t.id());
		List<String[]> o = new ArrayList<>();
		for (Want w : WANTS) if (Life.count(p, w.item) >= w.n) o.add(new String[]{w.n + " " + w.item.getName().getString().toLowerCase(java.util.Locale.ROOT) + " for " + price(t, w) + " emeralds", "dn act sell " + s.getId() + " " + w.key});
		String text = "\"" + t.name() + " has bread for " + (int) (k.food / Math.max(1, k.people)) + " days" + (k.materials < 40 ? ", and nothing left to build with" : "") + ". " + (dear(t, true) > 1.4 ? "We pay well for anything people can eat.\"" : "We can always use more.\"");
		if (o.isEmpty()) text += " You have nothing on you that they would buy. They take bread, wheat, cooked beef, baked potatoes, iron, scrap metal, gunpowder and oak logs.";
		if (o.size() > 6) o = new ArrayList<>(o.subList(0, 6));
		o.add(new String[]{"Leave", ""});
		Talk.open(p, s, text, o);
	}

	public static boolean sell(ServerPlayerEntity p, SoldierEntity s, String key) {
		Campaign c = Campaign.get();
		WarMap.Site t = War.get().map.near(s.getX(), s.getZ(), 40);
		if (c == null || t == null || s.role() != SoldierEntity.Role.OFFICIAL) return false;
		for (Want w : WANTS) if (w.key.equals(key)) {
			int pay = price(t, w); // before it is there, and not after
			if (Life.count(p, w.item) < w.n || !Life.pay(p, w.item, w.n)) return false;
			City k = c.city(t.id());
			if (w.food) k.food += w.worth * 14 + k.people * 0.05;
			else k.materials += w.worth * 5;
			p.getInventory().offerOrDrop(new ItemStack(Items.EMERALD, pay));
			c.war.standing(p, s.faction(), 2);
			Ranks.merit(c, p, 3);
			goods(p, s);
			return true;
		}
		return false;
	}

	/** Somebody with a gun, to walk beside the next column that leaves. @return what is wrong, or null */
	public static String escort(ServerPlayerEntity p, SoldierEntity s) {
		Campaign c = Campaign.get();
		if (c == null || !on(c)) return "Nothing is leaving today.";
		WarMap.Site from = c.war.map.near(s.getX(), s.getZ(), 40);
		if (from == null || c.besieged(from.id())) return "Nothing leaves while the town is under attack.";
		for (Army a : c.save.armies) if (a.cargo != null && p.getUuidAsString().equals(a.escort)) return "You have a column to look after already.";
		Faction f = c.war.owner(from);
		WarMap.Site to = null;
		for (WarMap.Site n : c.war.map.neighbors(from)) if (!c.war.town(n).overrun && !c.besieged(n.id()) && Campaign.peace(f, c.war.owner(n)) && !c.war.hostile(p, c.war.owner(n)) && (to == null || c.city(n.id()).food / c.city(n.id()).people < c.city(to.id()).food / c.city(to.id()).people)) to = n;
		if (to == null) return "\"There is nobody left on this road who would let a truck of ours through.\"";
		Army a = send(c, f, from, to, FOOD, Math.max(60, c.city(from.id()).food * 0.1), -1, c.random());
		if (a == null) return "The road there is closed.";
		a.escort = p.getUuidAsString();
		a.reward = Math.min(40, 7 + (int) (from.distance(to.x(), to.z()) / 130));
		a.trouble = c.random().nextInt(100) < 55 ? 0.3 + c.random().nextDouble() * 0.45 : 0;
		p.sendMessage(Text.literal("A supply column is leaving for " + to.name() + ". Stay within sight of it until it is there: " + a.reward + " emeralds.").formatted(Formatting.GOLD), false);
		var w = c.war.person(p);
		w.heard.add(to.id());
		w.pointAt = to.id();
		com.doctornowhere.network.Net.data(p, "point", "{\"x\":" + to.x() + ",\"z\":" + to.z() + ",\"name\":" + Talk.quote(to.name()) + "}");
		return null;
	}

	/** Once a second for a column somebody is walking beside: people who have heard about it. */
	static void ambush(Campaign c, Army a) {
		if (a.trouble <= 0 || a.length <= 0 || a.travelled / a.length < a.trouble || a.seen == null) return;
		a.trouble = 0;
		double[] ahead = c.at(a, a.travelled + 26);
		int y = c.ground(ahead[0], ahead[1]);
		if (y == Integer.MIN_VALUE) return;
		int n = 0;
		for (int i = 0; i < 5; i++) {
			double side = i % 2 == 0 ? 7 + i : -7 - i;
			var spot = Mc.standNear(c.world, new Vec3d(ahead[0] - Math.sin(ahead[2]) * side, y, ahead[1] + Math.cos(ahead[2]) * side), 3F);
			if (spot.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(c.world, spot.get(), Faction.ALL[c.world.getRandom().nextInt(15)], SoldierEntity.Role.DESERTER, -1);
			if (e == null) continue;
			e.attacker = true;
			for (Detachment.Body b : a.seen.bodies) for (SoldierEntity g : b.men.values()) if (e.getTarget() == null) {
				e.setTarget(g);
				g.setTarget(e);
			}
			Roads.later(20 * 180, e::discard);
			n++;
		}
		if (n > 0) for (ServerPlayerEntity p : c.world.getPlayers()) if (Math.hypot(p.getX() - a.x, p.getZ() - a.z) < 100) p.sendMessage(Text.literal("\"Road is blocked! Everybody down!\"").formatted(Formatting.RED, Formatting.ITALIC), false);
	}
}
