package com.doctornowhere.event;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * When a creature lands the killing blow it does not simply happen: for two seconds it has you. Each kind has its own way:
 * the Maw eats, the Choir and Daystar tear, Skybound throws you about, the Witness and Tenant stab, the small ones bite.
 * Drive it off in that time (another player can) and you live.
 */
public final class Finishers {
	public enum Style { EAT, RIP, SLAM, STAB, BITE, SEW, DRAG }

	public static final int LENGTH = 46;

	private static final class Kill {
		final ServerPlayerEntity player;
		final WatcherEntity by;
		final Style style;
		final Vec3d anchor;
		int age;

		Kill(ServerPlayerEntity player, WatcherEntity by, Style style) {
			this.player = player;
			this.by = by;
			this.style = style;
			this.anchor = Mc.pos(player);
		}
	}

	private static final Map<UUID, Kill> ACTIVE = new HashMap<>();
	private static final Set<UUID> ENDING = new HashSet<>();

	private Finishers() {}

	public static Style style(Creature c) {
		return switch (c) {
			case THE_MAW -> Style.EAT;
			case THE_CHOIR, DAYSTAR -> Style.RIP;
			case SKYBOUND -> Style.SLAM;
			case PALE_WITNESS, THE_TENANT -> Style.STAB;
			case HOLLOW_SWARM, THE_REMNANT -> Style.BITE;
			case THE_STITCHER -> Style.SEW;
			case THE_MOURNER, THE_QUIET -> Style.DRAG;
			case THE_KENNEL -> Style.EAT;
			case THE_USHER, THE_UNDERSTUDY -> Style.STAB;
			case THE_WIDOW_MACHINE -> Style.SLAM;
		};
	}

