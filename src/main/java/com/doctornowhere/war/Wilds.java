package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Site;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What goes on away from the fighting: what eats the dead, what is under a boat, battles that are not finished with their field, and bunkers somebody left in a hurry. */
public final class Wilds {
	private static final Map<UUID, Integer> AT_SEA = new HashMap<>();
	private static final Map<UUID, Boolean> LAMPS = new HashMap<>();
	private static final List<Replay> REPLAYS = new ArrayList<>();
	/** Bunkers are found on a grid of this many blocks. */
	public static final int BUNKERS = 900;

	private Wilds() {}

	public static void clear() {
		AT_SEA.clear();
		LAMPS.clear();
		REPLAYS.clear();
	}

	// ---------------------------------------------------------------- every second

	static void second(War war) {
		com.doctornowhere.survival.Opening.column(war, false);
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			if (p.isSpectator() || !p.isAlive()) continue;
			StatusEffectInstance n = p.getStatusEffect(StatusEffects.NIGHT_VISION);
			if (n != null && n.getDuration() > 600) { // it lifts the dark a little, for half a minute
				p.removeStatusEffect(StatusEffects.NIGHT_VISION);
				p.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 600, 0, false, true));
			}
			if (p.isCreative()) continue;
			sea(war, p);
			feeders(war, p);
			bunker(war, p);
			if (war.world.isNight() && !war.truce()) old(war, p);
		}
		// friends who meet compare maps
		var all = war.world.getPlayers();
		for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++) {
			if (all.get(i).squaredDistanceTo(all.get(j)) > 36) continue;
			WarSave.Person a = war.person(all.get(i)), b = war.person(all.get(j));
			int was = a.heard.size() + b.heard.size();
			a.heard.addAll(b.heard);
			a.heard.addAll(b.seen);
			b.heard.addAll(a.heard);
			b.heard.addAll(a.seen);
			if (a.heard.size() + b.heard.size() > was + 1) for (ServerPlayerEntity p : new ServerPlayerEntity[]{all.get(i), all.get(j)}) p.sendMessage(Text.literal("You compare maps.").formatted(Formatting.GRAY), true);
		}
	}

	public static void tick(War war) {
		int t = war.server.getTicks();
		if (t % 3 == 0) for (ServerPlayerEntity p : war.server.getPlayerManager().getPlayerList()) lamp(p);
		REPLAYS.removeIf(r -> !r.tick(war));
	}

	/** A light under the barrel: wherever it is pointed is lit, for everybody. */
	private static void lamp(ServerPlayerEntity p) {
		ItemStack s = p.getMainHandStack();
		boolean on = p.isAlive() && !p.isSpectator() && s.getItem() instanceof GunItem && Attach.has(s, "gun_light");
		if (!on) {
			if (LAMPS.remove(p.getUuid()) != null) Blast.dark(p);
			return;
		}
		ServerWorld w = Mc.world(p);
		Vec3d a = p.getEyePos(), d = p.getRotationVec(1F);
		BlockHitResult h = w.raycast(new RaycastContext(a, a.add(d.multiply(22)), RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.ANY, p));
		Vec3d at = h.getType() == HitResult.Type.MISS ? a.add(d.multiply(12)) : h.getPos().subtract(d.multiply(0.6));
		LAMPS.put(p.getUuid(), true);
		Blast.light(w, at, p);
	}

	// ---------------------------------------------------------------- the dead

	/** After dark, bodies left lying are found. */
	private static void feeders(War war, ServerPlayerEntity p) {
		ServerWorld w = war.world;
		if (!w.isNight() || war.truce() || w.getRandom().nextInt(70) != 0) return;
		Site s = war.siteAt(p);
		if (s != null && war.battles.containsKey(s.id())) return;
		List<CorpseEntity> dead = w.getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(56, 20, 56), c -> c.age > 1200 && c.squaredDistanceTo(p) > 14 * 14 && !c.isTouchingWater());
		if (dead.size() < 2 || w.getEntitiesByClass(WatcherEntity.class, p.getBoundingBox().expand(70), WatcherEntity::isFeeding).size() > 1) return;
		CorpseEntity c = dead.get(w.getRandom().nextInt(dead.size()));
		var spot = Mc.standNear(w, Mc.pos(c).add(1, 0, 1), 2F);
		if (spot.isEmpty()) return;
		WatcherEntity m = HorrorDirector.get().spawn(p, w.getRandom().nextBoolean() ? Creature.THE_MAW : Creature.HOLLOW_SWARM, spot.get(), WatcherEntity.Mode.WATCH, 20 * 70, true);
		if (m == null) return;
		if (m.real()) m.meal(20 * 45);
		else m.feed(20 * 45);
		Net.sound(p, "crunch", Mc.pos(c), 1.2F, 0.8F);
		Roads.later(20 * 44, () -> { // and when it has finished there is less of them
			if (!c.isRemoved()) c.discard();
		});
	}

	// ---------------------------------------------------------------- the sea

	private static boolean deep(ServerWorld w, BlockPos b) {
		for (int i = 1; i < 9; i++) if (!w.getFluidState(b.down(i)).isIn(FluidTags.WATER)) return false;
		for (Direction d : Direction.Type.HORIZONTAL) if (!w.getFluidState(b.offset(d, 9).down(3)).isIn(FluidTags.WATER)) return false;
		return true;
	}

	/** Stay out over deep water for long enough and something keeps pace with you. */
	private static void sea(War war, ServerPlayerEntity p) {
		ServerWorld w = war.world;
		Entity boat = p.getVehicle() instanceof AbstractBoatEntity b ? b : null;
		BlockPos at = BlockPos.ofFloored(p.getX(), boat != null ? boat.getY() : p.getY(), p.getZ());
		boolean out = (boat != null || p.isTouchingWater()) && deep(w, at);
		int n = AT_SEA.getOrDefault(p.getUuid(), 0);
		if (!out) {
			if (n > 0) AT_SEA.put(p.getUuid(), n - 3);
			return;
		}
		AT_SEA.put(p.getUuid(), n + (w.isNight() ? 2 : 1));
		if (n > 45 && n % 11 < 2) {
			Vec3d under = Mc.pos(p).add(w.getRandom().nextGaussian() * 5, -7, w.getRandom().nextGaussian() * 5);
			w.spawnParticles(ParticleTypes.BUBBLE_COLUMN_UP, under.x, under.y + 5, under.z, 40, 1.6, 0.4, 1.6, 0.05);
			Net.sound(p, n > 100 ? "drone" : "rumble", under, 1.3F, 0.7F);
			if (n < 58) p.sendMessage(Text.literal("The water under you is darker than the rest.").formatted(Formatting.GRAY), true);
			Survival.sanity(p, -1.5);
		}
		if (n < 135) return;
		AT_SEA.put(p.getUuid(), 60);
		Net.effect(p, "shake", 24);
		Net.sound(p, "blast_far", Mc.pos(p), 1.4F, 0.7F);
		w.spawnParticles(ParticleTypes.SPLASH, p.getX(), at.getY() + 0.5, p.getZ(), 160, 2, 0.4, 2, 0.3);
		if (boat != null) {
			p.stopRiding();
			boat.kill(w);
		}
		p.setVelocity(0, -0.9, 0);
		p.velocityDirty = true;
		p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket(p));
		Ballistics.maul(w, p, null, 7);
		for (int i = 1; i < 5; i++) Roads.later(i * 12, () -> { // it holds on for a moment
			if (p.isRemoved() || !p.isTouchingWater()) return;
			p.setVelocity(p.getVelocity().x, -0.55, p.getVelocity().z);
			p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket(p));
			w.spawnParticles(ParticleTypes.BUBBLE, p.getX(), p.getY() + 1, p.getZ(), 30, 0.6, 0.8, 0.6, 0.1);
		});
	}

	/** Open water near a town, for the Fleet's guns. */
	static Vec3d harbor(War war, Site s, double range) {
		for (double r = s.size().radius + 14; r < range; r += 10) for (int i = 0; i < 20; i++) {
			double a = i * Math.PI / 10;
			int x = (int) (s.x() + Math.cos(a) * r), z = (int) (s.z() + Math.sin(a) * r);
			if (!war.world.isChunkLoaded(x >> 4, z >> 4)) continue;
			int y = war.world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1;
			if (deep(war.world, new BlockPos(x, y, z))) return new Vec3d(x + 0.5, y + 0.9, z + 0.5);
		}
		return null;
	}

	/** The Drowned Fleet shells from the sea, wherever there is any. */
	static VehicleEntity ship(War war, Site s, Faction f) {
		Vec3d at = harbor(war, s, s.size().radius + 90);
		if (at == null) return null;
		return VehicleEntity.spawn(war.world, at, VehicleEntity.Kind.WARSHIP, f, (float) Math.toDegrees(Math.atan2(-(s.x() - at.x), s.z() - at.z)) + 70);
	}

	// ---------------------------------------------------------------- old battles

	private static void old(War war, ServerPlayerEntity p) {
		if (war.world.getRandom().nextInt(420) != 0 || !REPLAYS.isEmpty() || !Mc.isOutside(p)) return;
		Site s = war.map.near(p.getX(), p.getZ(), 60);
		if (s == null || war.battles.containsKey(s.id()) || war.town(s).fell < war.day() - 12) return;
		replay(war, p);
	}

	/** A field that has not finished with its battle goes through it again. */
	public static boolean replay(War war, ServerPlayerEntity p) {
		Replay r = new Replay(p);
		Vec3d mid = Mc.around(p, 0, 30);
		int a = war.world.getRandom().nextInt(15), b = (a + 1 + war.world.getRandom().nextInt(13)) % 15;
		for (int i = 0; i < (DnConfig.get().performance.lowEnd ? 8 : 16); i++) {
			boolean left = i % 2 == 0;
			double along = (i / 2 - 3.5) * 2.4;
			float yaw = p.getYaw() * 0.017453F;
			Vec3d side = new Vec3d(Math.cos(yaw), 0, Math.sin(yaw)), fwd = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw));
			Vec3d at = mid.add(side.multiply(left ? -13 : 13)).add(fwd.multiply(along));
			var spot = Mc.standNear(war.world, new Vec3d(at.x, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z)), at.z), 2F);
			if (spot.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(war.world, spot.get(), Faction.ALL[left ? a : b], SoldierEntity.Role.REGULAR, -7);
			if (e == null) continue;
			e.shade();
			float face = (float) Math.toDegrees(Math.atan2(-(side.x * (left ? 1 : -1)), side.z * (left ? 1 : -1)));
			e.refreshPositionAndAngles(e.getX(), e.getY(), e.getZ(), face, 0);
			e.setBodyYaw(face);
			e.setHeadYaw(face);
			r.shades.add(e);
		}
		if (r.shades.size() < 5) {
			r.shades.forEach(Entity::discard);
			return false;
		}
		REPLAYS.add(r);
		return true;
	}

	private static final class Replay {
		final ServerPlayerEntity p;
		final List<SoldierEntity> shades = new ArrayList<>();
		int age;

		Replay(ServerPlayerEntity p) {
			this.p = p;
		}

		boolean tick(War war) {
			var r = war.world.getRandom();
			age++;
			if (p.isRemoved() || !p.isAlive() || p.getEntityWorld() != war.world) {
				shades.forEach(Entity::discard);
				return false;
			}
			if (age < 20 * 40) {
				if (r.nextInt(5) == 0) {
					SoldierEntity e = shades.get(r.nextInt(shades.size()));
					if (e.stance() == SoldierEntity.AIMING) Net.sound(p, r.nextInt(3) == 0 ? "gun_mg" : "gun_rifle", e.getEyePos(), 0.6F, 0.6F + r.nextFloat() * 0.1F);
				}
				if (age % 90 == 30) Net.sound(p, "blast_far", Mc.pos(shades.get(0)), 0.8F, 0.6F);
				for (SoldierEntity e : shades) {
					if (e.stance() == SoldierEntity.LYING) continue;
					if (age == 2) e.stance(SoldierEntity.AIMING);
					if (age > 60 && age % 2 == 0 && r.nextInt(3) > 0) { // they go forward without quite touching the ground
						Vec3d f = Vec3d.fromPolar(0, e.getYaw()).multiply(0.045);
						e.setPosition(e.getX() + f.x, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, e.getBlockX(), e.getBlockZ()), e.getZ() + f.z);
					}
					if (age > 100 && r.nextInt(900) == 0) {
						e.stance(SoldierEntity.LYING);
						Net.sound(p, "cry", e.getEyePos(), 0.35F, 0.6F);
					}
				}
				return true;
			}
			if (age == 20 * 40) { // all of them stop. one looks round
				for (SoldierEntity e : shades) e.stance(e.stance() == SoldierEntity.LYING ? SoldierEntity.LYING : SoldierEntity.NORMAL);
				Net.effect(p, "silence", 1);
				return true;
			}
			SoldierEntity last = shades.get(0);
			for (SoldierEntity e : shades) if (e.squaredDistanceTo(p) < last.squaredDistanceTo(p)) last = e;
			if (age < 20 * 44) {
				last.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES, p.getEyePos());
				last.setBodyYaw(last.getYaw());
				last.setHeadYaw(last.getYaw());
				return true;
			}
			Vec3d at = Mc.pos(last);
			shades.forEach(Entity::discard);
			if (!p.isCreative() && p.squaredDistanceTo(at) < 60 * 60) {
				HorrorDirector.get().spawn(p, Creature.THE_UNDERSTUDY, at, WatcherEntity.Mode.HUNT, 20 * 45, true);
				Net.sound(p, "sting", p.getEyePos(), 0.8F, 0.8F);
			}
			return false;
		}
	}

	// ---------------------------------------------------------------- bunkers

	/** Where the bunker of this square of the map is, or null when it has none. */
	public static BlockPos bunkerIn(WarMap map, int cx, int cz) {
		long h = WarMap.mix(map.seed + 91, cx, cz);
		if (Math.floorMod(h, 3) == 0) return null;
		int x = cx * BUNKERS + 120 + (int) Math.floorMod(h >>> 8, BUNKERS - 240), z = cz * BUNKERS + 120 + (int) Math.floorMod(h >>> 24, BUNKERS - 240);
		if (map.near(x, z, 60) != null) return null;
		return new BlockPos(x, 0, z);
	}

	/** Nobody left it empty. */
	private static void bunker(War war, ServerPlayerEntity p) {
		BlockPos b = bunkerIn(war.map, Math.floorDiv(p.getBlockX(), BUNKERS), Math.floorDiv(p.getBlockZ(), BUNKERS));
		if (b == null || Math.abs(p.getX() - b.getX()) > 9 || Math.abs(p.getZ() - b.getZ()) > 9 || Mc.isOutside(p)) return;
		int floor = war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()) - 4;
		if (p.getY() > floor || p.getY() < floor - 16) return;
		String key = "bunker " + b.getX() + " " + b.getZ();
		if (!war.save.found.add(key)) return;
		p.sendMessage(Text.literal("Somebody lived here. The bed is still warm.").formatted(Formatting.GRAY), false);
		var spot = Mc.standNear(war.world, new Vec3d(b.getX() + 4.5, p.getY(), b.getZ() + 3.5), 2F);
		if (spot.isPresent()) HorrorDirector.get().spawn(p, Creature.THE_TENANT, spot.get(), WatcherEntity.Mode.STALK, 20 * 80, true);
	}

	// ---------------------------------------------------------------- a piece of a nest, left where it hurts

	/** @return whether it was hidden */
	public static boolean hide(War war, ServerPlayerEntity p, BlockPos at) {
		Site s = war.siteAt(p);
		if (s == null || war.town(s).overrun) {
			p.sendMessage(Text.literal(s == null ? "Hide it in a town. They will come for it." : "They already have this one."), true);
			return false;
		}
		Net.sound(p, "heartbeat", Vec3d.ofCenter(at), 1F, 0.8F);
		p.sendMessage(Text.literal("You push it under the boards. It is still beating. Go.").formatted(Formatting.RED), false);
		Roads.later(20 * 45, () -> {
			for (ServerPlayerEntity o : war.world.getPlayers()) if (s.distance(o.getX(), o.getZ()) < 200) {
				Net.sound(o, "dread", o.getEyePos(), 1F, 0.8F);
				o.sendMessage(Text.literal("Every dog in " + s.name() + " starts at once.").formatted(Formatting.GRAY), false);
			}
		});
		for (int i = 0; i < 6; i++) Roads.later(20 * (55 + i * 6), () -> {
			ServerPlayerEntity near = war.world.getPlayers().stream().filter(o -> s.distance(o.getX(), o.getZ()) < 110).findFirst().orElse(null);
			if (near == null) return;
			double a = war.world.getRandom().nextDouble() * Math.PI * 2, r = s.size().radius * 0.8;
			int x = (int) (s.x() + Math.cos(a) * r), z = (int) (s.z() + Math.sin(a) * r);
			var spot = Mc.standNear(war.world, new Vec3d(x, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z), 2.4F);
			if (spot.isPresent()) HorrorDirector.get().spawn(near, war.world.getRandom().nextBoolean() ? Creature.THE_KENNEL : Creature.THE_MAW, spot.get(), WatcherEntity.Mode.HUNT, 20 * 60, true);
		});
		Roads.later(20 * 110, () -> {
			if (!war.town(s).overrun && !war.battles.containsKey(s.id()) && !Horde.start(war, s, 3)) war.overrun(s);
		});
		return true;
	}
}
