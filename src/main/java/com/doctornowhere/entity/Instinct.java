package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Tracks;
import com.doctornowhere.war.War;
import com.doctornowhere.world.Homes;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LightType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The mind of a monster that is really there. It knows only what it has seen, heard or smelled. It comes from somewhere and
 * goes away again on its own feet, gets tired, breaks off when it is hurt, loses you, looks for you, and dies when it is killed.
 */
public final class Instinct {
	public enum State { ARRIVE, PROWL, LISTEN, CHECK, STALK, SURROUND, CHARGE, WINDUP, STRIKE, STAGGER, RETREAT, SEARCH, LEAVE }

	private record Step(Vec3d at, int tick, double speed) {}

	/** How fast everybody has been moving: that is what a footstep sounds like. */
	private static final Map<UUID, Step> STEPS = new HashMap<>();

	final WatcherEntity me;
	Nature n;
	private State state = State.PROWL;
	private int since;
	private LivingEntity prey;
	/** 0 has no idea, 25 has noticed something, 60 knows. */
	private double aware;
	private Vec3d last;
	private int unseen = 1000;
	private boolean seesPrey;
	/** Whether it has come to attack. Those that have not only want to look, until somebody gives them a reason. */
	boolean bold;
	private int patience;
	private double breath = 1;
	private boolean winded;
	private double nerve = 1;
	private float pain;
	/** How long it has been creeping about, and how long it can bear that. */
	private int crept, bears;
	private int cooldown, pause, stuck, blocked, blows, lowFor, frozen, calls, hunches = 3, searched, hits;
	private Vec3d goal, was = Vec3d.ZERO;
	private BlockPos barrier, entrance;
	private long asked, hung;
	Pack pack;
	/** Where it has been sent, for as long as it has nobody in front of it. */
	private Vec3d errand;
	private boolean struck;

	Instinct(WatcherEntity me, boolean bold) {
		this.me = me;
		this.n = Nature.of(me.creature);
		this.bold = bold;
		patience = 20 * (18 + me.getRandom().nextInt(30));
		bears = 20 * (me.mode() == WatcherEntity.Mode.HUNT ? 7 + me.getRandom().nextInt(9) : 24 + me.getRandom().nextInt(26));
	}

	public State state() {
		return state;
	}

	public double awareness() {
		return aware;
	}

	public LivingEntity prey() {
		return prey;
	}

	private Random random() {
		return me.getRandom();
	}

	void to(State s) {
		if (state == s) return;
		state = s;
		since = 0;
		goal = null;
		stuck = 0;
		me.act(switch (s) {
			case ARRIVE -> WatcherEntity.EMERGE;
			case LISTEN -> WatcherEntity.LISTEN;
			case WINDUP -> WatcherEntity.WINDUP;
			case STRIKE -> WatcherEntity.STRIKE;
			case STAGGER -> WatcherEntity.STAGGER;
			default -> WatcherEntity.NONE;
		});
		me.flag(WatcherEntity.CROUCH, s == State.STALK || s == State.CHECK || s == State.SURROUND);
		me.hunting(s == State.CHARGE || s == State.WINDUP || s == State.STRIKE || s == State.STAGGER);
		if (s != State.CHARGE && s != State.PROWL && s != State.SEARCH && s != State.CHECK && s != State.STALK && s != State.SURROUND && s != State.RETREAT && s != State.LEAVE) me.getNavigation().stop();
	}

	/** Somebody it already knows about. @param sure 0 to 100 */
	void onto(LivingEntity who, double sure, double off) {
		prey = who;
		aware = Math.max(aware, sure);
		last = around(Mc.pos(who), off);
	}

	private Vec3d around(Vec3d at, double off) {
		return off <= 0 ? at : at.add((random().nextDouble() - 0.5) * 2 * off, 0, (random().nextDouble() - 0.5) * 2 * off);
	}

	private double to(Entity e) {
		return Math.sqrt(me.squaredDistanceTo(e));
	}

	private static boolean fair(ServerPlayerEntity p) {
		return p.isAlive() && !p.isCreative() && !p.isSpectator() && !Survival.untouchable(p) && !HorrorDirector.get().data(p).safe;
	}

	private boolean valid(LivingEntity e) {
		return e != null && e.isAlive() && !e.isRemoved() && e.getEntityWorld() == me.getEntityWorld() && (!(e instanceof ServerPlayerEntity p) || fair(p));
	}

	// ---------------------------------------------------------------- what it notices

	static void steps(ServerWorld w) {
		int now = w.getServer().getTicks();
		for (ServerPlayerEntity p : w.getPlayers()) {
			Step s = STEPS.get(p.getUuid());
			if (s != null && now - s.tick < 4 && now >= s.tick) continue;
			Vec3d at = Mc.pos(p);
			double speed = s == null || now - s.tick > 20 || now <= s.tick ? 0 : Math.hypot(at.x - s.at.x, at.z - s.at.z) / (now - s.tick);
			STEPS.put(p.getUuid(), new Step(at, now, speed > 2 ? 0 : speed));
		}
		if (STEPS.size() > 200) STEPS.clear();
	}

	/** How easily somebody is made out: light, posture, and whether they move. */
	private double visible(LivingEntity p) {
		ServerWorld w = (ServerWorld) me.getEntityWorld();
		BlockPos at = BlockPos.ofFloored(p.getEyePos());
		double light = Math.max(w.getLightLevel(LightType.BLOCK, at), w.getLightLevel(LightType.SKY, at) - w.getAmbientDarkness()) / 15.0;
		double v = 0.42 + 0.58 * light;
		if (p.isSneaking()) v *= 0.55;
		if (p.isSprinting()) v *= 1.2;
		Step s = STEPS.get(p.getUuid());
		if (p instanceof ServerPlayerEntity && (s == null || s.speed < 0.02)) v *= 0.75;
		if (p instanceof ServerPlayerEntity q) v *= com.doctornowhere.mission.Skills.shows(q);
		return v;
	}

