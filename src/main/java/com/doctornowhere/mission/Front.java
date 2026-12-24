package com.doctornowhere.mission;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Blast;
import com.doctornowhere.war.Loot;
import net.minecraft.block.Blocks;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Work between the lines. */
final class Front {
	private Front() {}

	/** Six minutes. */
	static final class Outpost extends Mission {
		private double face;

		@Override
		protected boolean helped() {
			return false;
		}

		@Override
		protected void stage() {
			props.ring(place.x, place.z, 5, ModBlocks.SANDBAGS, Math.atan2(from.z() - place.z, from.x() - place.x));
			props.tent(place.x, place.z - 1, net.minecraft.util.math.Direction.SOUTH, Blocks.GREEN_WOOL);
			props.barrel(place.x + 3, place.z + 2, Loot.Kind.BARRACKS);
			Role[] of = {Role.OFFICER, Role.GUNNER, Role.REGULAR, Role.MEDIC};
			for (int i = 0; i < 4; i++) {
				SoldierEntity s = friend(of[i], around(place, i * 1.57 + 0.8, 3.6));
				if (s != null) s.outfit(2, i == 0);
			}
			face = Math.atan2(place.z - from.z(), place.x - from.x());
			left = 6 * 60;
			tell("\"You are late. Get down.\"");
		}

		@Override
		protected void second() {
			goal = "Hold the post until relief comes";
			target = place;
			if (standing(friends) == 0 && !at(place, 14)) {
				lose("The post is gone.");
				return;
			}
			int wave = 6 * 60 - left;
			if (wave % 62 == 12 && left > 50 || wave > 40 && standing(foes) == 0 && left > 60 && t % 12 == 0) {
				int n = more(4 + wave / 100, 1.4);
				double a = face + (r.nextDouble() - 0.5) * 1.6;
				for (int i = 0; i < n; i++) {
					SoldierEntity s = foe(i % 5 == 4 ? Role.GUNNER : i % 7 == 6 ? Role.SNIPER : Role.REGULAR, around(place, a + (i - n / 2.0) * 0.07, 44 + r.nextInt(8)));
					if (s != null) {
						s.station(null, 1);
						s.orders = place;
					}
				}
				if (wave > 200 && r.nextBoolean()) mortar();
				tell(r.nextBoolean() ? "\"Movement!\"" : "\"There they are again.\"", Formatting.YELLOW);
			}
			if (left == 60) tell("\"We can see your smoke. One minute.\"");
			if (left > 0) return;
			for (int i = 0; i < 5; i++) {
				SoldierEntity s = friend(Role.REGULAR, around(place, face + Math.PI + i * 0.1, 26));
				if (s != null) s.station(around(place, i * 1.2, 4), 1.3);
			}
			int lived = standing(friends) - 5;
			bonus += Math.max(0, lived) * 8;
			if (lived >= 3) extras.add("they all lived");
			win("Relief is here. " + (lived > 0 ? "They look at you as if you were made of gold." : "There is nobody left to relieve but you."));
		}

		private void mortar() {
			for (int i = 0; i < 3; i++) {
				Vec3d at = around(place, r.nextDouble() * 6.28, 5 + r.nextInt(7));
				later(40 + i * 22, () -> {
					sound("minecraft:entity.arrow.shoot", at.add(0, 12, 0), 2F, 0.5F, 60);
					later(16, () -> Blast.at(w, null, at, 2.4F, true, false));
				});
			}
		}
	}

	/** Take it, stay on it. */
	static final class Hill extends Mission {
		private int held;

		@Override
		protected void stage() {
			props.ring(place.x, place.z, 6, ModBlocks.SANDBAGS, 0.7);
			props.lamp(place.x + 2, place.z + 2);
			for (int k = 0; k < 6; k++) props.put(BlockPos.ofFloored(place).up(k), Blocks.SPRUCE_FENCE);
			for (int i = 0; i < more(6, 2); i++) foe(i == 0 ? Role.OFFICER : i % 4 == 1 ? Role.GUNNER : Role.REGULAR, around(place, i * 1.05, 3.4 + i % 2));
			for (int i = 0; i < 4; i++) {
				ServerPlayerEntity p = nearest(place);
				if (p == null) break;
				SoldierEntity s = friend(Role.REGULAR, Mc.around(p, 120 + i * 30, 9));
				if (s != null) s.orders = place;
			}
		}

