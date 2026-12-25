package com.doctornowhere.survival;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.Voices;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Dawn;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.Sky;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarSave;
import com.google.gson.JsonObject;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Living among other people: work, doctors, the radio, telephones, and what the days bring. */
public final class Life {
	private static final Map<UUID, Integer> CHANNEL = new HashMap<>();
	private static final Map<UUID, Long> RANG = new HashMap<>(), SLEPT = new HashMap<>();
	private static final String[] CHANNELS = {"Off", "News", "Trade", "Your side", "..."};

	private Life() {}

	public static void clear() {
		CHANNEL.clear();
		RANG.clear();
		SLEPT.clear();
	}

	private static void say(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.GRAY), false);
	}

	public static int count(ServerPlayerEntity p, Item i) {
		int n = 0;
		for (int k = 0; k < p.getInventory().size(); k++) if (p.getInventory().getStack(k).isOf(i)) n += p.getInventory().getStack(k).getCount();
		return n;
	}

	public static boolean pay(ServerPlayerEntity p, Item i, int n) {
		if (p.isCreative()) return true;
		if (count(p, i) < n) return false;
		for (int k = 0; k < p.getInventory().size() && n > 0; k++) {
			ItemStack s = p.getInventory().getStack(k);
			if (!s.isOf(i)) continue;
			int t = Math.min(n, s.getCount());
			s.decrement(t);
			n -= t;
		}
		return true;
	}

	// ---------------------------------------------------------------- items that open something

	public static void open(ServerPlayerEntity p, String what) {
		War war = War.get();
		if (war == null) return;
		switch (what) {
			case "map" -> Net.data(p, "map", Dawn.map(war, p, false).toString());
			case "radio" -> {
				int c = (CHANNEL.getOrDefault(p.getUuid(), 0) + 1) % CHANNELS.length;
				CHANNEL.put(p.getUuid(), c);
				Net.sound(p, "radio", p.getEyePos(), 0.5F, 1F);
				p.sendMessage(Text.literal("Radio: " + CHANNELS[c]).formatted(Formatting.GOLD), true);
				if (c > 0) Roads.later(30, () -> broadcast(p));
			}
			case "walkie" -> Net.data(p, "walkie", "{}");
			default -> { }
		}
	}

	public static boolean radioOn(ServerPlayerEntity p) {
		return CHANNEL.getOrDefault(p.getUuid(), 0) > 0 && p.getInventory().contains(s -> s.isOf(ModItems.RADIO));
	}

	private static double monster(ServerPlayerEntity p) {
		double d = 999;
		for (WatcherEntity w : HorrorDirector.get().watchers()) if (w.getEntityWorld() == p.getEntityWorld()) d = Math.min(d, w.distanceTo(p));
		return d;
	}

	private static void broadcast(ServerPlayerEntity p) {
		if (!radioOn(p) || p.isRemoved()) return;
		War war = War.get();
		int c = CHANNEL.getOrDefault(p.getUuid(), 0);
		if (war.truce()) {
			if (c == 4) play(p, "radio.quiet");
			return;
		}
		if (monster(p) < 34) { // it is close, and it would like you to come out
			Net.effect(p, "static", 60);
			Net.sound(p, "radio", p.getEyePos(), 0.8F, 0.7F);
			if (p.getRandom().nextBoolean()) play(p, "radio.false");
			return;
		}
		switch (c) {
			case 1 -> {
				if (p.getRandom().nextInt(4) == 0) play(p, p.getRandom().nextInt(4) == 0 ? "radio.false" : "radio.help");
				else play(p, "radio.news");
				if (!war.save.news.isEmpty()) p.sendMessage(Text.literal("[" + war.save.news.get(war.save.news.size() - 1) + "]").formatted(Formatting.GOLD), false);
			}
			case 2 -> {
				play(p, "radio.trade");
				if (war.save.marketDay == war.day() && war.save.market >= 0) {
					Site s = war.map.byId(war.save.market);
					war.person(p).heard.add(s.id());
					p.sendMessage(Text.literal("[" + s.name() + ". One lit window. After dark.]").formatted(Formatting.GOLD), false);
				}
			}
			case 3 -> {
				String f = war.person(p).faction;
				if (f == null) p.sendMessage(Text.literal("[Only your own breathing. You belong to nobody.]").formatted(Formatting.GOLD), false);
				else {
					Talk.line(p, Faction.byId(f), "rumor", p.getRandom().nextInt(2), p.getEyePos(), 0.8F);
					for (var b : war.battles.values()) if (b.defender.id.equals(f)) p.sendMessage(Text.literal("[" + b.site.name() + " is under attack.]").formatted(Formatting.GOLD), false);
				}
			}
			default -> play(p, "radio.quiet");
		}
	}

	private static void play(ServerPlayerEntity p, String kind) {
		String k = Voices.next(kind, "", p.getRandom());
		if (k != null) Voices.play(p, k, p.getEyePos(), 0.9F);
	}

	/** Words between friends who carry one each. They fall apart near monsters. */
	public static void walkie(ServerPlayerEntity p, String text) {
		if (!p.getInventory().contains(s -> s.isOf(ModItems.WALKIE_TALKIE)) || text.isBlank()) return;
		War war = War.get();
		String t = text.length() > 120 ? text.substring(0, 120) : text;
		Random r = p.getRandom();
		p.sendMessage(Text.literal("[You] " + t).formatted(Formatting.DARK_AQUA), false);
		int heard = 0;
		double reach = Sky.now(war).equals("clear") ? 1500 : 700;
		for (ServerPlayerEntity o : p.getEntityWorld().getServer().getPlayerManager().getPlayerList()) {
			if (o == p || o.getEntityWorld() != p.getEntityWorld() || !o.getInventory().contains(s -> s.isOf(ModItems.WALKIE_TALKIE))) continue;
			double d = o.distanceTo(p);
			if (d > reach) continue;
			heard++;
			double bad = Math.max(0, 1 - Math.min(monster(p), monster(o)) / 40) * 0.6 + Math.max(0, d / reach - 0.6) * 0.8;
			StringBuilder b = new StringBuilder();
			for (char c : t.toCharArray()) b.append(c != ' ' && r.nextDouble() < bad ? '.' : c);
			Net.sound(o, "radio", o.getEyePos(), 0.4F, 1.2F);
			o.sendMessage(Text.literal("[" + p.getGameProfile().name() + "] " + b).formatted(Formatting.DARK_AQUA), false);
		}
		if (heard == 0) p.sendMessage(Text.literal("Nothing but hiss.").formatted(Formatting.DARK_GRAY), true);
		if (r.nextInt(12) == 0) { // nobody in your group, and no name on it
			String[] s = {"i can hear you both", "say that again", "which one of you is outside", "we are almost there", "do not wait for him"};
			String line = s[r.nextInt(s.length)];
			Roads.later(60 + r.nextInt(80), () -> {
				Net.effect(p, "static", 20);
				p.sendMessage(Text.literal("[        ] " + line).formatted(Formatting.DARK_AQUA), false);
			});
		}
	}

	// ---------------------------------------------------------------- telephones

	public static void phone(ServerPlayerEntity p, BlockPos at) {
		War war = War.get();
		if (war == null) return;
		long now = war.world.getTime();
		boolean ringing = RANG.getOrDefault(p.getUuid(), 0L) > now;
		RANG.remove(p.getUuid());
		Net.sound(p, "minecraft:block.wooden_button.click_on", Vec3d.ofCenter(at), 1F, 0.7F);
		Site s = war.map.nearest(at.getX(), at.getZ());
		if (!ringing) { // calling out costs money, and gets you something worth knowing
			if (!pay(p, Items.EMERALD, 2)) {
				p.sendMessage(Text.literal("Two emeralds for a call."), true);
				return;
			}
			if (p.getRandom().nextInt(6) == 0) {
				wrong(p);
				return;
			}
			Site far = null;
			for (Site o : war.map.neighbors(s)) if (!war.person(p).heard.contains(o.id())) far = o;
			if (far != null) {
				war.person(p).heard.add(far.id());
				p.sendMessage(Text.literal("\"There is a place called " + far.name() + ", " + (int) far.distance(at.getX(), at.getZ()) + " blocks from where you are standing. It is on your map now.\"").formatted(Formatting.GOLD), false);
			} else p.sendMessage(Text.literal("\"" + s.name() + ": " + (int) war.town(s).strength + " soldiers in every hundred, food for " + (int) (war.town(s).supply / 8) + " days.\"").formatted(Formatting.GOLD), false);
			return;
		}
		int k = p.getRandom().nextInt(10);
		if (k < 2) wrong(p);
		else if (k < 5) {
			play(p, "phone.warn");
			p.sendMessage(Text.literal("(" + s.name() + " will be attacked within the hour.)").formatted(Formatting.GOLD), false);
		} else if (k < 8) {
			play(p, "phone.job");
			if (war.person(p).task == null) give(p, war, s);
		} else play(p, "phone.beg");
	}

	private static void wrong(ServerPlayerEntity p) {
		play(p, "phone.wrong");
		p.sendMessage(Text.literal("It says your name before you have said anything.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
		Survival.sanity(p, -6);
		HorrorDirector d = HorrorDirector.get();
		Roads.later(90, () -> new HorrorContext(d, p, d.data(p)).spawn(Creature.THE_TENANT, 14, 24, 180, 40, WatcherEntity.Mode.STALK, 60, true));
	}

	private static void ring(ServerPlayerEntity p, War war) {
		if (p.getRandom().nextInt(40) != 0 || p.getEntityWorld() != war.world) return;
		for (BlockPos b : BlockPos.iterateOutwards(p.getBlockPos(), 14, 4, 14)) if (war.world.getBlockState(b).isOf(com.doctornowhere.block.ModBlocks.PAYPHONE)) {
			BlockPos at = b.toImmutable();
			RANG.put(p.getUuid(), war.world.getTime() + 400);
			for (int i = 0; i < 5; i++) Roads.later(i * 70, () -> {
				if (RANG.containsKey(p.getUuid())) Net.sound(p, "phone_ring", Vec3d.ofCenter(at), 2F, 1F);
			});
			return;
		}
	}

	// ---------------------------------------------------------------- work

	public static void board(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || com.doctornowhere.rail.Rails.board(p) || com.doctornowhere.sea.Sea.board(p)) return;
		Site s = war.siteAt(p);
		if (s == null) return;
		WarSave.Person w = war.person(p);
		Faction o = war.owner(s);
		JsonObject j = new JsonObject();
		j.addProperty("name", "Notice board");
		j.addProperty("faction", War.title(o));
		j.addProperty("color", War.color(o));
		j.addProperty("id", -1);
		StringBuilder t = new StringBuilder();
		if (w.task != null) t.append("Your work: ").append(w.task.text).append(" (").append(w.task.done).append(" of ").append(w.task.need).append(")\n\n");
		else t.append(w.home == s.id() ? "You live here. There is something for you to do every day.\n\n" : "Work for anybody who can hold a shovel.\n\n");
		if (w.warnings > 0) t.append("Warnings: ").append(w.warnings).append(" of 2\n");
		for (int i = Math.max(0, war.save.news.size() - 3); i < war.save.news.size(); i++) t.append("- ").append(war.save.news.get(i)).append("\n");
		j.addProperty("text", t.toString());
		var a = new com.google.gson.JsonArray();
		for (String[] x : new String[][]{{w.task == null ? "Take work" : "Hand in work", w.task == null ? "dn act work" : "dn act done"}, {w.home == s.id() ? "Move out" : "Ask for a bed", w.home == s.id() ? "dn act moveout" : "dn act live"}, {DnConfig.get().missions.enabled ? "Missions for a squad" : "", "dn act mission"}, {"Leave", ""}}) {
			if (x[0].isEmpty()) continue;
			var b = new com.google.gson.JsonArray();
			b.add(x[0]);
			b.add(x[1]);
			a.add(b);
		}
		var g = new com.google.gson.JsonArray();
		g.add("How this could end");
		g.add("dn act goals");
		a.add(g);
		j.add("options", a);
		Net.data(p, "talk", j.toString());
	}

	public static void live(ServerPlayerEntity p, boolean in) {
		War war = War.get();
		Site s = war.siteAt(p);
		WarSave.Person w = war.person(p);
		if (!in) {
			w.home = -1;
			w.warnings = 0;
			w.task = null;
			say(p, "You no longer live here. They have already given the bed to somebody.");
			return;
		}
		if (s == null) return;
		if (war.angryTo(war.owner(s), p)) {
			say(p, "They look at you and take the notice down.");
			return;
		}
		w.home = s.id();
		w.warnings = 0;
		w.taskDay = war.day();
		say(p, "You have a bed in " + s.name() + ". Do what the board asks every day. Two warnings, and then you do not live here any more.");
		if (w.task == null) give(p, war, s);
	}

	public static void work(ServerPlayerEntity p) {
		War war = War.get();
		Site s = war.siteAt(p);
		if (s == null) s = war.map.nearest(p.getX(), p.getZ());
		if (war.person(p).task != null) {
			say(p, "You still have something to do: " + war.person(p).task.text + ".");
			return;
		}
		give(p, war, s);
	}

	private static void give(ServerPlayerEntity p, War war, Site s) {
		Random r = p.getRandom();
		WarSave.Task t = new WarSave.Task();
		t.site = s.id();
		t.day = war.day();
		int k = r.nextInt(8);
		WarSave.Old beast = r.nextInt(5) == 0 ? com.doctornowhere.war.Legends.wanted(war, s) : null;
		List<Site> near = war.map.neighbors(s);
		Site o = near.isEmpty() ? null : near.get(r.nextInt(near.size()));
		if (beast != null) {
			task(t, "old", "kill " + beast.name + ", which has taken " + beast.kills + " people", 1);
			t.target = beast.id;
			t.x = beast.x;
			t.z = beast.z;
		} else if (k == 0) task(t, "bread", "bring 6 bread to the board", 6);
		else if (k == 1) task(t, "scrap", "bring 10 scrap metal to the board", 10);
		else if (k == 2) task(t, "guard", "stand guard in town for three minutes", 180);
		else if (k == 3 && o != null) {
			task(t, "message", "carry a letter to " + o.name(), 1);
			t.target = o.id();
			war.person(p).heard.add(o.id());
			war.person(p).pointAt = o.id();
		} else if (k == 4) task(t, "wood", "bring 24 logs to mend the wall", 24);
		else if (k == 5) task(t, "hunt", "kill two of the things outside the walls, or drive them off", 2);
		else if (k == 6) task(t, "bandage", "bring 3 bandages to the board", 3);
		else {
			task(t, "missing", "find somebody who went out last night and has not come back", 1);
			double a = r.nextDouble() * 6.28;
			t.x = (int) (s.x() + Math.cos(a) * (s.size().radius + 90));
			t.z = (int) (s.z() + Math.sin(a) * (s.size().radius + 90));
		}
		war.person(p).task = t;
		say(p, "Work: " + t.text + "." + (t.kind.equals("missing") ? " Last seen near " + t.x + ", " + t.z + "." : t.kind.equals("old") ? " It keeps to the country around " + t.x + ", " + t.z + ". Do not go alone." : ""));
	}

	private static void task(WarSave.Task t, String kind, String text, int need) {
		t.kind = kind;
		t.text = text;
		t.need = need;
	}

	/** Money, in the hand or at their feet. */
	public static void reward(ServerPlayerEntity p, int emeralds) {
		while (emeralds > 0) {
			ItemStack e = new ItemStack(Items.EMERALD, Math.min(64, emeralds));
			emeralds -= e.getCount();
			if (!p.giveItemStack(e)) p.dropItem(e, false);
		}
		Net.sound(p, "minecraft:entity.experience_orb.pickup", p.getEyePos(), 0.6F, 0.8F);
	}

	/** Hands in whatever can be carried. */
	public static void done(ServerPlayerEntity p) {
		War war = War.get();
		WarSave.Task t = war.person(p).task;
		if (t == null) return;
		Item want = switch (t.kind) {
			case "bread" -> Items.BREAD;
			case "scrap" -> ModItems.SCRAP_METAL;
			case "bandage" -> ModItems.BANDAGE;
			default -> null;
		};
		if (want != null) {
			if (!pay(p, want, t.need)) {
				say(p, "Not enough. " + count(p, want) + " of " + t.need + ".");
				return;
			}
			t.done = t.need;
		}
		if (t.kind.equals("wood")) {
			int have = 0;
			for (int i = 0; i < p.getInventory().size(); i++) if (p.getInventory().getStack(i).isIn(net.minecraft.registry.tag.ItemTags.LOGS)) have += p.getInventory().getStack(i).getCount();
			if (have < t.need) {
				say(p, "Not enough. " + have + " of " + t.need + ".");
				return;
			}
			int n = t.need;
			for (int i = 0; i < p.getInventory().size() && n > 0; i++) {
				ItemStack s = p.getInventory().getStack(i);
				if (!s.isIn(net.minecraft.registry.tag.ItemTags.LOGS)) continue;
				int c = Math.min(n, s.getCount());
				s.decrement(c);
				n -= c;
			}
			t.done = t.need;
		}
		if (t.done < t.need) {
			say(p, "Not yet: " + t.text + ".");
			return;
		}
		finish(p, war, t);
	}

	private static void finish(ServerPlayerEntity p, War war, WarSave.Task t) {
		WarSave.Person w = war.person(p);
		w.task = null;
		w.taskDay = war.day();
		com.doctornowhere.story.Story.did(p, "work");
		if (w.warnings > 0) w.warnings--;
		Site s = war.map.byId(t.site);
		if (s != null) {
			war.standing(p, war.owner(s), 8);
			war.town(s).supply = Math.min(100, war.town(s).supply + 4);
		}
		ItemStack e = new ItemStack(Items.EMERALD, 5 + p.getRandom().nextInt(6));
		if (!p.giveItemStack(e)) p.dropItem(e, false);
		say(p, "That is done. They pay you, and somebody nods at you in the street.");
		Net.sound(p, "minecraft:entity.experience_orb.pickup", p.getEyePos(), 0.6F, 0.8F);
	}

	/** Something hunting was driven off or killed by a player. */
	public static void hunted(ServerPlayerEntity p) {
		if (War.get() == null) return;
		WarSave.Task t = War.get().person(p).task;
		if (t != null && t.kind.equals("hunt") && ++t.done >= t.need) finish(p, War.get(), t);
	}

	private static void taskSecond(ServerPlayerEntity p, War war) {
		WarSave.Task t = war.person(p).task;
		if (t == null) return;
		Site here = war.siteAt(p);
		if (t.kind.equals("guard") && here != null && here.id() == t.site) {
			if (++t.done % 60 == 0) p.sendMessage(Text.literal("On guard: " + t.done / 60 + " of 3 minutes."), true);
			if (t.done >= t.need) finish(p, war, t);
		} else if (t.kind.equals("message") && here != null && here.id() == t.target) {
			t.done = 1;
			finish(p, war, t);
		} else if (t.kind.equals("missing") && Math.hypot(p.getX() - t.x, p.getZ() - t.z) < 22 && t.done == 0) {
			t.done = 1;
			ServerWorld w = war.world;
			var s = Mc.standNear(w, new Vec3d(t.x, p.getY(), t.z), 2F);
			boolean person = p.getRandom().nextInt(3) > 0;
			if (s.isPresent()) {
				SoldierEntity e = SoldierEntity.spawn(w, s.get(), war.owner(war.map.byId(t.site)), person ? Role.REFUGEE : Role.FAKE, -1);
				if (e != null) Roads.later(20 * 120, e::discard);
			}
			say(p, person ? "They are alive. Go back and say so." : "They are standing with their back to you. They do not seem to have been walking.");
			t.text = "go back and say what you found";
			Roads.later(1, () -> t.kind = "return");
		} else if (t.kind.equals("return") && here != null && here.id() == t.site) finish(p, war, t);
	}

	// ---------------------------------------------------------------- people

	public static void doctor(ServerPlayerEntity p, SoldierEntity s) {
		War war = War.get();
		WarSave.Person w = war.person(p);
		boolean good = s.faction() == Faction.VESPER_INSTITUTE;
		int price = (w.deepWound ? 2 : 0) + (w.brokenArm ? 3 : 0) + (w.brokenLeg ? 3 : 0) + (w.ribs ? 2 : 0) + w.bullets * 2 + (w.concussion > 0 ? 1 : 0) + (w.bleeding ? 1 : 0) + 1;
		String text = !Injuries.hurt(p) ? "\"There is nothing wrong with you that I can sew.\"" : "\"Sit down before you fall down.\"" + (w.marks.isEmpty() ? "" : " She stops. \"Who cut this into you?\"");
		java.util.ArrayList<String[]> o = new java.util.ArrayList<>();
		if (Injuries.hurt(p)) o.add(new String[]{"Treat everything (" + price + " emeralds)", "dn act heal " + s.getId()});
		if (!w.marks.isEmpty()) o.add(new String[]{"Take the mark off (" + (good ? 6 : 10) + " emeralds)", "dn act mark " + s.getId()});
		o.add(new String[]{"I cannot pay", "dn act favor " + s.getId()});
		o.add(new String[]{"Leave", ""});
		Talk.open(p, s, text, o);
	}

	public static void heal(ServerPlayerEntity p, SoldierEntity s, String what) {
		War war = War.get();
		WarSave.Person w = war.person(p);
		if (s.role() != Role.DOCTOR) return;
		if (what.equals("favor")) {
			if (w.task != null) {
				say(p, "\"You already owe somebody. Finish that.\"");
				return;
			}
			Injuries.treat(p, "bandage");
			Site at = war.siteAt(p);
			if (at != null) give(p, war, at);
			say(p, "\"Then do something for us, and we are even.\"");
			return;
		}
		boolean mark = what.equals("mark");
		int price = mark ? (s.faction() == Faction.VESPER_INSTITUTE ? 6 : 10) : (w.deepWound ? 2 : 0) + (w.brokenArm ? 3 : 0) + (w.brokenLeg ? 3 : 0) + (w.ribs ? 2 : 0) + w.bullets * 2 + (w.concussion > 0 ? 1 : 0) + (w.bleeding ? 1 : 0) + 1;
		if (!pay(p, Items.EMERALD, price)) {
			say(p, "\"That is not enough. I am sorry. I am, actually.\"");
			return;
		}
		Net.effect(p, "dark", 50);
		Net.sound(p, "gore", p.getEyePos(), 0.7F, 1.4F);
		if (mark) {
			if (!w.marks.isEmpty()) w.marks.remove(w.marks.size() - 1);
			Net.sound(p, "cry", p.getEyePos(), 0.9F, 1.05F);
			p.damage(Mc.world(p), com.doctornowhere.war.Ballistics.source(Mc.world(p), com.doctornowhere.war.Ballistics.BLED, null), Math.min(4F, Math.max(0, p.getHealth() - 2)));
			say(p, w.marks.isEmpty() ? "It is gone. She burns what she took off you." : "One of them is gone. There are more.");
		} else {
			Injuries.cure(p);
			say(p, "You can stand on it. You can hold things.");
		}
	}

	public static void prisoner(ServerPlayerEntity p, SoldierEntity s) {
		Talk.open(p, s, "Fingers through the bars.", List.of(new String[]{"Ask about the lock", "dn act ask " + s.getId()}, new String[]{"Give bread", "dn act feed " + s.getId()}, new String[]{"Back away", ""}));
	}

	public static void suspicious(ServerPlayerEntity p, SoldierEntity s) {
		Talk.open(p, s, s.stance() == SoldierEntity.DOWN ? "He has not moved at all. The leg he says is broken is the wrong way up." : "They are all breathing in at the same time.", List.of(new String[]{"Go closer", "dn act closer " + s.getId()}, new String[]{"Back away slowly", ""}));
	}

	/** What was only pretending to be somebody. */
	public static void reveal(SoldierEntity s, ServerPlayerEntity p) {
		Vec3d at = Mc.pos(s);
		s.discard();
		Net.effect(p, "static", 30);
		HorrorDirector d = HorrorDirector.get();
		WatcherEntity m = d.spawn(p, p.getRandom().nextBoolean() ? Creature.THE_UNDERSTUDY : Creature.THE_TENANT, at, WatcherEntity.Mode.HUNT, 20 * 60, true);
		if (m != null) Voices.speak(m, p, "hunt1");
	}

	public static void saved(ServerPlayerEntity p, SoldierEntity s) {
		War war = War.get();
		s.patch();
		war.standing(p, s.faction(), 10);
		say(p, "He looks at you as if he will know you again.");
		if (s.role() == Role.WOUNDED) {
			ItemStack e = new ItemStack(Items.EMERALD, 3 + p.getRandom().nextInt(4));
			if (!p.giveItemStack(e)) p.dropItem(e, false);
			Roads.later(100, s::discard);
		}
		remember(p, s, true);
	}

	/** A man let go may come back, and he may not come back alone. */
	public static void remember(ServerPlayerEntity p, SoldierEntity s, boolean kind) {
		Faction f = s.faction();
		int in = 20 * 60 * (6 + p.getRandom().nextInt(12));
		boolean good = kind ? p.getRandom().nextInt(4) > 0 : p.getRandom().nextInt(3) == 0;
		Roads.later(in, () -> {
			if (p.isRemoved() || !p.isAlive() || War.get() == null || p.getEntityWorld() != War.get().world) return;
			ServerWorld w = War.get().world;
			for (int i = 0; i < (good ? 2 : 4); i++) {
				Vec3d a = Mc.around(p, 120 + i * 30, 26);
				var spot = Mc.standNear(w, a, 2F);
				if (spot.isEmpty()) continue;
				SoldierEntity e = SoldierEntity.spawn(w, spot.get(), f, Role.REGULAR, good ? -2 : -1);
				if (e == null) continue;
				if (good) e.orders = Mc.pos(p);
				else e.grudge(p, 120);
				Roads.later(20 * 150, e::discard);
			}
			say(p, good ? "The man you let go has come back. He has brought food." : "The man you let go has come back. He has brought his friends.");
			if (good) p.giveItemStack(new ItemStack(Items.BREAD, 6));
		});
	}

	public static void rumor(ServerPlayerEntity p, War war) {
		Site s = war.siteAt(p);
		if (s == null) return;
		if (p.getRandom().nextInt(6) == 0 && com.doctornowhere.war.Deep.rumor(p, war)) return;
		for (Site o : war.map.neighbors(s)) if (war.person(p).heard.add(o.id())) {
			say(p, "They mention " + o.name() + ". It goes on your map.");
			return;
		}
	}

	// ---------------------------------------------------------------- the trains

	public static void callTrain(ServerPlayerEntity p, BlockPos at) {
		ServerWorld w = Mc.world(p);
		Net.sound(p, "minecraft:block.bell.use", Vec3d.ofCenter(at), 1.6F, 0.5F);
		if (w.isDay()) {
			p.sendMessage(Text.literal("It only runs at night. There are rails, if you have a minecart.").formatted(Formatting.GRAY), false);
			return;
		}
		WarMap.Site s = War.get() == null ? null : War.get().map.near(p.getX(), p.getZ(), 0);
		if (s == null || !w.getEntitiesByClass(VehicleEntity.class, new net.minecraft.util.math.Box(at).expand(120), v -> v.kind() == VehicleEntity.Kind.TRAIN).isEmpty()) return;
		p.sendMessage(Text.literal("A long way off, something starts to move. Follow the tunnel to the line.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
		Roads.later(20 * 12, () -> {
			VehicleEntity v = VehicleEntity.spawn(w, new Vec3d(s.x() + 0.5, com.doctornowhere.world.gen.WarFeature.DEEP + 0.1, s.z() + 0.5), VehicleEntity.Kind.TRAIN, Faction.PALE_ROAD, p.getRandom().nextBoolean() ? -90 : 0);
			if (v != null) for (ServerPlayerEntity o : w.getPlayers()) if (o.squaredDistanceTo(v) < 140 * 140) Net.sound(o, "engine_train", Mc.pos(v), 8F, 0.8F);
		});
	}

	// ---------------------------------------------------------------- days and nights

	public static void newDay(War war) {
		Random r = war.world.getRandom();
		if (r.nextInt(2) == 0) { // a market in a city with nobody in it
			List<Site> dead = war.map.sites.stream().filter(s -> war.town(s).overrun).toList();
			List<Site> any = dead.isEmpty() ? war.map.sites.stream().filter(s -> s.size() == WarMap.Size.VILLAGE).toList() : dead;
			war.save.market = any.get(r.nextInt(any.size())).id();
			war.save.marketDay = war.day();
		}
		for (ServerPlayerEntity p : war.server.getPlayerManager().getPlayerList()) {
			WarSave.Person w = war.person(p);
			if (w.home >= 0 && DnConfig.get().survival.townTasks) {
				Site s = war.map.byId(w.home);
				if (war.town(s).overrun) {
					w.home = -1;
					say(p, "You used to live in " + s.name() + ".");
				} else if (w.taskDay < war.day() - 1) {
					w.warnings++;
					if (w.warnings <= 2) say(p, s.name() + ": you have not done your share. That is warning " + w.warnings + " of 2.");
					else {
						w.home = -1;
						w.warnings = 0;
						war.outrage(p, war.owner(s), 1200);
						say(p, s.name() + " has finished waiting for you.");
					}
				} else if (w.task == null) give(p, war, s);
			}
			if (w.markAngle < 0) w.markAngle = r.nextDouble() * 6.28;
			if (w.notes.size() < com.doctornowhere.war.Notes.COUNT) w.markDistance = Math.max(0, w.markDistance - 170 - r.nextInt(140));
			w.markAngle += (r.nextDouble() - 0.5) * 0.2;
			if (w.markDistance <= 0 && w.scenes.add("arrived")) Roads.later(400, () -> arrived(p));
			if (!war.isInside(p)) Cult.marksAtHome(p, war);
			var homes = com.doctornowhere.event.HorrorDirector.get().data(p).homes;
			if (!homes.isEmpty() && r.nextInt(3) == 0 && !war.truce()) com.doctornowhere.war.Tracks.circled(war.world, new net.minecraft.util.math.Vec3d(homes.get(0).x, homes.get(0).y, homes.get(0).z), 9 + r.nextInt(4)); // it does not come in. Not tonight
			if (war.day() == war.save.truceDay) Roads.later(200, () -> Scenes.bells(p));
		}
	}

	/** The mark with no label has reached the house. */
	private static void arrived(ServerPlayerEntity p) {
		if (p.isRemoved()) return;
		Net.effect(p, "silence", 1);
		Net.effect(p, "dark", 200);
		Scenes.text(p, "", "It is here. It has always been this size.", 200);
		HorrorDirector d = HorrorDirector.get();
		Roads.later(160, () -> new HorrorContext(d, p, d.data(p)).spawn(Creature.SKYBOUND, 30, 44, 0, 60, WatcherEntity.Mode.WATCH, 120, true));
	}

	/** Somebody lay down. If nobody is watching, something may be. */
	public static void slept(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || p.getEntityWorld() != war.world) return;
		SLEPT.put(p.getUuid(), war.world.getTime());
		Cult.slept(p);
	}

	private static boolean watched(ServerPlayerEntity p, War war) {
		for (ServerPlayerEntity o : war.world.getPlayers()) if (o != p && !o.isSleeping() && !o.isSpectator() && o.squaredDistanceTo(p) < 16 * 16) return true;
		if (!war.world.getEntitiesByClass(WolfEntity.class, p.getBoundingBox().expand(16), d -> d.isOwner(p)).isEmpty()) return true;
		for (BlockPos b : BlockPos.iterateOutwards(p.getBlockPos(), 16, 5, 16)) if (war.world.getBlockState(b).isOf(com.doctornowhere.block.ModBlocks.ALARM_BELL)) return true;
		return war.isInside(p);
	}

	/** Called on waking: rest, dreams, and whatever came in. */
	public static void woke(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || SLEPT.remove(p.getUuid()) == null) return;
		WarSave.Person w = war.person(p);
		w.sanity = Math.min(100, w.sanity + (war.isInside(p) ? 50 : 25));
		HorrorDirector d = HorrorDirector.get();
		if (!watched(p, war) && p.getRandom().nextInt(4) == 0 && war.world.isDay()) {
			p.sendMessage(Text.literal("Nobody kept watch.").formatted(Formatting.GRAY, Formatting.ITALIC), true);
			Creature[] c = {Creature.THE_REMNANT, Creature.THE_TENANT, Creature.THE_UNDERSTUDY};
			WatcherEntity in = new HorrorContext(d, p, d.data(p)).spawn(c[p.getRandom().nextInt(3)], 3, 7, 0, 60, WatcherEntity.Mode.WATCH, 20, true);
			if (in != null) in.staged();
			return;
		}
		if (p.getRandom().nextInt(w.sanity < 40 ? 3 : 5) == 0) nightmare(p, war);
	}

	/** Everybody asleep within ten blocks has the same one. */
	private static void nightmare(ServerPlayerEntity p, War war) {
		List<ServerPlayerEntity> all = new java.util.ArrayList<>(List.of(p));
		for (ServerPlayerEntity o : war.world.getPlayers()) if (o != p && o.squaredDistanceTo(p) < 100 && (SLEPT.containsKey(o.getUuid()) || o.isSleeping())) all.add(o);
		// what it shows is true, unless you are not well
		String truth;
		Random r = p.getRandom();
		Site next = war.map.sites.stream().filter(s -> war.town(s).streak > 0).findAny().orElse(null);
		if (war.person(p).sanity < 35) truth = "You see your own house, and yourself at the window, waving.";
		else if (next != null) truth = "You see " + next.name() + " burning. You see the flag of " + War.title(Faction.at(war.town(next).streakBy)) + ".";
		else if (war.save.truceDay - war.day() <= 3) truth = "You hear bells. You count " + (war.save.truceDay - war.day()) + " of them.";
		else truth = "You see a moon with a lid. It opens in " + Math.max(1, war.save.moonDay - war.day()) + " nights.";
		ServerPlayerEntity first = null;
		for (ServerPlayerEntity o : all) {
			SLEPT.remove(o.getUuid());
			Vec3d back = Mc.pos(o);
			if (first == null) {
				if (!DreamWorld.enterRift(o, o.getEntityWorld().getRegistryKey().getValue().toString(), back)) return;
				first = o;
			} else {
				ServerPlayerEntity f = first;
				DreamWorld.join(o, f, war.world.getRegistryKey().getValue().toString(), back);
			}
			Scenes.text(o, "", truth, 160);
		}
	}

	/** Once a second for everybody. */
	static void second(ServerPlayerEntity p, War war) {
		if (war.save.waiting || DreamWorld.isIn(p)) return;
		taskSecond(p, war);
		ring(p, war);
		Sky.second(war, p);
		if (radioOn(p) && p.getRandom().nextInt(55) == 0) broadcast(p);
		if (radioOn(p) && monster(p) < 26 && p.age % 100 < 20) Net.sound(p, "radio", p.getEyePos(), 0.4F, 0.8F);
		if (Sky.open(war) && war.person(p).scenes.add("eye")) Scenes.eye(p);
		dog(p);
		market(p, war);
		if (p.age % 200 < 20) nightWatch(p, war);
	}

	private static void nightWatch(ServerPlayerEntity p, War war) {
		if (war.world.isNight() && !p.isSleeping()) for (ServerPlayerEntity o : war.world.getPlayers()) if (o != p && o.isSleeping() && o.squaredDistanceTo(p) < 256) {
			war.world.setTimeOfDay(war.world.getTimeOfDay() + 400); // the night goes faster in shifts
			Survival.sanity(o, 6);
			return;
		}
	}

	/** It growls at what is really there. What you have imagined, it cannot smell. */
	private static void dog(ServerPlayerEntity p) {
		if (p.age % 60 >= 20) return;
		List<WolfEntity> dogs = Mc.world(p).getEntitiesByClass(WolfEntity.class, p.getBoundingBox().expand(20), d -> d.isOwner(p));
		if (dogs.isEmpty()) return;
		for (WatcherEntity w : HorrorDirector.get().watchers()) {
			if (w.getEntityWorld() != p.getEntityWorld() || w.getCommandTags().contains("imagined") || w.squaredDistanceTo(p) > 34 * 34) continue;
			WolfEntity d = dogs.get(0);
			d.getLookControl().lookAt(w);
			for (ServerPlayerEntity o : Mc.world(p).getPlayers()) if (o.squaredDistanceTo(d) < 900) Net.sound(o, "minecraft:entity.wolf.growl", Mc.pos(d), 1.4F, 0.9F);
			return;
		}
	}

	private static void market(ServerPlayerEntity p, War war) {
		if (war.save.marketDay != war.day() || !war.world.isNight() || war.save.market < 0) return;
		Site s = war.map.byId(war.save.market);
		if (s.distance(p.getX(), p.getZ()) > s.size().radius + 20) return;
		if (!war.world.getEntitiesByClass(SoldierEntity.class, new net.minecraft.util.math.Box(s.x() - 60, -64, s.z() - 60, s.x() + 60, 320, s.z() + 60), e -> e.site == -2).isEmpty()) return;
		int y = war.map.height(war.world, s);
		for (int i = 0; i < 5; i++) {
			var at = Mc.standNear(war.world, new Vec3d(s.x() + 8 + (i % 2) * 3, y, s.z() + i * 3 - 4), 2F);
			if (at.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(war.world, at.get(), Faction.ALL[p.getRandom().nextInt(15)], i < 2 ? Role.TRADER : Role.CIVILIAN, -2);
			if (e == null) continue;
			e.equipStack(net.minecraft.entity.EquipmentSlot.HEAD, new ItemStack(i % 2 == 0 ? Items.CARVED_PUMPKIN : Items.SKELETON_SKULL));
			if (i == 4) e.addCommandTag("not_human");
			Roads.later(20 * 60 * 6, e::discard);
		}
		p.sendMessage(Text.literal("One lit window. Everybody is wearing a mask.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
	}

	/** Used by the plans an officer was carrying. */
	public static void plans(ServerPlayerEntity p, SoldierEntity s) {
		for (int i = 0; i < p.getInventory().size(); i++) {
			ItemStack x = p.getInventory().getStack(i);
			if (!x.isOf(ModItems.NOTE) || !Attach.text(x, "kind").equals("plans")) continue;
			x.decrement(1);
			War war = War.get();
			war.standing(p, s.faction(), 12);
			Site at = war.siteAt(p);
			if (at != null) war.town(at).strength = Math.min(100, war.town(at).strength + 25);
			ItemStack e = new ItemStack(Items.EMERALD, 14 + p.getRandom().nextInt(8));
			if (!p.giveItemStack(e)) p.dropItem(e, false);
			say(p, "The official reads it twice and puts it in the stove. \"You did not give me this.\"");
			return;
		}
	}

}
