package com.doctornowhere.mission;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Loot;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Work that nobody else wanted. */
final class Dark {
	private Dark() {}

	/** For one person's ears. */
	private static void hear(ServerPlayerEntity p, String id, double angle, double far, float volume, float pitch) {
		Net.sound(p, id, Mc.around(p, angle, far).add(0, 1.4, 0), volume, pitch);
	}

	private static void think(List<ServerPlayerEntity> all, String s) {
		for (ServerPlayerEntity p : all) p.sendMessage(Text.literal(s).formatted(Formatting.GRAY, Formatting.ITALIC), false);
	}

	/** A plane, a case, and a radio that is still switched on. */
	static final class Wreck extends Mission {
		private Vec3d bag;

		@Override
		protected void stage() {
			props.clearing(place.x, place.z, 9);
			VehicleEntity v = VehicleEntity.hulk(w, place.add(0, 0.2, 0), VehicleEntity.Kind.HULK, side, r.nextInt(360), 14);
			if (v != null) things.add(v);
			for (int i = 0; i < 16; i++) {
				double a = 0.6 + (r.nextDouble() - 0.5) * 0.7, d = 3 + i * 1.1;
				props.on(place.x + Math.cos(a) * d, place.z + Math.sin(a) * d, (i % 3 == 0 ? Blocks.COAL_BLOCK : i % 3 == 1 ? Blocks.COARSE_DIRT : Blocks.GRAY_CONCRETE).getDefaultState());
			}
			for (int i = 0; i < 4; i++) props.on(place.x + r.nextInt(9) - 4, place.z + r.nextInt(9) - 4, Blocks.CAMPFIRE.getDefaultState());
			bag = ground(place.x + 2.5, place.z - 2.5);
			props.put(bag, Blocks.BARREL.getDefaultState());
			body(side, around(place, 2.2, 4));
		}

		@Override
		protected void second() {
			if (step == 0) {
				goal = "Find the case in the wreck";
				target = bag;
				if (t % 16 == 6) {
					sound("radio", place.add(0, 1, 0), 1.2F, 0.7F, 40);
					String[] say = {"...can anybody hear me. I am still in here...", "...I can see your light. Come round to the other side...", "...do not take the case. I need the case...", "...there is somebody sitting next to me..."};
					for (ServerPlayerEntity p : crew()) if (p.squaredDistanceTo(place) < 30 * 30) p.sendMessage(Text.literal("[Radio] " + say[t / 16 % 4]).formatted(Formatting.DARK_AQUA, Formatting.ITALIC), false);
				}
				if (work(bag, 3.2, 6, "getting the case out")) {
					step = 1;
					double a = Math.atan2(place.z - from.z(), place.x - from.x());
					for (int i = 0; i < more(5, 1.5); i++) {
						SoldierEntity s = foe(i == 0 ? Role.OFFICER : Role.REGULAR, around(place, a + (i - 2) * 0.16, 46));
						if (s != null) {
							s.station(null, 1);
							s.orders = place;
						}
					}
					tell("Somebody else has seen the smoke.", Formatting.RED);
					later(20 * 7, () -> {
						think(crew(), "The radio in the wreck says your name, and then it says thank you.");
						beast(r.nextBoolean() ? Creature.THE_UNDERSTUDY : Creature.THE_TENANT, place.add(1, 0, 1), WatcherEntity.Mode.STALK);
					});
				}
				return;
			}
			goal = "Bring the case to " + from.name();
			target = new Vec3d(from.x(), place.y, from.z());
			ServerPlayerEntity p = nearest(target);
			if (p != null && from.distance(p.getX(), p.getZ()) < from.size().radius + 6) win("They sign for the case without opening it.");
		}
	}

	/** Three boxes, and what the hum brings. */
	static final class Mast extends Mission {
		private final List<Vec3d> boxes = new ArrayList<>();
		private int hum;

		@Override
		protected void stage() {
			props.clearing(place.x, place.z, 12);
			BlockPos c = props.mast(place.x, place.z, 17);
			for (int i = 0; i < 3; i++) {
				Vec3d g = around(place, i * 2.09, 7);
				BlockPos b = BlockPos.ofFloored(g);
				props.put(b, Blocks.IRON_BLOCK);
				props.put(b.up(), Blocks.OBSERVER);
				boxes.add(g);
			}
			props.ring(place.x, place.z, 10, Blocks.SPRUCE_FENCE, Math.atan2(from.z() - place.z, from.x() - place.x));
			props.lamp(place.x + 3, place.z + 3);
			props.barrel(place.x - 3, place.z + 3, Loot.Kind.WORKSHOP);
			hum = c.getY();
		}

