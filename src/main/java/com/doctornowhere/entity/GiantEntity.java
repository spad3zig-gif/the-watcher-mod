package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.event.Gore;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Horde;
import com.doctornowhere.war.War;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.List;

/**
 * As tall as a wall, or as wide as a street. One carries a church on its back and has the bell where its heart was; the
 * other pulls itself through houses. Bullets do next to nothing to most of a giant. Each has one place where they do.
 */
public class GiantEntity extends PathAwareEntity {
	public enum Kind {
		THE_STEEPLE("the_steeple", "The Steeple", 3.6F, 15.4F, 0.15F, 1.7F, 5200, "bells"), THE_DITCHER("the_ditcher", "The Ditcher", 6.0F, 6.6F, 0.13F, 1.5F, 6000, "maw");

		public final String id, title, sound;
		public final float width, height, speed, turn, health;

		Kind(String id, String title, float width, float height, float speed, float turn, float health, String sound) {
			this.id = id;
			this.title = title;
			this.width = width;
			this.height = height;
			this.speed = speed;
			this.turn = turn;
			this.health = health;
			this.sound = sound;
		}
	}

	/** Where a shot has landed, and how much of it counts. */
	public enum Where {
		HEART(1F), HEAD(0.4F), LEG(0.25F), HIDE(0.12F);

		public final float counts;

		Where(float counts) {
			this.counts = counts;
		}
	}

	public static final int NONE = 0, STAGGER = 3, DEAD = 9, CALL = 10, POUND = 11, GRAB = 12, SWEEP = 13, STOMP = 14, KNEEL = 15;
	/** act, and a count that goes up with every act */
	private static final TrackedData<Integer> BODY = DataTracker.registerData(GiantEntity.class, TrackedDataHandlerRegistry.INTEGER);

	public final Kind kind;
	/** Client only. */
	public Object motion;
	/** Where it has been told to go, and what it is to tear down there. */
	public Vec3d orders;
	public Horde horde;
	/** The game knows no more than 1024 of health. This is how many times that it really has. */
	public float tough;
	private int doing, cooldown = 40, legs, firm, rush, squeezed, corpse, scan, plan = -1, walked, roar = 200;
	private float going, walkedFar;
	private double floor = Double.NaN;
	private boolean landed;
	private int actAt;

	public GiantEntity(EntityType<? extends GiantEntity> type, World world, Kind kind) {
		super(type, world);
		this.kind = kind;
		tough = kind.health / 1024;
		noClip = true;
		setNoGravity(true);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder b) {
		super.initDataTracker(b);
		b.add(BODY, 0);
	}

	public int act() {
		return dataTracker.get(BODY) & 255;
	}

	public int beat() {
		return dataTracker.get(BODY) >> 8;
	}

	/** Ticks since it began what it is doing. Both sides count for themselves. */
	public int since() {
		return age - actAt;
	}

	public void act(int what) {
		doing = 0;
		dataTracker.set(BODY, what | (beat() + 1 & 0xFFFF) << 8);
	}

	@Override
	public void onTrackedDataSet(TrackedData<?> data) {
		super.onTrackedDataSet(data);
		if (BODY.equals(data)) actAt = age;
	}

	private boolean low() {
		return kind == Kind.THE_DITCHER;
	}

	private Vec3d ahead() {
		double a = Math.toRadians(getBodyYaw());
		return new Vec3d(-Math.sin(a), 0, Math.cos(a));
	}

	/** From its own right, up and forward to a place in the world. */
	private Vec3d out(double right, double up, double forward) {
		Vec3d f = ahead();
		return new Vec3d(getX() + f.x * forward - f.z * right, getY() + up, getZ() + f.z * forward + f.x * right);
	}

	/** The one place that matters. */
	public Vec3d heart() {
		boolean kneels = act() == KNEEL && since() > 20 && since() < 140;
		return low() ? out(0, kneels ? 4.0 : 6.2, -1.2) : kneels ? out(0, 5.2, 0.6) : out(0, 9.1, 0.4);
	}