	private boolean faces(Entity e, double degrees) {
		float d = MathHelper.wrapDegrees(Mc.yawTo(Mc.pos(me), Mc.pos(e)) - me.getHeadYaw());
		return Math.abs(d) < degrees;
	}

	private boolean line(LivingEntity e) {
		Vec3d eye = me.getEyePos();
		var hit = me.getEntityWorld().raycast(new net.minecraft.world.RaycastContext(eye, e.getEyePos(), net.minecraft.world.RaycastContext.ShapeType.VISUAL, net.minecraft.world.RaycastContext.FluidHandling.NONE, me));
		return hit.getType() == net.minecraft.util.hit.HitResult.Type.MISS;
	}

	private void sense(ServerWorld w) {
		steps(w);
		seesPrey = false;
		double best = 0;
		LivingEntity whom = null;
		for (ServerPlayerEntity p : w.getPlayers()) {
			if (!fair(p)) continue;
			double d = to(p), felt = 0;
			if (d > 110) continue;
			boolean see = false;
			double far = n.sight() * visible(p);
			if (d < far && (d < 3.5 || faces(p, aware > 60 ? 115 : 72)) && line(p)) {
				see = true;
				felt += 3 + 13 * (1 - d / far);
			}
			Step s = STEPS.get(p.getUuid());
			double reach = s == null || s.speed < 0.03 ? 0 : (p.isSneaking() ? 2.5 : p.isSprinting() ? 21 : 10) * com.doctornowhere.mission.Skill.STEALTH.less(p, 0.03);
			if (reach > 0 && d < (reach *= n.hearing() * (see ? 1 : 0.7))) {
				felt += 2 + 7 * (1 - d / reach);
				if (!see && (prey == null || prey == p)) last = around(Mc.pos(p), d * 0.12);
			}
			if (War.get() != null && w == War.get().world && War.get().person(p).bleeding && d < 26 * n.smell()) {
				felt += 2.5;
				if (!see && (prey == null || prey == p)) last = around(Mc.pos(p), 3);
			}
			if (p == prey) {
				seesPrey = see;
				felt *= 1.35;
			}
			if (felt > best) {
				best = felt;
				whom = p;
			}
			if (see && p == whom && (prey == null || prey == p)) last = Mc.pos(p);
		}
		if (prey != null && !(prey instanceof ServerPlayerEntity)) { // somebody else it was busy with
			seesPrey = valid(prey) && to(prey) < 26 && line(prey);
			if (seesPrey) {
				last = Mc.pos(prey);
				if (whom == null || to(whom) > to(prey) * 0.7) {
					best = 10;
					whom = prey;
				}
			}
		}
		if (whom != null && whom != prey && (prey == null || !seesPrey || best > 14 || !valid(prey))) {
			prey = whom;
			last = Mc.pos(whom);
			seesPrey = line(whom);
		}
		aware = MathHelper.clamp(aware + (whom != null && whom == prey ? best : -1.1), 0, 100);
		if ((bold || aware > 60) && (prey == null || !seesPrey) && random().nextInt(3) == 0) {
			SoldierEntity near = null;
			for (SoldierEntity s : w.getEntitiesByClass(SoldierEntity.class, me.getBoundingBox().expand(15, 5, 15), s -> s.isAlive() && s.faction() != Faction.FORSAKEN)) if ((near == null || to(s) < to(near)) && line(s)) near = s;
			if (near != null) {
				prey = near;
				last = Mc.pos(near);
				seesPrey = true;
				aware = Math.max(aware, 80);
				bold = true;
			}
		}
	}

	/** A noise. Those that are listening turn their heads, and then they come and look. */
	public static void heard(ServerWorld w, Vec3d at, double loud, LivingEntity by) {
		for (WatcherEntity m : HorrorDirector.get().watchers()) {
			Instinct i = m.instinct();
			if (i == null || m.getEntityWorld() != w || !m.isAlive() || by instanceof ServerPlayerEntity p && !fair(p)) continue;
			double d = Math.sqrt(m.squaredDistanceTo(at)), reach = loud * 1.5 * i.n.hearing();
			if (d > reach || i.seesPrey && by != i.prey) continue;
			i.aware = Math.min(100, i.aware + 10 + 45 * (1 - d / reach));
			i.last = i.around(at, d * 0.10);
			if (by instanceof ServerPlayerEntity && !i.seesPrey) i.prey = by;
			if (m.isFeeding() && d < 20) m.stopFeeding();
			if (i.state == State.PROWL) i.to(State.LISTEN);
		}
	}

	// ---------------------------------------------------------------- one moment

	void tick(ServerWorld w, boolean old) {
		since++;
		unseen = seesPrey ? 0 : unseen + 1;
		if (cooldown > 0) cooldown--;
		if (pause > 0) pause--;
		if (frozen > 0) frozen--;
		if (calls > 0) calls--;
		pain = Math.max(0, pain - 0.12F);
		if ((me.age + me.getId()) % 5 == 0) sense(w);
		if (prey != null && !valid(prey)) {
			prey = null;
			seesPrey = false;
			aware = Math.min(aware, 40);
		}
		boolean running = me.speedNow() > n.run() * 0.6;
		breath = MathHelper.clamp(breath + (running ? -1 / (n.stamina() * 20) : 1 / 260.0), 0, 1);
		if (breath <= 0) winded = true;
		else if (breath > 0.45) winded = false;
		if (old && state != State.LEAVE && state != State.WINDUP && state != State.STRIKE && !(state == State.CHARGE && seesPrey)) leave();
		if (!bold && aware > 30 && patience-- <= 0 && me.dangerous(prey)) bold = true; // it has seen enough
		if (watched()) return;
		if (me.over()) return; // busy up there
		climb();
		stand(w);
		if (since % 20 == 0) stuck();
		switch (state) {
			case ARRIVE -> arrive(w);
			case PROWL -> prowl(w);
			case LISTEN -> listen();
			case CHECK -> check(w);
			case STALK -> stalk(w);
			case SURROUND -> surround(w);
			case CHARGE -> charge(w);
			case WINDUP -> windup();
			case STRIKE -> strike(w);
			case STAGGER -> {
				if (since > 13) to(n.stubborn() || nerve > 0.8 && random().nextBoolean() ? State.CHARGE : State.RETREAT);
			}
			case RETREAT -> retreat(w);
			case SEARCH -> search(w);
			case LEAVE -> leaving(w);
		}
		if (state == State.CHARGE || state == State.SEARCH || state == State.CHECK) barrier(w);
	}