		@Override
		protected void second() {
			need = 3;
			done = 3 - boxes.size();
			if (step == 0) {
				goal = "Repair the boxes at the foot of the mast";
				ServerPlayerEntity p = nearest(place);
				target = p == null ? place : boxes.stream().min(java.util.Comparator.comparingDouble(p::squaredDistanceTo)).orElse(place);
				for (Vec3d b : List.copyOf(boxes)) if (work(b, 3, 10, "repairing the box")) {
					boxes.remove(b);
					props.put(BlockPos.ofFloored(b).up(), Blocks.REDSTONE_LAMP.getDefaultState().with(net.minecraft.state.property.Properties.LIT, true));
					sound("drone", place.add(0, 8, 0), 1.5F, 0.6F + 0.15F * (3 - boxes.size()), 60);
					come(3 - boxes.size());
				}
				if (!boxes.isEmpty()) return;
				step = 1;
				left = 60;
				props.put(new BlockPos(BlockPos.ofFloored(place).getX(), hum + 17, BlockPos.ofFloored(place).getZ()), Blocks.REDSTONE_LAMP.getDefaultState().with(net.minecraft.state.property.Properties.LIT, true));
				tell("It hums. A minute until it has warmed up. Do not let them touch it.", Formatting.YELLOW);
				return;
			}
			goal = "Keep them away from the mast";
			target = place;
			if (t % 4 == 0) sound("drone", place.add(0, 10, 0), 1.6F, 1F, 70);
			beasts.removeIf(b -> b.isRemoved() || !b.isAlive());
			if (left % 22 == 18 && left > 10) come(3);
			for (WatcherEntity b : beasts) if (Math.hypot(b.getX() - place.x, b.getZ() - place.z) < 2.6) left = Math.min(60, left + 3); // it stops while they lean on it
			if (left <= 0) win("Somebody on the other end says good evening.");
		}

		private void come(int n) {
			Creature[] c = {Creature.HOLLOW_SWARM, Creature.THE_KENNEL, Creature.THE_MAW, Creature.THE_CHOIR};
			for (int i = 0; i < more(n, 0.8); i++) {
				WatcherEntity b = beast(c[r.nextInt(n > 2 ? 4 : 3)], around(place, r.nextDouble() * 6.28, 30 + r.nextInt(8)), WatcherEntity.Mode.HUNT);
				if (b != null) b.setHealth(b.getMaxHealth() * 0.6F);
			}
		}
	}

	/** Eight of them. Not everybody lies still. */
	static final class Tags extends Mission {
		private final List<Entity> bodies = new ArrayList<>();
		private int began, rose;

		@Override
		protected boolean helped() {
			return false;
		}

		@Override
		protected void stage() {
			for (int i = 0; i < 8; i++) {
				Vec3d at = around(place, i * 0.79 + r.nextDouble() * 0.4, 5 + r.nextInt(17));
				var q = Mc.standNear(w, at, 2F);
				if (q.isEmpty()) continue;
				CorpseEntity c = body(side, q.get());
				if (c != null) bodies.add(c);
				if (i % 2 == 0) props.on(at.x + 1, at.z, ModBlocks.blood(i % 4));
			}
			began = bodies.size();
			for (int i = 0; i < 10; i++) props.on(place.x + r.nextInt(37) - 18, place.z + r.nextInt(37) - 18, (i % 3 == 0 ? ModBlocks.SANDBAGS : i % 3 == 1 ? Blocks.STRIPPED_SPRUCE_LOG : ModBlocks.BARBED_WIRE).getDefaultState());
		}

