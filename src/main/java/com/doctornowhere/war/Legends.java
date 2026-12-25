package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Site;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The old ones. Each has a name, a piece of country it does not leave, scars from everybody who tried, and a price on its head. */
public final class Legends {
	private static final String[] NAMES = {"Old Patience", "Grandfather", "Hook", "The Miller's Wife", "Sunday", "Long Tom", "The Tithe", "Mother Ash", "Nine Fingers", "The Deacon", "Whistler", "Black Annis", "The Tall Neighbor", "Limper", "Saint Nobody", "The Toll", "Crooked Mary", "Old Bell", "The Sexton", "Rag", "Winter's Boy", "The Orphan", "Half Moon", "Papa Bone", "The Last Guest", "Cutter", "The Ferryman", "Low John", "Widow Grey", "The Third Brother"};
	private static final Creature[] KINDS = {Creature.THE_MAW, Creature.THE_KENNEL, Creature.THE_STITCHER, Creature.PALE_WITNESS, Creature.THE_TENANT, Creature.HOLLOW_SWARM, Creature.THE_CHOIR, Creature.THE_QUIET};
	private static final int AREA = 260, MANY = 5;
	private static final String TAG = "old:";
	/** Which of them is out at the moment. */
	private static final Map<Integer, WatcherEntity> OUT = new HashMap<>();

	private Legends() {}

	/** What kind of land this is: 0 nothing special, 1 snow, 2 swamp, 3 forest, 4 desert. */
	public static int land(ServerWorld w, BlockPos at) {
		if (!DnConfig.get().monsters.byLand) return 0;
		var b = w.getBiome(at);
		String id = b.getIdAsString();
		if (b.value().isCold(at, w.getSeaLevel()) || id.contains("snow") || id.contains("frozen") || id.contains("ice")) return 1;
		if (id.contains("swamp")) return 2;
		if (id.contains("desert") || id.contains("badlands")) return 4;
		return b.isIn(BiomeTags.IS_FOREST) || b.isIn(BiomeTags.IS_TAIGA) || b.isIn(BiomeTags.IS_JUNGLE) ? 3 : 0;
	}

	public static void clear() {
		OUT.clear();
	}

	static void newDay(War war) {
		if (!DnConfig.get().monsters.oldOnes) return;
		Random r = war.world.getRandom();
		long alive = war.save.old.stream().filter(o -> o.alive).count();
		for (WarSave.Old o : war.save.old) if (o.alive && r.nextInt(3) == 0) { // things happen out there with or without you
			Site s = war.map.nearest(o.x, o.z);
			int n = 1 + r.nextInt(3);
			o.kills += n;
			if (s != null) war.news(o.name + " took " + (n == 1 ? "somebody" : n + " people") + " on the road near " + s.name() + ". " + o.kills + " so far.");
		}
		if (alive < MANY && war.day() > 0 && r.nextInt(alive == 0 ? 1 : 3) == 0) make(war, null, null);
		if (war.save.old.size() > 40) war.save.old.removeIf(o -> !o.alive);
	}

	private static String name(War war, Random r) {
		for (int i = 0; i < 60; i++) {
			String n = NAMES[r.nextInt(NAMES.length)];
			if (war.save.old.stream().noneMatch(o -> o.name.equals(n))) return n;
		}
		return "Number " + (war.save.old.size() + 1);
	}

	/** @param from one that has just earned it, or null for one that has been there all along */
	private static WarSave.Old make(War war, WatcherEntity from, BlockPos at) {
		Random r = war.world.getRandom();
		WarSave.Old o = new WarSave.Old();
		o.id = war.save.old.stream().mapToInt(x -> x.id).max().orElse(0) + 1;
		o.name = name(war, r);
		if (from != null) {
			o.creature = from.creature.id;
			o.x = from.getBlockX();
			o.z = from.getBlockZ();
			o.kills = 2 + r.nextInt(2);
		} else {
			o.creature = KINDS[r.nextInt(KINDS.length)].id;
			for (int i = 0; i < 60; i++) {
				o.x = at != null ? at.getX() : r.nextInt(5000) - 2500;
				o.z = at != null ? at.getZ() : r.nextInt(5000) - 2500;
				if (at != null || Math.hypot(o.x, o.z) > 500 && war.map.near(o.x, o.z, 120) == null) break;
			}
			o.kills = 3 + r.nextInt(14);
		}
		o.scars = 1 + r.nextInt(3);
		war.save.old.add(o);
		Site s = war.map.nearest(o.x, o.z);
		if (s != null) war.news(from != null ? "The thing that got away near " + s.name() + " has a name now. They call it " + o.name + "." : "They say " + o.name + " is back in the country around " + s.name() + ".");
		return o;
	}

	private static WarSave.Old of(War war, WatcherEntity m) {
		for (String t : m.getCommandTags()) if (t.startsWith(TAG)) {
			int id = Integer.parseInt(t.substring(TAG.length()));
			for (WarSave.Old o : war.save.old) if (o.id == id) return o;
		}
		return null;
	}

