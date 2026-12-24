package com.doctornowhere.mission;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.War;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.LootableContainerBlockEntity;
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
import java.util.stream.Stream;

/** Once in a long while a plane loses something on purpose. Everybody who can see the parachute wants what hangs on it. */
public final class Drops {
	private static Drops current;
	private static long next;

	private final War war;
	private final ServerWorld w;
	private final Props props;
	private final Vec3d at;
	private final List<SoldierEntity> men = new ArrayList<>();
	private final List<BlockPos> boxes = new ArrayList<>();
	private VehicleEntity crate;
	private int seconds, landed = -1;

	private Drops(War war, Vec3d at) {
		this.war = war;
		w = war.world;
		this.at = at;
		props = new Props(war, w.getRandom().nextLong());
	}

	static void clear() {
		current = null;
		next = 0;
	}

	static Stream<Props> props() {
		return current == null ? Stream.empty() : Stream.of(current.props);
	}

	public static Drops current() {
		return current;
	}

	public Vec3d at() {
		return at;
	}

	public boolean landed() {
		return landed >= 0;
	}

	public List<SoldierEntity> men() {
		return men;
	}

	static void second(War war) {
		if (current != null) {
			current.second();
			if (current.seconds > 60 * 14) current = null;
			return;
		}
		double often = DnConfig.get().missions.supplyDrops;
		if (often <= 0 || war.truce()) return;
		long now = war.world.getTime();
		if (next == 0) next = now + (long) (20 * 60 * (50 + war.world.getRandom().nextInt(80)) / often);
		if (now < next) return;
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			if (p.isCreative() || p.isSpectator() || HorrorDirector.get().data(p).safe || !Mc.isOutside(p) || war.map.near(p.getX(), p.getZ(), 60) != null || p.getRandom().nextInt(40) != 0) continue;
			if (start(war, p)) return;
		}
	}

	/** @return whether there was anywhere for it to come down */
	public static boolean start(War war, ServerPlayerEntity p) {
		Random r = p.getRandom();
		for (int i = 0; i < 24; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = 70 + r.nextInt(50), x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d;
			if (!war.world.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4) || war.map.near(x, z, 25) != null) continue;
			BlockPos b = new BlockPos((int) Math.floor(x), war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), (int) Math.floor(z));
			if (!war.world.getBlockState(b.down()).getFluidState().isEmpty() || !com.doctornowhere.campaign.Growth.natural(war.world.getBlockState(b.down()))) continue;
			current = new Drops(war, Vec3d.ofBottomCenter(b));
			next = war.world.getTime() + (long) (20 * 60 * (100 + r.nextInt(120)) / Math.max(0.05, DnConfig.get().missions.supplyDrops));
			return true;
		}
		return false;
	}

	private void second() {
		seconds++;
		if (seconds == 1) { // it comes over first
			ServerPlayerEntity p = (ServerPlayerEntity) w.getClosestPlayer(at.x, at.y, at.z, 200, false);
			double a = p == null ? 0 : Math.atan2(at.z - p.getZ(), at.x - p.getX()) + 1.4;
			Vec3d far = at.add(Math.cos(a) * 130, 52, Math.sin(a) * 130);
			VehicleEntity.spawn(w, far, VehicleEntity.Kind.PLANE, Faction.PALE_ROAD, (float) Math.toDegrees(Math.atan2(at.z - far.z, at.x - far.x)) - 90);
			for (ServerPlayerEntity o : w.getPlayers()) if (o.squaredDistanceTo(at) < 260 * 260) {
				Net.sound(o, "engine_plane", far, 9F, 0.95F);
				if (o.getInventory().contains(s -> s.isOf(ModItems.RADIO))) o.sendMessage(Text.literal("[Radio] ...one crate, " + (int) at.x + ", " + (int) at.z + ". Whoever hears this first...").formatted(Formatting.GOLD), false);
			}
			return;
		}
		if (seconds == 5) crate = VehicleEntity.spawn(w, at.add(0, 44, 0), VehicleEntity.Kind.CRATE, Faction.PALE_ROAD, w.getRandom().nextInt(360));
		if (landed < 0) {
			if (seconds > 6 && (crate == null || crate.isRemoved() || crate.isOnGround()) || seconds > 70) land();
			return;
		}
		int past = seconds - landed;
		if (past < 200) w.spawnParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, at.x + 1.5, at.y + 0.6, at.z, 0, 0, 0.07, 0, 1);
		if (past == 35 || past == 60) come(past == 60);
		if (past % 6 == 0) for (SoldierEntity s : men) if (s.isAlive() && s.getTarget() == null) s.orders = at.add(w.getRandom().nextInt(7) - 3, 0, w.getRandom().nextInt(7) - 3);
		if (past == 60 * 6 || past > 90 && w.getClosestPlayer(at.x, at.y, at.z, 120, false) == null) {
			props.let();
			for (SoldierEntity s : men) if (!s.isRemoved()) s.discard();
			seconds = Math.max(seconds, 60 * 14);
		}
	}

	private void land() {
		landed = seconds;
		if (crate != null) crate.discard();
		props.crates(at.x, at.z, 4);
		boxes.add(props.barrel(at.x + 2, at.z, Loot.Kind.CRASH));
		boxes.add(props.barrel(at.x - 2, at.z, Loot.Kind.CONVOY));
		BlockPos c = props.barrel(at.x, at.z + 2, Loot.Kind.ARMORY);
		boxes.add(c);
		if (w.getBlockEntity(c) instanceof LootableContainerBlockEntity b) {
			b.setStack(13, new net.minecraft.item.ItemStack(ModItems.COMPOSITE_CORE));
			b.setStack(12, new net.minecraft.item.ItemStack(net.minecraft.item.Items.EMERALD, 14 + w.getRandom().nextInt(20)));
		}
		for (int i = 0; i < 9; i++) props.on(at.x + w.getRandom().nextInt(7) - 3, at.z + w.getRandom().nextInt(7) - 3, (i % 3 == 0 ? Blocks.RED_CARPET : Blocks.WHITE_CARPET).getDefaultState());
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(at) < 60 * 60) Net.sound(p, "thud", at, 2F, 0.8F);
	}

	/** Two sides who have both seen it, one after the other. */
	private void come(boolean second) {
		List<Faction> near = new ArrayList<>();
		for (var s : war.map.sites.stream().sorted(java.util.Comparator.comparingDouble(s -> s.distance(at.x, at.z))).limit(9).toList()) if (!near.contains(war.owner(s)) && war.owner(s) != Faction.FORSAKEN) near.add(war.owner(s));
		if (near.isEmpty()) return;
		Faction f = near.get(second && near.size() > 1 ? 1 : 0);
		double a = w.getRandom().nextDouble() * Math.PI * 2;
		for (int i = 0; i < 4 + (second ? 1 : 0); i++) {
			double x = at.x + Math.cos(a + i * 0.07) * 52, z = at.z + Math.sin(a + i * 0.07) * 52;
			if (!w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) continue;
			var q = Mc.standNear(w, new Vec3d(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z), 2F);
			if (q.isEmpty()) continue;
			SoldierEntity s = SoldierEntity.spawn(w, q.get(), f, i == 0 ? Role.OFFICER : i == 3 ? Role.GUNNER : Role.REGULAR, -1);
			if (s == null) continue;
			s.orders = at;
			men.add(s);
		}
	}
}