		@Override
		protected void second() {
			need = began;
			done = began - bodies.size();
			goal = "Collect the tags";
			ServerPlayerEntity p = nearest(place);
			Entity next = p == null || bodies.isEmpty() ? null : bodies.stream().min(java.util.Comparator.comparingDouble(p::squaredDistanceTo)).get();
			target = next == null ? null : Mc.pos(next);
			if (t % 23 == 11 && p != null) hear(p, r.nextBoolean() ? "breath" : "whisper", r.nextInt(360), 5, 0.9F, 0.8F);
			for (Entity e : List.copyOf(bodies)) if (work(Mc.pos(e), 2.6, 3, "taking the tag")) {
				bodies.remove(e);
				int k = r.nextInt(5);
				ServerPlayerEntity by = nearest(Mc.pos(e));
				if (rose < 3 && done > 0 && (k == 0 || began - bodies.size() == 5) && by != null) { // that one had not finished
					rose++;
					Vec3d at = Mc.pos(e);
					e.discard();
					Net.effect(by, "static", 14);
					sound("crunch", at, 1.2F, 0.8F, 30);
					WatcherEntity b = beast(r.nextBoolean() ? Creature.THE_REMNANT : Creature.THE_UNDERSTUDY, at, WatcherEntity.Mode.HUNT);
					if (b != null) {
						b.rises();
						b.setHealth(b.getMaxHealth() * 0.6F);
					}
					think(List.of(by), "The tag has your name on it.");
				} else if (by != null) {
					String[] s = {"The tag says he was nineteen.", "There are two tags on this one. Different names.", "It is warm.", "He has been dead for a week. His watch is right.", "His eyes are shut. They were not, a moment ago."};
					if (r.nextInt(2) == 0) think(List.of(by), s[r.nextInt(s.length)]);
				}
				break;
			}
			if (!bodies.isEmpty()) return;
			goal = "Get out of there";
			target = null;
			if (!at(place, 38)) win(began + " tags. " + (began + 1) + " when they count them again.");
		}
	}

	/** Three men in a trench. Then four. */
	static final class Watch extends Mission {
		private SoldierEntity extra;
		private int counted;

		@Override
		protected boolean helped() {
			return false;
		}

		@Override
		protected void stage() {
			BlockPos c = BlockPos.ofFloored(place);
			for (int a = -7; a <= 7; a++) {
				for (int b = -1; b <= 1; b++) {
					BlockPos p = new BlockPos(c.getX() + a, props.ground(c.getX() + a, c.getZ() + b), c.getZ() + b);
					for (int k = 0; k < 2; k++) props.put(p.down(k + 1), Blocks.AIR);
					props.put(p.down(3), b == 0 ? Blocks.SPRUCE_PLANKS : Blocks.PACKED_MUD);
				}
				props.on(c.getX() + a + 0.5, c.getZ() + 2.5, ModBlocks.SANDBAGS.getDefaultState());
				if (a % 2 == 0) props.on(c.getX() + a + 0.5, c.getZ() + 9.5, ModBlocks.BARBED_WIRE.getDefaultState());
			}
			BlockPos step = new BlockPos(c.getX() - 8, props.ground(c.getX() - 8, c.getZ()), c.getZ());
			props.put(step.down(), Blocks.AIR);
			props.put(new BlockPos(c.getX() + 6, props.ground(c.getX() + 6, c.getZ()), c.getZ()), Blocks.LANTERN);
			place = Vec3d.ofBottomCenter(new BlockPos(c.getX(), props.ground(c.getX(), c.getZ()), c.getZ()));
			Role[] of = {Role.OFFICER, Role.REGULAR, Role.GUNNER};
			for (int i = 0; i < 3; i++) friend(of[i], place.add(i * 4 - 4, 0, 0));
			left = 5 * 60 + 30;
			w.setTimeOfDay(w.getTimeOfDay() - w.getTimeOfDay() % 24000 + Math.max(w.getTimeOfDay() % 24000, 0));
			tell("\"Three of us. Remember that. Three.\"");
		}

		private int count() {
			return standing(friends);
		}

