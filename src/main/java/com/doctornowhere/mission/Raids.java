package com.doctornowhere.mission;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Blast;
import com.doctornowhere.war.Loot;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** What there is to do in somebody else's camp. */
final class Raids {
	private Raids() {}

	/** Shells in stacks, a charge, and twenty seconds. */
	static final class Dump extends Mission {
		private final List<Vec3d> stacks = new ArrayList<>();
		private Vec3d set;
		private int fuse;

		@Override
		protected boolean quiet() {
			return true;
		}

		@Override
		protected void stage() {
			camp(3, more(5, 1.5));
			for (int i = 0; i < 3; i++) stacks.add(Vec3d.ofBottomCenter(props.crates(place.x + 4 - i * 4, place.z - 5 - i % 2 * 2, 7)));
			props.barrel(place.x + 6, place.z + 3, Loot.Kind.BARRACKS);
		}

		@Override
		protected void second() {
			if (!alarm) walk(15);
			if (set == null) {
				goal = "Get to the shells and set the charge";
				ServerPlayerEntity p = nearest(place);
				target = p == null ? place : stacks.stream().min(java.util.Comparator.comparingDouble(p::squaredDistanceTo)).orElse(place);
				for (Vec3d s : stacks) if (work(s, 3.2, 6, "setting the charge")) {
					set = s;
					fuse = left = 20;
					tell("Twenty seconds. Run.", Formatting.RED);
				}
				return;
			}
			goal = "Get away from it";
			target = null;
			if (fuse > 0) {
				sound("minecraft:block.note_block.hat", set, 1.5F, fuse < 6 ? 1.8F : 1.2F, 30);
				if (fuse == 5) raise();
				if (--fuse > 0) return;
				Vec3d c = set;
				for (int i = 0; i < 5; i++) {
					int k = i;
					later(i * 7, () -> Blast.at(w, null, k == 0 ? c.add(0, 1, 0) : c.add(r.nextInt(9) - 4, 1, r.nextInt(7) - 3), k == 0 ? 6F : 4F, false, true));
				}
				for (ServerPlayerEntity p : crew()) Net.effect(p, "shake", 30);
				left = -1;
				return;
			}
			goal = "Get out of there";
			if (!at(place, 48)) win("The dump is gone. It could be seen from both towns.");
		}
	}

	/** Three people behind bars, and the way home. */
	static final class Prisoners extends Mission {
		private Vec3d cage;
		private int began, home;

		@Override
		protected boolean quiet() {
			return step == 0;
		}