	/** Where a line goes into it. @return null when it goes past */
	public Where struck(Vec3d from, Vec3d dir) {
		Vec3d f = ahead();
		if (low()) {
			// the whole length of its back, from above or from behind
			for (int i = 0; i < 6; i++) {
				Vec3d p = heart().add(f.multiply(1.6 - i * 1.25)).add(0, -0.18 * i, 0);
				if (off(from, dir, p) < 1.0 && (dir.y < -0.12 || dir.x * f.x + dir.z * f.z > -0.1)) return Where.HEART;
			}
			if (off(from, dir, out(0, 5.1, 3.6)) < 1.2) return Where.HEAD;
			if (off(from, dir, out(4.7, 3, 1.6)) < 1.6 || off(from, dir, out(-4.7, 3, 1.6)) < 1.6) return Where.LEG;
			return Where.HIDE;
		}
		boolean kneels = act() == KNEEL;
		Vec3d h = heart();
		if (off(from, dir, h) < 0.85 || off(from, dir, h.add(0, -0.7, 0)) < 0.75) return Where.HEART;
		if (off(from, dir, out(0, kneels ? 7.6 : 11.9, 2.1)) < 1.0) return Where.HEAD;
		double t = Math.max(0, h.subtract(from).dotProduct(dir));
		if (from.y + dir.y * t - getY() < (kneels ? 3 : 6.4)) return Where.LEG;
		return Where.HIDE;
	}

	private static double off(Vec3d from, Vec3d dir, Vec3d p) {
		Vec3d d = p.subtract(from);
		double t = d.dotProduct(dir);
		return t < 0 ? 99 : d.subtract(dir.multiply(t)).length();
	}

	@Override
	public void tick() {
		super.tick();
		if (getEntityWorld() instanceof ServerWorld w && !isDead() && !com.doctornowhere.util.Guard.run(kind.id, () -> live(w))) discard();
	}