		@Override
		protected void second() {
			goal = step < 2 ? "Sit with them until it gets light" : step == 2 ? "There were three of them. Count" : "Hold the trench";
			target = place;
			int past = 5 * 60 + 30 - left;
			ServerPlayerEntity p = nearest(place);
			if (p == null) return;
			if (count() == 0 && past > 5) {
				lose("There was nobody left to sit with.");
				return;
			}
			if (past == 25) {
				sound("knock", place.add(3, -2, 0), 1.4F, 0.6F, 24);
				think(crew(), "Something knocks. From under the boards.");
			} else if (past == 34) {
				sound("knock", place.add(-3, -2, 0), 1.6F, 0.6F, 24);
				friends.get(0).say("scared", 1.2F);
			} else if (past == 60) {
				Vec3d out = place.add(4, 0.5, 26);
				sound("cry", out, 2.2F, 0.9F, 60);
				tell("\"Help me. I am just out here. Please.\"", Formatting.GRAY, Formatting.ITALIC);
				later(80, () -> tell("\"Nobody goes. That is Pavel. We buried Pavel.\"", Formatting.GOLD));
			} else if (past == 78) sound("cry", place.add(-6, 0.5, 18), 2.2F, 0.75F, 60);
			else if (past == 96) sound("cry", place.add(0, 0.5, 9), 2F, 0.6F, 60);
			else if (past == 110) {
				step = 1;
				think(crew(), "It has stopped calling. You can hear somebody walking up and down behind you.");
			} else if (past == 130) { // and now there are four
				for (ServerPlayerEntity q : crew()) Net.effect(q, "dark", 30);
				extra = friend(Role.FAKE, place.add(6, 0, 0));
				if (extra != null) {
					friends.remove(extra);
					things.add(extra);
					extra.stance(SoldierEntity.SITTING);
				}
				step = 2;
			} else if (past == 150) tell("\"Count us again, would you?\"");
			if (step == 2) {
				if (extra == null || extra.isRemoved() || !extra.isAlive()) {
					step = 3;
					bonus += 15;
					extras.add("you counted right");
					hunt(2);
					return;
				}
				if (past > 195) { // nobody counted
					step = 3;
					com.doctornowhere.survival.Life.reveal(extra, p);
					hunt(1);
				}
			}
			if (step == 3 && (past == 235 || past == 275)) hunt(2);
			if (left > 0) return;
			int lived = count();
			bonus += (lived - 1) * 12;
			if (lived == 3) extras.add("all three of them");
			win("It is light. " + lived + " of them walk home.");
		}

		private void hunt(int n) {
			tell("\"Wire! Look at the wire!\"", Formatting.RED);
			for (int i = 0; i < more(n, 0.7); i++) {
				WatcherEntity b = beast(i % 2 == 0 ? Creature.THE_MAW : Creature.HOLLOW_SWARM, place.add(r.nextInt(21) - 10, 0, 24 + r.nextInt(8)), WatcherEntity.Mode.HUNT);
				if (b != null) b.setHealth(b.getMaxHealth() * 0.6F);
			}
		}
	}

	/** While the candles burn. */
	static final class Candles extends Mission {
		private int began;

		@Override
		protected boolean quiet() {
			return step == 0;
		}

		@Override
		protected void stage() {
			props.clearing(place.x, place.z, 9);
			for (int i = 0; i < 14; i++) {
				double a = i / 14.0 * Math.PI * 2;
				props.on(place.x + Math.cos(a) * 5, place.z + Math.sin(a) * 5, Blocks.BLACK_CANDLE.getDefaultState().with(net.minecraft.state.property.Properties.CANDLES, 1 + i % 4).with(net.minecraft.state.property.Properties.LIT, true));
			}
			BlockPos c = BlockPos.ofFloored(place);
			for (int k = 0; k < 6; k++) props.put(c.up(k), k == 5 ? Blocks.CARVED_PUMPKIN : Blocks.STRIPPED_DARK_OAK_WOOD);
			for (int i = 0; i < 2; i++) {
				SoldierEntity s = friend(Role.PRISONER, place.add(i == 0 ? 1.6 : -1.6, 0, 1.4));
				if (s != null) s.stance(SoldierEntity.SITTING);
			}
			began = friends.size();
			for (int i = 0; i < more(6, 1.7); i++) {
				SoldierEntity s = foe(i == 0 ? Role.OFFICER : Role.REGULAR, around(place, i * 1.05 + 0.3, 6.6));
				if (s == null) continue;
				s.stance(SoldierEntity.WORSHIP);
				s.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES, place.add(0, 2, 0));
			}
			left = 4 * 60;
		}

		@Override
		protected void raise() {
			super.raise();
			for (SoldierEntity s : foes) if (s.stance() == SoldierEntity.WORSHIP) s.stance(SoldierEntity.NORMAL);
		}