	static void second(War war) {
		if (!DnConfig.get().monsters.oldOnes) return;
		OUT.values().removeIf(m -> {
			if (!m.isRemoved()) return false;
			WarSave.Old o = of(war, m);
			if (o != null && o.alive && m.getHealth() < m.getMaxHealth() * 0.7F) { // it got away, and it will not forget
				o.scars = Math.min(9, o.scars + 1);
				o.rests = war.day() + 1;
			}
			return true;
		});
		if (!DnConfig.get().war.monstersOutsideTowns || war.truce() || com.doctornowhere.story.Ending.asleep()) return;
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			if (p.isCreative() || p.isSpectator() || HorrorDirector.get().data(p).safe || war.isInside(p) || HorrorDirector.get().data(p).secondsPlayed < 60 * 30) continue;
			for (WarSave.Old o : war.save.old) if (o.alive && !OUT.containsKey(o.id) && o.rests <= war.day() && Math.hypot(o.x - p.getX(), o.z - p.getZ()) < AREA) {
				boolean asked = war.person(p).task != null && war.person(p).task.kind.equals("old") && war.person(p).task.target == o.id;
				if (p.getRandom().nextInt(asked ? 50 : war.world.isNight() ? 260 : 900) == 0) send(war, p, o, 26, 50);
			}
		}
	}

	/** It has noticed that you are in its country. */
	public static WatcherEntity send(War war, ServerPlayerEntity p, WarSave.Old o, double min, double max) {
		HorrorDirector d = HorrorDirector.get();
		Creature c = Creature.byId(o.creature);
		if (c == null) return null;
		WatcherEntity m = new HorrorContext(d, p, d.data(p)).spawn(c, min, max, p.getRandom().nextInt(360), 60, WatcherEntity.Mode.HUNT, 400, true);
		if (m == null) return null;
		m.addCommandTag(TAG + o.id);
		m.named(o.name + "|" + o.scars);
		var size = m.getAttributeInstance(EntityAttributes.SCALE);
		if (size != null) size.setBaseValue(1.22 + Math.min(0.23, o.kills * 0.008));
		var health = m.getAttributeInstance(EntityAttributes.MAX_HEALTH);
		if (health != null) health.setBaseValue(c.health() * (1.8 + Math.min(1.0, o.kills * 0.03)));
		m.setHealth(m.getMaxHealth() * (1 - Math.min(0.3F, o.scars * 0.03F)));
		OUT.put(o.id, m);
		p.sendMessage(Text.literal("The birds have stopped. This is " + o.name + "'s ground.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
		Net.sound(p, "dread", p.getEyePos(), 1F, 0.7F);
		return m;
	}

	public static WatcherEntity here(int id) {
		return OUT.get(id);
	}

	/** One of them took somebody. Do that often enough and people will talk about you. */
	public static void took(WatcherEntity m, boolean player) {
		War war = War.get();
		if (war == null || m.getEntityWorld() != war.world || !DnConfig.get().monsters.oldOnes) return;
		WarSave.Old o = of(war, m);
		if (o != null) {
			o.kills++;
			return;
		}
		if (++m.taken >= (player ? 1 : 3) && war.save.old.stream().filter(x -> x.alive).count() < MANY + 2 && m.getRandom().nextInt(player ? 2 : 3) == 0) {
			o = make(war, m, null);
			m.addCommandTag(TAG + o.id);
			m.named(o.name + "|" + o.scars);
			OUT.put(o.id, m);
		}
	}

	public static void killed(WatcherEntity m, ServerPlayerEntity by) {
		War war = War.get();
		if (war == null) return;
		WarSave.Old o = of(war, m);
		if (o == null || !o.alive) return;
		o.alive = false;
		com.doctornowhere.story.Story.did(by, "old");
		OUT.remove(o.id);
		Site s = war.map.nearest(o.x, o.z);
		war.news(o.name + " is dead" + (by == null ? "" : ". " + by.getGameProfile().name() + " did it") + ". It had taken " + o.kills + ".");
		for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(m) < 70 * 70 || p == by) {
			com.doctornowhere.survival.Scenes.text(p, o.name + " is dead", "It had taken " + o.kills, 100, 0x8A1010);
			int pay = 22 + Math.min(26, o.kills);
			com.doctornowhere.survival.Life.reward(p, pay);
			if (s != null) war.standing(p, war.owner(s), 12);
			WarSave.Task t = war.person(p).task;
			if (t != null && t.kind.equals("old") && t.target == o.id) war.person(p).task = null;
			p.sendMessage(Text.literal("The towns had put money together for this: " + pay + " emeralds.").formatted(Formatting.GREEN), false);
		}
		war.write();
	}

	/** The one closest to a town, for its notice board. */
	public static WarSave.Old wanted(War war, Site s) {
		WarSave.Old best = null;
		for (WarSave.Old o : war.save.old) if (o.alive && s.distance(o.x, o.z) < 1500 && (best == null || s.distance(o.x, o.z) < s.distance(best.x, best.z))) best = o;
		return best;
	}

	/** For trying it out: one of them, here, now. */
	public static WatcherEntity now(War war, ServerPlayerEntity p) {
		WarSave.Old o = make(war, null, p.getBlockPos());
		return send(war, p, o, 18, 30);
	}

	static List<WarSave.Old> all(War war) {
		return war.save.old;
	}
}
