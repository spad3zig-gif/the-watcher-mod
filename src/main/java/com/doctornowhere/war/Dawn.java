package com.doctornowhere.war;

import com.doctornowhere.network.Net;
import com.doctornowhere.war.WarMap.Site;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.network.ServerPlayerEntity;

/** The war map, as one player knows it, and the few seconds of it everybody sees at sunrise. */
public final class Dawn {
	private Dawn() {}

	public static JsonObject map(War war, ServerPlayerEntity p, boolean morning) {
		WarSave.Person w = war.person(p);
		JsonObject o = new JsonObject();
		o.addProperty("x", (int) p.getX());
		o.addProperty("z", (int) p.getZ());
		o.addProperty("yaw", (int) p.getYaw());
		o.addProperty("half", WarMap.HALF);
		o.addProperty("cell", WarMap.CELL);
		o.addProperty("side", WarMap.SIDE);
		o.addProperty("day", war.day() + 1);
		o.addProperty("pointAt", w.pointAt);
		o.addProperty("mine", w.faction == null ? "" : w.faction);
		if (w.markAngle >= 0) {
			double hx = p.getX(), hz = p.getZ();
			var homes = com.doctornowhere.event.HorrorDirector.get().data(p).homes;
			if (!homes.isEmpty()) {
				hx = homes.get(0).x;
				hz = homes.get(0).z;
			}
			o.addProperty("mx", (int) (hx + Math.cos(w.markAngle) * w.markDistance));
			o.addProperty("mz", (int) (hz + Math.sin(w.markAngle) * w.markDistance));
		}
		if (w.walked != null) {
			java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(w.walked.length * 8);
			for (long l : w.walked) b.putLong(l);
			o.addProperty("walked", java.util.Base64.getEncoder().encodeToString(b.array()));
		}
		JsonArray ruins = new JsonArray();
		for (String k : w.scenes) if (k.startsWith("ruin ")) {
			String[] q = k.split(" ");
			JsonArray a = new JsonArray();
			a.add(Integer.parseInt(q[1]));
			a.add(Integer.parseInt(q[2]));
			ruins.add(a);
		}
		o.add("ruins", ruins);
		JsonArray sides = new JsonArray();
		for (Faction f : Faction.EVERY) {
			JsonObject s = new JsonObject();
			s.addProperty("name", War.title(f));
			s.addProperty("color", War.color(f));
			sides.add(s);
		}
		o.add("sides", sides);
		JsonArray towns = new JsonArray();
		int lies = p.getRandom().nextInt(6);
		for (Site s : war.map.sites) {
			boolean seen = w.seen.contains(s.id()), heard = w.heard.contains(s.id());
			if (!seen && !heard) continue;
			JsonObject t = new JsonObject();
			t.addProperty("id", s.id());
			t.addProperty("x", s.x());
			t.addProperty("z", s.z());
			t.addProperty("size", s.size().ordinal());
			t.addProperty("name", s.name());
			t.addProperty("seen", seen);
			int now = war.town(s).overrun ? -2 : war.town(s).owner;
			t.addProperty("owner", now);
			if (morning) t.addProperty("was", war.save.yesterday.getOrDefault(s.id(), now));
			t.addProperty("battle", war.battles.containsKey(s.id()));
			towns.add(t);
		}
		if (lies == 0 && w.sanity < 50) { // a town that is not there
			JsonObject t = new JsonObject();
			t.addProperty("id", -5);
			t.addProperty("x", (int) p.getX() + 300);
			t.addProperty("z", (int) p.getZ() - 420);
			t.addProperty("size", 1);
			t.addProperty("name", "Home");
			t.addProperty("seen", false);
			t.addProperty("owner", -2);
			towns.add(t);
		}
		o.add("towns", towns);
		JsonArray roads = new JsonArray();
		for (WarMap.Road r : war.map.roads) if ((w.seen.contains(r.a().id()) || w.heard.contains(r.a().id())) && (w.seen.contains(r.b().id()) || w.heard.contains(r.b().id()))) {
			JsonArray line = new JsonArray();
			for (int i = 0; i <= 14; i++) {
				double[] q = r.at(i / 14.0);
				line.add((int) q[0]);
				line.add((int) q[1]);
			}
			line.add(war.map.main(r) ? 1 : 0);
			roads.add(line);
		}
		o.add("roads", roads);
		com.doctornowhere.story.Ending.map(war, p, o);
		o.add("sea", com.doctornowhere.sea.Sea.map(war, x -> w.seen.contains(x.id()) || w.heard.contains(x.id())));
		o.add("rails", com.doctornowhere.rail.Rails.map(war, x -> w.seen.contains(x.id()) || w.heard.contains(x.id())));
		JsonArray nests = new JsonArray();
		for (WarSave.Nest n : war.save.nests) if (n.alive && n.stage > 1 && near(war, w, n.x, n.z)) {
			JsonArray a = new JsonArray();
			a.add(n.x);
			a.add(n.z);
			a.add(n.stage);
			nests.add(a);
		}
		o.add("nests", nests);
		if (com.doctornowhere.campaign.Campaign.get() != null) com.doctornowhere.util.Guard.run("armies on the map", () -> com.doctornowhere.campaign.Campaign.get().map(p, o));
		return o;
	}

	private static boolean near(War war, WarSave.Person w, double x, double z) {
		Site s = war.map.near(x, z, 500);
		return s != null && w.seen.contains(s.id());
	}

	public static void show(War war) {
		String line = war.save.news.isEmpty() ? "Nothing changed hands in the night." : war.save.news.get(war.save.news.size() - 1);
		for (ServerPlayerEntity p : war.server.getPlayerManager().getPlayerList()) {
			if (!War.overworld(p) || p.isSpectator()) continue;
			if (war.battles.values().stream().anyMatch(b -> b.site.distance(p.getX(), p.getZ()) < b.site.size().radius + 60)) continue;
			JsonObject o = map(war, p, true);
			o.addProperty("news", line);
			Net.data(p, "dawn", o.toString());
		}
	}
}