		@Override
		protected void second() {
			friends.removeIf(s -> !s.isAlive() || s.isRemoved());
			target = place;
			if (step == 0) {
				goal = alarm ? "Get to the two of them" : "Get to the two of them before the candles are down";
				if (t % 13 == 3) sound("chant", place, 1.8F, 1F, 60);
				if (left == 60) think(crew(), "The singing gets faster.");
				if (work(place, 4, 5, "cutting them loose")) {
					step = 1;
					left = -1;
					for (SoldierEntity s : friends) {
						s.stance(SoldierEntity.NORMAL);
						s.feel(SoldierEntity.SCARED, 400);
					}
					raise();
					tell("Get them out of there.", Formatting.GREEN);
					return;
				}
				if (left == 0) {
					sound("choir", place, 3F, 0.5F, 80);
					for (ServerPlayerEntity p : crew()) Net.effect(p, "dark", 60);
					friends.forEach(Entity::discard);
					for (int i = 0; i < 2; i++) beast(Creature.THE_CHOIR, place, WatcherEntity.Mode.HUNT);
					lose("The candles are down. There is nobody in the circle any more.");
				}
				return;
			}
			if (friends.isEmpty()) {
				lose("Neither of them lived.");
				return;
			}
			double a = Math.atan2(from.z() - place.z, from.x() - place.x);
			goal = "Bring them away from here";
			target = around(place, a, 90);
			int i = 0;
			boolean out = true;
			for (SoldierEntity s : friends) {
				ServerPlayerEntity p = nearest(Mc.pos(s));
				if (p != null) follow(s, p, i++, 2.3);
				out &= Math.hypot(s.getX() - place.x, s.getZ() - place.z) > 72;
			}
			if (out) {
				if (friends.size() == began) {
					bonus += 20;
					extras.add("both of them");
				}
				win("They do not say what they were for. They keep looking at their hands.");
			}
		}
	}

	/** No windows, one door, and more than one of them. */
	static final class Mill extends Mission {
		private BlockPos c;
		private int began;

		@Override
		protected void stage() {
			props.clearing(place.x, place.z, 10);
			c = props.hut(BlockPos.ofFloored(ground(place.x, place.z)), 6, 5, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, false);
			for (int a = -6; a <= 6; a++) for (int b = -2; b <= 2; b++) if (Math.abs(a) < 6) for (int k = 0; k < 3; k++) if (a == 0 && Math.abs(b) < 3 && b != 1) props.put(c.add(a, k, b), Blocks.STRIPPED_SPRUCE_LOG);
			props.put(c.add(3, 0, -3), Blocks.SMOOTH_STONE);
			props.put(c.add(3, 1, -3), Blocks.GRINDSTONE);
			for (int i = 0; i < 9; i++) props.put(c.add(r.nextInt(11) - 5, 0, r.nextInt(9) - 5), i % 3 == 0 ? Blocks.HAY_BLOCK.getDefaultState() : i % 3 == 1 ? ModBlocks.remains(i % 3) : ModBlocks.blood(i % 4));
			for (int i = 0; i < 6; i++) props.put(c.add(r.nextInt(11) - 5, 4, r.nextInt(11) - 5), Blocks.COBWEB);
			props.barrel(c.getX() - 4.5, c.getZ() - 4.5, Loot.Kind.HOUSE);
			tell("The door is open. There is flour on the ground in front of it, and something has walked through it. On its hands.");
			Creature[] of = {Creature.THE_STITCHER, Creature.THE_MAW, Creature.HOLLOW_SWARM, Creature.THE_MOURNER};
			for (int i = 0; i < more(2, 0.8); i++) {
				WatcherEntity b = beast(of[(i + r.nextInt(2)) % 4], Vec3d.ofBottomCenter(c.add(i % 2 == 0 ? -4 : 4, 0, -3 + i)), WatcherEntity.Mode.STALK);
				if (b != null) b.setHealth(b.getMaxHealth() * 0.7F);
			}
			began = beasts.size();
		}

		@Override
		protected void second() {
			if (began == 0) {
				win("There was nothing in it. The miller's boots were still warm.");
				return;
			}
			beasts.removeIf(b -> b.isRemoved() || !b.isAlive());
			need = began;
			done = began - beasts.size();
			goal = "Clear the mill";
			target = Vec3d.ofBottomCenter(c);
			ServerPlayerEntity p = nearest(target);
			boolean in = p != null && Math.abs(p.getX() - target.x) < 6 && Math.abs(p.getZ() - target.z) < 6;
			if (in && t % 14 == 5) hear(p, new String[]{"creak", "scratch", "crawl", "breath"}[r.nextInt(4)], r.nextInt(360), 4, 1F, 0.8F + r.nextFloat() * 0.3F);
			if (in && t % 30 == 0) for (WatcherEntity b : beasts) if (b.instinct() != null) b.instinct().errand(Mc.pos(p)); // they know which room you are in
			if (beasts.isEmpty()) win("Nobody will want that flour. But it is empty now.");
		}
	}

	/** Eight people, three farms, one truck. */
	static final class Evacuation extends Mission {
		private final List<SoldierEntity> safe = new ArrayList<>(), led = new ArrayList<>();
		private Vec3d truck;
		private int began;

		@Override
		protected void stage() {
			double a = Math.atan2(from.z() - place.z, from.x() - place.x);
			truck = around(place, a, 16);
			vehicle(VehicleEntity.Kind.PARKED, side, truck, (float) Math.toDegrees(a) - 90);
			SoldierEntity d = friend(Role.REGULAR, truck.add(2, 0, 2));
			if (d != null) friends.remove(d);
			if (d != null) things.add(d);
			for (int i = 0; i < 3; i++) {
				Vec3d g = around(place, a + Math.PI + (i - 1) * 1.1, 24);
				if (!loaded(g, 8)) continue;
				props.clearing(g.x, g.z, 6);
				BlockPos h = props.hut(BlockPos.ofFloored(ground(g.x, g.z)), 3, 3, i % 2 == 0 ? Blocks.OAK_PLANKS : Blocks.BRICKS, Blocks.SPRUCE_PLANKS, true);
				props.lamp(g.x + 3.5, g.z + 5.5);
				for (int k = 0; k < (i == 2 ? 2 : 3); k++) {
					SoldierEntity s = friend(Role.CIVILIAN, Vec3d.ofBottomCenter(h).add(k - 1, 0, 0));
					if (s != null) s.feel(SoldierEntity.SCARED, 20 * 600);
				}
			}
			began = friends.size();
			left = 5 * 60;
			tell("\"It is coming down the valley. Five minutes. Knock, and do not argue with them.\"");
		}

		@Override
		protected void second() {
			friends.removeIf(s -> !s.isAlive() || s.isRemoved());
			led.removeIf(s -> !s.isAlive() || s.isRemoved());
			need = began;
			done = safe.size();
			for (SoldierEntity s : List.copyOf(friends)) {
				ServerPlayerEntity p = nearest(Mc.pos(s));
				if (p != null && p.squaredDistanceTo(s) < 5 * 5) {
					friends.remove(s);
					led.add(s);
					if (r.nextInt(3) == 0) s.say("scared", 1F);
				}
			}
			int i = 0;
			for (SoldierEntity s : List.copyOf(led)) {
				ServerPlayerEntity p = nearest(Mc.pos(s));
				if (p != null) follow(s, p, i++, 2.4);
				if (Math.hypot(s.getX() - truck.x, s.getZ() - truck.z) < 7) {
					led.remove(s);
					safe.add(s);
					things.add(s);
					s.station(truck.add(s.getId() % 3 - 1, 0, 3), 1);
				}
			}
			ServerPlayerEntity p = nearest(place);
			SoldierEntity next = p == null || friends.isEmpty() ? null : friends.stream().min(java.util.Comparator.comparingDouble(p::squaredDistanceTo)).get();
			goal = led.isEmpty() && next != null ? "Fetch them from the farms" : "Bring them to the truck";
			target = led.size() < 4 && next != null ? Mc.pos(next) : truck;
			beasts.removeIf(b -> b.isRemoved() || !b.isAlive());
			if (left < 5 * 60 - 40 && left % 45 == 0 && beasts.size() < 5) for (int k = 0; k < more(left < 120 ? 2 : 1, 0.6); k++) {
				WatcherEntity b = beast(r.nextBoolean() ? Creature.THE_KENNEL : Creature.THE_MAW, around(place, Math.atan2(place.z - from.z(), place.x - from.x()) + r.nextDouble() - 0.5, 44), WatcherEntity.Mode.HUNT);
				if (b != null) b.setHealth(b.getMaxHealth() * 0.6F);
			}
			if (left == 60) tell("\"One minute, and then I drive.\"", Formatting.RED);
			boolean all = friends.isEmpty() && led.isEmpty();
			if (left > 0 && !all) return;
			if (safe.size() < 3) {
				lose("The truck left almost empty.");
				return;
			}
			bonus += (safe.size() - 5) * 8;
			if (safe.size() == began) extras.add("all of them");
			sound("engine_truck", truck, 3F, 1F, 90);
			win(safe.size() + " of " + began + " are on the truck.");
		}
	}
}