		@Override
		protected void second() {
			target = place;
			int theirs = 0;
			for (SoldierEntity s : foes) if (up(s) && Math.hypot(s.getX() - place.x, s.getZ() - place.z) < 11) theirs++;
			boolean ours = at(place, 9);
			need = 90;
			if (ours && theirs == 0) held++;
			else if (theirs > 0 && !ours) held = Math.max(0, held - 1);
			done = held;
			goal = theirs > 0 ? "Get them off the hill" : ours ? "Stay on it" : "Get up there";
			if (held == 1 || held % 32 == 0 && ours && theirs == 0) {
				double a = r.nextDouble() * 6.28;
				for (int i = 0; i < more(4, 1.5); i++) {
					SoldierEntity s = foe(i == 3 ? Role.ELITE : Role.REGULAR, around(place, a + i * 0.08, 42));
					if (s != null) {
						s.station(null, 1);
						s.orders = place;
					}
				}
				held++;
			}
			for (SoldierEntity s : friends) if (up(s) && t % 12 == 0 && s.getTarget() == null) s.orders = around(place, s.getId() % 6, 4);
			if (held < need) return;
			props.put(BlockPos.ofFloored(place).up(6), Blocks.WHITE_WOOL);
			props.put(BlockPos.ofFloored(place).up(5).east(), Blocks.WHITE_WOOL);
			win("The flag is up. Until somebody wants the hill back.");
		}
	}

	/** They come down the road, and you are already there. */
	static final class Ambush extends Mission {
		private final List<VehicleEntity> trucks = new ArrayList<>();
		private Vec3d start, end, mine;
		private boolean blown;
		private int fire;

		@Override
		protected boolean moves() {
			return false;
		}

		@Override
		protected void stage() {
			double[] dir = way();
			start = ground(place.x - dir[0] * 78, place.z - dir[1] * 78);
			end = ground(place.x + dir[0] * 90, place.z + dir[1] * 90);
			left = 75;
			tell("A minute and a bit. Put something under the road and get into the trees.");
		}

		/** Which way the road runs here, away from them. */
		private double[] way() {
			double best = 1e9;
			double[] d = {1, 0};
			for (var x : war.map.roads) for (double f = 0.02; f < 0.98; f += 0.01) {
				double[] a = x.at(f), b = x.at(f + 0.01);
				double far = Math.hypot(a[0] - place.x, a[1] - place.z);
				if (far >= best) continue;
				best = far;
				double l = Math.hypot(b[0] - a[0], b[1] - a[1]);
				d = new double[]{(b[0] - a[0]) / l, (b[1] - a[1]) / l};
			}
			return d;
		}

		@Override
		protected void second() {
			if (step == 0) {
				goal = mine == null ? "Put a charge under the road (crouch), or just wait" : "Hide, and wait for them";
				target = mine == null ? place : null;
				if (mine == null && work(place, 5, 6, "burying the charge")) {
					mine = place;
					tell("It goes off when the first truck is on it.", Formatting.GRAY);
				}
				if (left > 0) return;
				step = 1;
				left = -1;
				float yaw = (float) Math.toDegrees(Math.atan2(end.z - start.z, end.x - start.x)) - 90;
				for (int i = 0; i < 2; i++) {
					Vec3d at = start.lerp(end, -i * 0.07);
					VehicleEntity v = vehicle(i == 0 ? VehicleEntity.Kind.GUN_TRUCK : VehicleEntity.Kind.TRUCK, foe, ground(at.x, at.z).add(0, 0.3, 0), yaw);
					if (v == null) continue;
					v.attacker = true;
					v.convoy = true;
					v.orders = end;
					trucks.add(v);
				}
				for (int i = 0; i < more(5, 1.5); i++) foe(i == 0 ? Role.OFFICER : Role.REGULAR, start.add(r.nextInt(5) - 2, 0, r.nextInt(5) - 2));
				tell("Engines.", Formatting.YELLOW);
				return;
			}
			trucks.removeIf(v -> v.isRemoved() || v.health() <= 0 || v.kind().dead());
			need = 2;
			done = 2 - trucks.size();
			goal = "Stop the trucks";
			target = trucks.isEmpty() ? null : Mc.pos(trucks.get(0));
			int i = 0;
			for (SoldierEntity s : foes) if (up(s) && s.getTarget() == null && !trucks.isEmpty()) {
				Vec3d at = Mc.pos(trucks.get(trucks.size() - 1));
				s.station(at.add(i % 2 * 5 - 2.5, 0, i++ - 2), 1.4);
			}
			if (mine != null && !blown) for (VehicleEntity v : trucks) if (Math.hypot(v.getX() - mine.x, v.getZ() - mine.z) < 5) {
				blown = true;
				Blast.at(w, null, Mc.pos(v).add(0, 0.4, 0), 4F, false, true);
				v.hurt(400, null);
				for (SoldierEntity s : foes) s.station(null, 1);
			}
			for (VehicleEntity v : trucks) {
				v.orders = end;
				if (Math.hypot(v.getX() - end.x, v.getZ() - end.z) < 10) {
					lose("They got through.");
					return;
				}
			}
			if (trucks.isEmpty() && (standing(foes) == 0 || ++fire > 45)) {
				Vec3d at = place;
				props.barrel(at.x + 1, at.z + 1, Loot.Kind.CONVOY);
				props.barrel(at.x - 1, at.z, Loot.Kind.CONVOY);
				win("Both of them. What they carried is lying in the road.");
			}
		}
	}