	/** Whether it has somewhere to be: one of many tonight. */
	public boolean sent() {
		return errand != null;
	}

	public void errand(Vec3d to) {
		errand = to;
		bold = true;
		hunches = 9;
	}

	/** It is over. */
	public void goHome() {
		errand = null;
		leave();
	}

	// ---------------------------------------------------------------- moving

	private boolean go(Vec3d at, float pace) {
		if (me.over()) return true;
		if (n.climbs() && at.y - me.getY() > 1.7 && Math.hypot(at.x - me.getX(), at.z - me.getZ()) < 4.5 + me.getWidth()) { // straight up
			if (up == null) climbed = 0;
			up = at;
			upwards = Math.max(0.12F, pace * 0.6F);
			me.getNavigation().stop();
			return true;
		}
		if (up != null) return true;
		return me.getNavigation().startMovingTo(at.x, at.y, at.z, pace);
	}

	private Vec3d up;
	private float upwards;
	private int climbed;

	/** Hand over hand, until it is there or there is nothing left to hold on to. */
	private void climb() {
		if (up == null) return;
		if (++climbed > 160 || up.y - me.getY() < 0.3 && me.isOnGround() || state == State.LEAVE || state == State.STAGGER || Math.hypot(up.x - me.getX(), up.z - me.getZ()) > 8) {
			up = null;
			return;
		}
		me.getMoveControl().moveTo(up.x, up.y, up.z, upwards);
	}

	boolean climbing() {
		return up != null;
	}

	/** Never moves while it is looked at, or only pretends that it was not moving. */
	private boolean watched() {
		if (!n.freezes() || state == State.ARRIVE || state == State.STRIKE || state == State.STAGGER || state == State.LEAVE || state == State.RETREAT) return false;
		for (ServerPlayerEntity p : ((ServerWorld) me.getEntityWorld()).getPlayers()) if (to(p) < 48 && Mc.isLookingAt(p, me, 0.72)) {
			frozen = 6;
			if (p == prey) last = Mc.pos(p);
		}
		if (frozen > 0) me.freeze();
		return frozen > 0;
	}

	private void stuck() {
		Vec3d now = Mc.pos(me);
		boolean trying = !me.getNavigation().isIdle();
		stuck = trying && now.squaredDistanceTo(was) < 0.4 && frozen == 0 ? stuck + 1 : 0;
		was = now;
		if (stuck >= 3) {
			stuck = 0;
			goal = null;
			if (n.low() && !me.low() && last != null) low(true);
			else me.getNavigation().stop();
		}
		if (me.isInsideWall()) Mc.standNear(me.getEntityWorld(), now, me.getHeight()).ifPresent(p -> me.refreshPositionAndAngles(p.x, p.y, p.z, me.getYaw(), 0));
	}

	private void low(boolean on) {
		if (me.low() == on) return;
		me.flag(WatcherEntity.LOW, on);
		lowFor = 0;
		me.getNavigation().stop();
	}

	private boolean roofed(Vec3d at) {
		return !me.getEntityWorld().isSkyVisible(BlockPos.ofFloored(at.x, at.y + 1, at.z));
	}

	/** Down on its hands where there is no room, and up again as soon as there is. */
	private void stand(ServerWorld w) {
		if (!me.low()) return;
		lowFor++;
		if (me.over()) return;
		if (lowFor > 50 && lowFor % 15 == 0 && !roofed(Mc.pos(me))) {
			Box tall = me.tallBox();
			if (w.isSpaceEmpty(me, tall)) low(false);
		}
	}

	/** A place to go that nobody can see from where they are. */
	private Vec3d cover(double min, double max, Vec3d from) {
		Vec3d best = null;
		double value = -1e9;
		for (int i = 0; i < 16; i++) {
			double a = random().nextDouble() * Math.PI * 2, r = min + random().nextDouble() * (max - min);
			var p = Mc.standNear(me.getEntityWorld(), new Vec3d(from.x + Math.cos(a) * r, me.getY(), from.z + Math.sin(a) * r), Math.min(2.4F, me.getHeight()));
			if (p.isEmpty() || Math.abs(p.get().y - me.getY()) > 8) continue;
			double v = -Math.sqrt(me.squaredDistanceTo(p.get())) * 0.6;
			if (prey instanceof ServerPlayerEntity s && Mc.clearLine(s, p.get().add(0, me.creature.height * 0.6, 0))) v -= 24;
			if (prey != null) v += Math.min(24, Math.sqrt(prey.squaredDistanceTo(p.get()))) * 0.3;
			if (v > value) {
				value = v;
				best = p.get();
			}
		}
		return best;
	}

	private boolean arrived(double near) {
		return goal != null && Math.hypot(goal.x - me.getX(), goal.z - me.getZ()) < near + me.getWidth() * 0.5 && Math.abs(goal.y - me.getY()) < 4;
	}

	// ---------------------------------------------------------------- what it does

