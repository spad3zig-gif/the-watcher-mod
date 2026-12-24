package com.doctornowhere.war;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.Pack;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Life;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Site;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;

/** An army goes into a nest: a dozen soldiers, two of them with flamethrowers, and whoever else wants to come. */
public final class NestRaid {
	private enum Stage { GATHER, MARCH, HOLD, BURN, HOME }

	private static NestRaid current;
	private static long next;

	private final War war;
	private final WarSave.Nest nest;
	private final Faction side;
	private final Site from;
	private final Vec3d rally;
	private final List<SoldierEntity> men = new ArrayList<>();
	private final List<WatcherEntity> beasts = new ArrayList<>();
	private Stage stage = Stage.GATHER;
	private int seconds, waves, burned, began;

	private NestRaid(War war, WarSave.Nest nest, Faction side, Site from, Vec3d rally) {
		this.war = war;
		this.nest = nest;
		this.side = side;
		this.from = from;
		this.rally = rally;
	}

	public static NestRaid current() {
		return current;
	}

	public String describe() {
		return stage + " after " + seconds + " s, " + men.stream().filter(SoldierEntity::isAlive).count() + " of " + began + " soldiers, " + waves + " waves, " + beasts.stream().filter(b -> b.isAlive() && !b.isRemoved()).count() + " monsters, burned " + burned;
	}

	public Vec3d rally() {
		return rally;
	}

	public boolean done() {
		return stage == Stage.HOME;
	}

	public static void clear() {
		current = null;
		next = 0;
	}