	/** Eight of them, in a road people use. */
	static final class Mines extends Mission {
		private final List<BlockPos> mines = new ArrayList<>();
		private int began, blown;

		@Override
		protected boolean moves() {
			return false;
		}

		@Override
		protected boolean helped() {
			return false;
		}

		@Override
		protected void stage() {
			for (int i = 0; i < 60 && mines.size() < 8; i++) {
				Vec3d g = around(place, r.nextDouble() * 6.28, 3 + r.nextDouble() * 15);
				BlockPos p = BlockPos.ofFloored(g);
				if (mines.stream().anyMatch(q -> q.isWithinDistance(p, 4)) || !w.getBlockState(p.down()).isOpaqueFullCube()) continue;
				if (props.put(p, ModBlocks.LANDMINE)) mines.add(p);
			}
			began = mines.size();
			tell("Look at the ground. Crouch next to one to take it apart. An engineer sees them.");
		}

		@Override
		protected void second() {
			for (BlockPos p : List.copyOf(mines)) if (!w.getBlockState(p).isOf(ModBlocks.LANDMINE)) { // that one is not a problem any more
				mines.remove(p);
				blown++;
			}
			need = began;
			done = began - mines.size();
			goal = "Find the mines and take them apart";
			target = null;
			if (t % 3 == 0) for (ServerPlayerEntity p : crew()) for (BlockPos m : mines) if (m.isWithinDistance(p.getBlockPos(), Squads.with(p, Job.ENGINEER, 14) ? 12 : 3.5)) w.spawnParticles(p, ParticleTypes.WAX_OFF, true, true, m.getX() + 0.5, m.getY() + 0.3, m.getZ() + 0.5, 2, 0.15, 0.1, 0.15, 0);
			for (BlockPos m : mines) if (work(Vec3d.ofBottomCenter(m), 2.4, 4, "taking it apart")) {
				props.put(m, Blocks.AIR);
				mines.remove(m);
				ServerPlayerEntity p = nearest(Vec3d.ofCenter(m));
				if (p != null) p.giveItemStack(new net.minecraft.item.ItemStack(com.doctornowhere.item.ModItems.SCRAP_METAL, 2));
				break;
			}
			if (t % 70 == 40 && standing(foes) == 0 && done >= 2) { // whoever put them there
				ServerPlayerEntity p = nearest(place);
				if (p != null) for (int i = 0; i < more(2, 0.8); i++) {
					SoldierEntity s = foe(Role.REGULAR, around(place, r.nextDouble() * 6.28, 45));
					if (s != null) {
						s.station(null, 1);
						s.orders = place;
					}
				}
			}
			if (!mines.isEmpty()) return;
			bonus -= blown * 8;
			if (blown == 0) extras.add("not one went off");
			win("The road is clear. The bread is on its way.");
		}
	}

	/** Four poles and one man who walks along them. */
	static final class Wire extends Mission {
		private final List<Vec3d> poles = new ArrayList<>();
		private final List<Vec3d> cut = new ArrayList<>();

		@Override
		protected boolean quiet() {
			return true;
		}

		@Override
		protected boolean moves() {
			return false;
		}

		@Override
		protected void stage() {
			double a = Math.atan2(place.z - from.z(), place.x - from.x()) + Math.PI / 2;
			for (int i = 0; i < 4; i++) {
				Vec3d g = around(place, a, (i - 1.5) * 26);
				if (loaded(g, 8)) poles.add(Vec3d.ofBottomCenter(props.pole(g.x, g.z)));
			}
			for (int i = 0; i < more(3, 0.8); i++) {
				SoldierEntity s = foe(i == 0 ? Role.OFFICER : Role.REGULAR, poles.get(i % poles.size()).add(2, 0, 2));
				if (s != null) rounds.add(s);
			}
		}

