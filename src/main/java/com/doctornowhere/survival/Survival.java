package com.doctornowhere.survival;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.item.UseItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarSave;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.CampfireBlock;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** What the world does to somebody who has to live in it: wounds, fear, falling down, being carried. */
public final class Survival {
	/** On the ground, bleeding out, still able to crawl and fire a pistol. */
	private static final class Down {
		int left = 45 * 20;
		DamageSource by;
		UUID carrier;
	}

	private static final Map<UUID, Down> DOWN = new HashMap<>();
	private static final Map<UUID, Long> SAFE_UNTIL = new HashMap<>();
	private static final Map<UUID, String> SENT = new HashMap<>();
	private static boolean ending;

	private Survival() {}

	public static void register() {
		// somebody on the ground can crawl and call out, and nothing else: no guns, no blades, nothing thrown
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, world, hand) -> player instanceof ServerPlayerEntity p && isDown(p) ? net.minecraft.util.ActionResult.FAIL : net.minecraft.util.ActionResult.PASS);
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hit) -> player instanceof ServerPlayerEntity p && isDown(p) ? net.minecraft.util.ActionResult.FAIL : net.minecraft.util.ActionResult.PASS);
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> player instanceof ServerPlayerEntity p && isDown(p) ? net.minecraft.util.ActionResult.FAIL : net.minecraft.util.ActionResult.PASS);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, source, amount) -> {
			if (e.getVehicle() instanceof com.doctornowhere.entity.VehicleEntity v && v.convoy && (source.isOf(net.minecraft.entity.damage.DamageTypes.IN_WALL) || source.isOf(net.minecraft.entity.damage.DamageTypes.FALL) || source.isOf(net.minecraft.entity.damage.DamageTypes.FLY_INTO_WALL))) return false; // branches and bumps
			if (!(e instanceof ServerPlayerEntity p)) return true;
			if (ending || source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
			return !untouchable(p) && !isDown(p);
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((e, source, amount) -> {
			if (!(e instanceof ServerPlayerEntity p) || ending || source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
			if (War.get() == null || DreamWorld.isIn(p)) return true;
			if (Cult.captures(p, source)) return false;
			if (com.doctornowhere.prison.Captivity.takes(p, source)) return false;
			return !goDown(p, source);
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> {
			DOWN.remove(p.getUuid());
			if (!alive && War.get() != null) Injuries.clear(p);
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayerEntity p) || !(entity instanceof ServerPlayerEntity o) || hand != Hand.MAIN_HAND || !isDown(o) || isDown(p)) return ActionResult.PASS;
			return lift(p, o) ? ActionResult.SUCCESS : ActionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!(player instanceof ServerPlayerEntity p) || hand != Hand.MAIN_HAND) return ActionResult.PASS;
			if (Cult.used(p, hit.getBlockPos())) return ActionResult.SUCCESS;
			if (Deeds.used(p, hit.getBlockPos(), p.getMainHandStack())) return ActionResult.SUCCESS;
			if (War.get() != null && p.getEntityWorld() == War.get().world) War.get().theft(p, hit.getBlockPos());
			return ActionResult.PASS;
		});
	}

	// ---------------------------------------------------------------- questions others ask

	public static boolean untouchable(ServerPlayerEntity p) {
		return SAFE_UNTIL.getOrDefault(p.getUuid(), 0L) > p.getEntityWorld().getTime() || Opening.waiting(p) || Cult.held(p);
	}

	/** Nothing can hurt them while a scene plays. */
	public static void safeFor(ServerPlayerEntity p, int ticks) {
		SAFE_UNTIL.put(p.getUuid(), p.getEntityWorld().getTime() + ticks);
	}

	public static boolean isDown(ServerPlayerEntity p) {
		return DOWN.containsKey(p.getUuid());
	}

	/** Extra spread from a broken arm, a wound or shaking hands. */
	public static double shake(ServerPlayerEntity p) {
		if (War.get() == null) return 0;
		WarSave.Person w = War.get().person(p);
		if (w.painkillers > 0) return 0;
		return (w.brokenArm ? w.splintArm ? 0.02 : 0.05 : 0) + (w.concussion > 0 ? 0.02 : 0) + (w.sanity < 30 ? 0.012 : 0);
	}

	public static boolean handsBusy(ServerPlayerEntity p) {
		if (Cult.held(p) || Opening.waiting(p)) return true;
		if (Checkup.busy(p)) return true;
		if (isDown(p)) return true; // it is all you can do to breathe
		if (carrying(p) == null) return false;
		ItemStack s = p.getMainHandStack();
		return !(s.isOf(ModItems.PISTOL) || s.isOf(ModItems.gun(com.doctornowhere.item.GunItem.Kind.WHISPER)) || s.isOf(ModItems.gun(com.doctornowhere.item.GunItem.Kind.STUNNER)));
	}

	// ---------------------------------------------------------------- going down

	private static boolean goDown(ServerPlayerEntity p, DamageSource source) {
		if (!DnConfig.get().survival.injuries || isDown(p)) return false;
		ServerWorld w = Mc.world(p);
		boolean friend = w.getPlayers().stream().anyMatch(o -> o != p && o.isAlive() && !o.isSpectator() && !isDown(o) && o.squaredDistanceTo(p) < 60 * 60);
		boolean shot = source.getAttacker() instanceof SoldierEntity || source.isIn(DamageTypeTags.IS_EXPLOSION);
		if (!friend && !shot) return false;
		Down d = new Down();
		d.by = source;
		if (!friend) d.left = 5 * 20; // nobody is coming
		p.stopRiding();
		p.stopUsingItem();
		DOWN.put(p.getUuid(), d);
		p.setHealth(1F);
		p.setPose(net.minecraft.entity.EntityPose.SWIMMING);
		Net.effect(p, "down", d.left);
		p.sendMessage(Text.literal(friend ? "You are down. A friend can get you up." : "You are down. Nobody is coming.").formatted(Formatting.RED), false);
		for (ServerPlayerEntity o : w.getPlayers()) if (o != p && o.squaredDistanceTo(p) < 80 * 80) o.sendMessage(Text.literal(p.getGameProfile().name() + " is down.").formatted(Formatting.RED), false);
		return true;
	}

	private static ServerPlayerEntity carrying(ServerPlayerEntity p) {
		return p.getFirstPassenger() instanceof ServerPlayerEntity o ? o : null;
	}

	/** Crouching picks a friend up; standing gives them a hand where they are. */
	private static boolean lift(ServerPlayerEntity p, ServerPlayerEntity o) {
		if (p.isSneaking()) {
			if (carrying(p) != null || p.hasVehicle()) return false;
			DOWN.get(o.getUuid()).carrier = p.getUuid();
			o.startRiding(p, true, true);
			p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityPassengersSetS2CPacket(p));
			p.sendMessage(Text.literal("You have them. Crouch twice to put them down."), true);
			return true;
		}
		reviving.merge(p.getUuid(), com.doctornowhere.mission.Squads.is(p, com.doctornowhere.mission.Job.MEDIC) ? 2 : 1, Integer::sum);
		p.swingHand(Hand.MAIN_HAND, true);
		int n = reviving.get(p.getUuid());
		p.sendMessage(Text.literal("Getting them up: " + "|".repeat(Math.min(10, n)) + ".".repeat(Math.max(0, 10 - n))), true);
		if (n >= 10) {
			reviving.remove(p.getUuid());
			com.doctornowhere.mission.Skill.MEDICINE.learn(p, 12);
			up(o);
		}
		return true;
	}

	private static final Map<UUID, Integer> reviving = new HashMap<>();

	public static void up(ServerPlayerEntity o) {
		Down d = DOWN.remove(o.getUuid());
		if (d == null) return;
		o.stopRiding();
		o.setPose(net.minecraft.entity.EntityPose.STANDING);
		o.setHealth(Math.min(o.getMaxHealth(), 6F));
		Net.effect(o, "up", 1);
		safeFor(o, 30);
		if (War.get() != null) {
			War.get().person(o).bleeding = false;
			War.get().person(o).deepWound = true;
		}
	}

	private static void tickDown(ServerPlayerEntity p, Down d) {
		ServerPlayerEntity c = d.carrier == null ? null : p.getEntityWorld().getPlayerByUuid(d.carrier) instanceof ServerPlayerEntity x ? x : null;
		if (d.carrier != null && (c == null || !p.hasVehicle() || c.isSneaking() && c.age % 20 == 0 && c.isSneaking() && dropAsked(c))) {
			p.stopRiding();
			if (c != null) c.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityPassengersSetS2CPacket(c));
			d.carrier = null;
			c = null;
		}
		if (c == null || p.age % 2 == 0) d.left--; // slower over somebody's shoulder
		if (p.getPose() != net.minecraft.entity.EntityPose.SWIMMING) p.setPose(net.minecraft.entity.EntityPose.SWIMMING);
		if (p.age % 12 == 0) com.doctornowhere.event.Gore.drop(context(c == null ? p : c), 2);
		if (c != null) c.setSprinting(false);
		if (d.left > 0) return;
		DOWN.remove(p.getUuid());
		p.stopRiding();
		if (d.by != null && com.doctornowhere.prison.Captivity.takes(p, d.by)) {
			Net.effect(p, "down", 0);
			p.setPose(net.minecraft.entity.EntityPose.STANDING);
			return;
		}
		ending = true;
		try {
			p.damage(Mc.world(p), d.by == null ? p.getDamageSources().genericKill() : d.by, 10000F);
			if (p.isAlive()) p.kill(Mc.world(p));
		} finally {
			ending = false;
		}
	}

	private static final Map<UUID, Integer> crouched = new HashMap<>();

	private static boolean dropAsked(ServerPlayerEntity c) {
		return crouched.merge(c.getUuid(), 1, Integer::sum) % 2 == 0;
	}

	private static com.doctornowhere.event.HorrorContext context(ServerPlayerEntity p) {
		return new com.doctornowhere.event.HorrorContext(HorrorDirector.get(), p, HorrorDirector.get().data(p));
	}

	// ---------------------------------------------------------------- the mind

	public static void sanity(ServerPlayerEntity p, double by) {
		if (War.get() == null || !DnConfig.get().survival.sanity) return;
		WarSave.Person w = War.get().person(p);
		w.sanity = Math.max(0, Math.min(100, w.sanity + by));
	}

	/** Friends, townspeople, the dog, a fire: anything that is not nobody. */
	private static boolean company(ServerPlayerEntity p, War war) {
		ServerWorld w = Mc.world(p);
		for (ServerPlayerEntity o : w.getPlayers()) if (o != p && !o.isSpectator() && o.squaredDistanceTo(p) < 40 * 40) return true;
		if (war.isInside(p)) return true;
		if (!w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(16), e -> e instanceof WolfEntity d && d.isOwner(p) || e instanceof SoldierEntity s && s.friendly(p) || e instanceof net.minecraft.entity.passive.VillagerEntity).isEmpty()) return true;
		for (BlockPos b : BlockPos.iterateOutwards(p.getBlockPos(), 5, 2, 5)) if (CampfireBlock.isLitCampfire(w.getBlockState(b))) return true;
		return Life.radioOn(p);
	}

	private static void mind(ServerPlayerEntity p, War war) {
		WarSave.Person w = war.person(p);
		if (!DnConfig.get().survival.sanity) {
			w.sanity = 100;
			return;
		}
		double was = w.sanity;
		ServerWorld sw = Mc.world(p);
		if (company(p, war)) {
			w.aloneSeconds = 0;
			w.sanity = Math.min(100, w.sanity + 0.1);
		} else {
			w.aloneSeconds++;
			if (w.aloneSeconds > 600) w.sanity -= 0.05;
			if (w.aloneSeconds > 120 && sw.getLightLevel(p.getBlockPos()) < 4) w.sanity -= 0.03;
		}
		if (!sw.getEntitiesByClass(CorpseEntity.class, p.getBoundingBox().expand(8), e -> true).isEmpty()) w.sanity -= 0.03;
		for (WatcherEntity m : HorrorDirector.get().watchers()) if (m.getEntityWorld() == sw && m.squaredDistanceTo(p) < 20 * 20) w.sanity -= 0.12;
		if (com.doctornowhere.war.Sky.open(war) && Mc.isOutside(p) && p.getRotationVec(1F).y > 0.6) w.sanity -= 0.4;
		if (w.sanity < was && com.doctornowhere.mission.Squads.with(p, com.doctornowhere.mission.Job.LEADER, 18)) w.sanity = was - (was - w.sanity) * 0.4; // somebody who sounds as if he knew
		w.sanity = Math.max(0, Math.min(100, w.sanity));
		if (was >= 50 && w.sanity < 50) p.sendMessage(Text.literal("You have been alone too long.").formatted(Formatting.GRAY, Formatting.ITALIC), true);
		if (was >= 25 && w.sanity < 25) p.sendMessage(Text.literal("Some of what you are seeing is not there.").formatted(Formatting.GRAY, Formatting.ITALIC), true);
		Illness.trouble(p, w);
	}

	// ---------------------------------------------------------------- ticking

	public static void tick(MinecraftServer server) {
		War war = War.get();
		if (war == null) return;
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			Down d = DOWN.get(p.getUuid());
			if (d != null) Guard.run("bleeding out", () -> tickDown(p, d));
			if (!p.isAlive() || p.isSpectator()) continue;
			Guard.run("the cult", () -> Cult.tick(p, war));
			if (server.getTicks() % 20 == Math.floorMod(p.getId(), 20)) {
				Guard.run("survival", () -> {
					if (!p.isCreative() && !war.save.waiting) {
						Injuries.second(p, war.person(p));
						if (!DreamWorld.isIn(p)) mind(p, war);
					}
					Life.second(p, war);
					com.doctornowhere.mission.Skills.second(p);
					Checkup.second(p);
					hud(p, war);
				});
			}
		}
		Guard.run("the opening", () -> Opening.tick(server, war));
	}

	/** What the client draws: a few numbers, only sent when they change. */
	/** What the music should be, or nothing when something is about to happen. */
	private static String mood(ServerPlayerEntity p, War war) {
		String where = p.getEntityWorld().getRegistryKey().getValue().getPath();
		if (where.equals("cult")) return w(p) ? "" : "cult";
		if (p.getEntityWorld() != war.world || isDown(p)) return "";
		var s = war.siteAt(p);
		if (s != null && war.battles.containsKey(s.id())) return "battle";
		if (w(p) || com.doctornowhere.war.Nests.pressureOf(p) > 82) return "";
		return s != null && !war.town(s).overrun ? "safe" : "travel";
	}

	private static boolean w(ServerPlayerEntity p) {
		for (var m : com.doctornowhere.event.HorrorDirector.get().watchers()) if (m.isAlive() && m.isHunting() && m.getEntityWorld() == p.getEntityWorld() && m.squaredDistanceTo(p) < 40 * 40) return true;
		return false;
	}

	private static void hud(ServerPlayerEntity p, War war) {
		WarSave.Person w = war.person(p);
		boolean cam = UseItems.Camcorder.on(p);
		int battery = 0;
		if (cam) for (Hand h : Hand.values()) {
			ItemStack s = p.getStackInHand(h);
			if (!s.isOf(ModItems.CAMCORDER)) continue;
			battery = Attach.number(s, "battery") - 1;
			Attach.put(s, "battery", Math.max(0, battery));
			if (battery <= 0) Attach.put(s, "on", 0);
		}
		String weather = p.getEntityWorld().getRegistryKey() == World.OVERWORLD ? com.doctornowhere.war.Sky.now(war) : "";
		String s = String.format(Locale.ROOT, "{\"mood\":\"" + mood(p, war) + "\",\"sanity\":%d,\"bleeding\":%b,\"wound\":%b,\"leg\":%b,\"arm\":%b,\"ribs\":%b,\"bullets\":%d,\"concussion\":%b,\"marks\":%d,\"cam\":%b,\"battery\":%d,\"sky\":\"%s\",\"moon\":%b,\"town\":%b,\"captive\":%b}",
				(int) (w.sanity / 5) * 5, w.bleeding, w.deepWound, w.brokenLeg, w.brokenArm, w.ribs, w.bullets, w.concussion > 0, w.marks.size(), cam, battery, weather, com.doctornowhere.war.Sky.open(war), war.isInside(p), w.captive);
		if (!s.equals(SENT.put(p.getUuid(), s))) Net.data(p, "body", s);
	}

	public static void forget(ServerPlayerEntity p) {
		Down d = DOWN.remove(p.getUuid());
		if (d != null) p.stopRiding();
		SENT.remove(p.getUuid());
		Checkup.forget(p);
		reviving.remove(p.getUuid());
	}

	public static void clear() {
		DOWN.clear();
		Checkup.clear();
		SENT.clear();
		SAFE_UNTIL.clear();
	}

	static boolean near(PlayerEntity p, Vec3d at, double d) {
		return p.squaredDistanceTo(at) < d * d;
	}
}