	static void second(War war) {
		if (current != null) {
			if (!com.doctornowhere.util.Guard.run("a nest raid", current::second) || current.over()) current = null;
			return;
		}
		if (!DnConfig.get().monsters.nestRaids || war.truce() || war.world.getTime() < next) return;
		if (next == 0) next = war.world.getTime() + 20L * 60 * 12;
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			if (p.isSpectator() || war.isInside(p) || HorrorDirector.get().data(p).safe || p.getRandom().nextInt(240) != 0) continue;
			WarSave.Nest n = Nests.near(war, p.getX(), p.getZ(), 340);
			if (n == null || n.stage < 2 || Math.hypot(n.x - p.getX(), n.z - p.getZ()) < 70) continue;
			if (start(war, p, n)) return;
		}
	}

	/** @return whether anybody is going */
	public static boolean start(War war, ServerPlayerEntity p, WarSave.Nest n) {
		Site from = null;
		for (Site s : war.map.sites) if (!war.town(s).overrun && war.owner(s) != Faction.FORSAKEN && !war.unwelcome(war.owner(s), p, false, false) && s.distance(n.x, n.z) < 1100 && (from == null || s.distance(n.x, n.z) < from.distance(n.x, n.z))) from = s;
		if (from == null) return false;
		// on the side the player is on, a good way short of it
		double a = Math.atan2(p.getZ() - n.z, p.getX() - n.x);
		Vec3d rally = null;
		for (int i = 0; i < 24 && rally == null; i++) {
			double b = a + (i % 2 == 0 ? 1 : -1) * i * 0.13, x = n.x + Math.cos(b) * 58, z = n.z + Math.sin(b) * 58;
			if (!war.world.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) continue;
			rally = Mc.standNear(war.world, new Vec3d(x, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z), 2F).orElse(null);
		}
		if (rally == null) return false;
		current = new NestRaid(war, n, war.owner(from), from, rally);
		next = war.world.getTime() + 20L * 60 * (28 + p.getRandom().nextInt(25));
		for (ServerPlayerEntity o : war.world.getPlayers()) if (o.squaredDistanceTo(rally) < 420 * 420) {
			Net.sound(o, "radio", o.getEyePos(), 0.8F, 1F);
			o.sendMessage(Text.literal("[Radio] " + War.title(current.side) + " are going into the nest near " + from.name() + ". They pay anybody who can hold a gun. They are at " + (int) rally.x + ", " + (int) rally.z + ".").formatted(Formatting.GOLD), false);
		}
		return true;
	}

	private boolean over() {
		return stage == Stage.HOME && seconds > 40;
	}

	private List<ServerPlayerEntity> with(double reach) {
		return war.world.getPlayers(p -> !p.isSpectator() && Math.hypot(p.getX() - nest.x, p.getZ() - nest.z) < reach);
	}

	private void tell(String s) {
		for (ServerPlayerEntity p : with(140)) p.sendMessage(Text.literal(s).formatted(Formatting.GOLD), false);
	}

	private void to(Stage s) {
		stage = s;
		seconds = 0;
	}

	private Vec3d ground(double x, double z) {
		return new Vec3d(x, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
	}

	/** Each has a place in two loose rows around something. */
	private void place(double cx, double cz, double out, double pace) {
		double back = Math.atan2(rally.z - nest.z, rally.x - nest.x);
		int i = 0;
		for (SoldierEntity s : men) if (s.isAlive() && s.stance() != SoldierEntity.DOWN) {
			boolean fire = s.gun == GunItem.Kind.FLAMETHROWER;
			double a = back + ((i % 6) - 2.5) * 0.30, r = fire ? out * 0.75 : out + i / 6 * 3;
			Vec3d at = ground(cx + Math.cos(a) * r, cz + Math.sin(a) * r);
			s.station(at, pace);
			i++;
		}
	}

	private void second() {
		seconds++;
		ServerWorld w = war.world;
		Random r = w.getRandom();
		if (stage != Stage.HOME && !nest.alive) { // somebody was quicker
			win();
			return;
		}
		if (began > 0 && stage != Stage.HOME && men.stream().noneMatch(s -> s.isAlive() && s.stance() != SoldierEntity.DOWN)) {
			tell("There is nobody left on the radio.");
			nest.age += 2;
			war.news("Nobody came back from the nest near " + from.name() + ".");
			to(Stage.HOME);
			return;
		}
		switch (stage) {
			case GATHER -> {
				if (began == 0) {
					if (w.getPlayers(p -> p.squaredDistanceTo(rally) < 85 * 85).isEmpty()) {
						if (seconds > 60 * 12) to(Stage.HOME); // nobody came. They went home
						return;
					}
					muster(w, r);
					return;
				}
				if (seconds > 75 || seconds > 12 && !w.getPlayers(p -> !p.isSpectator() && p.squaredDistanceTo(rally) < 13 * 13).isEmpty()) {
					SoldierEntity o = men.get(0);
					if (o.isAlive()) o.say("hi", 1.5F);
					tell("\"In a line. Flamethrowers in the middle. Nobody goes near the hole until it is burning.\"");
					to(Stage.MARCH);
				}
			}
			case MARCH -> {
				if (seconds % 2 == 1) place(nest.x, nest.z, 15, 1.0);
				long there = men.stream().filter(s -> s.isAlive() && Math.hypot(s.getX() - nest.x, s.getZ() - nest.z) < 24).count(), alive = men.stream().filter(SoldierEntity::isAlive).count();
				if (there * 3 >= alive * 2 || seconds > 70) {
					tell("\"It knows we are here.\"");
					for (ServerPlayerEntity p : with(120)) Net.sound(p, "choir", Vec3d.ofCenter(new BlockPos(nest.x, nest.y == Integer.MIN_VALUE ? 60 : nest.y, nest.z)), 3F, 0.55F);
					to(Stage.HOLD);
				}
			}
			case HOLD -> {
				if (seconds % 3 == 1) place(nest.x, nest.z, 14, 1.1);
				beasts.removeIf(b -> b.isRemoved() || !b.isAlive() || b.instinct() != null && b.instinct().leavingNow());
				int want = 3 + nest.stage / 2;
				if (waves < want && (beasts.size() <= 1 && seconds > 6 && seconds % 7 == 0 || seconds % 34 == 0)) wave(w, r);
				if (waves >= want && beasts.size() <= 1 || seconds > 210) {
					tell("\"Now. Burn it.\"");
					to(Stage.BURN);
				}
			}
			case BURN -> {
				if (seconds % 3 == 1) place(nest.x, nest.z, 9, 1.25);
				Vec3d hole = ground(nest.x + 2 + nest.stage * 2, nest.z);
				boolean flame = false;
				for (SoldierEntity s : men) if (s.isAlive() && s.stance() != SoldierEntity.DOWN && s.gun == GunItem.Kind.FLAMETHROWER) {
					s.station(hole.add(s.getId() % 2 == 0 ? 3 : -3, 0, s.getId() % 3 - 1), 1.3);
					if (s.squaredDistanceTo(hole) > 7 * 7 || s.getTarget() != null) continue;
					flame = true;
					s.getLookControl().lookAt(hole.x, hole.y - 2, hole.z);
					Vec3d eye = s.getEyePos(), way = hole.add(0, -1.5, 0).subtract(eye);
					for (int i = 1; i < 9; i++) w.spawnParticles(ParticleTypes.FLAME, eye.x + way.x * i / 9, eye.y + way.y * i / 9, eye.z + way.z * i / 9, 5, 0.12, 0.12, 0.12, 0.02);
					for (ServerPlayerEntity p : with(50)) Net.sound(p, "gun_flame", eye, 1F, 0.9F);
				}
				if (flame) {
					burned++;
					w.spawnParticles(ParticleTypes.LARGE_SMOKE, hole.x, hole.y + 0.5, hole.z, 14, 0.8, 1.2, 0.8, 0.03);
					if (burned % 9 == 4) for (ServerPlayerEntity p : with(120)) Net.sound(p, "choir", hole, 3F, 0.6F + r.nextFloat() * 0.3F);
				}
				boolean any = men.stream().anyMatch(s -> s.isAlive() && s.stance() != SoldierEntity.DOWN && s.gun == GunItem.Kind.FLAMETHROWER);
				if (!any && seconds % 30 == 5) tell("\"Both flamethrowers are gone. Somebody has to go down and cut the heart out.\"");
				if (seconds % 34 == 20 && beasts.stream().noneMatch(b -> b.isAlive() && !b.isRemoved())) wave(w, r);
				if (burned >= 26) {
					if (nest.y != Integer.MIN_VALUE) for (BlockPos b : BlockPos.iterateOutwards(new BlockPos(nest.x, nest.y + 1, nest.z), 3, 3, 3)) if (w.getBlockState(b).isOf(ModBlocks.NEST_HEART)) w.breakBlock(b, false);
					Nests.dies(nest, null);
					win();
				} else if (seconds > 60 * 6) {
					tell("\"It is not going to die today. Back to the road.\"");
					to(Stage.HOME);
				}
			}
			case HOME -> {
				if (seconds % 4 == 1) for (SoldierEntity s : men) if (s.isAlive()) s.station(ground(rally.x + s.getId() % 9 - 4, rally.z + s.getId() % 7 - 3), 0.9);
				if (seconds > 34) for (SoldierEntity s : men) if (s.isAlive()) {
					s.station(null, 1);
					if (w.getPlayers(p -> p.squaredDistanceTo(s) < 40 * 40 && Mc.isLookingAt(p, s, 0.5)).isEmpty()) s.discard();
					else Roads.later(20 * 90, s::discard);
				}
			}
		}
	}

	private void muster(ServerWorld w, Random r) {
		Role[] roles = {Role.OFFICER, Role.GUNNER, Role.GUNNER, Role.MEDIC, Role.REGULAR, Role.REGULAR, Role.REGULAR, Role.REGULAR, Role.REGULAR, Role.ELITE, Role.ELITE, Role.REGULAR};
		for (int i = 0; i < roles.length; i++) {
			var at = Mc.standNear(w, rally.add(i % 4 * 1.8 - 2.7, 0, i / 4 * 1.8), 2F);
			if (at.isEmpty()) continue;
			SoldierEntity s = SoldierEntity.spawn(w, at.get(), side, roles[i], -3);
			if (s == null) continue;
			if (i == 1 || i == 2) {
				s.gun = GunItem.Kind.FLAMETHROWER;
				s.equipStack(EquipmentSlot.MAINHAND, new ItemStack(ModItems.gun(GunItem.Kind.FLAMETHROWER)));
			}
			s.station(at.get(), 1);
			men.add(s);
		}
		began = men.size();
		seconds = 0;
		if (began == 0) to(Stage.HOME);
	}

	/** Out of the ground around it. */
	private void wave(ServerWorld w, Random r) {
		waves++;
		List<ServerPlayerEntity> near = with(130);
		if (near.isEmpty()) return;
		Creature c = r.nextInt(3) == 0 ? Creature.HOLLOW_SWARM : r.nextBoolean() ? Creature.THE_MAW : Creature.THE_KENNEL;
		if (waves % 3 == 0) c = Creature.THE_CHOIR;
		Pack pack = new Pack();
		int n = c == Creature.THE_CHOIR ? 1 : DnConfig.get().performance.lowEnd ? 3 : 3 + r.nextInt(2 + nest.stage / 2);
		if (c == Creature.THE_CHOIR) wave(w, r, near, r.nextBoolean() ? Creature.THE_MAW : Creature.HOLLOW_SWARM, 2 + nest.stage / 2, pack); // it does not come alone
		wave(w, r, near, c, n, pack);
	}

	private void wave(ServerWorld w, Random r, List<ServerPlayerEntity> near, Creature c, int n, Pack pack) {
		for (int i = 0; i < n; i++) {
			double a = r.nextDouble() * Math.PI * 2, out = i % 2 == 1 ? 18 + r.nextInt(5) : 5 + r.nextInt(5); // and some behind them
			var at = Mc.standNear(w, ground(nest.x + Math.cos(a) * out, nest.z + Math.sin(a) * out), c.height);
			if (at.isEmpty()) continue;
			ServerPlayerEntity p = near.get(r.nextInt(near.size()));
			WatcherEntity m = HorrorDirector.get().spawn(p, c, at.get(), WatcherEntity.Mode.HUNT, 20 * 120, true);
			if (m == null) continue;
			m.setHealth(m.getMaxHealth() * 0.85F);
			m.rises();
			pack.add(m);
			beasts.add(m);
		}
	}

	private void win() {
		int left = (int) men.stream().filter(SoldierEntity::isAlive).count();
		tell("\"It is dead. " + (left >= began - 2 ? "And nearly everybody is still here." : left + " of us left.") + " You are owed for this.\"");
		for (ServerPlayerEntity p : with(110)) {
			int pay = 14 + left;
			Life.reward(p, pay);
			war.standing(p, side, 12);
			p.sendMessage(Text.literal("They pay you " + pay + " emeralds.").formatted(Formatting.GREEN), false);
		}
		to(Stage.HOME);
	}
}