	private void arrive(ServerWorld w) {
		if (since % 3 == 1 && since < 34) {
			BlockState s = w.getBlockState(me.getBlockPos().down());
			if (!s.isAir()) w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), me.getX(), me.getY() + 0.1, me.getZ(), 26, me.getWidth() * 0.5, 0.12, me.getWidth() * 0.5, 0.08);
			me.noise(s.getSoundGroup().getBreakSound().id().toString(), 1.6F, 0.6F, 34);
		}
		if (since == 24) me.noise(me.creature.sound, 1.2F, 0.85F, 60);
		if (since > 38) next();
	}

	/** What now? */
	private void next() {
		if (aware >= 60 && prey != null) decide();
		else if (aware >= 25 && last != null) to(State.CHECK);
		else to(State.PROWL);
	}

	private void decide() {
		double d = to(prey);
		if (!bold) to(State.STALK);
		else if (pack != null && pack.alive() > 1 && !pack.loose) to(State.SURROUND);
		else if (d < 11 || !(prey instanceof ServerPlayerEntity) || n.stubborn() || nerve < 0.999 && d < 18) attack();
		else to(State.STALK);
	}

	private void attack() {
		crept = 0;
		if (!me.dangerous(prey)) {
			leave();
			return;
		}
		to(State.CHARGE);
		if (calls == 0 && me.creature != Creature.THE_QUIET && me.creature != Creature.PALE_WITNESS) {
			calls = 220;
			me.noise(me.creature == Creature.THE_MOURNER ? "mourner_scream" : me.creature.sound, 1.5F, 1F, 80);
		}
	}

	private void prowl(ServerWorld w) {
		if (aware >= 60 && prey != null) {
			decide();
			return;
		}
		if (aware >= 25 && last != null) {
			to(State.LISTEN);
			return;
		}
		if (errand != null) {
			if (since % 15 == 1 && Math.hypot(errand.x - me.getX(), errand.z - me.getZ()) > 2.5 + me.getWidth()) go(errand, winded ? n.walk() * 1.6F : n.run() * 0.7F);
			last = errand;
			if (since % 4 == 0) barrier(w);
			return;
		}
		if (goal == null || arrived(2.5) || since % 160 == 159 || me.getNavigation().isIdle() && since % 30 == 0) {
			Vec3d scent = me.targetId() == null ? null : Tracks.follow(me.targetId(), Mc.pos(me), w.getTime());
			ServerPlayerEntity whom = me.targetId() == null ? null : w.getPlayerByUuid(me.targetId()) instanceof ServerPlayerEntity p && fair(p) ? p : null;
			if (scent != null && random().nextInt(4) > 0) goal = scent;
			else if (whom != null && to(whom) > 14) { // roughly the right way, never exactly
				Vec3d way = Mc.pos(whom).subtract(Mc.pos(me)).multiply(1, 0, 1).normalize();
				double a = (random().nextDouble() - 0.5) * 1.5, r = 9 + random().nextInt(9);
				goal = Mc.pos(me).add((way.x * Math.cos(a) - way.z * Math.sin(a)) * r, 0, (way.x * Math.sin(a) + way.z * Math.cos(a)) * r);
			} else goal = around(Mc.pos(me), 12);
			goal = Mc.standNear(w, goal, 2F).orElse(null);
			if (goal != null) go(goal, n.walk() * (random().nextInt(3) == 0 ? 1.7F : 1));
			if (random().nextInt(5) == 0) {
				me.getNavigation().stop();
				me.act(random().nextBoolean() ? WatcherEntity.SNIFF : WatcherEntity.LISTEN);
				pause = 40;
			}
		}
		if (random().nextInt(420) == 0 && me.creature != Creature.THE_QUIET && me.creature != Creature.PALE_WITNESS) me.noise(me.creature.sound, 0.9F, 0.8F, 70); // somewhere out there
	}

	private void listen() {
		if (last != null) me.getLookControl().lookAt(last.x, last.y + 1, last.z, 18, 20);
		if (last != null && since > 8) me.turn(last, n.turn() * 0.35F);
		if (aware >= 60 && prey != null && since > 14) decide();
		else if (since > 34 + me.getId() % 20) to(aware > 12 && last != null ? State.CHECK : State.PROWL);
	}

	private void check(ServerWorld w) {
		if (aware >= 60 && prey != null && seesPrey) {
			decide();
			return;
		}
		if (last == null) {
			to(State.PROWL);
			return;
		}
		goal = last;
		if (since < 20 * 40 && enters(w, last, n.walk() * 1.8F)) return;
		if (since % 12 == 1) go(last, n.walk() * (aware > 50 ? 2 : 1.3F));
		if (n.low() && since % 40 == 39 && roofed(last) && me.getNavigation().isIdle()) low(true);
		if (arrived(2) || since > 20 * 22) {
			searched = 0;
			to(State.SEARCH);
		}
	}

	/** Closer while you are not looking. When you do look it is standing still, or it is no longer there. */
	private void stalk(ServerWorld w) {
		if (prey == null || aware < 25) {
			to(last == null ? State.PROWL : State.SEARCH);
			return;
		}
		double d = to(prey);
		boolean looked = prey instanceof ServerPlayerEntity p && Mc.isLookingAt(p, me, 0.86);
		me.getLookControl().lookAt(prey, 24, 24);
		crept++;
		if (n.ceiling() && !looked && d > 4.5 && d < 20 && me.getEntityWorld().getTime() > hung && roofed(Mc.pos(me)) && roofed(Mc.pos(prey))) {
			boolean first = hung == 0;
			hung = me.getEntityWorld().getTime() + 300;
			if (first || random().nextInt(3) > 0) hang(w);
			if (me.over()) return;
		}
		// seen, and close enough to make it: no reason to hide any longer
		boolean spotted = looked && d < 26 && n.run() > 0.4F && searched == 12 && random().nextInt(3) == 0;
		if (bold && (d < 9 || d < 15 && !looked && seesPrey || spotted || crept > bears && d < 45)) {
			attack();
			return;
		}
		double keep = bold ? 0 : 20;
		if (looked && d < 60) {
			if (frozen == 0 && ++searched < 26) { // still, for as long as it dares
				me.getNavigation().stop();
				goal = null;
				return;
			}
			if (goal == null || arrived(1.5)) {
				goal = cover(5, 14, Mc.pos(me));
				if (goal != null) go(goal, n.run() * 0.75F);
			}
			return;
		}
		if (searched > 0) searched--;
		if (d < keep) {
			if (goal == null || arrived(2)) {
				goal = cover(6, 16, Mc.pos(me).add(Mc.pos(me).subtract(Mc.pos(prey)).normalize().multiply(8)));
				if (goal != null) go(goal, n.walk() * 1.6F);
			}
			if (d < 6 && me.dangerous(prey)) bold = true; // too close
			return;
		}
		goal = null;
		if (d > keep + 6) {
			if (since % 10 == 1) go(seesPrey || last == null ? Mc.pos(prey) : last, n.walk() * (d > 34 ? 1.9F : 1.25F));
		} else me.getNavigation().stop();
		if (!seesPrey && unseen > 120 && last != null && Math.sqrt(me.squaredDistanceTo(last)) < 4) to(State.SEARCH);
		if (n.ceiling() && roofed(Mc.pos(me)) && me.age % 30 == 0) hang(w);
	}

	/** Up to where nobody looks. */
	private void hang(ServerWorld w) {
		if (me.over()) return;
		BlockPos at = me.getBlockPos();
		for (int i = 2; i < 8; i++) if (!w.getBlockState(at.up(i)).getCollisionShape(w, at.up(i)).isEmpty()) {
			if (i >= 3 && w.getBlockState(at.up(i)).isSideSolidFullSquare(w, at.up(i), Direction.DOWN)) {
				low(true);
				me.flag(WatcherEntity.OVER, true);
				me.setNoGravity(true);
				overFor = 0;
				held = false;
				me.getNavigation().stop();
				me.noise("crawl", 0.6F, 1F, 18);
			}
			return;
		}
	}

	private int overFor;
	private boolean held;

	private void letGo() {
		me.flag(WatcherEntity.OVER, false);
		me.setNoGravity(false);
	}

	/** Along the ceiling, and then no longer. */
	void crawlOver(ServerWorld w) {
		Vec3d to = prey != null && seesPrey ? Mc.pos(prey) : last;
		BlockPos above = BlockPos.ofFloored(me.getX(), me.getY() + me.getHeight() + 0.3, me.getZ());
		boolean holds = !w.getBlockState(above).getCollisionShape(w, above).isEmpty();
		held |= holds;
		if (to == null || state == State.LEAVE || state == State.STAGGER || ++overFor > 400 || !holds && (held || overFor > 45)) {
			letGo();
			return;
		}
		Vec3d way = to.subtract(Mc.pos(me)).multiply(1, 0, 1);
		if (way.length() < 1.3) {
			letGo();
			if (prey != null && bold) {
				attack();
				me.noise(me.creature.sound, 1.3F, 1.1F, 40);
			}
			return;
		}
		Vec3d v = way.normalize().multiply(frozen > 0 ? 0 : 0.11);
		if (!held) v = Vec3d.ZERO; // up first
		me.setVelocity(v.x, holds ? 0.03 : 0.24, v.z);
		me.turn(to, 9);
	}

	/** Each of them takes a side before any of them moves. */
	private void surround(ServerWorld w) {
		if (pack == null || prey == null || pack.loose || since > 20 * 20) {
			if (pack != null) pack.loose = true;
			if (prey != null) attack();
			else to(State.SEARCH);
			return;
		}
		pack.onto(prey, last);
		me.getLookControl().lookAt(prey, 24, 24);
		boolean driver = pack.role(me) == 0;
		me.flag(WatcherEntity.CROUCH, !driver);
		if (since % 14 == 1) {
			Vec3d p = pack.way(me, prey);
			goal = Mc.standNear(w, p, 2F).orElse(p);
			go(goal, driver ? n.walk() * 1.3F : n.run() * 0.75F);
		}
		if (driver && arrived(4) && since % 90 == 30) {
			me.act(WatcherEntity.CALL);
			me.noise(me.creature.sound, 1.6F, 0.9F, 90);
			pack.answer(me);
		}
		if (to(prey) < 6 || pack.ready()) {
			pack.loose = true;
			attack();
		}
	}

	private void charge(ServerWorld w) {
		if (prey == null) {
			to(last == null ? State.PROWL : State.SEARCH);
			return;
		}
		double d = to(prey), reach = n.reach() + prey.getWidth() * 0.5;
		me.getLookControl().lookAt(prey, 30, 30);
		if (me.special(w, prey, d, seesPrey)) return;
		boolean turn = pack == null || pack.may(me);
		if (d < reach + 0.7 + me.speedNow() * 2 && Math.abs(prey.getY() - me.getY()) < me.getHeight() + 0.8 && cooldown == 0 && turn && seesPrey) {
			float off = Math.abs(MathHelper.wrapDegrees(Mc.yawTo(Mc.pos(me), Mc.pos(prey)) - me.getYaw()));
			if (off > 42) { // round to you first
				me.getNavigation().stop();
				me.turn(Mc.pos(prey), n.turn() * 1.3F);
				return;
			}
			if (pack != null) pack.strikes(me);
			to(State.WINDUP);
			return;
		}
		if (!turn && d < 8) { // not its turn: round and round, just out of reach
			if (since % 12 == 0) {
				double a = Math.atan2(me.getZ() - prey.getZ(), me.getX() - prey.getX()) + (me.getId() % 2 == 0 ? 0.9 : -0.9);
				go(new Vec3d(prey.getX() + Math.cos(a) * 5.5, prey.getY(), prey.getZ() + Math.sin(a) * 5.5), n.run() * 0.55F);
			}
			return;
		}
		if (d < reach * 0.8 && cooldown > 0) me.getNavigation().stop();
		else if (since % (d < 12 ? 4 : 9) == 0) {
			Vec3d at = Mc.pos(prey);
			if (seesPrey && d > 7) { // where you are going to be
				Step s = STEPS.get(prey.getUuid());
				if (s != null && s.speed > 0.1) at = at.add(Mc.pos(prey).subtract(s.at).multiply(1, 0, 1).multiply(Math.min(2.5, d / 6)));
			}
			go(seesPrey || last == null ? at : last, winded ? n.run() * 0.55F : n.run());
			Path p = me.getNavigation().getCurrentPath();
			blocked = p == null || !p.reachesTarget() && Math.sqrt(prey.squaredDistanceTo(p.getEnd().getPos())) > 3.5 ? blocked + 1 : 0;
		}
		if ((blocked > 3 || barrier != null || entrance != null && since % 200 > 20) && enters(w, Mc.pos(prey), n.run() * 0.8F)) return;
		if (blocked > 8) {
			blocked = 0;
			if (n.low() && !me.low() && (roofed(Mc.pos(prey)) || roofed(Mc.pos(me)))) low(true);
			else if (++searched > 5 && !n.stubborn()) { // it cannot get at you. It has time
				searched = 0;
				to(State.RETREAT);
				return;
			}
		}
		if (n.leaps() && me.isOnGround() && seesPrey && d > 3.8 && d < 8 && cooldown == 0 && !winded && random().nextInt(14) == 0) {
			Vec3d j = Mc.pos(prey).subtract(Mc.pos(me)).multiply(1, 0, 1).normalize().multiply(0.55 + d * 0.05);
			me.setVelocity(j.x, 0.40, j.z);
			me.velocityDirty = true;
			me.act(WatcherEntity.WINDUP);
			me.noise(me.creature.sound, 1.1F, 1.15F, 32);
		}
		if (!seesPrey && unseen > 50 && (last == null || Math.sqrt(me.squaredDistanceTo(last)) < 2.5 + me.getWidth() || unseen > 20 * 14)) {
			searched = 0;
			to(State.SEARCH);
		}
	}

	private void windup() {
		if (prey != null) {
			me.turn(Mc.pos(prey), n.turn());
			me.getLookControl().lookAt(prey, 30, 30);
		}
		if (since == 1 && random().nextInt(3) == 0) me.noise("breath", 1F, 0.8F, 20);
		if (since >= n.windup()) {
			struck = false;
			to(State.STRIKE);
			if (prey != null && me.isOnGround()) {
				Vec3d v = Mc.pos(prey).subtract(Mc.pos(me)).multiply(1, 0, 1);
				double d = v.length();
				if (d > 0.4) me.setVelocity(v.normalize().multiply(Math.min(0.52, d * 0.16)).add(0, me.getVelocity().y, 0));
				me.velocityDirty = true;
			}
		}
	}

	/** Whoever has stepped aside by now is not hit. */
	private void strike(ServerWorld w) {
		if (since >= 2 && since <= 5 && !struck && prey != null && to(prey) < n.reach() + prey.getWidth() * 0.5 + 0.35 && Math.abs(prey.getY() - me.getY()) < me.getHeight() + 0.6 && Math.abs(MathHelper.wrapDegrees(Mc.yawTo(Mc.pos(me), Mc.pos(prey)) - me.getYaw())) < 62) {
			struck = true;
			LivingEntity whom = prey;
			if (me.hit(w, whom)) {
				hits++;
				if (!whom.isAlive() || whom instanceof ServerPlayerEntity p && com.doctornowhere.event.Finishers.isFinishing(p)) com.doctornowhere.war.Legends.took(me, whom instanceof ServerPlayerEntity);
			}
		}
		if (since == 3 && !struck) me.noise("minecraft:entity.player.attack.sweep", 0.9F, 0.55F, 18);
		if (since < 11) return;
		cooldown = 13 + random().nextInt(12);
		if (pack != null) pack.struck(me);
		if (!struck && random().nextInt(3) == 0) cooldown += 8; // off balance
		if (struck && !n.stubborn() && n.run() > 0.4F && random().nextInt(3) == 0) {
			pause = 40;
			to(State.RETREAT);
		} else to(State.CHARGE);
	}

	/** Away, out of sight, and then back from somewhere else. */
	private void retreat(ServerWorld w) {
		if (goal == null) {
			Vec3d away = prey == null ? Mc.pos(me) : Mc.pos(me).add(Mc.pos(me).subtract(Mc.pos(prey)).multiply(1, 0, 1).normalize().multiply(12));
			goal = cover(3, 13, away);
			if (goal == null) goal = away;
			go(goal, winded ? n.run() * 0.6F : n.run());
		}
		if (since % 25 == 24 && !arrived(2)) go(goal, n.run() * 0.8F);
		if (arrived(2) || since > 130) {
			if (prey != null) me.getLookControl().lookAt(prey, 20, 20);
			if (nerve < 0.3 && !n.stubborn()) {
				leave();
				return;
			}
			if (since > 90 + (me.getId() * 7 & 127)) {
				if (prey != null && aware > 40) to(bold && to(prey) < 14 ? State.CHARGE : State.STALK);
				else to(State.SEARCH);
			}
		}
	}

	/** Where did you go? The marks on the ground, the corners, the windows. */
	private void search(ServerWorld w) {
		if (aware >= 60 && prey != null && seesPrey) {
			decide();
			return;
		}
		if (pause > 0) return;
		if (since > 60 && since < 20 * 25 && (me.getId() + searched) % 3 > 0 && enters(w, last, n.walk() * 1.6F)) return;
		if (goal == null || arrived(1.8) || me.getNavigation().isIdle() && since % 40 == 39) {
			if (goal != null && random().nextInt(3) > 0) {
				me.act(random().nextBoolean() ? WatcherEntity.SNIFF : WatcherEntity.LISTEN);
				me.getNavigation().stop();
				pause = 34;
				if (random().nextInt(3) == 0) me.noise("breath", 1.1F, 0.75F, 16);
			}
			Vec3d from = last == null ? Mc.pos(me) : last;
			Vec3d scent = prey == null ? null : Tracks.follow(prey.getUuid(), Mc.pos(me), w.getTime());
			BlockPos pane = searched % 3 == 1 ? window(w, from) : null;
			if (pane != null) goal = Vec3d.ofBottomCenter(pane);
			else if (scent != null && random().nextInt(3) > 0 && Math.sqrt(me.squaredDistanceTo(scent)) > 2) goal = scent;
			else goal = Mc.standNear(w, around(from, 4 + searched * 2), me.low() ? 1F : 2F).orElse(null);
			if (goal != null) {
				if (n.low() && !me.low() && roofed(goal) && !roofed(Mc.pos(me))) low(true);
				go(goal, n.walk() * 1.5F);
			}
			searched++;
		}
		if (n.ceiling() && roofed(Mc.pos(me)) && me.age % 50 == 0 && random().nextInt(3) == 0) hang(w);
		if (searched > 7 || since > 20 * 40) {
			searched = 0;
			ServerPlayerEntity whom = me.targetId() == null ? null : w.getPlayerByUuid(me.targetId()) instanceof ServerPlayerEntity p && fair(p) ? p : null;
			if (hunches-- > 0 && whom != null && bold && to(whom) < 90) {
				prey = whom;
				last = around(Mc.pos(whom), 12);
				aware = 45;
				to(State.CHECK);
			} else leave();
		}
	}

	/** The outside of a window somebody could be behind. */
	private BlockPos window(ServerWorld w, Vec3d near) {
		BlockPos c = BlockPos.ofFloored(near);
		for (int i = 0; i < 60; i++) {
			BlockPos b = c.add(random().nextInt(19) - 9, random().nextInt(4), random().nextInt(19) - 9);
			if (!Homes.isGlass(w.getBlockState(b))) continue;
			for (Direction d : Direction.Type.HORIZONTAL) for (int down = 0; down < 3; down++) {
				BlockPos o = b.offset(d).down(down);
				if (w.isSkyVisible(o.up()) && Mc.canStand(w, o, 1.9F)) return o;
			}
		}
		return null;
	}

	void leave() {
		if (state == State.LEAVE) return;
		if (errand != null && nerve > 0) { // not before it is over
			to(State.PROWL);
			aware = Math.min(aware, 20);
			return;
		}
		if (me.over()) letGo();
		to(State.LEAVE);
		if (pack != null) pack.leaves(me);
	}

	public boolean leavingNow() {
		return state == State.LEAVE;
	}

	private void leaving(ServerWorld w) {
		ServerPlayerEntity near = null;
		boolean seen = false;
		for (ServerPlayerEntity p : w.getPlayers()) {
			if (p.isSpectator()) continue;
			if (near == null || to(p) < to(near)) near = p;
			if (since % 5 == 0 && to(p) < 110 && Mc.isLookingAt(p, me, 0.35)) seen = true;
		}
		double d = near == null ? 1000 : to(near);
		if (since % 5 == 0 && !seen && (d > 22 || since > 20 * 12 && d > 10)) {
			me.discard();
			return;
		}
		if (n.digs() && d > 7 && since > 30 && me.isOnGround() && soft(w, me.getBlockPos().down()) || me.busyWith() == WatcherEntity.BURROW) {
			if (me.busyWith() != WatcherEntity.BURROW) {
				me.act(WatcherEntity.BURROW);
				pause = 31;
			}
			me.getNavigation().stop();
			if (pause % 3 == 0) {
				BlockState s = w.getBlockState(me.getBlockPos().down());
				w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), me.getX(), me.getY() + 0.1, me.getZ(), 22, me.getWidth() * 0.5, 0.1, me.getWidth() * 0.5, 0.06);
				me.noise(s.getSoundGroup().getBreakSound().id().toString(), 1.4F, 0.6F, 30);
			}
			if (pause <= 1) me.discard();
			return;
		}
		if (goal == null || arrived(3) || since % 60 == 0) {
			Vec3d away = near == null ? new Vec3d(1, 0, 0) : Mc.pos(me).subtract(Mc.pos(near)).multiply(1, 0, 1).normalize();
			for (int i = 0; i < 6 && (goal == null || arrived(3) || i == 0); i++) {
				double a = (random().nextDouble() - 0.5) * (0.8 + i * 0.5), r = 16 + random().nextInt(12);
				Vec3d p = Mc.pos(me).add((away.x * Math.cos(a) - away.z * Math.sin(a)) * r, 0, (away.x * Math.sin(a) + away.z * Math.cos(a)) * r);
				goal = Mc.standNear(w, p, 2F).orElse(null);
			}
		}
		if (goal != null && since % 10 == 1) go(goal, nerve < 0.5 && !winded ? n.run() * 0.85F : n.walk() * 1.8F);
		if (since > 20 * 50) me.vanish(); // walled in somewhere
	}

	static boolean soft(ServerWorld w, BlockPos b) {
		BlockState s = w.getBlockState(b);
		return s.isIn(BlockTags.DIRT) || s.isIn(BlockTags.SAND) || s.isIn(BlockTags.SHOVEL_MINEABLE);
	}

	// ---------------------------------------------------------------- what is in the way

	/** The nearest way into the house somebody has gone into: a door, or a window if it fits through one. */
	private BlockPos entrance(ServerWorld w, Vec3d inside) {
		if (w.getTime() - asked < 60) return entrance;
		asked = w.getTime();
		entrance = null;
		double best = 1e9;
		boolean may = DnConfig.get().war.blockDamage;
		for (BlockPos b : BlockPos.iterate(BlockPos.ofFloored(inside).add(-9, -2, -9), BlockPos.ofFloored(inside).add(9, 3, 9))) {
			BlockState s = w.getBlockState(b);
			boolean door = s.getBlock() instanceof DoorBlock && s.isIn(BlockTags.WOODEN_DOORS) && s.get(Properties.DOUBLE_BLOCK_HALF) == net.minecraft.block.enums.DoubleBlockHalf.LOWER;
			if (!door && !(may && n.low() && Homes.isGlass(s))) continue;
			boolean out = false;
			for (Direction d : Direction.Type.HORIZONTAL) out |= w.isSkyVisible(b.offset(d, 2)) || w.isSkyVisible(b.offset(d));
			double v = Math.sqrt(me.squaredDistanceTo(Vec3d.ofCenter(b))) + (door ? 0 : 5);
			if (out && v < best) {
				best = v;
				entrance = b.toImmutable();
			}
		}
		return entrance;
	}

	/** Goes for the door of a house somebody is hiding in. @return whether it is busy with that */
	private boolean enters(ServerWorld w, Vec3d inside, float pace) {
		if (barrier != null) return true;
		if (inside == null || me.over() || roofed(Mc.pos(me)) || !roofed(inside) || Math.sqrt(me.squaredDistanceTo(inside)) > 30) return false;
		BlockPos b = entrance(w, inside);
		if (b == null) return false;
		BlockState s = w.getBlockState(b);
		boolean door = s.getBlock() instanceof DoorBlock;
		if (door ? s.get(Properties.OPEN) : !Homes.isGlass(s)) { // open: through it
			if (n.low() && me.getHeight() > 1.9F) low(true);
			if (since % 8 == 0) go(inside, pace);
			return true;
		}
		Vec3d at = Vec3d.ofBottomCenter(b);
		if (Math.hypot(at.x - me.getX(), at.z - me.getZ()) < 1.6 + me.getWidth() * 0.5 && Math.abs(at.y - me.getY()) < 2.5) barrier = b;
		else if (since % 10 == 0) go(at, pace);
		return true;
	}

	/** Doors do not open for it. It knocks, and after a while there is no door any more. */
	private void barrier(ServerWorld w) {
		if (me.age % 4 != 0 || last == null) return;
		if (barrier != null) {
			BlockState s = w.getBlockState(barrier);
			boolean door = s.getBlock() instanceof DoorBlock && !s.get(Properties.OPEN), glass = Homes.isGlass(s);
			if (!door && !glass || Math.sqrt(me.squaredDistanceTo(Vec3d.ofCenter(barrier))) > 3.2 + me.getWidth() * 0.5) {
				barrier = null;
				blows = 0;
				if (me.busyWith() == WatcherEntity.POUND) me.act(WatcherEntity.NONE);
				return;
			}
			if (frozen > 0) return;
			me.getNavigation().stop();
			me.turn(Vec3d.ofCenter(barrier), 20);
			if (me.busyWith() != WatcherEntity.POUND) me.act(WatcherEntity.POUND);
			if (me.age % 16 != 0) return;
			blows++;
			Vec3d at = Vec3d.ofCenter(barrier);
			me.noise(glass ? "glass_tap" : "knock", 1.6F, 0.75F, 40);
			w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), at.x, at.y, at.z, 14, 0.25, 0.4, 0.25, 0.05);
			int needs = glass ? 2 : n.heavy() ? 2 : 12;
			if (blows < needs) return;
			blows = 0;
			boolean may = DnConfig.get().war.blockDamage;
			if (may) w.breakBlock(barrier, false, me);
			else if (door) w.setBlockState(barrier, s.with(Properties.OPEN, true));
			if (glass && n.low()) low(true);
			barrier = null;
			me.act(WatcherEntity.NONE);
			return;
		}
		if (!me.horizontalCollision && !me.getNavigation().isIdle()) return;
		Vec3d way = last.subtract(Mc.pos(me)).multiply(1, 0, 1).normalize();
		boolean may = DnConfig.get().war.blockDamage;
		for (double r = 0.6; r < 1.9 + me.getWidth() * 0.5; r += 0.6) for (int y = 0; y < 3; y++) {
			BlockPos b = BlockPos.ofFloored(me.getX() + way.x * r, me.getY() + y + 0.2, me.getZ() + way.z * r);
			BlockState s = w.getBlockState(b);
			if (s.getBlock() instanceof DoorBlock && !s.get(Properties.OPEN) && s.isIn(BlockTags.WOODEN_DOORS) || may && Homes.isGlass(s) && (seesPrey || aware > 50) && (n.low() || me.getHeight() < 2)) {
				barrier = b;
				return;
			}
		}
	}

	// ---------------------------------------------------------------- what is done to it

	void hurt(LivingEntity by, float amount) {
		aware = 100;
		if (me.isFeeding()) me.stopFeeding();
		if (valid(by) && (prey == null || !seesPrey || by instanceof ServerPlayerEntity || random().nextInt(3) == 0)) {
			prey = by;
			last = Mc.pos(by);
		}
		boolean first = !bold;
		bold = true;
		if (me.over()) letGo();
		pain += amount;
		if (pack != null) pack.loose = true;
		float all = me.getMaxHealth();
		if (pain > all * 0.16F || amount > all * 0.12F) {
			pain = 0;
			nerve -= 0.14 + 0.25 * (1 - me.getHealth() / all);
			if (state != State.STAGGER && state != State.LEAVE) {
				to(State.STAGGER);
				me.noise(me.creature.sound, 1.3F, 1.2F, 60);
			}
		} else if (state == State.PROWL || state == State.LISTEN || state == State.CHECK || state == State.SEARCH || state == State.STALK || first && state != State.LEAVE) {
			if (me.dangerous(prey)) attack();
			else leave();
		}
	}

	void lost(WatcherEntity other) {
		nerve -= n.stubborn() ? 0 : 0.35;
		if (state == State.CHARGE && !n.stubborn()) to(State.RETREAT);
	}

	/** It has had what it came for. */
	void fed() {
		prey = null;
		aware = 0;
		leave();
	}
}
