package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;

/** All five creatures. The {@link Creature} decides how it behaves; the {@link Mode} is what the director asked it to do. */
public class WatcherEntity extends PathAwareEntity {
	/** WATCH: signature behaviour. GLIMPSE: gone almost at once. STALK: closes in while unseen. HUNT: attacks. PEER: at a window. RUSH: charges, but only to frighten. */
	public enum Mode { WATCH, GLIMPSE, STALK, HUNT, PEER, RUSH }

	public static final int VANISH_TICKS = 14;
	private static final TrackedData<Boolean> VANISHING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> SPEAKING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> HUNTING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	private static final TrackedData<Boolean> PEERING = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	/** What its body is busy with. The model reads these numbers. */
	public static final int NONE = 0, WINDUP = 1, STRIKE = 2, STAGGER = 3, LISTEN = 4, SNIFF = 5, FEED = 6, EMERGE = 7, BURROW = 8, DEAD = 9, CALL = 10, POUND = 11;
	/** How it carries itself. */
	public static final int LOW = 1, CLIMB = 2, OVER = 4, CROUCH = 8, REAL = 16;
	/** act, how, a count that goes up with every act, and what kind of land it comes from */
	private static final TrackedData<Integer> BODY = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<String> NAMED = DataTracker.registerData(WatcherEntity.class, TrackedDataHandlerRegistry.STRING);

	/** Null for those that exist for one person only, or for the length of a scene. */
	private Instinct instinct;
	/** Client only: how it was moving a moment ago. */
	public Object motion;
	private int corpse;

	public final Creature creature;
	private Mode mode = Mode.WATCH;
	private UUID targetId;
	private UUID onlyVisibleTo;
	/** Everybody can see it except this one person. */
	private UUID hiddenFrom;
	private int life = 20 * 90;
	private int vanishTimer = -1;
	private int stared;
	private int attackCooldown;
	private int hits;
	private int speakTimer;
	private int speakCooldown;
	private int screamTimer = 60;
	private boolean held;
	private net.minecraft.util.math.BlockPos glass;
	private net.minecraft.util.math.Direction side;
	private int moreWindows;
	private int patience;
	private boolean startled;

	// Client only: 0 = invisible, 1 = solid.
	private float fade;
	private float lastFade;

	public WatcherEntity(EntityType<? extends WatcherEntity> type, World world, Creature creature) {
		super(type, world);
		this.creature = creature;
		moveControl = new BeastMoves(this);
		if (Nature.of(creature).climbs()) navigation = new net.minecraft.entity.ai.pathing.SpiderNavigation(this, world);
		navigation.getNodeMaker().setCanOpenDoors(true);
		navigation.getNodeMaker().setCanEnterOpenDoors(true);
		navigation.setCanSwim(true);
	}

	// ---------------------------------------------------------------- the ones that are really there