	public static boolean isFinishing(ServerPlayerEntity p) {
		return ACTIVE.containsKey(p.getUuid());
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !(entity instanceof ServerPlayerEntity p) || !begin(p, source));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayerEntity p) || !ACTIVE.containsKey(p.getUuid())
				|| ENDING.contains(p.getUuid()) || source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!com.doctornowhere.util.Guard.run("kill animation", Finishers::tick)) ACTIVE.clear(); // never leave anybody held
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ACTIVE.remove(handler.player.getUuid()));
	}

	/** @return true if the death is being held back for an animation */
	private static boolean begin(ServerPlayerEntity p, DamageSource source) {
		UUID id = p.getUuid();
		if (ENDING.contains(id)) return false;
		if (ACTIVE.containsKey(id)) return !source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY);
		if (!(source.getAttacker() instanceof WatcherEntity w) || !DnConfig.get().environment.killAnimations || DreamWorld.isIn(p) || p.isSpectator()) return false;
		Style style = style(w.creature);
		p.setHealth(1F);
		ACTIVE.put(id, new Kill(p, w, style));
		w.feed(LENGTH + 12);
		Net.effect(p, "kill_" + style.name().toLowerCase(Locale.ROOT), LENGTH);
		Net.effect(p, "silence", 1);
		for (ServerPlayerEntity o : audience(p)) Net.sound(o, w.creature.sound, Mc.pos(w).add(0, w.creature.face(), 0), 1.6F, 0.75F);
		return true;
	}

	private static java.util.List<ServerPlayerEntity> audience(ServerPlayerEntity p) {
		return Mc.world(p).getPlayers(o -> o == p || o.squaredDistanceTo(p) < 40 * 40);
	}

	private static void tick() {
		if (ACTIVE.isEmpty()) return;
		for (Kill k : java.util.List.copyOf(ACTIVE.values())) {
			ServerPlayerEntity p = k.player;
			if (p.isRemoved() || !p.isAlive()) {
				ACTIVE.remove(p.getUuid());
				continue;
			}
			k.age++;
			ServerWorld world = Mc.world(p);
			WatcherEntity w = k.by.isAlive() && !k.by.isRemoved() && !k.by.isVanishing() ? k.by : null;
			if (w == null && k.age < LENGTH - 8) { // driven off in time
				ACTIVE.remove(p.getUuid());
				Net.effect(p, "clear", 1);
				p.sendMessage(Text.translatable("doctor_nowhere.rescued").formatted(Formatting.GRAY, Formatting.ITALIC), true);
				continue;
			}
			if (p.getHealth() < 1F) p.setHealth(1F);
			Vec3d mouth = w != null ? Mc.pos(w).add(0, w.creature.face() * 0.85, 0) : k.anchor.add(0, 1.6, 0);
			if (w != null) w.lookAtEntity(p, 60F, 60F);
			boolean low = DnConfig.get().performance.lowEnd;
			switch (k.style) {
				case SLAM -> {
					// lifted and thrown down three times; moved step by step, so the height is always what it looks like
					int beat = (k.age - 6) % 12;
					double up = k.age < 6 || k.age > 41 ? 0 : beat < 7 ? beat / 7.0 : Math.max(0, 1 - (beat - 6) / 3.0);
					double room = 0;
					while (room < 3 && world.getBlockState(net.minecraft.util.math.BlockPos.ofFloored(k.anchor.add(0, room + 2.1, 0))).getCollisionShape(world, net.minecraft.util.math.BlockPos.ofFloored(k.anchor.add(0, room + 2.1, 0))).isEmpty()) room += 0.5;
					double side = Math.sin(k.age * 0.45) * 0.25;
					hold(p, k.anchor.add(side, room * up, 0), mouth);
					if (k.age == 15 || k.age == 27 || k.age == 39) {
						for (ServerPlayerEntity o : audience(p)) Net.sound(o, "thud", Mc.pos(p), 1.4F, 0.7F + p.getRandom().nextFloat() * 0.2F);
						Gore.burst(world, p, low ? 12 : 40);
					}
				}
				case EAT -> {
					// dragged in
					Vec3d to = w != null ? Mc.pos(w).add(Mc.pos(p).subtract(Mc.pos(w)).multiply(1, 0, 1).normalize().multiply(w.getWidth() * 0.55 + 0.25)) : k.anchor;
					Vec3d at = Mc.pos(p).lerp(to, Math.min(1, k.age / 14.0));
					if (k.age % 2 == 0) hold(p, at, mouth);
				}
				default -> {
					if (k.age % 3 == 0) hold(p, k.anchor, mouth);
				}
			}
			int beat = switch (k.style) {
				case BITE -> 7;
				case STAB -> 10;
				case RIP -> 9;
				case EAT -> 8;
				case SEW -> 6;
				case DRAG -> 15;
				case SLAM -> 1000;
			};
			if (k.age % beat == 4 && k.age < LENGTH - 6) {
				Gore.burst(world, p, low ? 10 : 34);
				String hit = k.style == Style.STAB || k.style == Style.SEW ? "sting" : k.style == Style.EAT || k.style == Style.BITE ? "crunch" : "gore";
				for (ServerPlayerEntity o : audience(p)) Net.sound(o, hit, Mc.pos(p).add(0, 1, 0), 1.1F, 0.8F + p.getRandom().nextFloat() * 0.3F);
			}
			if (k.age >= LENGTH) {
				ACTIVE.remove(p.getUuid());
				finish(p, w, world);
			}
		}
	}

	private static void hold(ServerPlayerEntity p, Vec3d at, Vec3d lookAt) {
		face(p, lookAt, at);
	}

	private static void face(ServerPlayerEntity p, Vec3d lookAt, Vec3d at) {
		Vec3d eye = at.add(0, p.getStandingEyeHeight(), 0);
		double dx = lookAt.x - eye.x, dy = lookAt.y - eye.y, dz = lookAt.z - eye.z;
		float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		p.networkHandler.requestTeleport(at.x, at.y, at.z, yaw, pitch);
	}

	private static void finish(ServerPlayerEntity p, WatcherEntity w, ServerWorld world) {
		UUID id = p.getUuid();
		ENDING.add(id);
		try {
			DamageSource src = w != null ? w.getDamageSources().mobAttack(w) : p.getDamageSources().genericKill();
			p.damage(world, src, 1000F);
		} finally {
			ENDING.remove(id);
		}
	}
}