		@Override
		protected void second() {
			if (!alarm && t % 11 == 1) {
				int i = 0;
				for (SoldierEntity s : rounds) if (up(s)) s.station(poles.get((t / 22 + i++) % poles.size()).add(2.5, 0, 1.5), 0.6);
			}
			need = 4;
			done = cut.size();
			goal = "Cut the line at every pole";
			ServerPlayerEntity p = nearest(place);
			target = p == null ? place : poles.stream().filter(x -> !cut.contains(x)).min(java.util.Comparator.comparingDouble(p::squaredDistanceTo)).orElse(null);
			if (target != null && work(target, 2.8, 5, "cutting the line")) {
				cut.add(target);
				props.put(BlockPos.ofFloored(target).up(5).north(), Blocks.AIR);
				props.put(BlockPos.ofFloored(target).up(5).south(), Blocks.AIR);
				sound("minecraft:block.chain.break", target.add(0, 5, 0), 1.6F, 0.8F, 40);
			}
			if (cut.size() >= poles.size()) {
				if (r.nextInt(3) == 0) for (ServerPlayerEntity q : crew()) later(60, () -> { // it still says something
					Net.sound(q, "whisper", q.getEyePos(), 0.8F, 0.8F);
					q.sendMessage(net.minecraft.text.Text.literal("The cut end is still talking. It is counting.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
				});
				win("Their line is dead.");
			}
		}
	}

	/** Four people calling, and a gun that is waiting for somebody to come and help. */
	static final class Stretcher extends Mission {
		private final List<SoldierEntity> saved = new ArrayList<>();
		private Vec3d nest;
		private int began;

		@Override
		protected void stage() {
			double a = Math.atan2(place.z - from.z(), place.x - from.x());
			for (int i = 0; i < 4; i++) {
				SoldierEntity s = friend(Role.REGULAR, around(place, i * 1.6 + 0.4, 5 + i * 2.2));
				if (s == null) continue;
				s.stance(SoldierEntity.DOWN);
				s.setHealth(9);
				props.put(BlockPos.ofFloored(Mc.pos(s)).east(), ModBlocks.blood(i % 4));
			}
			began = friends.size();
			nest = around(place, a, 44);
			props.ring(nest.x, nest.z, 2.4, ModBlocks.SANDBAGS, a);
			SoldierEntity g = foe(Role.GUNNER, nest);
			if (g != null) g.station(Mc.pos(g), 1);
			for (int i = 0; i < more(3, 1); i++) foe(i == 0 ? Role.SNIPER : Role.REGULAR, around(nest, i * 2, 5));
			for (int i = 0; i < 7; i++) props.on(place.x + r.nextInt(25) - 12, place.z + r.nextInt(25) - 12, ModBlocks.SANDBAGS.getDefaultState());
		}

		@Override
		protected void second() {
			friends.removeIf(s -> !s.isAlive() || s.isRemoved());
			need = began;
			done = saved.size();
			if (t % 9 == 4) friends.stream().filter(s -> s.stance() == SoldierEntity.DOWN).findAny().ifPresent(s -> s.say("hurt", 1.8F));
			SoldierEntity next = null;
			ServerPlayerEntity p = nearest(place);
			for (SoldierEntity s : friends) if (!saved.contains(s)) {
				s.stance(SoldierEntity.DOWN);
				if (p != null && (next == null || s.squaredDistanceTo(p) < next.squaredDistanceTo(p))) next = s;
				if (t % 70 == 69 && !at(Mc.pos(s), 9)) s.setHealth(Math.max(0.5F, s.getHealth() - 2));
			}
			int i = 0;
			for (SoldierEntity s : List.copyOf(saved)) {
				ServerPlayerEntity q = nearest(Mc.pos(s));
				if (q != null && s.isAlive() && Math.hypot(s.getX() - place.x, s.getZ() - place.z) < 62) follow(s, q, i++, 2.5);
			}
			if (next != null) {
				goal = "Treat them where they lie, and get them on their feet";
				target = Mc.pos(next);
				if (work(target, 2.8, 6, "treating him")) {
					next.setHealth(20);
					next.patch();
					next.stance(SoldierEntity.NORMAL);
					next.say("known", 1.2F);
					saved.add(next);
				}
				return;
			}
			saved.removeIf(s -> !s.isAlive());
			if (saved.isEmpty()) {
				lose("None of them lived.");
				return;
			}
			double a = Math.atan2(from.z() - place.z, from.x() - place.x);
			goal = "Bring them out of range";
			target = around(place, a, 62);
			if (saved.stream().allMatch(s -> Math.hypot(s.getX() - place.x, s.getZ() - place.z) > 50 || s.squaredDistanceTo(target) < 14 * 14)) {
				bonus += (saved.size() - 2) * 15;
				if (saved.size() == began) extras.add("all of them");
				win(saved.size() + " of " + began + " will walk again.");
			}
		}
	}

	/** A flash, and then the sound. */
	static final class Sniper extends Mission {
		private SoldierEntity man;
		private int shots, moved;

		@Override
		protected boolean helped() {
			return false;
		}

		@Override
		protected void stage() {
			for (int i = 0; i < 9; i++) props.on(place.x + r.nextInt(41) - 20, place.z + r.nextInt(41) - 20, ModBlocks.SANDBAGS.getDefaultState());
			body(side, around(place, 1, 4));
			body(side, around(place, 3, 7));
			nest(r.nextDouble() * 6.28);
			tell("Stay low. He only shoots at what he can see.");
		}

		/** Somewhere high with a view of the place. */
		private void nest(double a) {
			Vec3d best = null;
			for (int i = 0; i < 12; i++) {
				Vec3d g = around(place, a + i * 0.52, 58 + r.nextInt(16));
				if (loaded(g, 4) && (best == null || g.y > best.y)) best = g;
			}
			if (best == null) return;
			if (man == null) {
				man = foe(Role.SNIPER, best);
				if (man != null) {
					var h = man.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.MAX_HEALTH);
					if (h != null) h.setBaseValue(70);
					man.setHealth(70);
					man.outfit(3, true);
				}
			} else if (up(man)) {
				Mc.standNear(w, best, 2F).ifPresent(q -> {
					if (!Mc.watched(w, Mc.pos(man))) man.refreshPositionAndAngles(q.x, q.y, q.z, 0, 0);
					man.station(q, 1.3);
				});
			}
		}

		@Override
		protected void second() {
			if (man == null) {
				lose("He was not there. He was never there.");
				return;
			}
			if (!man.isAlive() || man.isRemoved()) {
				win("Seven notches on the rifle, and no eighth.");
				return;
			}
			goal = "Find the sniper: watch for the flash";
			target = at(Mc.pos(man), 18) ? Mc.pos(man) : null;
			ServerPlayerEntity seen = null;
			for (ServerPlayerEntity p : crew()) if (!p.isSneaking() && man.canSee(p) && man.squaredDistanceTo(p) < 90 * 90 && !com.doctornowhere.survival.Survival.isDown(p)) seen = p;
			if (seen == null || man.squaredDistanceTo(seen) < 16 * 16) return;
			man.getLookControl().lookAt(seen);
			if (t % 5 == 0) w.spawnParticles(ParticleTypes.END_ROD, man.getX(), man.getEyeY(), man.getZ(), 2, 0.05, 0.05, 0.05, 0); // the sun on the glass
			if (t % 9 != 0) return;
			Vec3d eye = man.getEyePos(), to = seen.getEyePos().add((r.nextDouble() - 0.5) * 1.6, -0.5 + (r.nextDouble() - 0.5), (r.nextDouble() - 0.5) * 1.6).subtract(eye).normalize();
			com.doctornowhere.war.Ballistics.shoot(w, man, eye, to, com.doctornowhere.item.GunItem.Kind.SNIPER, 0, 1F, false);
			if (++shots % 3 == 0 && moved < 4) {
				moved++;
				nest(r.nextDouble() * 6.28);
			}
		}
	}