		@Override
		protected void stage() {
			camp(3, more(6, 1.5));
			BlockPos c = BlockPos.ofFloored(ground(place.x - 5, place.z - 6));
			for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) if (Math.abs(a) == 2 || Math.abs(b) == 2) for (int k = 0; k < 3; k++) props.put(c.add(a, k, b), Blocks.IRON_BARS.getDefaultState());
			for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) props.put(c.add(a, 3, b), Blocks.SPRUCE_SLAB);
			cage = Vec3d.ofBottomCenter(c);
			for (int i = 0; i < 3; i++) {
				SoldierEntity s = friend(Role.PRISONER, cage.add(i - 1, 0, i % 2));
				if (s != null) s.stance(SoldierEntity.SITTING);
			}
			began = friends.size();
		}

		@Override
		protected void second() {
			friends.removeIf(s -> !s.isAlive() || s.isRemoved());
			if (friends.isEmpty() && home == 0) {
				lose("None of them lived.");
				return;
			}
			if (step == 0) {
				if (!alarm) walk(15);
				goal = "Open the cage";
				target = cage;
				if (work(cage, 4.4, 6, "opening the lock")) {
					BlockPos c = BlockPos.ofFloored(cage);
					for (BlockPos b : new BlockPos[]{c.add(2, 0, 0), c.add(2, 1, 0), c.add(-2, 0, 0), c.add(-2, 1, 0), c.add(0, 0, 2), c.add(0, 1, 2), c.add(0, 0, -2), c.add(0, 1, -2)}) props.put(b, Blocks.AIR);
					for (SoldierEntity s : friends) {
						s.stance(SoldierEntity.NORMAL);
						s.feel(SoldierEntity.HAPPY, 200);
					}
					step = 1;
					tell("They can walk. Slowly. Bring them home, or at least two hundred steps from here.", Formatting.GREEN);
					later(100, this::raise);
				}
				return;
			}
			ServerPlayerEntity p = nearest(Mc.pos(friends.isEmpty() ? hands.get(0) : friends.get(0)));
			double a = Math.atan2(from.z() - place.z, from.x() - place.x);
			target = around(place, a, 150);
			goal = "Bring them back towards " + from.name();
			done = home;
			need = began;
			int i = 0;
			for (SoldierEntity s : List.copyOf(friends)) {
				if (p != null) follow(s, p, i++, 2.5);
				if (Math.hypot(s.getX() - place.x, s.getZ() - place.z) > 142 || Math.hypot(s.getX() - target.x, s.getZ() - target.z) < 12) {
					home++;
					friends.remove(s);
					things.add(s);
					s.station(null, 1);
					s.orders = new Vec3d(from.x(), s.getY(), from.z());
					tell("One of them knows the way from here.", Formatting.GREEN);
				}
			}
			if (friends.isEmpty()) {
				bonus += (home - 2) * 20;
				if (home == began) extras.add("all of them");
				win(home + " of " + began + " came home.");
			}
		}
	}

	/** He has to live. */
	static final class Officer extends Mission {
		private SoldierEntity man;

		@Override
		protected boolean quiet() {
			return step == 0;
		}

		@Override
		protected void stage() {
			camp(3, more(6, 1.5));
			man = foe(Role.OFFICER, around(place, 3.6, 7));
			if (man != null) man.addCommandTag("wanted");
		}

		@Override
		protected void second() {
			if (man == null || man.isRemoved() || !man.isAlive()) {
				if (step < 2) {
					bonus -= 50;
					win("He is dead. His papers have to do.");
				} else lose("He did not make it.");
				return;
			}
			target = Mc.pos(man);
			if (step == 0) {
				if (!alarm) walk(15);
				goal = "Find the officer. Do not kill him";
				int left = 0;
				for (SoldierEntity s : foes) if (s != man && up(s) && s.squaredDistanceTo(man) < 26 * 26) left++;
				if (man.getHealth() < man.getMaxHealth() * 0.55F || alarm && left == 0) {
					man.stance(SoldierEntity.SURRENDER);
					man.setTarget(null);
					man.station(Mc.pos(man), 1);
					man.say("plead", 1.6F);
					step = 1;
				}
			} else if (step == 1) {
				goal = "Tie his hands";
				if (work(Mc.pos(man), 3, 4, "tying his hands")) {
					man.stance(SoldierEntity.NORMAL);
					foes.remove(man);
					things.add(man);
					man.foe = p -> false;
					man.setTarget(null);
					man.gun = null;
					man.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, net.minecraft.item.ItemStack.EMPTY);
					step = 2;
					raise();
					tell("He walks in front of nobody. Take him to " + from.name() + ".", Formatting.GREEN);
				}
			} else {
				goal = "Bring him to " + from.name();
				target = new Vec3d(from.x(), place.y, from.z());
				ServerPlayerEntity p = nearest(Mc.pos(man));
				if (p != null) follow(man, p, 0, 1.8);
				if (from.distance(man.getX(), man.getZ()) < from.size().radius + 14) win("He is sitting in a room without a window now.");
			}
		}
	}

	/** One man, and everybody who is paid to stand around him. */
	static final class Commander extends Mission {
		private SoldierEntity man;
		private BlockPos house;

		@Override
		protected boolean quiet() {
			return step == 0;
		}

		@Override
		protected void stage() {
			camp(2, more(6, 2));
			house = props.hut(BlockPos.ofFloored(ground(place.x + 8, place.z - 8)), 3, 3, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_SLAB, true);
			man = foe(Role.OFFICER, Vec3d.ofBottomCenter(house));
			if (man != null) {
				var h = man.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.MAX_HEALTH);
				if (h != null) h.setBaseValue(120);
				man.setHealth(120);
				man.outfit(3, true);
			}
			for (int i = 0; i < more(2, 0.7); i++) foe(Role.ELITE, Vec3d.ofBottomCenter(house).add(i * 2 - 1, 0, 5));
			props.barrel(house.getX() + 1.5, house.getZ() - 1.5, Loot.Kind.ARMORY);
		}

		@Override
		protected void second() {
			if (step == 0) {
				if (!alarm) walk(16);
				goal = "Find the commander";
				target = man != null && man.isAlive() && (alarm || at(Mc.pos(man), 30)) ? Mc.pos(man) : Vec3d.ofBottomCenter(house);
				if (alarm && t % 40 == 0 && standing(foes) < 8) { // they come to him, not to you
					for (int i = 0; i < 2; i++) foe(Role.REGULAR, around(place, r.nextDouble() * 6.28, 30));
				}
				if (man == null || !man.isAlive() || man.isRemoved()) {
					step = 1;
					raise();
					tell("That was him. Now leave.", Formatting.GOLD);
				}
				return;
			}
			goal = "Get away";
			target = null;
			if (!at(place, 60) || standing(foes) == 0) win("Their commander is dead. They are already arguing about who is next.");
		}
	}

	/** Counting tents. */
	static final class Recon extends Mission {
		private final Vec3d[] spots = new Vec3d[3];
		private final int[] seen = new int[3];

		@Override
		protected boolean quiet() {
			return true;
		}

		@Override
		protected void stage() {
			camp(5, more(8, 1));
			spots[0] = place;
			spots[1] = Vec3d.ofBottomCenter(props.crates(place.x - 9, place.z + 6, 8));
			vehicle(VehicleEntity.Kind.PARKED, foe, ground(place.x + 11, place.z + 5), 40);
			spots[2] = ground(place.x + 11, place.z + 5);
		}

		@Override
		protected void second() {
			walk(17);
			if (alarm && step < 5) { // once
				bonus -= 60;
				step = 5;
			}
			need = 3;
			done = 0;
			String[] what = {"the tents", "the stores", "the tank"};
			int next = -1;
			for (int i = 0; i < 3; i++) {
				if (seen[i] >= 7) {
					done++;
					continue;
				}
				if (next < 0) next = i;
				for (ServerPlayerEntity p : crew()) {
					Vec3d to = spots[i].add(0, 1, 0), way = to.subtract(p.getEyePos());
					double d = way.length();
					if (d < 14 || d > 75 || way.normalize().dotProduct(p.getRotationVec(1F)) < 0.985 || !clear(p, to)) continue;
					seen[i]++;
					p.sendMessage(net.minecraft.text.Text.literal("Counting " + what[i] + " " + "|".repeat(seen[i] * 3)).formatted(Formatting.YELLOW), true);
					if (seen[i] == 7) {
						Net.sound(p, "minecraft:item.book.page_turn", p.getEyePos(), 0.8F, 1F);
						Skill.STEALTH.learn(p, 12);
					}
					break;
				}
			}
			if (next >= 0) {
				goal = "Look at " + what[next] + " from a distance, until you have counted";
				target = spots[next];
				return;
			}
			goal = "Get away without being seen";
			target = null;
			if (!at(place, 70)) win(alarm ? "You counted them. They counted you." : "Eleven tents, one tank, and nobody knows that anybody knows.");
		}

		private boolean clear(ServerPlayerEntity p, Vec3d to) {
			Vec3d from = p.getEyePos(), way = to.subtract(from);
			double far = way.length();
			for (double d = 1; d < far - 4; d += 0.5) { // between leaves there is always something to see
				var s = w.getBlockState(BlockPos.ofFloored(from.add(way.multiply(d / far))));
				if (s.isOpaqueFullCube() && !s.isIn(net.minecraft.registry.tag.BlockTags.LEAVES) && !s.isIn(net.minecraft.registry.tag.BlockTags.LOGS)) return false;
			}
			return true;
		}
	}

	/** Two tubes that go on until somebody stops them. */
	static final class Mortars extends Mission {
		private final List<VehicleEntity> tubes = new ArrayList<>();

		@Override
		protected void before() {
			super.before();
			if (age % 14 == 5) {
				sound("blast_far", new Vec3d(from.x(), place.y, from.z()), 2F, 0.8F, 400);
				goal = "Follow the sound";
			}
		}

		@Override
		protected void stage() {
			camp(2, more(5, 1.5));
			for (int i = 0; i < 2; i++) {
				Vec3d at = dry(place, 0.86 + i * 1.42, 9);
				props.ring(at.x, at.z, 2.6, com.doctornowhere.block.ModBlocks.SANDBAGS, -1.57);
				VehicleEntity v = vehicle(VehicleEntity.Kind.MORTAR, foe, at, 0);
				if (v == null) continue;
				tubes.add(v);
				foe(Role.REGULAR, at.add(0.8, 0, -0.8));
			}
		}

		@Override
		protected void second() {
			tubes.removeIf(v -> v.isRemoved());
			need = 2;
			done = 2 - tubes.size();
			if (tubes.isEmpty()) {
				goal = "Get out of there";
				target = null;
				if (!at(place, 40) || standing(foes) == 0) win("It is quiet over the town tonight.");
				return;
			}
			goal = "Destroy both mortars: crouch next to one, or blow it up";
			ServerPlayerEntity p = nearest(place);
			VehicleEntity v = p == null ? tubes.get(0) : tubes.stream().min(java.util.Comparator.comparingDouble(p::squaredDistanceTo)).get();
			target = Mc.pos(v);
			if (t % 9 == 0) for (VehicleEntity x : tubes) { // over your heads, at people you cannot see
				w.spawnParticles(net.minecraft.particle.ParticleTypes.LARGE_SMOKE, x.getX(), x.getY() + 1.6, x.getZ(), 12, 0.2, 0.6, 0.2, 0.05);
				sound("cannon", Mc.pos(x), 3F, 1.4F, 120);
			}
			if (work(target, 3, 5, "putting a charge in the tube")) {
				v.discard();
				tubes.remove(v);
				Vec3d where = target.add(0, 0.6, 0);
				later(50, () -> Blast.at(w, null, where, 3F, false, false));
				tell("Two seconds!", Formatting.RED);
			}
		}
	}

	/** Theirs, until you turn the key. */
	static final class Steal extends Mission {
		private VehicleEntity truck;

		@Override
		protected boolean quiet() {
			return step == 0;
		}

		@Override
		protected void stage() {
			camp(3, more(6, 1.5));
			double a = Math.atan2(from.z() - place.z, from.x() - place.x);
			truck = vehicle(VehicleEntity.Kind.TRUCK, com.doctornowhere.war.Faction.FREE_CAMPS, around(place, a + 0.9, 11).add(0, 0.2, 0), (float) Math.toDegrees(a) - 90);
			if (truck != null) truck.fuel(1200);
		}

		@Override
		protected void second() {
			if (truck == null || truck.isRemoved()) {
				lose("The truck is burning. That was the wrong way round.");
				return;
			}
			target = Mc.pos(truck);
			boolean in = truck.getPassengerList().stream().anyMatch(e -> e instanceof ServerPlayerEntity p && crew.contains(p.getUuid()));
			if (step == 0) {
				if (!alarm) walk(15);
				goal = "Get into the truck";
				if (in) {
					step = 1;
					tell("It starts at the second try. Everybody heard it.", Formatting.GOLD);
					raise();
				}
				return;
			}
			goal = in ? "Drive it to " + from.name() : "Get back in";
			if (in) target = new Vec3d(from.x(), place.y, from.z());
			if (t % 35 == 0) { // somebody is waiting on the way
				ServerPlayerEntity p = nearest(Mc.pos(truck));
				double a = Math.atan2(from.z() - truck.getZ(), from.x() - truck.getX());
				if (p != null && from.distance(truck.getX(), truck.getZ()) > from.size().radius + 80) for (int i = 0; i < more(2, 0.6); i++) foe(Role.REGULAR, around(Mc.pos(truck), a + 0.2 * i, 46));
			}
			if (from.distance(truck.getX(), truck.getZ()) < from.size().radius + 12) win("One truck, half a tank, a few holes.");
		}
	}

	/** Six hundred points of steel, and what you brought. */
	static final class Tank extends Mission {
		private VehicleEntity tank;

		@Override
		protected void stage() {
			tank = vehicle(VehicleEntity.Kind.TANK, foe, place.add(0, 0.2, 0), r.nextInt(360));
			if (tank != null) {
				tank.attacker = true;
				tank.orders = place;
			}
			for (int i = 0; i < more(4, 1.2); i++) foe(i == 0 ? Role.GUNNER : Role.REGULAR, around(place, i * 1.4, 6));
			ServerPlayerEntity p = nearest(place);
			Vec3d at = p == null ? place : Mc.around(p, 0, 5);
			props.barrel(at.x, at.z, Loot.Kind.WRECK);
			List<ServerPlayerEntity> on = crew();
			for (int i = 0; i < on.size(); i++) {
				if (i % 2 == 0) {
					give(on.get(i), new net.minecraft.item.ItemStack(ModItems.gun(com.doctornowhere.item.GunItem.Kind.ROCKET_LAUNCHER)));
					give(on.get(i), new net.minecraft.item.ItemStack(ModItems.ROCKETS, 4));
				} else {
					give(on.get(i), new net.minecraft.item.ItemStack(ModItems.CHARGE, 2));
					give(on.get(i), new net.minecraft.item.ItemStack(ModItems.MOLOTOV, 3));
				}
			}
			tell("They have given you something for it. Hit it from the side or from behind, and do not stand still.", Formatting.GRAY);
		}

		private void give(ServerPlayerEntity p, net.minecraft.item.ItemStack s) {
			if (!p.giveItemStack(s)) p.dropItem(s, false);
		}

		@Override
		protected void second() {
			if (tank == null || tank.isRemoved() || tank.health() <= 0 || tank.kind().dead()) {
				win("It burned for an hour.");
				return;
			}
			target = Mc.pos(tank);
			goal = "Destroy the tank";
			need = 100;
			done = 100 - Math.round(tank.health() / VehicleEntity.Kind.TANK.health * 100);
			if (t % 25 == 0) {
				LivingEntity p = nearest(target);
				tank.orders = p != null && p.squaredDistanceTo(tank) < 60 * 60 && t % 50 == 0 ? Mc.pos(p) : around(place, r.nextDouble() * 6.28, 18);
			}
			int i = 0;
			for (SoldierEntity s : foes) if (up(s) && s.getTarget() == null) s.station(target.add(Math.cos(i * 1.6) * 5, 0, Math.sin(i++ * 1.6) * 5), 1);
		}
	}
}