	/** From now on it lives by what it sees, hears and smells. */
	public WatcherEntity awaken() {
		if (instinct != null) return this;
		instinct = new Instinct(this, mode == Mode.HUNT || mode == Mode.STALK);
		flag(REAL, true);
		var step = getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.STEP_HEIGHT);
		if (step != null) step.setBaseValue(creature == Creature.SKYBOUND ? 3 : creature.height > 2.4F ? 1.6 : 1.1);
		return this;
	}

	/** Comes out of the ground if somebody would otherwise see it appear, and knows roughly where to go. */
	public void arrives(ServerPlayerEntity target) {
		if (instinct == null) return;
		life = Math.max(life, 20 * (mode == Mode.WATCH ? 90 : 240));
		ServerWorld w = (ServerWorld) getEntityWorld();
		land(com.doctornowhere.war.Legends.land(w, getBlockPos()));
		instinct.n = Nature.of(creature, land());
		if (land() == 1 || land() == 4) {
			var max = getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.MAX_HEALTH);
			if (max != null) max.setBaseValue(creature.health() * (land() == 1 ? 1.2 : 0.85));
			setHealth(getMaxHealth());
		}
		if (mode == Mode.HUNT) instinct.onto(target, 45, distanceTo(target) < 12 ? 0 : 9);
		else if (mode == Mode.STALK) instinct.onto(target, 30, 14);
		if (distanceTo(target) < 9 && mode == Mode.HUNT) instinct.onto(target, 100, 0);
		if (instinct.n.digs() && Instinct.soft(w, getBlockPos().down()) && Mc.watched(w, Mc.pos(this).add(0, 1, 0))) instinct.to(Instinct.State.ARRIVE);
	}

	/** Part of a scene: it does as it is told and is gone when the scene is over. */
	public WatcherEntity staged() {
		instinct = null;
		flag(REAL, false);
		return this;
	}

	/** People and soldiers it has killed since it came. */
	public int taken;

	Nature nature() {
		return instinct != null ? instinct.n : Nature.of(creature);
	}

	/** Out of the ground, whoever is watching. */
	public void rises() {
		if (instinct != null) instinct.to(Instinct.State.ARRIVE);
	}

	public Instinct instinct() {
		return instinct;
	}

	public boolean real() {
		return flagged(REAL);
	}

	private int body() {
		return dataTracker.get(BODY);
	}

	private boolean flagged(int what) {
		return (body() >> 8 & what) != 0;
	}

	void flag(int what, boolean on) {
		int b = body(), f = on ? b | what << 8 : b & ~(what << 8);
		if (f != b) dataTracker.set(BODY, f);
	}

	public void act(int what) {
		int b = body();
		if (what == NONE && (b & 255) == NONE) return;
		dataTracker.set(BODY, b & 0x0F00FF00 | what | ((b >> 16) + 1 & 255) << 16);
	}

	public int busyWith() {
		return body() & 255;
	}

	/** Changes whenever it starts something new. */
	public int beat() {
		return body() >> 16 & 255;
	}

	/** What kind of land it comes from: 0 nowhere in particular, 1 snow, 2 swamp, 3 forest, 4 desert. */
	public int land() {
		return body() >> 24 & 15;
	}

	public void land(int kind) {
		dataTracker.set(BODY, body() & 0xF0FFFFFF | kind << 24);
	}

	public boolean low() {
		return flagged(LOW);
	}

	public boolean over() {
		return flagged(OVER);
	}

	public boolean crouching() {
		return flagged(CROUCH);
	}

	public boolean clinging() {
		return flagged(CLIMB);
	}

	/** What people call it, if it has been around for long enough to be called anything. */
	public String named() {
		return dataTracker.get(NAMED);
	}

	public void named(String name) {
		dataTracker.set(NAMED, name);
	}

	void hunting(boolean yes) {
		dataTracker.set(HUNTING, yes);
	}

	float speedNow() {
		return moveControl instanceof BeastMoves b ? b.going : 0;
	}

	void freeze() {
		getNavigation().stop();
		if (moveControl instanceof BeastMoves b) b.going = 0;
		setMovementSpeed(0);
		if (over()) setVelocity(Vec3d.ZERO);
		else if (isOnGround()) setVelocity(0, getVelocity().y, 0);
	}

	void turn(Vec3d to, float degrees) {
		float diff = MathHelper.wrapDegrees(Mc.yawTo(Mc.pos(this), to) - getYaw()), y = getYaw() + MathHelper.clamp(diff, -degrees, degrees);
		setYaw(y);
		setBodyYaw(y);
	}

	/** Whether it would lay a hand on this one at all. */
	boolean dangerous(LivingEntity e) {
		return !(e instanceof ServerPlayerEntity p) || aggression(p) > 0;
	}

	/** Heard by everybody who is close enough. */
	public void noise(String id, float volume, float pitch, double reach) {
		if (!(getEntityWorld() instanceof ServerWorld w)) return;
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(this) < reach * reach && canBeSpectated(p)) Net.sound(p, id, getEyePos(), volume, pitch);
	}

	private static net.minecraft.entity.EntityDimensions flat(Creature c) {
		return net.minecraft.entity.EntityDimensions.changing(Math.min(0.9F, c.width), 0.95F).withEyeHeight(0.7F);
	}

	@Override
	protected net.minecraft.entity.EntityDimensions getBaseDimensions(net.minecraft.entity.EntityPose pose) {
		if (creature == null || dataTracker == null || !low() && !isDead()) return super.getBaseDimensions(pose);
		return isDead() ? net.minecraft.entity.EntityDimensions.changing(Math.max(0.9F, creature.width), Math.min(0.8F, creature.height * 0.5F)) : flat(creature);
	}

	net.minecraft.util.math.Box tallBox() {
		return super.getBaseDimensions(net.minecraft.entity.EntityPose.STANDING).scaled(getScale()).getBoxAt(getX(), getY(), getZ()).contract(0.05);
	}

	@Override
	public void onTrackedDataSet(TrackedData<?> data) {
		super.onTrackedDataSet(data);
		if (BODY.equals(data)) calculateDimensions();
	}

	@Override
	public boolean isClimbing() {
		return real() ? clinging() && !over() : super.isClimbing();
	}

	@Override
	protected void playStepSound(net.minecraft.util.math.BlockPos pos, net.minecraft.block.BlockState state) {
		if (instinct == null || creature == Creature.THE_QUIET || over()) return;
		boolean soft = crouching();
		float heavy = Math.min(1.6F, 0.35F + creature.width * creature.height * 0.16F);
		noise(state.getSoundGroup().getStepSound().id().toString(), (soft ? 0.25F : 0.7F) + heavy * 0.35F, 1.05F - heavy * 0.35F, soft ? 9 : 14 + heavy * 14);
		if (creature == Creature.SKYBOUND) noise("thud", 1.1F, 0.55F, 90);
	}

	/** The body stays where it fell for a while. */
	@Override
	protected void updatePostDeath() {
		if (!real()) {
			super.updatePostDeath();
			return;
		}
		if (!(getEntityWorld() instanceof ServerWorld w)) return;
		corpse++;
		if (corpse == 1) {
			act(DEAD);
			setNoGravity(false);
			calculateDimensions();
		}
		if (corpse == 12) noise("thud", 1.2F, creature.width > 1.2F ? 0.6F : 0.8F, 32);
		if (corpse < 100 && corpse % 9 == 0) com.doctornowhere.event.Gore.burst(w, this, 8);
		int stay = 20 * DnConfig.get().monsters.bodiesStay;
		if (corpse > stay && (corpse > stay * 2 || w.getClosestPlayer(this, 40) == null)) discard();
	}

	/** What it can do besides running and hitting. @return whether that is all it does for now */
	boolean special(ServerWorld w, LivingEntity prey, double distance, boolean seen) {
		if (!(prey instanceof ServerPlayerEntity p)) return false;
		if (creature == Creature.THE_QUIET) hush(p, distance);
		if ((creature == Creature.THE_MAW || creature == Creature.THE_KENNEL) && age % 9 == 0) com.doctornowhere.event.Gore.track(w, p, getBlockPos());
		if (creature == Creature.THE_CHOIR) scream(w, p, distance);
		if (creature == Creature.THE_STITCHER) return thread(w, p, distance);
		if (creature == Creature.THE_USHER) {
			usher(w, p, distance);
			return true;
		}
		return false;
	}

	/** The blow lands. */
	boolean hit(ServerWorld world, LivingEntity prey) {
		if (prey instanceof ServerPlayerEntity p) {
			if (!wound(world, p, creature == Creature.THE_WIDOW_MACHINE || creature == Creature.SKYBOUND ? 8 : creature == Creature.THE_TENANT ? 6 : creature == Creature.THE_KENNEL || creature == Creature.THE_CHOIR || creature == Creature.THE_STITCHER ? 5 : 4)) return false;
			if (creature == Creature.THE_TENANT) p.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 50, 0, false, false));
			if (land() == 2) p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 0, false, false)); // mud, and what is in it
			hits++;
			return true;
		}
		boolean done = com.doctornowhere.war.Ballistics.maul(world, prey, this, 26);
		if (done) {
			noise("gore", 1F, 0.9F + random.nextFloat() * 0.2F, 30);
			prey.takeKnockback(0.7, getX() - prey.getX(), getZ() - prey.getZ());
			com.doctornowhere.event.Gore.burst(world, prey, 40);
		}
		return done;
	}

	/** Busy eating, unless somebody disturbs it. */
	public void meal(int ticks) {
		feeding = ticks;
		meal = true;
		getNavigation().stop();
		act(FEED);
	}

	private boolean meal;

	void stopFeeding() {
		if (!meal) return;
		meal = false;
		feeding = 0;
		act(NONE);
	}

	/** Everything a real one does in a tick. */
	private void live(ServerWorld world) {
		flag(CLIMB, !over() && horizontalCollision && Nature.of(creature).climbs() && (instinct.climbing() || !getNavigation().isIdle()));
		if (feeding > 0) {
			feeding--;
			getNavigation().stop();
			if (!meal) { // somebody is in its hands
				if (feeding == 0) {
					act(NONE);
					instinct.fed();
				}
				return;
			}
			if (age % 26 == 0) noise("crunch", 0.8F, 0.85F + random.nextFloat() * 0.2F, 26);
			if (feeding == 0) {
				stopFeeding();
				instinct.leave();
			}
			instinct.tick(world, false);
			if (feeding > 0) getNavigation().stop();
			return;
		}
		if (!DnConfig.get().creature(creature).enabled) {
			vanish();
			return;
		}
		if (life > 0) life--;
		if (isTouchingWater() && getFluidHeight(net.minecraft.registry.tag.FluidTags.WATER) > Math.max(0.5, getHeight() * 0.45)) getJumpControl().setActive();
		if (speakCooldown > 0) speakCooldown--;
		if (speakTimer > 0 && --speakTimer == 0) dataTracker.set(SPEAKING, false);
		if (held) return;
		if (over()) instinct.crawlOver(world);
		ServerPlayerEntity target = target(world);
		if (target != null) {
			double distance = distanceTo(target);
			boolean seen = Mc.isLookingAt(target, this, 0.80);
			stared = seen ? stared + 1 : Math.max(0, stared - 2);
			if (seen && !startled && distance < 26) {
				startled = true; // the first time you notice it
				Net.sound(target, "beat", getEyePos(), 1F, 1F);
				if (distance < 14) Net.sound(target, "drone", getEyePos(), 0.45F, 1F);
			}
			if (age > 50 && distance < 40 && canSpeak() && creature != Creature.THE_QUIET && random.nextInt(instinct.sent() ? 1100 : isHunting() ? 130 : 420) == 0) { // a crowd of them does not chat
				String key = Voices.next(creature.id + (isHunting() ? ".hunt" : ".idle"), "", random);
				if (key != null) Voices.speak(this, target, key.substring(creature.id.length() + 1));
			}
			// some of them have a way of their own of being there, until something wakes them
			if (mode == Mode.WATCH && !instinct.bold && !instinct.leavingNow()) {
				boolean own = true;
				switch (creature) {
					case THE_MOURNER -> mourner(target, distance);
					case THE_USHER -> usher(world, target, distance);
					case THE_REMNANT -> remnant(target, distance);
					case DAYSTAR -> daystar(world, target, distance);
					case SKYBOUND -> skybound(target, distance, seen);
					case THE_UNDERSTUDY -> understudy(target, distance, seen);
					default -> own = false;
				}
				if (own) {
					if (life <= 0) instinct.leave();
					if (mode == Mode.HUNT) {
						instinct.bold = true;
						instinct.onto(target, 100, 0);
					}
					return;
				}
			}
		}
		if (creature == Creature.DAYSTAR && !world.isDay()) instinct.leave();
		instinct.tick(world, life <= 0);
	}

	private void died(ServerWorld world, DamageSource source) {
		com.doctornowhere.event.Gore.burst(world, this, 90);
		noise(creature.sound, 1.4F, 0.7F, 80);
		if (source.getAttacker() instanceof ServerPlayerEntity p) {
			com.doctornowhere.survival.Life.hunted(p);
			com.doctornowhere.story.Story.did(p, "monster");
			HorrorDirector.get().onEncounterEnd(p, this);
		}
		if (instinct.pack != null) instinct.pack.died(this);
		com.doctornowhere.war.Legends.killed(this, source.getAttacker() instanceof ServerPlayerEntity p ? p : null);
	}

	/** @param onlyVisibleTo null for everybody; otherwise the server never even tells other clients it exists. */
	public void assign(ServerPlayerEntity target, UUID onlyVisibleTo, Mode mode, int lifeTicks) {
		this.targetId = target.getUuid();
		this.onlyVisibleTo = onlyVisibleTo;
		this.mode = mode;
		this.life = lifeTicks;
		dataTracker.set(HUNTING, mode == Mode.HUNT);
		if (creature == Creature.THE_REMNANT && mode == Mode.WATCH) {
			face(target, 180); // back turned until you have looked at it for a while
		} else {
			face(target, 0);
		}
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		super.initDataTracker(builder);
		builder.add(VANISHING, false);
		builder.add(SPEAKING, false);
		builder.add(HUNTING, false);
		builder.add(PEERING, false);
		builder.add(BODY, 0);
		builder.add(NAMED, "");
	}

	public boolean isVanishing() {
		return dataTracker.get(VANISHING);
	}

	/** Puts its face to a window. It hangs there, so any floor will do, and nothing it touches moves. */
	public void lookThrough(net.minecraft.util.math.BlockPos glass, net.minecraft.util.math.Direction side, int moreWindows) {
		this.glass = glass;
		this.side = side;
		this.moreWindows = moreWindows;
		patience = 24 + random.nextInt(40);
		noClip = true;
		dataTracker.set(PEERING, true);
		setNoGravity(true);
		applyYaw(side.getOpposite().getPositiveHorizontalDegrees());
	}

	private static final net.minecraft.particle.DustParticleEffect THREAD = new net.minecraft.particle.DustParticleEffect(0xD8CFC0, 0.5F);
	private int thread, threadCooldown;
	private int feeding;

	/** Busy with somebody: stays where it is and does nothing else until it is done. */
	public void feed(int ticks) {
		feeding = ticks;
		meal = false;
		act(FEED);
		getNavigation().stop();
	}

	public boolean isFeeding() {
		return feeding > 0;
	}

	/** Used by the automated tests: stand still and be looked at. */
	public void hold() {
		staged();
		held = true;
	}

	public boolean isSpeaking() {
		return dataTracker.get(SPEAKING);
	}

	public boolean isHunting() {
		return dataTracker.get(HUNTING);
	}

	/** At a window, where light from the room reaches its face. */
	public boolean isPeering() {
		return dataTracker.get(PEERING);
	}

	public boolean canSpeak() {
		return speakTimer == 0 && speakCooldown == 0 && vanishTimer < 0;
	}

	/** Moves the mouth. {@link Voices} plays the sound. */
	public void beginSpeaking(int ticks) {
		speakTimer = ticks;
		speakCooldown = ticks + 60;
		dataTracker.set(SPEAKING, true);
	}

	public Mode mode() {
		return mode;
	}

	/** The player it came for. */
	public UUID targetId() {
		return targetId;
	}

	public void hideFrom(UUID player) {
		staged();
		hiddenFrom = player;
	}

	public UUID hiddenFrom() {
		return hiddenFrom;
	}

	public UUID onlyVisibleTo() {
		return onlyVisibleTo;
	}

	public float fade(float tickProgress) {
		if (real() && !isVanishing()) return 1; // it was there before you looked
		return MathHelper.lerp(tickProgress, lastFade, fade);
	}

	@Override
	public boolean canBeSpectated(ServerPlayerEntity viewer) {
		return (onlyVisibleTo == null || onlyVisibleTo.equals(viewer.getUuid())) && !viewer.getUuid().equals(hiddenFrom) && super.canBeSpectated(viewer);
	}

	public void vanish() {
		if (vanishTimer >= 0) return;
		vanishTimer = VANISH_TICKS;
		getNavigation().stop();
		dataTracker.set(VANISHING, true);
	}

	@Override
	public void tick() {
		super.tick();
		if (getEntityWorld() instanceof ServerWorld world) {
			if (!com.doctornowhere.util.Guard.run(creature.id, () -> serverTick(world))) discard();
		} else {
			clientTick();
		}
	}

	private void clientTick() {
		lastFade = fade;
		if (real() && !isVanishing()) fade = lastFade = 1;
		fade = MathHelper.clamp(fade + (isVanishing() ? -1F / VANISH_TICKS : 1F / 18F), 0F, 1F);
		if (DnConfig.get().accessibility.reduceParticles || age % 3 != 0) return;
		double x = getX() + (random.nextDouble() - 0.5) * getWidth() * 1.6;
		double z = getZ() + (random.nextDouble() - 0.5) * getWidth() * 1.6;
		double y = getY() + random.nextDouble() * getHeight();
		switch (creature) {
			case HOLLOW_SWARM -> getEntityWorld().addParticleClient(ParticleTypes.MYCELIUM, x, y, z, 0, 0.02, 0);
			case THE_REMNANT -> getEntityWorld().addParticleClient(ParticleTypes.ASH, x, y, z, 0, 0, 0);
			case DAYSTAR -> getEntityWorld().addParticleClient(ParticleTypes.WHITE_ASH, x, y, z, 0, 0.05, 0);
			default -> { }
		}
	}

	private void serverTick(ServerWorld world) {
		if (vanishTimer >= 0) {
			if (vanishTimer-- == 0) discard();
			return;
		}
		if (instinct != null) {
			if (!isDead()) live(world);
			return;
		}
		if (feeding > 0) {
			if (--feeding == 0) act(NONE);
			getNavigation().stop();
			return;
		}
		if (--life <= 0 || !DnConfig.get().creature(creature).enabled) {
			vanish();
			return;
		}
		ServerPlayerEntity target = target(world);
		if (target == null) {
			if (targetId != null) vanish();
			return;
		}
		if (attackCooldown > 0) attackCooldown--;
		if (mode == Mode.HUNT && attackCooldown == 0 && age % 5 == 0) for (SoldierEntity s : world.getEntitiesByClass(SoldierEntity.class, getBoundingBox().expand(1.6), s -> s.isAlive() && s.faction() != com.doctornowhere.war.Faction.FORSAKEN)) {
			attackCooldown = 18;
			com.doctornowhere.war.Ballistics.maul(world, s, this, 26);
			break;
		}
		if (speakCooldown > 0) speakCooldown--;
		if (speakTimer > 0 && --speakTimer == 0) dataTracker.set(SPEAKING, false);
		double distance = distanceTo(target);
		boolean seen = Mc.isLookingAt(target, this, 0.80);
		if (hiddenFrom != null) {
			// the one it is standing behind turns round: and there is nothing there
			ServerPlayerEntity behind = world.getPlayerByUuid(hiddenFrom) instanceof ServerPlayerEntity b ? b : null;
			if (behind == null || Mc.isLookingAt(behind, this, 0.75) || age > 20 * 25) {
				vanish();
				return;
			}
			face(target, 0);
			return;
		}
		if (mode == Mode.PEER) {
			noClip = true;
			setVelocity(Vec3d.ZERO);
		}
		if (held) return;
		stared = seen ? stared + 1 : Math.max(0, stared - 2);
		if (seen && !startled && distance < 26) {
			startled = true; // the first time you notice it
			sound(target, "beat", 1F);
			if (mode != Mode.GLIMPSE && distance < 14) sound(target, "drone", 0.45F);
		}
		if (mode != Mode.GLIMPSE && mode != Mode.PEER && mode != Mode.RUSH && age > 50 && canSpeak() && random.nextInt(mode == Mode.HUNT ? 110 : 260) == 0) {
			{
			String key = Voices.next(creature.id + (mode == Mode.HUNT ? ".hunt" : ".idle"), "", random);
			if (key != null) Voices.speak(this, target, key.substring(creature.id.length() + 1));
		}
		}

		if (mode == Mode.GLIMPSE) {
			lookAt(target);
			if (stared > 14 || distance < 3) leave(target, "vanish");
			return;
		}
		if (mode == Mode.HUNT) {
			hunt(world, target, distance);
			return;
		}
		if (mode == Mode.PEER) {
			peer(world, target, distance, seen);
			return;
		}
		if (mode == Mode.RUSH) {
			rush(target, distance);
			return;
		}
		switch (creature) {
			case PALE_WITNESS -> paleWitness(target, distance, seen);
			case HOLLOW_SWARM -> hollowSwarm(target, distance);
			case THE_REMNANT -> remnant(target, distance);
			case SKYBOUND -> skybound(target, distance, seen);
			case DAYSTAR -> daystar(world, target, distance);
			case THE_MAW -> maw(target, distance);
			case THE_CHOIR -> choir(world, target, distance);
			case THE_TENANT -> tenant(world, target, distance, seen);
			case THE_STITCHER -> stitcher(world, target, distance);
			case THE_MOURNER -> mourner(target, distance);
			case THE_USHER -> usher(world, target, distance);
			case THE_KENNEL -> kennel(target, distance);
			case THE_UNDERSTUDY -> understudy(target, distance, seen);
			case THE_WIDOW_MACHINE -> widow(target, distance);
			case THE_QUIET -> quiet(target, distance);
		}
	}

	private ServerPlayerEntity target(ServerWorld world) {
		if (targetId == null) { // spawned from an egg or /summon
			if (age % 20 != 0) return null;
			PlayerEntity near = world.getClosestPlayer(this, 64);
			if (near instanceof ServerPlayerEntity p) targetId = p.getUuid();
			if (DnConfig.get().monsters.realistic) awaken();
			return null;
		}
		return world.getPlayerByUuid(targetId) instanceof ServerPlayerEntity p && p.isAlive() && !p.isSpectator() ? p : null;
	}

	/** Watches through the glass, taps until you turn round, lets you look for a second or two, then goes to another window. */
	private void peer(ServerWorld world, ServerPlayerEntity target, double distance, boolean seen) {
		if (glass == null || !com.doctornowhere.world.Homes.isGlass(world.getBlockState(glass))) {
			leave(target, "vanish");
			return;
		}
		lookAt(target);
		Vec3d pane = Vec3d.ofCenter(glass);
		if (Math.sqrt(target.squaredDistanceTo(pane)) < 1.9 && random.nextInt(8) == 0) {
			scare(target); // you went right up to it
			leave(target, "sting");
			return;
		}
		if (stared == 0 && age % 110 == 70) Net.sound(target, "glass_tap", pane, 0.9F, 1F);
		if (stared == 0 && age % 330 == 200 && canSpeak()) Voices.speak(this, target, "window" + (1 + random.nextInt(2)));
		if (stared > patience) {
			HorrorDirector.get().onEncounterEnd(target, this);
			com.doctornowhere.event.HomeEvents.leftWindow(target, this, glass, side, moreWindows);
			sound(target, "crawl", 0.7F);
			vanish();
		}
	}

	/** Harmless. It stops existing one step before it reaches you. */
	private void rush(ServerPlayerEntity target, double distance) {
		lookAt(target);
		dataTracker.set(HUNTING, true);
		if (age == 2) sound(target, creature.sound, 1.2F);
		if (age % 3 == 0) getNavigation().startMovingTo(target, 1.9);
		if (distance < 3) {
			scare(target);
			leave(target, "vanish");
		}
	}

	private void scare(ServerPlayerEntity target) {
		String face = switch (creature) {
			case THE_MAW, THE_CHOIR, THE_TENANT, THE_STITCHER, THE_MOURNER -> creature.id;
			case THE_KENNEL -> "the_maw";
			case THE_WIDOW_MACHINE -> "the_mourner";
			case THE_UNDERSTUDY -> "the_tenant";
			default -> "pale_witness";
		};
		Net.effect(target, "scare_" + face, 18);
	}

	/** Perfectly still while watched. If stalking, it is closer every time you look back. */
	private void paleWitness(ServerPlayerEntity target, double distance, boolean seen) {
		if (!seen || age < 10) face(target, 0);
		if (distance < minDistance() + 2) {
			leave(target, "sting");
		} else if (mode == Mode.STALK && !seen && age % 50 == 0 && distance > minDistance() + 5) {
			Vec3d step = Mc.pos(target).subtract(Mc.pos(this)).multiply(1, 0, 1).normalize().multiply(Math.min(6, distance - minDistance() - 3));
			Mc.standNear(getEntityWorld(), Mc.pos(this).add(step), creature.height).ifPresent(p -> {
				refreshPositionAndAngles(p.x, p.y, p.z, getYaw(), 0);
				face(target, 0);
			});
		} else if (stared > 20 * 9) {
			leave(target, "vanish");
		}
	}

	/** Skitters in bursts, freezes, then bolts somewhere else. */
	private void hollowSwarm(ServerPlayerEntity target, double distance) {
		lookAt(target);
		if (distance < minDistance()) {
			leave(target, "swarm");
			return;
		}
		if (random.nextInt(22) == 0) {
			if (random.nextInt(3) == 0) {
				getNavigation().stop();
			} else {
				double angle = random.nextDouble() * Math.PI * 2;
				double reach = 5 + random.nextDouble() * 7;
				Vec3d from = random.nextInt(3) == 0 ? Mc.pos(this).lerp(Mc.pos(target), 0.4) : Mc.pos(this);
				getNavigation().startMovingTo(from.x + Math.cos(angle) * reach, from.y, from.z + Math.sin(angle) * reach, 1.0 + random.nextDouble());
			}
		}
		if (random.nextInt(140) == 0) sound(target, "swarm", 0.8F);
	}

	/** Faces the wall. Slowly turns around once it knows you are there. */
	private void remnant(ServerPlayerEntity target, double distance) {
		if (stared > 45) {
			turnTowards(target, 2.2F);
			if (stared == 46) sound(target, "whisper", 0.9F);
		}
		if (distance < Math.max(3, minDistance() * 0.6) || stared > 20 * 8) leave(target, "whisper");
	}

	/** Walks only when unwatched, always keeping its distance. */
	private void skybound(ServerPlayerEntity target, double distance, boolean seen) {
		double keep = Math.max(26, minDistance());
		if (distance < keep * 0.6) {
			leave(target, "skybound");
			return;
		}
		if (seen) {
			getNavigation().stop();
			face(target, 0);
		} else if (distance > keep + 8 && age % 15 == 0) {
			getNavigation().startMovingTo(target, instinct == null ? 1.0 : 0.17);
		} else if (distance < keep) {
			getNavigation().stop();
		}
		if (random.nextInt(300) == 0) sound(target, "skybound", 1.0F);
		if (stared > 20 * 14) leave(target, "vanish");
	}

	/** Only exists in daylight. Looking at it hurts to look at. */
	private void daystar(ServerWorld world, ServerPlayerEntity target, double distance) {
		face(target, 0);
		if (!world.isDay() || distance < minDistance() + 2) {
			leave(target, "daystar");
			return;
		}
		if (stared == 30) sound(target, "daystar", 1.0F);
		if (stared > 40 && stared % 20 == 0) Net.effect(target, "burn", 40);
		if (stared > 20 * 8) leave(target, "vanish");
	}

	private double aggression(ServerPlayerEntity target) {
		return target.isCreative() ? 0 : DnConfig.get().creature(creature).aggression;
	}

	/** Circles you low to the ground, then commits. */
	private void maw(ServerPlayerEntity target, double distance) {
		lookAt(target);
		if (age % 12 == 0) {
			double angle = Math.atan2(getZ() - target.getZ(), getX() - target.getX()) + 0.7;
			double ring = Math.max(minDistance() + 2, 13 - age / 40.0);
			getNavigation().startMovingTo(target.getX() + Math.cos(angle) * ring, target.getY(), target.getZ() + Math.sin(angle) * ring, 0.9);
		}
		if (age > 20 * 9 && aggression(target) > 0) {
			mode = Mode.HUNT;
			dataTracker.set(HUNTING, true);
			sound(target, "maw", 1.2F);
		} else if (distance < minDistance() && aggression(target) <= 0) {
			leave(target, "maw");
		}
	}

	/** Never runs and never stops. The scream slows everyone who hears it. */
	private void choir(ServerWorld world, ServerPlayerEntity target, double distance) {
		lookAt(target);
		double keep = aggression(target) > 0 ? 0 : minDistance() + 1;
		if (distance <= keep) getNavigation().stop();
		else if (age % 10 == 0) getNavigation().startMovingTo(target, 1.0);
		scream(world, target, distance);
		strike(world, target, distance, 5, 3);
	}

	private void scream(ServerWorld world, ServerPlayerEntity target, double distance) {
		if (distance < 22 && --screamTimer <= 0) {
			screamTimer = 170 + random.nextInt(80);
			sound(target, "choir", 1.3F);
			beginSpeaking(45);
			for (ServerPlayerEntity p : world.getPlayers()) {
				if (p.squaredDistanceTo(this) > 18 * 18 || !canBeSpectated(p) || HorrorDirector.get().data(p).safe) continue;
				Net.effect(p, "static", 45);
				Net.effect(p, "vignette", 90);
				if (aggression(p) > 0) p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 70, 1, false, false));
			}
			if (instinct != null) act(CALL);
		}
	}

	/** Watch it and it is a statue. Look away and it is already running. */
	private void tenant(ServerWorld world, ServerPlayerEntity target, double distance, boolean seen) {
		double keep = aggression(target) > 0 ? 0 : minDistance() + 1;
		dataTracker.set(HUNTING, !seen);
		if (seen) {
			getNavigation().stop();
			setVelocity(0, getVelocity().y, 0);
			if (stared > 20 * 14) leave(target, "tenant");
			return;
		}
		lookAt(target);
		if (distance <= keep) getNavigation().stop();
		else if (age % 4 == 0) getNavigation().startMovingTo(target, 1.35);
		if (age % 26 == 0) sound(target, "tenant", 0.7F);
		if (strike(world, target, distance, 6, 1)) target.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 50, 0, false, false));
	}

	/** Keeps its distance, throws a thread into you, and reels you in to where the needles are. */
	private void stitcher(ServerWorld world, ServerPlayerEntity target, double distance) {
		lookAt(target);
		if (aggression(target) <= 0) {
			if (distance < minDistance() + 1) leave(target, "stitcher");
			else if (distance > 16 && age % 12 == 0) getNavigation().startMovingTo(target, 0.9);
			else if (distance <= 16) getNavigation().stop();
			return;
		}
		thread(world, target, distance);
		if (strike(world, target, distance, 5, 3)) thread = 0;
	}

	/** @return whether somebody is on the line */
	private boolean thread(ServerWorld world, ServerPlayerEntity target, double distance) {
		boolean line = Mc.clearLine(target, getEyePos());
		if (thread > 0) {
			// caught: pulled a little closer each time, until you break its line of sight or it runs out
			getNavigation().stop();
			if (!line || distance > 26) thread = 0;
			else {
				if (thread % 2 == 0) {
					Vec3d a = Mc.pos(this).add(0, 1.6, 0), b = Mc.pos(target).add(0, 1.1, 0);
					double step = DnConfig.get().performance.lowEnd ? 1.6 : 0.6;
					for (double d = 0; d < a.distanceTo(b); d += step) {
						Vec3d p = a.lerp(b, d / a.distanceTo(b));
						world.spawnParticles(THREAD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
					}
				}
				if (thread % 9 == 0 && distance > 2.5) {
					Vec3d pull = Mc.pos(this).subtract(Mc.pos(target)).multiply(1, 0, 1).normalize().multiply(0.62);
					target.setVelocity(pull.x, 0.18, pull.z);
					target.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket(target));
					sound(target, "crunch", 0.5F);
				}
				thread--;
			}
			if (thread == 0) threadCooldown = 110 + random.nextInt(60);
		} else {
			if (threadCooldown > 0) threadCooldown--;
			if (line && distance > 5 && distance < 18 && threadCooldown <= 0 && age > 40) {
				thread = 46;
				sound(target, "stitcher", 1.2F);
				Net.effect(target, "vignette", 50);
			} else if (instinct == null && age % 8 == 0) getNavigation().startMovingTo(target, 1.05);
		}
		if (age % 90 == 20) sound(target, "stitcher", 0.8F);
		return thread > 0 && distance > 3;
	}

	/** Cries. Get close, keep staring or hit it, and it takes its hands away from its face. */
	private void mourner(ServerPlayerEntity target, double distance) {
		getNavigation().stop();
		if (age % 110 == 15) sound(target, "mourner", 1.0F);
		if (stared < 25) return;
		if (stared == 60 && distance < 30) sound(target, "breath", 1.0F);
		if (distance > 5.5 && stared < 130) return;
		if (aggression(target) <= 0) {
			leave(target, "mourner");
			return;
		}
		mode = Mode.HUNT;
		life = Math.max(life, 20 * (instinct == null ? 22 : 120));
		dataTracker.set(HUNTING, true);
		sound(target, "mourner_scream", 1.4F);
		Net.effect(target, "static", 30);
	}

	/** Stands with one hand out. Walk up to him and you have gone through. */
	private void usher(ServerWorld world, ServerPlayerEntity target, double distance) {
		lookAt(target);
		if (distance > 9 && age % 10 == 0) getNavigation().startMovingTo(target, instinct == null ? 0.8 : 0.10);
		else if (distance <= 9) getNavigation().stop();
		if (distance > 2.6 || age < 40) return;
		Voices.speak(this, target, "hunt2");
		Net.effect(target, "dark", 30);
		sound(target, "creak", 1.4F);
		if (random.nextInt(3) == 0 && !com.doctornowhere.dream.DreamWorld.isIn(target)) {
			com.doctornowhere.dream.DreamWorld.enterRift(target, world.getRegistryKey().getValue().toString(), Mc.pos(target));
		} else for (int i = 0; i < 24; i++) { // out of another door, somewhere else
			Vec3d at = Mc.around(target, random.nextInt(360), 34 + random.nextInt(40));
			if (!world.isChunkLoaded((int) at.x >> 4, (int) at.z >> 4)) continue;
			int top = world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z));
			var spot = Mc.standNear(world, new Vec3d(at.x, top, at.z), 2F);
			if (spot.isEmpty()) continue;
			target.networkHandler.requestTeleport(spot.get().x, spot.get().y, spot.get().z, random.nextInt(360), 0);
			Net.effect(target, "wake", 40);
			break;
		}
		com.doctornowhere.survival.Survival.sanity(target, -6);
		vanish();
	}

	/** Smells blood. Without any it only circles. */
	private void kennel(ServerPlayerEntity target, double distance) {
		boolean blood = com.doctornowhere.war.War.get() != null && com.doctornowhere.war.War.get().person(target).bleeding;
		if (blood || distance < 7 || age > 20 * 25) {
			toHunt();
			return;
		}
		lookAt(target);
		if (age % 12 == 0) {
			double a = Math.atan2(getZ() - target.getZ(), getX() - target.getX()) + 0.5;
			getNavigation().startMovingTo(target.getX() + Math.cos(a) * 13, target.getY(), target.getZ() + Math.sin(a) * 13, 1.0);
		}
		if (age % 70 == 0) sound(target, "kennel", 0.8F);
	}

	private Vec3d lastTarget;

	/** Does what you do. Steps when you step, stops when you stop, and is a little nearer each time. */
	private void understudy(ServerPlayerEntity target, double distance, boolean seen) {
		Vec3d now = Mc.pos(target);
		if (lastTarget != null && now.squaredDistanceTo(lastTarget) > 0.0004) {
			Vec3d step = now.subtract(lastTarget).multiply(1, 0, 1), to = now.subtract(Mc.pos(this)).multiply(1, 0, 1).normalize();
			Vec3d mirror = new Vec3d(-step.x, 0, step.z).multiply(0.7).add(to.multiply(step.length() * 0.45));
			getNavigation().stop();
			move(net.minecraft.entity.MovementType.SELF, mirror.add(0, -0.05, 0));
			applyYaw(180 - target.getYaw());
		} else lookAt(target);
		if (target.isSneaking() != isSneaking()) setSneaking(target.isSneaking());
		lastTarget = now;
		if (distance < 5 || age > 20 * 45 && !seen) toHunt();
	}

	private void widow(ServerPlayerEntity target, double distance) {
		lookAt(target);
		if (age % 90 == 20) sound(target, "widow", 1.4F);
		if (distance < 24) toHunt();
		else if (age % 20 == 0) getNavigation().startMovingTo(target, 0.7);
	}

	/** You notice because your own footsteps have stopped. */
	private void quiet(ServerPlayerEntity target, double distance) {
		hush(target, distance);
		lookAt(target);
		if (age % 12 == 0 && distance > 4) getNavigation().startMovingTo(target, 0.75);
		if (distance < 5) toHunt();
	}

	private void hush(ServerPlayerEntity target, double distance) {
		if (distance < 26 && age % 10 == 0) Net.effect(target, "hush", 24);
	}

	private void toHunt() {
		mode = Mode.HUNT;
		life = Math.max(life, 20 * (instinct == null ? 40 : 160));
		dataTracker.set(HUNTING, true);
	}

	private void hunt(ServerWorld world, ServerPlayerEntity target, double distance) {
		if (creature == Creature.THE_USHER) {
			usher(world, target, distance);
			return;
		}
		if (creature == Creature.THE_QUIET) hush(target, distance);
		com.doctornowhere.war.Nests.adapt(this, target);
		if (aggression(target) <= 0) {
			leave(target, "vanish");
			return;
		}
		if (creature == Creature.THE_STITCHER) {
			stitcher(world, target, distance);
			return;
		}
		if (creature == Creature.THE_CHOIR) {
			choir(world, target, distance);
			return;
		}
		lookAt(target);
		if (creature == Creature.THE_MAW && age % 9 == 0) com.doctornowhere.event.Gore.track(world, target, getBlockPos());
		if (age % 6 == 0) getNavigation().startMovingTo(target, creature == Creature.THE_MAW || creature == Creature.THE_KENNEL ? 1.45 : creature == Creature.THE_MOURNER ? 1.4 : 1.25);
		if (age % 60 == 10 && creature != Creature.THE_QUIET) sound(target, creature.sound, 1.0F);
		if (creature == Creature.THE_MAW && isOnGround() && distance > 3.5 && distance < 8 && attackCooldown == 0 && random.nextInt(12) == 0) {
			Vec3d jump = Mc.pos(target).subtract(Mc.pos(this)).multiply(1, 0, 1).normalize().multiply(0.95);
			setVelocity(jump.x, 0.42, jump.z);
			velocityDirty = true;
			sound(target, "maw", 1.0F);
		}
		strike(world, target, distance, creature == Creature.THE_WIDOW_MACHINE ? 8 : creature == Creature.THE_KENNEL ? 5 : 4, getCommandTags().contains("unseen") ? 99 : creature == Creature.THE_MAW || creature == Creature.THE_KENNEL ? 5 : 3);
	}

	/** @return true on the tick it lands a hit. It leaves once it has had enough. */
	private boolean strike(ServerWorld world, ServerPlayerEntity target, double distance, float damage, int enough) {
		double aggression = aggression(target);
		if (aggression <= 0 || attackCooldown > 0 || distance > 2.2 + getWidth() / 2) return false;
		attackCooldown = 24;
		if (!wound(world, target, damage)) return false;
		if (++hits >= enough && !com.doctornowhere.event.Finishers.isFinishing(target)) vanish();
		return true;
	}

	private boolean wound(ServerWorld world, ServerPlayerEntity target, float damage) {
		double aggression = aggression(target);
		if (aggression <= 0) return false;
		// two or three of these and somebody without armor is dead
		double hard = switch (DnConfig.get().war.difficulty) {
			case "story" -> 1.1;
			case "nightmare" -> 2.9;
			default -> 2.0;
		};
		if (!com.doctornowhere.war.Ballistics.maul(world, target, this, (float) (damage * aggression * hard))) return false;
		if (com.doctornowhere.event.Finishers.isFinishing(target)) return true;
		sound(target, "sting", 1.0F);
		sound(target, "gore", 1.0F);
		com.doctornowhere.event.Gore.burst(world, target, 130);
		HorrorDirector.get().wounded(target);
		if (DnConfig.get().environment.bloodLikeEffects) Net.effect(target, "blood", 220);
		if (!target.isAlive() || random.nextInt(3) == 0) scare(target);
		Net.effect(target, "static", 25);
		return true;
	}

	private int minDistance() {
		return DnConfig.get().creature(creature).minimumDistanceFromPlayer;
	}

	private void leave(ServerPlayerEntity target, String sound) {
		if (instinct != null) { // on its own feet
			if (instinct.leavingNow()) return;
			if (!sound.equals("vanish")) noise(sound, 1F, 1F, 64);
			HorrorDirector.get().onEncounterEnd(target, this);
			instinct.leave();
			return;
		}
		sound(target, sound, 1.0F);
		HorrorDirector.get().onEncounterEnd(target, this);
		vanish();
	}

	private void sound(ServerPlayerEntity target, String id, float volume) {
		if (onlyVisibleTo == null) {
			for (ServerPlayerEntity p : ((ServerWorld) getEntityWorld()).getPlayers()) {
				if (p.squaredDistanceTo(this) < 64 * 64 && !p.getUuid().equals(hiddenFrom)) Net.sound(p, id, getEyePos(), volume, 1.0F);
			}
		} else {
			Net.sound(target, id, getEyePos(), volume, 1.0F);
		}
	}

	private void lookAt(Entity target) {
		getLookControl().lookAt(target, 30, 30);
	}

	private void face(Entity target, float offset) {
		float yaw = Mc.yawTo(Mc.pos(this), Mc.pos(target)) + offset;
		applyYaw(yaw);
		if (offset == 0) lookAt(target);
	}

	private void turnTowards(Entity target, float degreesPerTick) {
		float wanted = Mc.yawTo(Mc.pos(this), Mc.pos(target));
		float diff = MathHelper.wrapDegrees(wanted - getYaw());
		applyYaw(getYaw() + MathHelper.clamp(diff, -degreesPerTick, degreesPerTick));
	}

	private void applyYaw(float yaw) {
		setYaw(yaw);
		setBodyYaw(yaw);
		setHeadYaw(yaw);
	}

	/**
	 * It takes a beating and bleeds for it. Anything that was only watching turns on you once hit, unless it is set never to
	 * attack. It never really dies: at the last blow it is simply gone. Commands such as /kill still work.
	 */
	@Override
	public boolean damage(ServerWorld world, DamageSource source, float amount) {
		if (instinct != null) {
			if (vanishTimer >= 0 || isDead()) return false;
			Entity by = source.getAttacker();
			if (by == null && (source.isOf(net.minecraft.entity.damage.DamageTypes.FALL) || source.isOf(net.minecraft.entity.damage.DamageTypes.IN_WALL) || source.isOf(net.minecraft.entity.damage.DamageTypes.DROWN) || source.isOf(net.minecraft.entity.damage.DamageTypes.CRAMMING))) return false;
			if (busyWith() == BURROW || busyWith() == EMERGE && age < 24) return false;
			if (!super.damage(world, source, amount)) return false;
			if (isDead()) {
				died(world, source);
				return true;
			}
			com.doctornowhere.event.Gore.burst(world, this, 35);
			if (by instanceof ServerPlayerEntity p) {
				if (random.nextBoolean()) noise("gore", 0.9F, 1F, 40);
				if (mode != Mode.HUNT && aggression(p) > 0) {
					targetId = p.getUuid();
					mode = Mode.HUNT;
				}
				life = Math.max(life, 20 * 60);
			}
			instinct.hurt(by instanceof LivingEntity l ? l : null, amount);
			return true;
		}
		if (source.getAttacker() instanceof SoldierEntity || source.getAttacker() instanceof VehicleEntity) { // the war can wear it down too
			if (vanishTimer >= 0 || mode == Mode.PEER) return false;
			if (getHealth() - amount <= 0) {
				com.doctornowhere.event.Gore.burst(world, this, 90);
				vanish();
				return true;
			}
			return super.damage(world, source, amount);
		}
		if (!(source.getAttacker() instanceof ServerPlayerEntity p)) return source.getAttacker() == null && super.damage(world, source, amount);
		if (vanishTimer >= 0 || mode == Mode.PEER) return false; // gone, or on the far side of the glass
		if (getHealth() - amount <= 0) {
			com.doctornowhere.event.Gore.burst(world, this, 90);
			sound(p, creature.sound, 1.3F);
			com.doctornowhere.survival.Life.hunted(p);
			leave(p, "vanish");
			return true;
		}
		if (!super.damage(world, source, amount)) return false;
		com.doctornowhere.event.Gore.burst(world, this, 35);
		sound(p, random.nextBoolean() ? creature.sound : "gore", 1.1F);
		if (mode == Mode.RUSH) return true;
		if (mode != Mode.HUNT && aggression(p) > 0) {
			targetId = p.getUuid();
			mode = Mode.HUNT;
			life = Math.max(life, 20 * 40);
			hits = 0;
			dataTracker.set(HUNTING, true);
		} else if (aggression(p) <= 0 && getHealth() < getMaxHealth() * 0.5F) {
			leave(p, "vanish");
		}
		return true;
	}

	@Override
	public boolean shouldRender(double squaredDistance) {
		return squaredDistance < 200 * 200;
	}

	@Override
	public boolean cannotDespawn() {
		return true;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void pushAway(Entity entity) { }

	@Override
	public boolean isSilent() {
		return true; // all audio is sent by the director so private encounters stay private
	}
}