	/** On foot, by the short way. */
	static final class Courier extends Mission {
		private int met;
		private double whole;

		@Override
		protected boolean moves() {
			return false;
		}

		@Override
		protected void before() {
			goal = "Carry the letter to " + to.name();
			target = place;
			ServerPlayerEntity p = nearest(place);
			if (p == null) return;
			double d = Math.hypot(p.getX() - place.x, p.getZ() - place.z);
			if (whole == 0) whole = d;
			double part = 1 - d / whole;
			if (met < 4 && part > 0.15 + met * 0.2 && war.map.near(p.getX(), p.getZ(), 30) == null) {
				met++;
				double a = Math.atan2(place.z - p.getZ(), place.x - p.getX());
				for (int i = 0; i < more(2 + met / 2, 1); i++) {
					Vec3d at = ground(p.getX() + Math.cos(a + (i - 1) * 0.12) * 44, p.getZ() + Math.sin(a + (i - 1) * 0.12) * 44);
					if (!w.isChunkLoaded(BlockPos.ofFloored(at))) continue;
					SoldierEntity s = foe(met % 2 == 0 ? Role.REGULAR : Role.MILITIA, at);
					if (s == null) continue;
					s.station(null, 1);
					s.orders = Mc.pos(p);
				}
				tell(met == 1 ? "There is somebody on the path in front of you." : "They have dogs, or they have been told.", Formatting.YELLOW);
			}
			if (to.distance(p.getX(), p.getZ()) < to.size().radius) win("They read it standing up. Nobody tells you what it said.");
		}

