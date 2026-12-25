package com.doctornowhere.campaign;

import com.doctornowhere.network.Net;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Everything about the war that one player could know, for the screen under K. */
public final class WarRoom {
	private WarRoom() {}

	public static void open(ServerPlayerEntity p, boolean first) {
		Campaign c = Campaign.get();
		if (c == null) {
			if (first) p.sendMessage(Text.literal("There is no campaign in this world.").formatted(Formatting.GRAY), true);
			return;
		}
		JsonObject o = room(c, p);
		o.addProperty("open", first);
		Net.data(p, "warroom", o.toString());
	}

	private static String name(int f) {
		return War.title(Faction.at(f)).replaceFirst("^The ", "");
	}

	public static JsonObject room(Campaign c, ServerPlayerEntity p) {
		War war = c.war;
		WarSave.Person w = war.person(p);
		boolean all = p.isCreative();
		Faction mine = Faction.byId(String.valueOf(w.faction));
		WarMap.Site here = war.map.nearest(p.getX(), p.getZ());
		Faction f = mine != null ? mine : here == null ? Faction.FREE_CAMPS : war.owner(here);
		JsonObject o = new JsonObject();
		o.addProperty("day", war.day() + 1);
		o.addProperty("member", mine != null);
		o.addProperty("side", War.title(f));
		o.addProperty("color", Campaign.bright(War.color(f)));
		if (mine != null) {
			int rank = Ranks.rank(c, p);
			o.addProperty("rank", Ranks.TITLES[rank]);
			o.addProperty("people", Ranks.people(rank));
			o.addProperty("captain", rank >= Ranks.CAPTAIN);
		}
		o.addProperty("command", c.settings().playerCommand);
		Realm r = c.realm(f.ordinal());
		int towns = 0, men = 0;
		double people = 0;
		for (WarMap.Site s : war.map.sites) if (war.owner(s) == f && !war.town(s).overrun) {
			towns++;
			people += c.city(s.id()).people;
		}
		List<Army> own = new ArrayList<>();
		for (Army a : c.save.armies) if (a.faction == f.ordinal() && a.fights()) {
			men += a.size();
			own.add(a);
		}
		o.addProperty("towns", towns);
		o.addProperty("citizens", (int) people);
		o.addProperty("soldiers", men);
		o.addProperty("won", r.battlesWon);
		o.addProperty("lost", r.battlesLost);
		o.addProperty("money", (int) r.treasury);
		o.addProperty("study", Realm.Tech.values()[Math.floorMod(r.studying, Realm.Tech.values().length)].title);
		if (here != null) {
			City k = c.city(here.id());
			JsonObject t = new JsonObject();
			t.addProperty("name", here.name());
			t.addProperty("kind", k.kind());
			t.addProperty("owner", name(war.town(here).owner));
			t.addProperty("people", (int) k.people);
			t.addProperty("food", (int) (k.food / Math.max(1, k.people)));
			t.addProperty("prosperity", (int) k.prosperity);
			t.addProperty("damage", (int) k.damage);
			t.addProperty("recruits", (int) k.recruits);
			t.addProperty("building", c.growth.about(here));
			if (c.walled(here)) t.addProperty("wall", (int) k.wall);
			t.addProperty("bread", (int) Math.round(100 * Supply.dear(here, true)));
			t.addProperty("goods", (int) Math.round(100 * Supply.dear(here, false)));
			o.add("town", t);
		}
		own.sort(Comparator.comparingDouble(a -> Math.hypot(a.x - p.getX(), a.z - p.getZ())));
		JsonArray armies = new JsonArray();
		if (mine != null || all) for (Army a : own.subList(0, Math.min(8, own.size()))) {
			JsonObject k = new JsonObject();
			WarMap.Site to = war.map.byId(a.target), at = war.map.nearest(a.x, a.z);
			Officer q = c.officer(a.commander);
			k.addProperty("name", a.name);
			k.addProperty("n", a.size());
			k.addProperty("fit", a.fit());
			k.addProperty("morale", (int) a.morale());
			k.addProperty("wheels", a.wheels());
			k.addProperty("supplies", (int) a.supplies);
			k.addProperty("led", q == null ? "nobody" : q.name + ", " + q.known());
			k.addProperty("doing", a.engagement >= 0 && c.fight(a.engagement) != null ? "fighting at " + c.fight(a.engagement).name : a.order == Army.Order.MARCH && to != null ? "marching to " + to.name() : a.order == Army.Order.RETREAT ? "falling back" : a.order == Army.Order.SERVE ? "with their leader" : at == null ? "in camp" : "in camp near " + at.name());
			armies.add(k);
		}
		o.add("armies", armies);
		JsonArray columns = new JsonArray();
		if (mine != null || all) for (Army a : c.save.armies) if (a.cargo != null && a.faction == f.ordinal()) {
			WarMap.Site to = war.map.byId(a.target);
			Army who = c.army(a.feeds);
			columns.add((a.cargo.equals(Supply.ARMY) ? "Bread and rounds" : a.cargo.equals(Supply.FOOD) ? "Food" : "Goods to sell") + " for " + (who != null ? "the " + who.name : to == null ? "somebody" : to.name()) + ", " + a.fit() + " guards" + (a.engagement >= 0 ? ", under attack" : a.length > 0 ? ", " + (int) Math.min(99, 100 * a.travelled / a.length) + "% of the way" : ""));
		}
		o.add("columns", columns);
		CampaignSave.Own own2 = PlayerFactions.of(c, p);
		if (own2 != null) {
			o.addProperty("leads", PlayerFactions.leads(own2, p));
			if (own2.base) o.addProperty("base", "Your base: " + own2.folk + " people waiting, food for " + (int) (own2.food / Math.max(1, own2.folk * 0.06) / 30) + " days.");
		}
		JsonArray fights = new JsonArray();
		List<Engagement> known = new ArrayList<>();
		for (Engagement e : c.save.fights) {
			if (e.over) continue;
			WarMap.Site s = war.map.nearest(e.x, e.z);
			if (all || mine != null && (e.a.faction == mine.ordinal() || e.b.faction == mine.ordinal()) || s != null && w.seen.contains(s.id())) known.add(e);
		}
		known.sort(Comparator.comparingDouble(e -> Math.hypot(e.x - p.getX(), e.z - p.getZ())));
		for (Engagement e : known.subList(0, Math.min(5, known.size()))) {
			JsonObject k = new JsonObject();
			k.addProperty("name", e.name);
			k.addProperty("far", (int) Math.hypot(e.x - p.getX(), e.z - p.getZ()));
			k.addProperty("time", e.steps * 2 / 60);
			if (e.site >= 0 && c.walled(war.map.byId(e.site))) k.addProperty("about", e.wall > 0 ? "The wall stands at " + (int) Math.ceil(e.wall) + "%." : "The wall is open.");
			else if (e.land != null && e.site < 0) k.addProperty("about", "On " + e.land.words() + ".");
			for (boolean first : new boolean[]{true, false}) {
				Engagement.Side s = e.side(first);
				JsonObject t = new JsonObject();
				t.addProperty("name", name(s.faction));
				t.addProperty("color", Campaign.bright(War.color(Faction.at(s.faction))));
				t.addProperty("n", e.count(c, first));
				t.addProperty("dead", s.dead);
				t.addProperty("wheels", e.vehicles(c, first));
				t.addProperty("morale", (int) s.morale);
				t.addProperty("form", s.formation.title);
				t.addProperty("does", s.tactic != null ? s.tactic.title.toLowerCase(java.util.Locale.ROOT) : s.action.brief);
				k.add(first ? "a" : "b", t);
			}
			fights.add(k);
		}
		o.add("battles", fights);
		JsonArray talks = new JsonArray();
		for (Faction g : Faction.EVERY) {
			if (g == f || g.players() && PlayerFactions.by(c, g) == null) continue;
			int i = g.ordinal();
			JsonObject k = new JsonObject();
			k.addProperty("name", name(i));
			k.addProperty("color", Campaign.bright(War.color(g)));
			k.addProperty("state", war.save.sides[i].returns >= 0 ? "gone" : r.ally[i] ? "allies" : r.trade[i] > c.save.clock ? "trade" : r.truce[i] > c.save.clock ? "truce" : "war");
			k.addProperty("feeling", r.feeling[i]);
			talks.add(k);
		}
		o.add("treaties", talks);
		JsonArray past = new JsonArray();
		List<CampaignSave.Event> h = c.save.history;
		for (int i = h.size() - 1; i >= 0 && past.size() < 14; i--) if (!h.get(i).kind().equals("march") && !h.get(i).kind().equals("building") && !h.get(i).kind().equals("plan")) {
			JsonObject k = new JsonObject();
			k.addProperty("day", h.get(i).day() + 1);
			k.addProperty("text", h.get(i).text());
			past.add(k);
		}
		o.add("past", past);
		if (mine != null || all) o.add("plans", Plans.list(c, f.id));
		o.add("known", mine != null || all ? c.people.list(f.ordinal(), p.getUuidAsString()) : new JsonArray());
		Army with = ArmyCommand.with(c, p);
		if (with != null) o.addProperty("with", with.fit());
		boolean close = false;
		for (Engagement e : c.save.fights) if (mine != null && !e.over && (e.a.faction == mine.ordinal() || e.b.faction == mine.ordinal()) && Math.hypot(e.x - p.getX(), e.z - p.getZ()) < 220) close = true;
		o.addProperty("near", close);
		return o;
	}
}
