package com.doctornowhere.event;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.entity.WatcherEntity.Mode;
import com.doctornowhere.event.HorrorEvent.Category;
import com.doctornowhere.util.Mc;
import com.doctornowhere.world.HorrorSave;
import com.doctornowhere.world.Homes;
import net.minecraft.block.Blocks;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** What happens around the place a player lives. None of these leave blood: being watched is the point. */
public final class HomeEvents {
	public static final Set<String> IDS = new LinkedHashSet<>();

	private HomeEvents() {}

	private static void add(String id, Category cat, int stage, double weight, int cooldown, Creature c, HorrorEvent.Action a) {
		IDS.add(id);
		HorrorEvents.add(id, cat, stage, weight, cooldown, c, a);
	}

	static void register() {
		// Weight 0: only the director starts this one, when it has worked out where somebody lives.
		add("home_found", Category.CHAT, 0, 0, 0, null, x -> {
			x.sound("dread", x.player().getEyePos(), 0.8);
			x.later(50, () -> x.say(x.pick("so this is where you sleep.", "oh. you live here.", "it was wondering where you went at night.")));
			return true;
		});
		add("yard_watch", Category.ENTITY, 0, 2.6, 900, Creature.PALE_WITNESS, HomeEvents::yard);
		add("window_witness", Category.ENTITY, 1, 2.2, 1200, Creature.PALE_WITNESS, x -> peek(x, Creature.PALE_WITNESS, 2));
		add("window_remnant", Category.ENTITY, 1, 1.8, 1200, Creature.THE_REMNANT, x -> peek(x, Creature.THE_REMNANT, 1));
		add("window_tenant", Category.ENTITY, 2, 2.2, 1200, Creature.THE_TENANT, x -> peek(x, Creature.THE_TENANT, 3));
		add("window_choir", Category.ENTITY, 3, 1.4, 1800, Creature.THE_CHOIR, x -> peek(x, Creature.THE_CHOIR, 1));
		add("window_daystar", Category.ENTITY, 2, 1.2, 1500, Creature.DAYSTAR, x -> x.world().isDay() && peek(x, Creature.DAYSTAR, 1));
		add("window_all", Category.MAJOR, 3, 1.6, 3600, Creature.PALE_WITNESS, x -> {
			if (home(x) == null) return false;
			int n = 0;
			Creature[] who = {Creature.PALE_WITNESS, Creature.THE_TENANT, Creature.THE_REMNANT};
			List<BlockPos> used = new ArrayList<>();
			for (Homes.Window w : windows(x)) {
				if (n >= 5) break;
				if (used.stream().anyMatch(u -> u.getSquaredDistance(w.pos()) < 3)) continue;
				if (place(x, who[n % who.length], w, false, 0, 45) == null) continue;
				used.add(w.pos());
				n++;
			}
			if (n < 2) return false;
			x.effect("silence", 1);
			x.sound("glass_tap", Vec3d.ofCenter(used.get(used.size() - 1)), 1);
			return true;
		});
		// You are outside, and it is the one looking out.
		add("window_inside", Category.ENTITY, 2, 2, 1800, Creature.THE_REMNANT, x -> {
			HorrorSave.Home h = Homes.at(x.data(), x.world(), x.player().getBlockPos(), 40);
			if (h == null || !Mc.isOutside(x.player())) return false;
			List<Homes.Window> all = Homes.survey(x.world(), new BlockPos(h.x, h.y, h.z)).windows;
			Collections.shuffle(all, new java.util.Random(x.random().nextLong()));
			for (Homes.Window w : all) {
				double away = Math.sqrt(x.player().squaredDistanceTo(Vec3d.ofCenter(w.pos())));
				if (away < 4 || away > 40 || !Mc.clearLine(x.player(), Vec3d.ofCenter(w.pos().offset(w.out().getOpposite())))) continue;
				if (place(x, Creature.THE_REMNANT, w, true, 0, 60) != null) return true;
			}
			return false;
		});
		add("window_tap", Category.AUDIO, 0, 2.6, 700, null, x -> {
			if (home(x) == null) return false;
			List<Homes.Window> w = windows(x);
			if (w.isEmpty()) return false;
			Vec3d at = Vec3d.ofCenter(w.get(0).pos());
			x.sound("glass_tap", at, 0.8);
			x.later(70 + x.random().nextInt(60), () -> x.sound("glass_tap", at, 1));
			return true;
		});
		add("circling_steps", Category.AUDIO, 0, 2.2, 900, null, x -> {
			HorrorSave.Home h = home(x);
			if (h == null) return false;
			// Once around the outside of the house, past every wall, stopping at the end to breathe.
			double start = x.random().nextDouble() * Math.PI * 2, reach = 8;
			for (int i = 0; i < 26; i++) {
				double a = start + i * Math.PI * 2 / 26;
				Vec3d at = new Vec3d(h.x + Math.cos(a) * reach, x.player().getY(), h.z + Math.sin(a) * reach);
				x.later(1 + i * 9, () -> x.sound("step", at, 0.9));
				if (i == 25) x.later(i * 9 + 30, () -> x.sound("breath", at.add(0, 1.5, 0), 1));
			}
			return true;
		});
		add("roof_steps", Category.AUDIO, 0, 2.2, 900, null, x -> {
			if (home(x) == null) return false;
			int roof = x.world().getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x.player().getBlockX(), x.player().getBlockZ());
			if (roof - x.player().getY() > 14) return false;
			Vec3d from = x.behind(7);
			Vec3d to = Mc.pos(x.player());
			for (int i = 0; i < 9; i++) {
				Vec3d at = from.lerp(to, i / 8.0);
				x.later(1 + i * 11, () -> x.sound("minecraft:block.wood.step", new Vec3d(at.x, roof, at.z), 0.9));
			}
			x.later(130, () -> x.sound("crawl", new Vec3d(to.x, roof, to.z), 0.9));
			return true;
		});
		add("door_scratch", Category.AUDIO, 1, 2.2, 900, null, x -> {
			if (home(x) == null) return false;
			List<BlockPos> doors = Homes.survey(x.world(), x.player().getBlockPos()).doors;
			if (doors.isEmpty()) return false;
			Vec3d at = Vec3d.ofCenter(doors.get(0));
			x.sound("scratch", at, 0.8);
			x.later(90, () -> x.sound("scratch", at, 1));
			x.later(170, () -> x.sound("knock", at, 1));
			return true;
		});
		add("by_your_bed", Category.ENTITY, 2, 2, 1800, Creature.THE_REMNANT, x -> {
			HorrorSave.Home h = Homes.at(x.data(), x.world(), x.player().getBlockPos(), 24);
			if (h == null || !x.director().mayAppear(x.player(), Creature.THE_REMNANT)) return false;
			List<BlockPos> beds = Homes.survey(x.world(), new BlockPos(h.x, h.y, h.z)).beds;
			for (BlockPos bed : beds) {
				for (BlockPos p : BlockPos.iterateOutwards(bed, 2, 0, 2)) {
					if (p.getSquaredDistance(x.player().getBlockPos()) < 9 || !Mc.canStand(x.world(), p, Creature.THE_REMNANT.height)) continue;
					return x.director().spawn(x.player(), Creature.THE_REMNANT, Vec3d.ofBottomCenter(p), Mode.WATCH, 20 * 120, false) != null;
				}
			}
			return false;
		});
		add("house_goes_dark", Category.ENVIRONMENT, 1, 2, 1800, null, x -> {
			if (home(x) == null) return false;
			List<BlockPos> lights = new ArrayList<>(Mc.find(x.player(), 16, 6, HorrorEvents.LIGHTS));
			if (lights.isEmpty()) return false;
			Collections.reverse(lights); // the furthest goes first, so the dark walks towards you
			int step = Math.max(2, 70 / lights.size()), n = Math.min(60, lights.size());
			for (int i = 0; i < n; i++) {
				BlockPos p = lights.get(i);
				x.later(1 + i * step, () -> {
					if (x.illusion(p, Blocks.AIR.getDefaultState(), 16)) x.sound("minecraft:block.fire.extinguish", Vec3d.ofCenter(p), 0.4);
				});
			}
			int end = n * step + 5;
			x.later(end, () -> {
				x.effect("dark", 110);
				x.sound("drone", x.player().getEyePos(), 0.7);
			});
			x.later(end + 60, () -> x.sound("breath", x.behind(1.3), 1));
			x.later(end + 95, () -> {
				if (!peek(x, Creature.THE_TENANT, 0)) peek(x, Creature.PALE_WITNESS, 0);
			});
			return true;
		});
		add("home_message", Category.CHAT, 1, 2, 900, null, x -> {
			HorrorSave.Home h = home(x);
			if (h == null) return false;
			Homes.Survey s = Homes.survey(x.world(), x.player().getBlockPos());
			List<String> lines = new ArrayList<>();
			if (!s.windows.isEmpty()) {
				lines.add("there are " + s.windows.size() + " panes of glass in this house. it has looked through all of them.");
				lines.add("you should cover the windows.");
				lines.add("do not check the " + side(s.windows.get(0).out()) + " window.");
			} else {
				lines.add("no windows. clever. it had to come and find the door.");
			}
			if (!s.beds.isEmpty()) lines.add("your bed was warm before you got into it.");
			if (s.storage.size() > 1) lines.add(s.storage.size() + " chests. it opened every one, and put everything back.");
			if (s.doors.size() == 1) lines.add("one door. you only built one way out.");
			long minutes = h.seconds / 60;
			if (minutes > 5) lines.add("you have been inside this house for " + minutes + " minutes. so has it.");
			x.say(lines.get(x.random().nextInt(lines.size())));
			return true;
		});
	}

	private static String side(Direction d) {
		return d.asString();
	}

	/** The player's own home, if they are inside it. */
	static HorrorSave.Home home(HorrorContext x) {
		return Homes.roofed(x.world(), x.player().getBlockPos()) ? Homes.at(x.data(), x.world(), x.player().getBlockPos(), 18) : null;
	}

	/** Windows around the player: ones they could see through first, and of those, ones they are not looking at. */
	private static List<Homes.Window> windows(HorrorContext x) {
		record Ranked(Homes.Window w, double rank) {}
		Vec3d eye = x.player().getEyePos(), look = x.player().getRotationVec(1F);
		List<Ranked> all = new ArrayList<>();
		for (Homes.Window w : Homes.survey(x.world(), x.player().getBlockPos()).windows) {
			Vec3d at = Vec3d.ofCenter(w.pos().offset(w.out()));
			double away = at.distanceTo(eye);
			if (away < 2.5) continue;
			double rank = x.random().nextDouble() * 0.6 + away * 0.05;
			if (!Mc.clearLine(x.player(), at)) rank += 2;
			if (look.dotProduct(at.subtract(eye).normalize()) > 0.55) rank += 0.5;
			all.add(new Ranked(w, rank));
		}
		all.sort(java.util.Comparator.comparingDouble(Ranked::rank));
		return new ArrayList<>(all.stream().map(Ranked::w).toList());
	}

	/** @param more how many other windows it moves on to after this one */
	static boolean peek(HorrorContext x, Creature c, int more) {
		if (home(x) == null) return false;
		for (Homes.Window w : windows(x)) if (place(x, c, w, false, more, 60) != null) return true;
		return false;
	}

	/** Stands a creature against the glass with its face in the window, whatever floor that is on. */
	private static WatcherEntity place(HorrorContext x, Creature c, Homes.Window w, boolean inside, int more, int seconds) {
		if (!x.director().mayAppear(x.player(), c)) return null;
		Direction d = inside ? w.out().getOpposite() : w.out();
		BlockPos cell = w.pos().offset(d);
		if (!x.world().getBlockState(cell).getCollisionShape(x.world(), cell).isEmpty()) return null;
		for (WatcherEntity o : x.director().watchers()) if (o.squaredDistanceTo(Vec3d.ofCenter(cell).add(0, -c.face(), 0)) < 1.5) return null;
		Vec3d at = Vec3d.ofCenter(w.pos()).add(d.getOffsetX() * 0.95, 0.12 - c.face(), d.getOffsetZ() * 0.95);
		WatcherEntity e = x.director().spawn(x.player(), c, at, Mode.PEER, seconds * 20, false);
		if (e != null) e.lookThrough(w.pos(), d, more);
		return e;
	}

	/** It has been noticed and has let go of the window. */
	public static void leftWindow(ServerPlayerEntity p, WatcherEntity e, BlockPos glass, Direction side, int more) {
		HorrorDirector dir = HorrorDirector.get();
		HorrorContext x = new HorrorContext(dir, p, dir.data(p));
		BlockPos cell = glass.offset(side);
		if (x.world().getBlockState(cell).isAir()) x.illusion(cell, ModBlocks.print(side, x.random().nextInt(4)), 150);
		if (more > 0) {
			x.later(50 + x.random().nextInt(110), () -> {
				if (peek(x, e.creature, more - 1)) x.sound("crawl", x.behind(8), 0.8);
			});
			return;
		}
		boolean attacks = x.stage() >= 3 && !p.isCreative() && DnConfig.get().creature(e.creature).aggression > 0;
		if (attacks && x.random().nextInt(4) == 0) {
			x.later(60, () -> {
				x.sound("minecraft:block.glass.break", Vec3d.ofCenter(glass), 1);
				x.effect("dark", 50);
			});
			x.later(90, () -> x.spawn(Creature.THE_TENANT, 8, 16, 180, 90, Mode.WATCH, 45, false));
		} else if (x.random().nextInt(2) == 0) {
			List<BlockPos> doors = Homes.survey(x.world(), p.getBlockPos()).doors;
			if (!doors.isEmpty()) x.later(70, () -> x.sound("knock", Vec3d.ofCenter(doors.get(0)), 1));
		}
	}

	/** Somebody standing in the garden, in line with a window you can see out of. */
	private static boolean yard(HorrorContext x) {
		if (home(x) == null || !x.director().mayAppear(x.player(), Creature.PALE_WITNESS)) return false;
		Vec3d eye = x.player().getEyePos();
		for (Homes.Window w : windows(x)) {
			Vec3d glass = Vec3d.ofCenter(w.pos());
			Vec3d way = glass.subtract(eye).multiply(1, 0, 1).normalize();
			for (int i = 0; i < 4; i++) {
				Vec3d at = glass.add(way.multiply(9 + x.random().nextDouble() * 10));
				int bx = (int) Math.floor(at.x), bz = (int) Math.floor(at.z);
				if (!x.world().isChunkLoaded(bx >> 4, bz >> 4)) continue;
				int top = x.world().getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, bx, bz);
				if (Math.abs(top - x.player().getY()) > 8 || !Mc.canStand(x.world(), new BlockPos(bx, top, bz), Creature.PALE_WITNESS.height)) continue;
				Vec3d stand = new Vec3d(bx + 0.5, top, bz + 0.5);
				if (!Mc.clearLine(x.player(), stand.add(0, Creature.PALE_WITNESS.face(), 0))) continue;
				return x.director().spawn(x.player(), Creature.PALE_WITNESS, stand, Mode.WATCH, 20 * 70, false) != null;
			}
		}
		return false;
	}

	/** Called when a player lies down. Sometimes something would rather they did not. */
	static void asleep(HorrorContext x) {
		HorrorSave.PlayerData d = x.data();
		if (d.safe || !DnConfig.get().home.interruptSleep || !DnConfig.get().home.enabled || d.stage() < 1 || d.cooldowns.containsKey("sleep_scare") || x.random().nextInt(3) != 0) return;
		d.cooldowns.put("sleep_scare", 2400.0);
		x.later(30, () -> x.sound("breath", x.player().getEyePos().add(0.6, 0, 0), 0.9));
		x.later(62, () -> {
			if (!x.player().isSleeping()) return;
			x.player().wakeUp(true, true);
			x.effect("vignette", 160);
			x.sound("sting", x.player().getEyePos(), 0.8);
			x.say(x.pick("you were asleep for a moment. it moved.", "not yet.", "it would like you to stay awake."));
			x.later(6, () -> {
				if (x.spawn(Creature.THE_REMNANT, 2, 4, 0, 60, Mode.GLIMPSE, 8, false) == null) peek(x, Creature.PALE_WITNESS, 0);
			});
		});
	}
}