		@Override
		protected void stage() {}

		@Override
		protected void second() {
			before();
		}
	}

	/** Three parachutes, two sides. */
	static final class Drop extends Mission {
		private final List<Vec3d> crates = new ArrayList<>(), falling = new ArrayList<>();
		private final List<VehicleEntity> planes = new ArrayList<>();

		@Override
		protected void stage() {
			left = 40;
			tell("Listen for the engine.");
		}

		@Override
		protected void second() {
			if (step == 0) {
				goal = "Wait for the plane";
				target = place;
				if (left == 12) {
					double a = r.nextDouble() * 6.28;
					Vec3d far = place.add(Math.cos(a) * 110, 46, Math.sin(a) * 110);
					VehicleEntity v = vehicle(VehicleEntity.Kind.PLANE, side, far, (float) Math.toDegrees(Math.atan2(place.z - far.z, place.x - far.x)) - 90);
					if (v != null) {
						v.orders = place.add(Math.cos(a) * -160, 46, Math.sin(a) * -160);
						planes.add(v);
					}
					sound("engine_plane", place.add(0, 40, 0), 6F, 1F, 220);
				}
				if (left > 0) return;
				left = -1;
				step = 1;
				for (int i = 0; i < 3; i++) falling.add(around(place, i * 2.1 + r.nextDouble(), 9 + r.nextInt(14)).add(0, 34 + i * 4, 0));
				double a = Math.atan2(place.z - from.z(), place.x - from.x());
				for (int i = 0; i < more(6, 2); i++) {
					SoldierEntity s = foe(i % 4 == 0 ? Role.GUNNER : Role.REGULAR, around(place, a + (i - 3) * 0.12, 48));
					if (s != null) {
						s.station(null, 1);
						s.orders = around(place, i, 6);
					}
				}
				return;
			}
			for (int i = falling.size() - 1; i >= 0; i--) {
				Vec3d f = falling.get(i).add(0, -3.2, 0);
				w.spawnParticles(ParticleTypes.CLOUD, f.x, f.y + 3, f.z, 26, 1.4, 0.3, 1.4, 0.01);
				w.spawnParticles(ParticleTypes.WHITE_ASH, f.x, f.y, f.z, 30, 0.5, 1.4, 0.5, 0.01);
				Vec3d g = ground(f.x, f.z);
				if (f.y > g.y) {
					falling.set(i, f);
					continue;
				}
				falling.remove(i);
				props.crates(g.x, g.z, 5);
				props.on(g.x + 2, g.z, Blocks.WHITE_CARPET.getDefaultState());
				props.on(g.x - 2, g.z + 1, Blocks.WHITE_CARPET.getDefaultState());
				crates.add(g);
				sound("thud", g, 1.6F, 0.8F, 50);
			}
			need = 3;
			done = step - 1;
			goal = "Get what is in the crates";
			ServerPlayerEntity p = nearest(place);
			target = p == null || crates.isEmpty() ? place : crates.stream().min(java.util.Comparator.comparingDouble(p::squaredDistanceTo)).get();
			for (Vec3d c : List.copyOf(crates)) {
				w.spawnParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, c.x, c.y + 1.5, c.z, 0, 0, 0.07, 0, 1);
				if (work(c, 3.2, 4, "emptying the crate")) {
					crates.remove(c);
					step++;
					hand(com.doctornowhere.item.ModItems.ROUNDS, 12);
				}
			}
			for (SoldierEntity s : foes) if (up(s) && s.getTarget() == null && !crates.isEmpty() && t % 8 == 0) s.orders = crates.get(s.getId() % crates.size());
			if (step >= 4) win("Bread, rounds and one letter from home. It is already open.");
		}
	}
}
