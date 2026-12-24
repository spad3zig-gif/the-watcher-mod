package com.doctornowhere.war;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.Voices;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Life;
import com.doctornowhere.util.Mc;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** Conversations: a face, a few lines, and a short list of things to say back. */
public final class Talk {
	private Talk() {}

	public static String quote(String s) {
		return new JsonPrimitive(s).toString();
	}

	/** @param voice 0 for a man, 1 for a woman */
	public static void line(ServerPlayerEntity p, Faction f, String cat, int voice, Vec3d at, float volume) {
		String key = Voices.next("people_" + f.look().id + "." + cat, voice == 0 ? "m" : "f", p.getRandom());
		if (key != null) Voices.play(p, key, at, volume);
	}

	/** What somebody would really say just now, given the sky, the town and who is standing there, or null for something ordinary. */
	public static String now(SoldierEntity s, ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || s.getEntityWorld() != war.world || s.getRandom().nextInt(100) > 62) return null;
		java.util.ArrayList<String> l = new java.util.ArrayList<>();
		if (war.world.isSkyVisible(s.getBlockPos().up())) {
			String sky = Sky.now(war);
			if (sky.equals("snow") || war.winter()) l.add("cold");
			else if (!sky.equals("clear")) l.add(sky);
			if (Sky.open(war)) {
				l.add("moon");
				l.add("moon");
			}
		}
		WarMap.Site at = war.map.byId(s.site);
		if (at != null && war.day() - war.town(at).fought <= 1 && !war.battles.containsKey(at.id())) l.add("after");
		if (p != null) {
			WarSave.Person w = war.person(p);
			if (w.bleeding) {
				l.add("bleeding");
				l.add("bleeding");
			}
			if (w.sanity < 40) l.add("mad");
			if (s.faction().id.equals(w.faction) || w.standing.getOrDefault(s.faction().id, 0) >= 30) l.add("known");
		} else l.add("idle");
		return l.isEmpty() ? null : l.get(s.getRandom().nextInt(l.size()));
	}

	/** @return how long it takes to say, in ticks */
	public static int say(SoldierEntity s, String cat, float volume) {
		if (!(s.getEntityWorld() instanceof ServerWorld w)) return 0;
		String who = switch (s.role()) {
			case PRISONER -> "prisoner.beg";
			case REFUGEE -> "refugee.line";
			case DESERTER -> "deserter.line";
			case WOUNDED -> "wounded.line";
			case HITCHHIKER -> "hitchhiker.line";
			case FAKE -> s.stance() == SoldierEntity.DOWN ? "wounded.fake" : s.site == -4 ? "prisoner.fake" : "refugee.fake";
			case DOCTOR -> cat.equals("hi") || cat.equals("rumor") ? "doctor.line" : null;
			default -> null;
		};
		String key = who != null ? Voices.next(who, "", s.getRandom()) : Voices.next("people_" + s.faction().look().id + "." + cat, s.look() % 2 == 1 ? "f" : "m", s.getRandom());
		if (key == null) return 0;
		double reach = 14 + 16 * volume;
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(s) < reach * reach) Voices.play(p, key, s.getEyePos(), volume, !cat.equals("fight") && !cat.equals("hurt") || p.squaredDistanceTo(s) < 81 && s.getRandom().nextInt(3) == 0); // in a battle most of it is only noise
		return Voices.ticks(key);
	}

	public static boolean interact(SoldierEntity s, ServerPlayerEntity p) {
		War war = War.get();
		if (war == null) return false;
		if (s.stance() == SoldierEntity.DOWN && s.role() != Role.FAKE || s.role() == Role.WOUNDED) {
			open(p, s, "He has hold of your sleeve.", List.of(new String[]{"Bandage him", "dn act save " + s.getId()}, new String[]{"Take what he has", "dn act rob " + s.getId()}, new String[]{"End it", "dn act mercy " + s.getId()}, new String[]{"Leave him", ""}));
			s.say("line", 1F);
			return true;
		}
		if (s.stance() == SoldierEntity.SURRENDER) {
			open(p, s, "\"Please. Please. I have not got anything.\"", List.of(new String[]{"Let him go", "dn act spare " + s.getId()}, new String[]{"Take what he has", "dn act rob " + s.getId()}, new String[]{"End it", "dn act mercy " + s.getId()}));
			return true;
		}
		if (s.hates(p)) return false;
		switch (s.role()) {
			case TRADER -> {
				if (s.getCustomer() != null) return true;
				String cat = now(s, p);
				s.say(cat != null && s.getRandom().nextBoolean() ? cat : "trade", 1F);
				s.setCustomer(p);
				s.sendOffers(p, net.minecraft.text.Text.literal(War.title(s.faction())), 1);
			}
			case OFFICIAL -> official(s, p, war);
			case DOCTOR -> {
				s.say("hi", 1F);
				Life.doctor(p, s);
			}
			case FAKE -> {
				s.say("line", 1F);
				Life.suspicious(p, s);
			}
			case HITCHHIKER -> {
				s.say("line", 1F);
				open(p, s, "He is smiling. He has been smiling since before you stopped.", List.of(new String[]{"Get in", "dn act ride " + s.getId()}, new String[]{"Drive on", "dn act drive " + s.getId()}));
			}
			case REFUGEE -> {
				s.say("line", 1F);
				open(p, s, "A bundle, a child's shoe, no child.", List.of(new String[]{"Give bread", "dn act feed " + s.getId()}, new String[]{"Ask about the road", "dn act ask " + s.getId()}, new String[]{"Leave", ""}));
			}
			case DESERTER -> {
				s.say("line", 1F);
				open(p, s, s.attacker ? "Four guns. None of them quite pointed at you." : "He looks at your bag, then your boots.", List.of(new String[]{"Give bread", "dn act feed " + s.getId()}, new String[]{"Trade", "dn act trade " + s.getId()}, new String[]{"Leave", ""}));
			}
			case PRISONER -> {
				s.say("line", 1F);
				Life.prisoner(p, s);
			}
			default -> {
				s.getLookControl().lookAt(p);
				String cat = now(s, p);
				s.say(cat != null ? cat : s.getRandom().nextBoolean() ? "hi" : "rumor", 1F);
				if (s.getRandom().nextInt(3) == 0) Life.rumor(p, war);
			}
		}
		return true;
	}

	private static void official(SoldierEntity s, ServerPlayerEntity p, War war) {
		WarSave.Person w = war.person(p);
		Faction f = s.faction();
		s.say("hi", 1F);
		java.util.ArrayList<String[]> o = new java.util.ArrayList<>();
		String text;
		if (f.id.equals(w.faction)) {
			text = "\"You are one of ours. What do you need?\"";
			if (com.doctornowhere.config.DnConfig.get().missions.enabled) o.add(new String[]{"Missions for a squad", "dn act mission"});
			o.add(new String[]{"Ask for work", "dn act work"});
			o.add(new String[]{"Ask about the war", "dn act news"});
			o.add(new String[]{"Leave " + War.title(f), "dn act leave " + s.getId()});
		} else if (w.deserterUntil > war.world.getTime()) {
			text = "\"You walked out on your own side. Come back when that is not the first thing people say about you.\"";
		} else {
			text = "\"You could belong somewhere. We would feed you, and you would be safe in our towns.\" A pause. \"Our enemies would be yours.\"";
			o.add(new String[]{"Join " + War.title(f), "dn act join " + s.getId()});
			if (com.doctornowhere.config.DnConfig.get().missions.enabled) o.add(new String[]{"Missions for a squad", "dn act mission"});
			o.add(new String[]{"Ask about the war", "dn act news"});
		}
		o.add(new String[]{"Buy a ride to another town", "dn act convoy " + s.getId()});
		if (com.doctornowhere.config.DnConfig.get().missions.land) o.add(new String[]{"Buy land", "dn act land"});
		if (com.doctornowhere.campaign.Campaign.get() != null) {
			o.add(new String[]{"Sell them food or materials", "dn act goods " + s.getId()});
			o.add(new String[]{"Guard a supply column", "dn act escort " + s.getId()});
		}
		if (p.getInventory().contains(st -> st.isOf(com.doctornowhere.item.ModItems.NOTE) && com.doctornowhere.item.Attach.text(st, "kind").equals("plans"))) o.add(new String[]{"Hand over battle plans", "dn act plans " + s.getId()});
		o.add(new String[]{"Leave", ""});
		open(p, s, text, o);
	}

	/** @param options label and command; an empty command only closes it */
	public static void open(ServerPlayerEntity p, SoldierEntity s, String text, List<String[]> options) {
		JsonObject o = new JsonObject();
		o.addProperty("id", s.getId());
		o.addProperty("name", s.title().getString());
		o.addProperty("faction", s.role() == Role.HITCHHIKER || s.role() == Role.REFUGEE || s.role() == Role.FAKE || s.role() == Role.DESERTER ? "" : War.title(s.faction()));
		o.addProperty("color", War.color(s.faction()));
		o.addProperty("text", text);
		JsonArray a = new JsonArray();
		for (String[] x : options) {
			JsonArray b = new JsonArray();
			b.add(x[0]);
			b.add(x[1]);
			a.add(b);
		}
		o.add("options", a);
		Net.data(p, "talk", o.toString());
	}

	public static SoldierEntity near(ServerPlayerEntity p, int id) {
		return Mc.world(p).getEntityById(id) instanceof SoldierEntity s && s.isAlive() && s.squaredDistanceTo(p) < 100 ? s : null;
	}
}