	/** How high the ground is where it stands: the lowest of what is around, so that a roof is not a hill. */
	private double ground(ServerWorld w) {
		War war = War.get();
		var s = war == null || w != war.world ? null : war.map.near(getX(), getZ(), 0);
		if (s != null) return war.map.height(w, s);
		double low = 1e9;
		for (int[] o : new int[][]{{0, 0}, {3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
			int x = getBlockX() + o[0], z = getBlockZ() + o[1];
			if (w.isChunkLoaded(x >> 4, z >> 4)) low = Math.min(low, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z));
		}
		return low > 1e8 ? getY() : low;
	}

	private void live(ServerWorld w) {
		noClip = true;
		doing++;
		if (cooldown > 0) cooldown--;
		if (firm > 0) firm--;
		if (rush > 0) rush--;
		if (age % 4 == 0 || Double.isNaN(floor)) floor = ground(w);
		double rise = MathHelper.clamp(floor - getY(), -0.45, 0.30);
		int act = act();
		if (act != NONE) busy(w, act);
		Vec3d to = orders;
		LivingEntity prey = act == NONE ? prey(w) : null;
		Vec3d stone = horde == null ? null : horde.wall(this);
		// as long as the wall stands it stays on its own side of it
		if (prey != null && (to == null || squaredDistanceTo(prey) < 16 * 16) && (horde == null || horde.outside(Mc.pos(prey)))) to = Mc.pos(prey);
		else if (stone != null) to = stone;
		float want = 0;
		if (to != null && act == NONE) {
			Vec3d way = to.subtract(getX(), 0, getZ()).multiply(1, 0, 1);
			double d = way.length();
			float yaw = Mc.yawTo(Mc.pos(this), to), off = MathHelper.wrapDegrees(yaw - getBodyYaw());
			float next = getBodyYaw() + MathHelper.clamp(off, -kind.turn, kind.turn);
			setYaw(next);
			setBodyYaw(next);
			setHeadYaw(next);
			double stop = stone != null ? 99 : prey != null ? low() ? 6.0 : 5.0 : 2.5;
			if (d > stop && Math.abs(off) < 55) want = kind.speed * (rush > 0 ? 1.75F : 1);
			// it is quicker than it looks, for as long as it takes to cross a street
			if (prey != null && stone == null && rush == 0 && cooldown < 20 && d > 9 && d < 24 && Math.abs(off) < 20 && random.nextInt(24) == 0) {
				rush = 70;
				noise(kind.sound, 4F, low() ? 0.6F : 0.85F, 120);
			}
			if (cooldown == 0 && Math.abs(off) < 28) strike(w, prey, stone, d);
		}
		if (act != NONE && doing < 12 && last != null && last.isAlive() && (act == GRAB || act == SWEEP || act == STOMP)) { // it turns with whoever it is after
			float off = MathHelper.wrapDegrees(Mc.yawTo(Mc.pos(this), Mc.pos(last)) - getBodyYaw()), next = getBodyYaw() + MathHelper.clamp(off, -kind.turn * 1.6F, kind.turn * 1.6F);
			setYaw(next);
			setBodyYaw(next);
			setHeadYaw(next);
		}
		going += MathHelper.clamp(want - going, -0.014F, rush > 0 ? 0.014F : 0.006F);
		Vec3d f = ahead().multiply(going);
		setVelocity(f.x, rise, f.z);
		walkedFar += going;
		if (walkedFar > (low() ? 3.5F : 4.5F)) {
			walkedFar = 0;
			step(w, walked++ % 2 == 0 ? 1 : -1);
		}
		if (--roar <= 0) {
			roar = 360 + random.nextInt(300);
			noise(kind.sound, 4F, low() ? 0.45F : 0.6F, 160);
		}
	}

	private LivingEntity prey(ServerWorld w) {
		if (--scan > 0 && last != null && last.isAlive() && !last.isRemoved()) return last;
		scan = 14;
		last = null;
		double sight = orders == null ? 46 : 20, best = (sight + 2) * (sight + 2);
		for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(sight, 4, sight), this::fair)) {
			double d = squaredDistanceTo(e) * (e instanceof ServerPlayerEntity ? 0.6 : 1) * (horde != null && !horde.outside(Mc.pos(e)) ? 9 : 1);
			if (d < best) {
				best = d;
				last = e;
			}
		}
		return last;
	}

	private LivingEntity last;
	/** Who this arm has already hit. */
	private final java.util.Set<Integer> swept = new java.util.HashSet<>();

	private boolean fair(LivingEntity e) {
		if (!e.isAlive() || e.hasVehicle()) return false;
		if (e instanceof ServerPlayerEntity p) return !p.isCreative() && !p.isSpectator() && !Survival.untouchable(p);
		return e instanceof SoldierEntity s && s.faction() != Faction.FORSAKEN && s.stance() != SoldierEntity.DOWN;
	}

	/** One foot comes down. Whatever was there is not there any more. */
	private void step(ServerWorld w, int side) {
		Vec3d at = low() ? out(side * 4.4, 0, 3) : out(side * 1.0, 0, 1.6);
		noise("thud", 3F, 0.42F, 90);
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(at) < 34 * 34) Net.effect(p, "shake", (int) (4 + 10 * (1 - Math.sqrt(p.squaredDistanceTo(at)) / 34)));
		BlockPos b = BlockPos.ofFloored(at.x, getY(), at.z);
		BlockState s = w.getBlockState(b.down());
		if (!s.isAir()) w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), at.x, getY() + 0.2, at.z, 40, 1.4, 0.2, 1.4, 0.1);
		crush(w, b.add(-1, 0, -1), b.add(1, low() ? 5 : 3, 1), 40);
		if (low()) crush(w, BlockPos.ofFloored(out(-3, 0.2, 4)), BlockPos.ofFloored(out(3, 5, 6)), 60);
		else for (int h = 4; h < 14; h += 3) { // branches
			BlockPos c = BlockPos.ofFloored(getX(), getY() + h, getZ());
			for (BlockPos q : BlockPos.iterate(c.add(-2, 0, -2), c.add(2, 2, 2))) if (DnConfig.get().war.blockDamage && (w.getBlockState(q).isIn(BlockTags.LEAVES) || w.getBlockState(q).isIn(BlockTags.LOGS))) w.setBlockState(q, net.minecraft.block.Blocks.AIR.getDefaultState());
		}
		for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(at.x - 1.3, getY() - 1, at.z - 1.3, at.x + 1.3, getY() + 2.5, at.z + 1.3), this::fair)) hurt(w, e, 12, 0.7);
	}

	private void crush(ServerWorld w, BlockPos a, BlockPos b, int most) {
		if (!DnConfig.get().war.blockDamage) return;
		int n = 0;
		War war = War.get();
		for (BlockPos p : BlockPos.iterate(a, b)) {
			BlockState s = w.getBlockState(p);
			if (s.isAir() || s.getHardness(w, p) < 0 || s.getHardness(w, p) > 40 || !s.getFluidState().isEmpty() || s.hasBlockEntity() || com.doctornowhere.mission.Estates.spared(p)) continue;
			if (n++ < 6) w.breakBlock(p, false, this);
			else w.setBlockState(p, net.minecraft.block.Blocks.AIR.getDefaultState());
			if (n >= most) break;
		}
		if (n > 0 && war != null && w == war.world) {
			var s = war.map.near(a.getX(), a.getZ(), 62);
			if (s != null) war.town(s).wrecked = war.day(); // they will put it right
		}
	}

	private void hurt(ServerWorld w, LivingEntity e, float amount, double push) {
		float hard = e instanceof ServerPlayerEntity ? switch (DnConfig.get().war.difficulty) {
			case "story" -> 0.6F;
			case "nightmare" -> 1.4F;
			default -> 1F;
		} : 2.2F;
		if (!Ballistics.maul(w, e, this, amount * hard)) return;
		Vec3d away = Mc.pos(e).subtract(Mc.pos(this)).multiply(1, 0, 1).normalize();
		e.setVelocity(away.x * push, 0.32 + push * 0.25, away.z * push);
		e.velocityDirty = true;
		if (e instanceof ServerPlayerEntity p) p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket(p));
	}

	/** Something it does with its hands or feet, if there is a reason to. */
	private void strike(ServerWorld w, LivingEntity prey, Vec3d stone, double distance) {
		if (stone != null && (prey == null || distance > 7 || !horde.outside(Mc.pos(prey)))) {
			boolean up = !w.getEntitiesByClass(LivingEntity.class, new Box(getX() - 9, getY() + 4, getZ() - 9, getX() + 9, getY() + 13, getZ() + 9), this::fair).isEmpty();
			act(up && random.nextInt(3) == 0 ? SWEEP : POUND);
			cooldown = up ? 70 : 80;
			return;
		}
		if (prey == null) return;
		if (distance > (low() ? 10 : 8.5)) return;
		if (plan < 0) plan = random.nextInt(10);
		int k = plan;
		if (distance < 3.6) act(STOMP);
		else if (k < 6 && getPassengerList().isEmpty()) { // only as far as an arm goes
			if (distance > (low() ? 8.6 : 7.4)) return;
			act(GRAB);
		}
		else if (k < 7) act(SWEEP);
		else act(STOMP);
		plan = -1;
		rush = 0;
		cooldown = 80 + random.nextInt(50);
	}

	/** What happens when, while it is at it. */
	private void busy(ServerWorld w, int act) {
		switch (act) {
			case POUND -> {
				if (doing % 32 == 9) {
					Vec3d at = horde == null ? null : horde.wall(this);
					if (at != null) horde.struck(this, at, low() ? 54 : 40);
					noise("blast_far", 2.4F, 0.6F, 120);
				}
				if (doing > 66) act(NONE);
			}
			case SWEEP -> {
				if (doing == 10) {
					noise("minecraft:entity.player.attack.sweep", 3F, 0.35F, 50);
					swept.clear();
				}
				if (doing >= 14 && doing <= 26 && doing % 4 == 2) {
					double k = (doing - 14) / 12.0, a = (1 - k * 1.7) * 1.1;
					for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(8, 1, 8), this::fair)) {
						Vec3d d = Mc.pos(e).subtract(Mc.pos(this));
						double flat = Math.hypot(d.x, d.z), side = MathHelper.wrapDegrees(Mc.yawTo(Mc.pos(this), Mc.pos(e)) - getBodyYaw());
						if (flat < 9.5 && flat > 2 && Math.abs(side - Math.toDegrees(a)) < 34 && swept.add(e.getId())) hurt(w, e, 13, 1.35);
					}
				}
				if (doing > 46) act(NONE);
			}
			case STOMP -> {
				if (doing == 18) {
					Vec3d at = low() ? out(0, 0, 5.4) : out(-1.1, 0, 3.2);
					noise("blast_far", 3F, 0.7F, 120);
					for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(at) < 40 * 40) Net.effect(p, "shake", 16);
					for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(at, at).expand(low() ? 5.5 : 3.4, 3, low() ? 5.5 : 3.4), this::fair)) hurt(w, e, 15, 0.9);
					BlockPos b = BlockPos.ofFloored(at.x, getY(), at.z);
					crush(w, b.add(-2, 0, -2), b.add(2, 3, 2), 70);
					w.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.3, at.z, 14, 2, 0.3, 2, 0.02);
				}
				if (doing > 40) act(NONE);
			}
			case GRAB -> grab(w);
			case KNEEL -> {
				if (doing > 170) act(NONE);
			}
			case CALL -> {
				if (doing == 8) noise(kind.sound, 6F, 0.5F, 220);
				if (doing > 58) act(NONE);
			}
			case STAGGER -> {
				if (doing > 22) act(NONE);
			}
			default -> { }
		}
	}

	private void grab(ServerWorld w) {
		if (doing == Grip.CLOSES) {
			float[] h = Grip.at(low(), Grip.CLOSES);
			Vec3d at = out(h[0], h[1], h[2]);
			LivingEntity who = null;
			for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(at, at).expand(3, 2.6, 3), this::fair)) if (who == null || e.squaredDistanceTo(at) < who.squaredDistanceTo(at)) who = e;
			squeezed = 0;
			if (who != null && who.startRiding(this, true, true)) {
				noise("crunch", 1.6F, 0.7F, 40);
				if (who instanceof SoldierEntity s) s.say("scared", 2F);
				if (who instanceof ServerPlayerEntity p) p.sendMessage(net.minecraft.text.Text.literal("It has you. Hit what it cannot bear, or have somebody do it.").formatted(net.minecraft.util.Formatting.RED), true);
			} else doing = Grip.THROWS + 4; // nobody there
		}
		if (doing == Grip.THROWS || squeezed > 220) letGo(w, squeezed <= 220);
		if (doing > Grip.OVER) act(NONE);
	}

	private void letGo(ServerWorld w, boolean thrown) {
		for (Entity e : List.copyOf(getPassengerList())) {
			e.stopRiding();
			Vec3d f = ahead().multiply(thrown ? 1.35 : 0.15);
			e.setVelocity(f.x, thrown ? 0.35 : 0, f.z);
			e.velocityDirty = true;
			if (e instanceof ServerPlayerEntity p) p.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket(p));
			if (e instanceof LivingEntity l && thrown) Ballistics.maul(w, l, this, l instanceof ServerPlayerEntity ? 4 : 22);
			if (!thrown && e instanceof LivingEntity l) l.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.SLOW_FALLING, 60, 0, false, false));
		}
		if (!thrown) {
			squeezed = 0;
			act(STAGGER);
		}
	}

	@Override
	protected void updatePassengerPosition(Entity passenger, Entity.PositionUpdater to) {
		float[] h = Grip.at(low(), Math.min(since(), Grip.THROWS));
		Vec3d at = out(h[0], h[1], h[2]);
		to.accept(passenger, at.x, at.y - passenger.getHeight() * 0.6, at.z);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengerList().isEmpty();
	}

	@Override
	public boolean damage(ServerWorld w, DamageSource source, float amount) {
		if (isDead() || source.getAttacker() == null && !source.isOf(Ballistics.SHELL) && !source.isOf(net.minecraft.entity.damage.DamageTypes.GENERIC_KILL)) return false;
		if (source.getAttacker() instanceof WatcherEntity || source.getAttacker() instanceof GiantEntity) return false;
		boolean shell = source.isOf(Ballistics.SHELL);
		if (shell) amount *= 5; // this is what tanks are for
		else if (!source.isOf(Ballistics.BULLET) && !source.isOf(net.minecraft.entity.damage.DamageTypes.GENERIC_KILL)) amount *= 0.4F; // swords and arrows
		timeUntilRegen = 0;
		float before = getHealth();
		if (!super.damage(w, source, source.isOf(net.minecraft.entity.damage.DamageTypes.GENERIC_KILL) ? amount : amount / tough)) return false;
		if (!getPassengerList().isEmpty()) squeezed += (int) amount;
		if (isDead()) {
			dies(w, source.getAttacker() instanceof ServerPlayerEntity p ? p : null);
			return true;
		}
		float all = getMaxHealth();
		int was = MathHelper.ceil(before / all * 4), now = MathHelper.ceil(getHealth() / all * 4);
		if (firm == 0) legs += shell ? (int) (amount * 0.6F) : 0;
		if ((now < was || legs > 700) && act() != KNEEL) kneel(w);
		return true;
	}

	/** Told where the next hit lands, just before it does. */
	public void hit(Where where, float amount, boolean player) {
		if (where == Where.LEG && firm == 0) legs += (int) (amount * (player ? 2 : 0.6F)); // a garrison alone does not bring it down for good
		if (where == Where.HEART && random.nextInt(4) == 0) noise(low() ? "gore" : "bells", low() ? 1.6F : 2.4F, 1.5F + random.nextFloat() * 0.3F, 90);
	}

	private void kneel(ServerWorld w) {
		legs = 0;
		firm = 170 + 20 * 14;
		rush = 0;
		if (!getPassengerList().isEmpty()) letGo(w, false);
		act(KNEEL);
		cooldown = 200;
		noise(kind.sound, 5F, 0.8F, 180);
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(this) < 80 * 80) p.sendMessage(net.minecraft.text.Text.literal(low() ? "It is down. Get behind it: its back is open." : "It is on its knees. Shoot the bell.").formatted(net.minecraft.util.Formatting.GOLD), true);
	}

	private void dies(ServerWorld w, ServerPlayerEntity by) {
		if (!getPassengerList().isEmpty()) letGo(w, false);
		act(DEAD);
		setVelocity(Vec3d.ZERO);
		noise(kind.sound, 8F, 0.4F, 260);
		if (horde != null) horde.fell(this, by);
	}

	@Override
	protected void updatePostDeath() {
		if (!(getEntityWorld() instanceof ServerWorld w)) return;
		corpse++;
		setVelocity(Vec3d.ZERO);
		if (corpse == 42) { // it does not fall on nothing
			noise("blast_far", 5F, 0.5F, 240);
			for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(this) < 70 * 70) Net.effect(p, "shake", 34);
			Vec3d mid = low() ? out(3, 0, 0) : out(0, 0, random.nextBoolean() ? 6 : -6);
			for (int i = 0; i < 5; i++) w.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX() + (mid.x - getX()) * i / 3, getY() + 0.5, getZ() + (mid.z - getZ()) * i / 3, 12, 2, 0.5, 2, 0.03);
			Gore.burst(w, this, 60);
		}
		if (corpse > 20 * Math.max(60, DnConfig.get().monsters.bodiesStay) && (w.getClosestPlayer(this, 60) == null || corpse > 20 * 900)) discard();
	}

	public void noise(String id, float volume, float pitch, double reach) {
		if (!(getEntityWorld() instanceof ServerWorld w)) return;
		Vec3d at = Mc.pos(this).add(0, getHeight() * 0.7, 0);
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(this) < reach * reach) Net.sound(p, id, at, volume, pitch);
	}

	@Override
	public boolean shouldRender(double squaredDistance) {
		return squaredDistance < 320 * 320;
	}

	/** There is too much of it to burn. */
	@Override
	public boolean isFireImmune() {
		return true;
	}

	@Override
	public boolean doesRenderOnFire() {
		return false;
	}

	/** It does not wait for anybody to come back. */
	@Override
	public boolean shouldSave() {
		return false;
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
		return true;
	}

	@Override
	public boolean isClimbing() {
		return false;
	}
}
