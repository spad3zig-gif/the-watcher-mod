package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.event.Gore;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.War;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.LongDoorInteractGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.Merchant;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;

/**
 * Everybody in the war who is not a player: soldiers, officers, medics, and the people who live behind them. What they
 * belong to and what they do are data, so one body can be any of them. They are never saved; the war puts them back.
 */
public class SoldierEntity extends PathAwareEntity implements Merchant {
	public enum Role {
		MILITIA(30, 0.10F, true), REGULAR(40, 0.45F, true), ELITE(60, 0.65F, true), OFFICER(60, 0.65F, true), MEDIC(40, 0.45F, true), SNIPER(40, 0.45F, true), GUNNER(60, 0.65F, true),
		CIVILIAN(20, 0, false), TRADER(40, 0.2F, false), OFFICIAL(50, 0.2F, false), DOCTOR(30, 0, false), PRISONER(16, 0, false), REFUGEE(18, 0, false), DESERTER(30, 0.2F, true), WOUNDED(10, 0, false), HITCHHIKER(1000, 0, false), FAKE(60, 0.2F, false);

		public final int health;
		public final float armor;
		public final boolean fights;

		Role(int health, float armor, boolean fights) {
			this.health = health;
			this.armor = armor;
			this.fights = fights;
		}
	}

	public static final int NORMAL = 0, AIMING = 1, DOWN = 2, SURRENDER = 3, SITTING = 4, LYING = 5, SALUTE = 6, HELD = 7,
			/** Leaning over somebody with both hands out, and on their knees with both hands up. */
			REACH = 8, WORSHIP = 9;
	/** Bits of {@link #LIMBS}. */
	public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16;

	/** Only for showing: how whoever is looking at them has seen them move so far. */
	public Object motion;
	private static final TrackedData<Integer> FACTION = DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> ROLE = DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> LIMBS = DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> STANCE = DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> LOOK = DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);
	/** What their side has given them to wear, 0 to 3, and 4 more for somebody who has been through a lot. */
	private static final TrackedData<Integer> KIT = DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> FEELING = DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);
	/** What somebody is going through, for anybody who looks at them or hears them. */
	public static final int CALM = 0, HAPPY = 1, ANGRY = 2, SCARED = 3, HURT = 4, SAD = 5, TIRED = 6;

	/** The town this one belongs to, or -1. */
	public int site = -1;
	/** Came to take the town rather than to hold it. */
	public boolean attacker;
	/** Where it stands when nothing is happening, and where it has been told to go. */
	public Vec3d post, orders;
	public SoldierEntity leader;
	public GunItem.Kind gun;
	/** For somebody who is part of a mission: who he shoots at, whatever the war says. */
	public java.util.function.Predicate<ServerPlayerEntity> foe;
	/** Players this one has personal reasons to shoot at. */
	private ServerPlayerEntity grudge;
	private long grudgeUntil;
	private Ballistics.Part lastPart = Ballistics.Part.CHEST;
	private float lastAmount;
	private boolean lastHeavy;
	/** Not from any town: somebody's army is lending him. */
	public static final int CAMPAIGN = -8;
	/** Which army he belongs to and which of them he is, or -1. */
	public int army = -1, trooper;
	private Vec3d station;
	private double stationPace = 1;
	private int stunned, bleedOut, spoke, warned, nerve = 100, treat;
	private PlayerEntity customer;
	/** What the last thing that happened did to them, and for how long it lasts. */
	private int felt;
	private long feltUntil, talkUntil;
	/** Something is close that nobody has a word for. */
	private boolean dread;
	/** Snatched up on the way out of the door, and put back afterwards. */
	private boolean borrowed;
	private TradeOfferList offers;
	public boolean shotWarning;

	public SoldierEntity(EntityType<? extends PathAwareEntity> type, World world) {
		super(type, world);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder b) {
		super.initDataTracker(b);
		b.add(FACTION, Faction.FREE_CAMPS.ordinal());
		b.add(ROLE, Role.MILITIA.ordinal());
		b.add(LIMBS, 0);
		b.add(STANCE, NORMAL);
		b.add(LOOK, 0);
		b.add(FEELING, 0);
		b.add(KIT, 0);
	}

	public Faction faction() {
		return Faction.at(dataTracker.get(FACTION));
	}

	public Role role() {
		return Role.values()[Math.floorMod(dataTracker.get(ROLE), Role.values().length)];
	}

	public int limbs() {
		return dataTracker.get(LIMBS);
	}

	/** Not a person any more: something the ground remembers. Cannot touch or be touched. */
	public void shade() {
		dataTracker.set(LOOK, look() | 64);
		setAiDisabled(true);
		setInvulnerable(true);
		noClip = true;
		setNoGravity(true);
	}

	public boolean isShade() {
		return (look() & 64) != 0;
	}

	@Override
	public boolean canHit() {
		return !isShade() && super.canHit();
	}

	public int stance() {
		return dataTracker.get(STANCE);
	}

	/** Which face, build and voice. Odd is a woman's voice. */
	public int look() {
		return dataTracker.get(LOOK);
	}

	public int feeling() {
		return dataTracker.get(FEELING) & 7;
	}

	/** While their mouth is moving. */
	public boolean talking() {
		return (dataTracker.get(FEELING) & 8) != 0;
	}

	public void feel(int what, int ticks) {
		long until = getEntityWorld().getTime() + ticks;
		if (what == felt) feltUntil = Math.max(feltUntil, until);
		else {
			felt = what;
			feltUntil = until;
		}
	}

	public void stance(int s) {
		if (stance() != s) dataTracker.set(STANCE, s);
	}

	@Override
	public void onTrackedDataSet(TrackedData<?> data) {
		super.onTrackedDataSet(data);
		if (STANCE.equals(data)) calculateDimensions();
	}

	@Override
	public EntityDimensions getBaseDimensions(EntityPose pose) {
		return switch (stance()) {
			case DOWN, LYING -> EntityDimensions.changing(0.9F, 0.55F).withEyeHeight(0.4F);
			case SITTING, SURRENDER -> EntityDimensions.changing(0.6F, 1.35F).withEyeHeight(1.1F);
			default -> EntityDimensions.changing(0.6F, 1.88F).withEyeHeight(1.66F);
		};
	}

	/** Called once, straight after it is made. */
	/** Gives somebody a place in a formation, and keeps them to it whatever else they had in mind. @param at null to let them think for themselves */
	public void station(Vec3d at, double pace) {
		boolean moved = at != null && (station == null || station.squaredDistanceTo(at) > 1.2);
		station = at;
		stationPace = pace;
		if (at == null || stance() == DOWN || stance() == SURRENDER) return;
		if (stance() == SITTING || stance() == LYING || stance() == SALUTE) stance(NORMAL);
		post = at;
		orders = null;
		if (moved || getNavigation().isIdle()) getNavigation().startMovingTo(at.x, at.y, at.z, pace);
	}

	public Vec3d station() {
		return station;
	}

	public void look(int k) {
		dataTracker.set(LOOK, k & 63);
	}

	@Override
	protected net.minecraft.entity.ai.pathing.EntityNavigation createNavigation(World world) {
		return new net.minecraft.entity.ai.pathing.MobNavigation(this, world) {
			@Override
			public boolean startMovingTo(double x, double y, double z, double speed) {
				Vec3d s = station;
				if (s == null) return super.startMovingTo(x, y, z, speed);
				double dx = s.x - getX(), dz = s.z - getZ();
				return dx * dx + dz * dz < 0.6 && Math.abs(s.y - getY()) < 1.6 || super.startMovingTo(s.x, s.y, s.z, stationPace);
			}

			@Override
			public boolean startMovingTo(Entity e, double speed) {
				return station == null ? super.startMovingTo(e, speed) : startMovingTo(0, 0, 0, speed);
			}
		};
	}

	public SoldierEntity enlist(Faction f, Role r, int site) {
		dataTracker.set(FACTION, f.ordinal());
		dataTracker.set(ROLE, r.ordinal());
		dataTracker.set(LOOK, random.nextInt(64));
		this.site = site;
		post = Mc.pos(this);
		var max = getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.MAX_HEALTH);
		if (max != null) max.setBaseValue(r.health);
		setHealth(r.health);
		gun = r.fights ? weapon(f, r) : null;
		if (gun != null) equipStack(EquipmentSlot.MAINHAND, new ItemStack(ModItems.gun(gun)));
		else if (r.fights) equipStack(EquipmentSlot.MAINHAND, new ItemStack(f == Faction.FORSAKEN ? ModItems.HOOK_AXE : ModItems.CLEAVER));
		for (EquipmentSlot s : EquipmentSlot.values()) setEquipmentDropChance(s, 0F);
		return this;
	}

	/** Better things than they were called up with. @param kit 0 to 3 */
	public SoldierEntity outfit(int kit, boolean veteran) {
		dataTracker.set(KIT, Math.max(0, Math.min(3, kit)) + (veteran ? 4 : 0));
		if (kit >= 2 && role().fights && role() != Role.MEDIC && role() != Role.OFFICER && (gun == GunItem.Kind.PISTOL || gun == GunItem.Kind.SHOTGUN)) { // nobody goes into it with a pistol any more
			gun = random.nextInt(3) == 0 ? GunItem.Kind.SMG : GunItem.Kind.RIFLE;
			equipStack(EquipmentSlot.MAINHAND, new ItemStack(ModItems.gun(gun)));
		}
		return this;
	}

	public int kit() {
		return dataTracker.get(KIT) & 3;
	}

	public boolean veteran() {
		return (dataTracker.get(KIT) & 4) != 0;
	}

	private GunItem.Kind weapon(Faction f, Role r) {
		int k = random.nextInt(10);
		if (r == Role.SNIPER) return f == Faction.SALT_REPUBLIC ? GunItem.Kind.LONG_GLASS : f == Faction.ALDER_RANGERS ? GunItem.Kind.QUIET_BOW : GunItem.Kind.SNIPER;
		if (r == Role.MEDIC) return GunItem.Kind.PISTOL;
		if (f == Faction.FORSAKEN) return k < 2 ? GunItem.Kind.SHOTGUN : null;
		if (f == Faction.HEARTHLESS) return k < 3 ? GunItem.Kind.SAWN_OFF : null;
		if (r == Role.GUNNER) return f == Faction.IRONMOUTH_UNION ? GunItem.Kind.FLAMETHROWER : GunItem.Kind.MACHINE_GUN;
		if (r != Role.MILITIA && k < 3) switch (f) {
			case COLLECTORS -> { return GunItem.Kind.STUNNER; }
			case NINTH_DIVISION -> { return GunItem.Kind.MARKSMAN; }
			case LANTERN_GUARD -> { return GunItem.Kind.FLARE_RIFLE; }
			case HOLLOW_CROWN -> { return GunItem.Kind.LANCE_GUN; }
			case VESPER_INSTITUTE -> { return GunItem.Kind.SYRINGE_RIFLE; }
			case DROWNED_FLEET -> { return GunItem.Kind.HARPOON; }
			case PALE_ROAD -> { return GunItem.Kind.REPEATER; }
			case BLACK_ORCHARD -> { return GunItem.Kind.GAS_LAUNCHER; }
			case GLASS_EYE -> { return GunItem.Kind.WHISPER; }
			case ALDER_RANGERS -> { return GunItem.Kind.QUIET_BOW; }
			default -> { }
		}
		if (r == Role.MILITIA || r == Role.DESERTER) return k < 5 ? GunItem.Kind.PISTOL : k < 8 ? GunItem.Kind.SHOTGUN : GunItem.Kind.RIFLE;
		if (r == Role.OFFICER) return GunItem.Kind.PISTOL;
		if (f == Faction.GLASS_EYE) return GunItem.Kind.WHISPER;
		return k < 5 ? GunItem.Kind.RIFLE : k < 7 ? GunItem.Kind.SMG : k < 9 ? GunItem.Kind.SHOTGUN : GunItem.Kind.MACHINE_GUN;
	}

	/** What stops a bullet there. Nobody below elite has a helmet worth the name. */
	public float armor(Ballistics.Part part) {
		float a = Math.min(0.78F, role().armor + (part == Ballistics.Part.HEAD ? 0 : kit() * 0.06F));
		if (part == Ballistics.Part.HEAD) return role() == Role.ELITE || role() == Role.GUNNER || role() == Role.OFFICER ? a * 0.7F : a * 0.4F;
		if (part == Ballistics.Part.ARM || part == Ballistics.Part.LEG) return a * 0.5F;
		return faction() == Faction.HOLLOW_CROWN ? Math.min(0.8F, a + 0.15F) : a;
	}

	@Override
	protected void initGoals() {
		goalSelector.add(0, new SwimGoal(this));
		goalSelector.add(1, new LongDoorInteractGoal(this, true));
		goalSelector.add(2, new Fight());
		goalSelector.add(5, new Live());
		if (getNavigation() instanceof net.minecraft.entity.ai.pathing.MobNavigation n) n.setCanOpenDoors(true);
	}

	// ---------------------------------------------------------------- who is a friend

	public boolean friendly(Entity e) {
		if (e instanceof SoldierEntity s) return !War.enemies(this, s);
		if (e instanceof ServerPlayerEntity p) return !hates(p);
		if (e instanceof VehicleEntity v) return v.faction() == faction() || v.getFirstPassenger() instanceof ServerPlayerEntity p && !hates(p);
		return !(e instanceof WatcherEntity) && !(e instanceof GiantEntity) && !(e instanceof net.minecraft.entity.mob.Monster);
	}

	public boolean hates(ServerPlayerEntity p) {
		if (p.isCreative() || p.isSpectator() || !p.isAlive() || com.doctornowhere.survival.Survival.untouchable(p)) return false;
		if (foe != null) return foe.test(p) || grudge == p && getEntityWorld().getTime() < grudgeUntil && !com.doctornowhere.mission.Missions.friend(this);
		return grudge == p && getEntityWorld().getTime() < grudgeUntil || War.angry(this, p);
	}

	public void grudge(ServerPlayerEntity p, int seconds) {
		grudge = p;
		grudgeUntil = getEntityWorld().getTime() + seconds * 20L;
	}

	private boolean goodTarget(LivingEntity e) {
		if (e == null || !e.isAlive() || e.getEntityWorld() != getEntityWorld()) return false;
		if (e instanceof SoldierEntity s) return War.enemies(this, s) && s.stance() != SURRENDER && (s.stance() != DOWN || s.role().fights && s.gun != null);
		if (e instanceof ServerPlayerEntity p) return hates(p);
		if (e instanceof GiantEntity) return faction() != Faction.FORSAKEN;
		if (e instanceof WatcherEntity w) return faction() != Faction.FORSAKEN && (w.isHunting() || w.real() && w.squaredDistanceTo(this) < 26 * 26);
		if (e instanceof com.doctornowhere.entity.ForsakenEntity) return faction() != Faction.FORSAKEN;
		if (e instanceof com.doctornowhere.entity.CollectorEntity) return faction() != Faction.COLLECTORS;
		if (!role().fights && (squaredDistanceTo(e) > 24 * 24 || post != null && e.squaredDistanceTo(post) > 40 * 40)) return false; // far enough from home
		return !friendly(e);
	}

	/** Ordinary people who will go out and deal with a zombie in the street, but not with an army. */
	private boolean helps() {
		boolean able = switch (role()) {
			case CIVILIAN, OFFICIAL, DOCTOR, REFUGEE -> true;
			case TRADER -> customer == null;
			default -> false;
		};
		return able && !isAiDisabled() && stance() <= LYING && stance() != DOWN && stance() != SURRENDER && getHealth() > getMaxHealth() * 0.35F && !dread;
	}

	/** The nearest ordinary monster: what comes out at night anywhere, war or no war. */
	private LivingEntity pest(ServerWorld w, double reach) {
		LivingEntity best = null;
		double least = reach * reach;
		int looks = 0;
		for (LivingEntity e : War.pests(w)) {
			double d = squaredDistanceTo(e);
			if (d >= least || !goodTarget(e)) continue;
			if (gun == null && e instanceof net.minecraft.entity.mob.CreeperEntity) {
				if (d < 49) { // not with a shovel
					feel(SCARED, 60);
					Vec3d away = Mc.pos(this).subtract(Mc.pos(e)).multiply(1, 0, 1).normalize().multiply(10);
					if (stance() == SITTING || stance() == LYING) stance(NORMAL);
					getNavigation().startMovingTo(getX() + away.x, getY(), getZ() + away.z, 1.3);
				}
				continue;
			}
			if (gun == null && (e instanceof net.minecraft.entity.mob.GhastEntity || e instanceof net.minecraft.entity.mob.VexEntity || e instanceof net.minecraft.entity.mob.PhantomEntity || e.getY() > getY() + 4)) continue; // out of reach
			if (++looks > 4 || !canSee(e)) continue;
			best = e;
			least = d;
		}
		return best;
	}

	/** Whatever was leaning by the door. */
	private void borrow() {
		if (role().fights || !getMainHandStack().isEmpty() || (limbs() & RIGHT_ARM) != 0) return;
		net.minecraft.item.Item[] all = {net.minecraft.item.Items.IRON_SHOVEL, net.minecraft.item.Items.STONE_AXE, net.minecraft.item.Items.IRON_HOE, ModItems.COMBAT_KNIFE, net.minecraft.item.Items.IRON_PICKAXE, net.minecraft.item.Items.IRON_AXE, net.minecraft.item.Items.WOODEN_SWORD};
		equipStack(EquipmentSlot.MAINHAND, new ItemStack(faction() == Faction.HEARTHLESS ? ModItems.CLEAVER : all[look() % all.length]));
		borrowed = true;
	}

	private void putBack() {
		if (!borrowed) return;
		borrowed = false;
		equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
	}

	private void seek(ServerWorld w) {
		LivingEntity t = getTarget();
		if (t != null && !goodTarget(t)) setTarget(t = null);
		if (stunned > 0) return;
		if (!role().fights) {
			if (t == null && helps() && (t = pest(w, 16)) != null) setTarget(t);
			return;
		}
		double reach = role() == Role.SNIPER ? 80 : 44;
		LivingEntity best = t;
		double least = t == null ? Double.MAX_VALUE : squaredDistanceTo(t) * 0.7;
		int looks = 0;
		for (LivingEntity e : War.combatants(w)) {
			if (e == this || !goodTarget(e)) continue;
			double d = squaredDistanceTo(e);
			if (d > reach * reach || d >= least) continue;
			if (e instanceof ServerPlayerEntity p && p.isSneaking() && d > 14 * 14 && War.combatants(w).size() > 8 && random.nextInt(3) > 0) continue;
			if (++looks > 4 || !canSee(e)) continue;
			best = e;
			least = d;
		}
		if (best == null) best = pest(w, 24); // the war comes first
		if (best != null && best != t) {
			setTarget(best);
			if (best instanceof ServerPlayerEntity) shotWarning = false;
		}
	}

	// ---------------------------------------------------------------- ticking

	@Override
	protected void mobTick(ServerWorld w) {
		super.mobTick(w);
		if (spoke > 0) spoke--;
		if (warned > 0) warned--;
		if (stunned > 0 && --stunned == 0 && stance() == SITTING) stance(NORMAL);
		if ((age + getId()) % 15 == 0) seek(w);
		if ((age + getId()) % 5 == 0) feelings(w);
		if (stance() == DOWN && role().fights) {
			if ((age & 7) == 0) w.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK, net.minecraft.block.Blocks.REDSTONE_BLOCK.getDefaultState()), getX(), getY() + 0.2, getZ(), 2, 0.2, 0.05, 0.2, 0);
			if (age % 120 == 0) say("hurt", 1F);
			if (--bleedOut <= 0) damage(w, Ballistics.source(w, Ballistics.BLED, null), 1000F);
		}
		if (role() == Role.HITCHHIKER && age > 20 * 300) discard();
		if (age % 20 == 0) crowdTalk(w);
	}

	private void crowdTalk(ServerWorld w) {
		if (spoke > 0 || stance() == LYING || stance() >= REACH) return;
		int f = feeling();
		boolean busy = getTarget() != null, crying = f == SAD && felt == SAD;
		if (random.nextInt(dread ? 6 : busy ? 14 : crying ? 14 : stance() == SURRENDER ? 10 : 60) != 0) return;
		PlayerEntity near = w.getClosestPlayer(this, busy || dread ? 40 : 12);
		if (near == null || !War.voiceFree(w, this)) return;
		if (role() == Role.WOUNDED || role() == Role.PRISONER || role() == Role.REFUGEE || role() == Role.DESERTER || role() == Role.FAKE || role() == Role.HITCHHIKER) say("line", 1F);
		else if (stance() == SURRENDER) say("plead", 1.2F);
		else if (dread && (!busy || random.nextInt(3) > 0)) say("scared", 1.6F);
		else if (busy && !role().fights) say("hurt", 1F); // they are not soldiers, and it shows
		else if (busy) say(getTarget() instanceof ServerPlayerEntity && random.nextBoolean() ? "angry" : "fight", 1.6F);
		else if (crying) say("grief", 1F);
		else if (f == HAPPY && felt == HAPPY && random.nextInt(3) == 0 && near.distanceTo(this) > 4) say("win", 1.2F);
		else {
			String cat = Talk.now(this, near.distanceTo(this) < 6 && near instanceof ServerPlayerEntity p ? p : null);
			say(cat != null ? cat : w.isNight() ? "night" : random.nextInt(3) == 0 ? "hi" : random.nextBoolean() ? "rumor" : "idle", 1F);
		}
	}

	/** One of its lines, in its own voice, to everyone who could hear it. */
	public void say(String cat, float volume) {
		spoke = 160;
		int t = Talk.say(this, cat, volume);
		talkUntil = getEntityWorld().getTime() + t;
		switch (cat) { // the face goes with the voice
			case "hurt" -> feel(HURT, t + 20);
			case "scared", "plead" -> feel(SCARED, t + 60);
			case "angry" -> feel(ANGRY, t + 120);
			case "warn" -> feel(ANGRY, t + 40);
			case "grief" -> feel(SAD, t + 300);
			case "win" -> feel(HAPPY, t + 200);
			case "known", "join" -> feel(HAPPY, t + 80);
			case "hi", "trade" -> {
				if (faction().attitude == Faction.Attitude.WELCOME && felt != SAD) feel(HAPPY, t + 30);
			}
			case "after", "ash", "cold" -> feel(TIRED, t + 60);
			default -> { }
		}
	}

	/** Four times a second: what shows. */
	private void feelings(ServerWorld w) {
		long now = w.getTime();
		if ((age + getId()) % 20 == 0) {
			dread = false;
			if (faction() != Faction.FORSAKEN && role() != Role.FAKE && role() != Role.HITCHHIKER) for (LivingEntity e : War.combatants(w)) if (e instanceof WatcherEntity m) {
				double d = squaredDistanceTo(m);
				if (d < 22 * 22 && (d < 64 || canSee(m))) dread = true;
			}
		}
		int f = now < feltUntil ? felt : CALM, s = stance();
		War war = War.get();
		if (now >= feltUntil) felt = CALM;
		if (s == DOWN || role() == Role.WOUNDED) f = HURT;
		else if (f == HURT) { } // for as long as it lasts, nothing else matters
		else if (s == SURRENDER || dread) f = SCARED;
		else if (getTarget() != null) f = f == SCARED || role().fights && nerve < 30 && faction() != Faction.FORSAKEN ? SCARED : ANGRY;
		else if (f == CALM) {
			if (role() == Role.PRISONER || role() == Role.REFUGEE) f = SAD;
			else if (faction() == Faction.FORSAKEN || role() == Role.HITCHHIKER) f = HAPPY;
			else if (war != null && w == war.world && site >= 0) {
				if (war.battles.containsKey(site)) f = role().fights ? ANGRY : SCARED;
				else if (role() != Role.TRADER && war.save.towns.containsKey(site) && war.day() - war.save.towns.get(site).fought <= 1 && war.save.towns.get(site).fought >= 0) f = TIRED;
			}
		}
		int all = f | (now < talkUntil ? 8 : 0);
		if (dataTracker.get(FEELING) != all) dataTracker.set(FEELING, all);
	}

	public void stun(int ticks) {
		stunned = ticks;
		stance(SITTING);
		getNavigation().stop();
		setTarget(null);
	}

	public boolean isStunned() {
		return stunned > 0;
	}

	// ---------------------------------------------------------------- being hurt

	/** Told where the next hit lands, just before it does. */
	public void struck(Ballistics.Part part, float amount, boolean heavy) {
		lastPart = part;
		lastAmount = amount;
		lastHeavy = heavy;
	}

	private void lose(int limb) {
		if ((limbs() & limb) != 0) return;
		dataTracker.set(LIMBS, limbs() | limb);
		if (getEntityWorld() instanceof ServerWorld w) {
			GibEntity.throwPart(w, this, limb);
			Gore.burst(w, this, 40);
		}
	}

	@Override
	public boolean damage(ServerWorld world, DamageSource source, float amount) {
		if (role() == Role.HITCHHIKER) {
			if (source.getAttacker() instanceof ServerPlayerEntity) {
				Gore.burst(world, this, 0);
				discard();
			}
			return false;
		}
		Entity by = source.getAttacker();
		if (by instanceof SoldierEntity s && !War.enemies(this, s)) return false;
		if (by instanceof ServerPlayerEntity p) {
			if (role() == Role.FAKE) {
				War.reveal(this, p);
				return false;
			}
			boolean stray = War.stray(this, p), told = false;
			if (!stray) {
				War.crime(this, p, false);
				grudge(p, 120);
			}
			if (!stray) for (SoldierEntity o : world.getEntitiesByClass(SoldierEntity.class, getBoundingBox().expand(24), o -> o != this && !War.enemies(this, o))) if (o.canSee(this)) {
				o.grudge(p, 90);
				o.feel(ANGRY, 400);
				if (!told && o.spoke <= 60 && !o.ownWords() && War.voiceFree(world, o)) {
					told = true;
					o.say("angry", 1.5F);
				}
			}
		}
		boolean gore = DnConfig.get().environment.bloodLikeEffects;
		boolean blast = source.isIn(net.minecraft.registry.tag.DamageTypeTags.IS_EXPLOSION) || source.isOf(Ballistics.SHELL);
		boolean ok = super.damage(world, source, amount);
		if (!ok) return false;
		feel(HURT, 30);
		if (by instanceof LivingEntity l && isAlive() && goodTarget(l)) setTarget(l);
		if (gore && blast && amount > 14) for (int limb : new int[]{RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG}) if (random.nextInt(3) == 0) lose(limb);
		if (gore && source.isOf(Ballistics.BULLET) && (lastHeavy || lastAmount > 15 || !isAlive() && lastAmount > 9)) switch (lastPart) {
			case HEAD -> {
				if (!isAlive()) lose(HEAD);
			}
			case ARM -> lose(random.nextBoolean() ? RIGHT_ARM : LEFT_ARM);
			case LEG -> lose(random.nextBoolean() ? RIGHT_LEG : LEFT_LEG);
			default -> { }
		}
		if (!isAlive()) return true;
		if ((limbs() & RIGHT_ARM) != 0 && gun != null) { // it drops the gun and runs
			dropStack(world, getMainHandStack().copy());
			equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			gun = null;
			nerve = 0;
		}
		if ((limbs() & (RIGHT_LEG | LEFT_LEG)) != 0 && stance() != DOWN) goDown(400);
		else if (role().fights && getHealth() < getMaxHealth() * 0.18F && stance() != DOWN && random.nextInt(3) == 0) goDown(600);
		if (spoke <= 60 && random.nextInt(3) == 0) say("hurt", 1.4F);
		nerve -= (int) (amount * 0.7);
		return true;
	}

	/** On the ground, and for how long he will last there. */
	public void goDown(int bleed) {
		stance(DOWN);
		bleedOut = bleed;
		getNavigation().stop();
	}

	/** Set back on their feet by a medic, a doctor or a kind stranger. */
	public void patch() {
		if (stance() == DOWN && (limbs() & (RIGHT_LEG | LEFT_LEG)) == 0) stance(NORMAL);
		bleedOut = 20 * 240;
		heal(getMaxHealth() * 0.4F);
	}

	/** Roles that only ever say their own things. */
	private boolean ownWords() {
		return switch (role()) {
			case WOUNDED, PRISONER, REFUGEE, DESERTER, FAKE, HITCHHIKER -> true;
			default -> false;
		};
	}

	/** @param by whoever did it, if anybody did */
	public void lostFriend(SoldierEntity dead, Entity by) {
		boolean officer = dead.role() == Role.OFFICER;
		nerve -= officer ? 35 : 9;
		if (stance() != DOWN && squaredDistanceTo(dead) < 12 * 12 && canSee(dead)) {
			boolean murder = by instanceof ServerPlayerEntity;
			feel(murder ? ANGRY : SAD, 20 * 40);
			if (spoke <= 60 && !ownWords() && random.nextInt(3) == 0 && getEntityWorld() instanceof ServerWorld w && War.voiceFree(w, this)) say(murder ? "angry" : "grief", 1.4F);
		}
		if (nerve < 25 && stance() == NORMAL && role().fights && faction() != Faction.FORSAKEN && faction() != Faction.COLLECTORS && random.nextInt(4) == 0) {
			stance(SURRENDER);
			setTarget(null);
			getNavigation().stop();
		}
	}

	@Override
	public void onDeath(DamageSource source) {
		if (!(getEntityWorld() instanceof ServerWorld w) || isRemoved()) {
			super.onDeath(source);
			return;
		}
		if (source.getAttacker() instanceof ServerPlayerEntity p && !War.stray(this, p)) War.crime(this, p, true);
		War.died(this, source.getAttacker());
		playSound(SoundEvents.ENTITY_PLAYER_DEATH, 1F, 0.8F + random.nextFloat() * 0.25F);
		if (DnConfig.get().environment.bloodLikeEffects) Gore.burst(w, this, 50);
		CorpseEntity.leave(w, this, Loot.pockets(this, random));
		discard();
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.ENTITY_PLAYER_HURT;
	}

	/** People on loan from an army are written down with it, and never a second time with the land they stand on. */
	@Override
	public boolean shouldSave() {
		return site != CAMPAIGN && super.shouldSave();
	}

	@Override
	public boolean cannotDespawn() {
		return true;
	}

	@Override
	public boolean canImmediatelyDespawn(double distance) {
		return false;
	}

	// ---------------------------------------------------------------- talking and trading

	@Override
	protected ActionResult interactMob(PlayerEntity player, Hand hand) {
		if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
		if (!(player instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
		return Talk.interact(this, p) ? ActionResult.SUCCESS : ActionResult.PASS;
	}

	@Override
	public void setCustomer(@Nullable PlayerEntity c) {
		customer = c;
	}

	@Override
	public PlayerEntity getCustomer() {
		return customer;
	}

	@Override
	public TradeOfferList getOffers() {
		if (offers == null) offers = Loot.offers(this, random);
		return offers;
	}

	public void restock() {
		offers = null;
	}

	@Override
	public void setOffersFromServer(TradeOfferList o) {
		offers = o;
	}

	@Override
	public void trade(TradeOffer o) {
		o.use();
		if (customer instanceof ServerPlayerEntity p) War.traded(this, p, o);
	}

	@Override
	public void onSellingItem(ItemStack stack) { }

	@Override
	public int getExperience() {
		return 0;
	}

	@Override
	public void setExperienceFromServer(int experience) { }

	@Override
	public boolean isLeveledMerchant() {
		return false;
	}

	@Override
	public SoundEvent getYesSound() {
		return SoundEvents.ENTITY_ITEM_PICKUP;
	}

	@Override
	public boolean canInteract(PlayerEntity player) {
		return isAlive() && customer == player && player.squaredDistanceTo(this) < 64;
	}

	@Override
	public boolean isClient() {
		return getEntityWorld().isClient();
	}

	// ---------------------------------------------------------------- fighting

	private final class Fight extends Goal {
		private int aim, burst, repath, hide, lost;
		private double side = random.nextBoolean() ? 1 : -1;

		Fight() {
			setControls(EnumSet.of(Control.MOVE, Control.LOOK));
		}

		@Override
		public boolean canStart() {
			LivingEntity t = getTarget();
			return t != null && t.isAlive() && stance() != SURRENDER && stunned <= 0 && (gun != null || !getMainHandStack().isEmpty() || nerve > 20);
		}

		@Override
		public boolean shouldRunEveryTick() {
			return true;
		}

		@Override
		public void start() {
			if (role().fights) return;
			if (stance() == SITTING || stance() == LYING || stance() == SALUTE) stance(NORMAL);
			borrow();
		}

		@Override
		public void stop() {
			putBack();
			LivingEntity t = getTarget();
			if (!role().fights && isAlive() && (t == null || !t.isAlive()) && felt != SCARED) feel(HAPPY, 100);
			aim = 0;
			if (stance() == AIMING) stance(NORMAL);
			setSprinting(false);
		}

		@Override
		public void tick() {
			LivingEntity t = getTarget();
			if (t == null || !(getEntityWorld() instanceof ServerWorld w)) return;
			getLookControl().lookAt(t, 40, 40);
			double d = distanceTo(t);
			if (gun == null) {
				melee(w, t, d);
				return;
			}
			boolean see = canSee(t);
			lost = see ? 0 : lost + 1;
			double reach = gun.scatter() ? 13 : gun == GunItem.Kind.FLAMETHROWER ? 9 : role() == Role.SNIPER ? 78 : Math.min(38, gun.range * 0.7);
			boolean down = stance() == DOWN;
			if (!down && --repath <= 0) {
				repath = 14 + random.nextInt(16);
				boolean hurt = getHealth() < getMaxHealth() * 0.45F;
				if (hurt && see && hide <= 0) {
					Vec3d cover = cover(w, t);
					hide = 80;
					if (cover != null) getNavigation().startMovingTo(cover.x, cover.y, cover.z, 1.35);
				} else if (!see || d > reach) {
					Vec3d to = Mc.pos(t);
					if (d > 14 && random.nextInt(3) == 0) { // round the side
						Vec3d v = to.subtract(Mc.pos(SoldierEntity.this)).normalize();
						to = to.add(-v.z * side * 9, 0, v.x * side * 9);
					}
					if (lost > 200) setTarget(null);
					else getNavigation().startMovingTo(to.x, to.y, to.z, 1.2);
				} else if (d < (t instanceof GiantEntity ? 11 : 6) && !gun.scatter()) {
					Vec3d away = Mc.pos(SoldierEntity.this).subtract(Mc.pos(t)).multiply(1, 0, 1).normalize().multiply(6);
					getNavigation().startMovingTo(getX() + away.x, getY(), getZ() + away.z, 1.1);
				} else if (random.nextInt(3) == 0) {
					if (random.nextInt(4) == 0) side = -side;
					Vec3d v = Mc.pos(t).subtract(Mc.pos(SoldierEntity.this)).normalize();
					getNavigation().startMovingTo(getX() - v.z * side * 4, getY(), getZ() + v.x * side * 4, 0.9);
				} else getNavigation().stop();
			}
			if (hide > 0) hide--;
			if (!see || d > reach + 6) {
				if (stance() == AIMING) stance(NORMAL);
				aim = Math.min(aim, 0);
				return;
			}
			if (!down) stance(AIMING);
			aim++;
			int need = role() == Role.SNIPER ? 55 : role() == Role.ELITE || role() == Role.OFFICER || role() == Role.GUNNER ? 14 : 24;
			if (role() == Role.SNIPER && t instanceof ServerPlayerEntity && aim > 14 && aim % 4 == 0) glint(w, t);
			if (aim < need) return;
			fire(w, t, d);
			if (gun == GunItem.Kind.SMG || gun == GunItem.Kind.MACHINE_GUN || gun == GunItem.Kind.FLAMETHROWER) {
				if (++burst < (gun == GunItem.Kind.SMG ? 6 : 10)) aim = need - 3;
				else {
					burst = 0;
					aim = -25 - random.nextInt(25);
				}
			} else aim = need - Math.max(10, gun.cooldown) - 6 - random.nextInt(16);
		}

		private void glint(ServerWorld w, LivingEntity t) {
			Vec3d e = getEyePos();
			w.spawnParticles(ParticleTypes.END_ROD, e.x, e.y, e.z, 1, 0, 0, 0, 0);
		}

		private void fire(ServerWorld w, LivingEntity t, double d) {
			Vec3d eye = getEyePos();
			double low = t.getHeight() * (0.45 + random.nextDouble() * 0.35);
			Vec3d at = t instanceof GiantEntity g ? g.act() == GiantEntity.KNEEL || random.nextInt(4) == 0 ? g.heart() : Mc.pos(g).add(0, 3 + random.nextInt(6), 0) : Mc.pos(t).add(t.getVelocity().multiply(d / 40)).add(0, low, 0);
			double skill = role() == Role.ELITE || role() == Role.SNIPER ? 0.6 : role() == Role.MILITIA || role() == Role.DESERTER ? 1.5 : 1;
			double spread = (0.022 + d * 0.0011) * skill * (t.isSprinting() ? 1.5 : 1) * (t.isSneaking() ? 1.15 : 1) * (gun == GunItem.Kind.SMG || gun == GunItem.Kind.MACHINE_GUN ? 1.4 : 1);
			if ((limbs() & LEFT_ARM) != 0) spread *= 2;
			if (t instanceof ServerPlayerEntity && !shotWarning && d > 7 && !DnConfig.get().war.difficulty.equals("nightmare")) {
				shotWarning = true;
				Vec3d v = at.subtract(eye).normalize();
				at = at.add(-v.z * 1.3 * side, 0.9, v.x * 1.3 * side); // past your ear
				spread = 0;
			}
			Ballistics.shoot(w, SoldierEntity.this, eye, at.subtract(eye).normalize(), gun, spread, 1F, gun.is(GunItem.Trait.SILENT));
		}

		private void melee(ServerWorld w, LivingEntity t, double d) {
			if (getMainHandStack().isEmpty() && nerve < 40) { // nothing left to fight with
				if (--repath <= 0) {
					repath = 20;
					Vec3d away = Mc.pos(SoldierEntity.this).subtract(Mc.pos(t)).multiply(1, 0, 1).normalize().multiply(14);
					getNavigation().startMovingTo(getX() + away.x, getY(), getZ() + away.z, 1.3);
				}
				return;
			}
			if (stance() == DOWN) return;
			if (!role().fights && getHealth() < getMaxHealth() * 0.35F) { // enough
				feel(SCARED, 200);
				setTarget(null);
				Vec3d away = Mc.pos(SoldierEntity.this).subtract(Mc.pos(t)).multiply(1, 0, 1).normalize().multiply(14);
				getNavigation().startMovingTo(getX() + away.x, getY(), getZ() + away.z, 1.35);
				return;
			}
			if (--repath <= 0) {
				repath = 8;
				getNavigation().startMovingTo(t, 1.35);
			}
			if (aim > 0) aim--;
			if (d < 2.4 && aim <= 0 && canSee(t)) {
				aim = 24;
				swingHand(Hand.MAIN_HAND);
				float hit = !role().fights ? 6 : faction() == Faction.HEARTHLESS ? 11 : 9;
				if (t instanceof ServerPlayerEntity p && !p.isBlocking()) hit *= DnConfig.get().war.difficulty.equals("story") ? 0.5F : 1F;
				Ballistics.maul(w, t, SoldierEntity.this, hit);
			}
		}

		private Vec3d cover(ServerWorld w, LivingEntity from) {
			for (int i = 0; i < 8; i++) {
				double a = random.nextDouble() * Math.PI * 2, r = 3 + random.nextDouble() * 6;
				var spot = Mc.standNear(w, new Vec3d(getX() + Math.cos(a) * r, getY(), getZ() + Math.sin(a) * r), 2F);
				if (spot.isEmpty()) continue;
				if (w.raycast(new RaycastContext(from.getEyePos(), spot.get().add(0, 0.8, 0), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, SoldierEntity.this)).getType() == HitResult.Type.BLOCK) return spot.get();
			}
			return null;
		}
	}

	// ---------------------------------------------------------------- the rest of the day

	private final class Live extends Goal {
		private int wait, stuck;

		Live() {
			setControls(EnumSet.of(Control.MOVE, Control.LOOK));
		}

		@Override
		public boolean canStart() {
			return true;
		}

		@Override
		public void tick() {
			if (!(getEntityWorld() instanceof ServerWorld w)) return;
			if (stance() == DOWN || stance() == HELD || stance() == SURRENDER || stunned > 0) return;
			if (stance() == AIMING) stance(NORMAL);
			if (role() == Role.MEDIC && help(w)) return;
			if (orders != null) { // marching
				if (squaredDistanceTo(orders) < 16) {
					orders = null;
					post = Mc.pos(SoldierEntity.this);
				} else if (getNavigation().isIdle() || age % 60 == 0) {
					Vec3d step = orders;
					double d = Math.sqrt(squaredDistanceTo(orders));
					if (d > 24) step = Mc.pos(SoldierEntity.this).lerp(orders, 22 / d); // paths are only found over a short way
					int top = w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) step.x, (int) step.z);
					boolean ok = getNavigation().startMovingTo(step.x, Math.abs(top - getY()) < 12 ? top : getY(), step.z, 1.1);
					if (!ok && ++stuck > 4) {
						stuck = 0;
						getNavigation().startMovingTo(getX() + random.nextInt(17) - 8, getY(), getZ() + random.nextInt(17) - 8, 1.1);
					}
				}
				return;
			}
			if (--wait > 0) return;
			wait = 40 + random.nextInt(80);
			PlayerEntity near = w.getClosestPlayer(SoldierEntity.this, 5);
			if (near != null && random.nextBoolean()) getLookControl().lookAt(near);
			if (post == null) return;
			double far = squaredDistanceTo(post);
			boolean night = w.isNight();
			switch (role()) {
				case CIVILIAN, DOCTOR -> {
					if (night) {
						if (far > 5) getNavigation().startMovingTo(post.x, post.y, post.z, 0.9);
						else stance(LYING);
					} else {
						if (stance() == LYING) stance(NORMAL);
						if (random.nextInt(5) == 0 && role() == Role.CIVILIAN) stance(stance() == SITTING ? NORMAL : SITTING);
						if (stance() == NORMAL) wander(role() == Role.DOCTOR ? 3 : 20, 0.75);
					}
				}
				case TRADER, OFFICIAL, PRISONER, WOUNDED, HITCHHIKER -> {
					if (far > 9 && role() != Role.WOUNDED) getNavigation().startMovingTo(post.x, post.y, post.z, 0.9);
				}
				case REFUGEE, FAKE -> wander(10, 0.8);
				default -> {
					if (stance() == SITTING || stance() == SALUTE) stance(NORMAL);
					int k = random.nextInt(12);
					if (k == 0 && !night) stance(SITTING);
					else if (k == 1 && near != null) stance(SALUTE);
					else wander(12, 0.8);
				}
			}
		}

		private void wander(int reach, double speed) {
			if (random.nextInt(3) == 0) return;
			var to = Mc.standNear(getEntityWorld(), post.add(random.nextInt(reach * 2 + 1) - reach, 0, random.nextInt(reach * 2 + 1) - reach), 2F);
			to.ifPresent(v -> getNavigation().startMovingTo(v.x, v.y, v.z, speed));
		}

		/** Medics go to whoever is down, drag them up and patch them. */
		private boolean help(ServerWorld w) {
			SoldierEntity worst = null;
			for (LivingEntity e : War.combatants(w)) if (e instanceof SoldierEntity s && s != SoldierEntity.this && s.stance() == DOWN && !War.enemies(s, SoldierEntity.this) && squaredDistanceTo(s) < 30 * 30 && (worst == null || squaredDistanceTo(s) < squaredDistanceTo(worst))) worst = s;
			if (worst == null) {
				treat = 0;
				return false;
			}
			if (squaredDistanceTo(worst) > 5) {
				if (age % 15 == 0) getNavigation().startMovingTo(worst, 1.3);
			} else {
				getNavigation().stop();
				getLookControl().lookAt(worst);
				if (age % 8 == 0) swingHand(Hand.MAIN_HAND);
				if (++treat > 50) {
					treat = 0;
					worst.patch();
				}
			}
			return true;
		}
	}

	/** Sixty or so of these at once: never look further for a path than the next street. */
	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, @Nullable EntityData data) {
		EntityData d = super.initialize(world, difficulty, reason, data);
		if (reason == SpawnReason.SPAWN_ITEM_USE) enlist(Faction.ALL[random.nextInt(Faction.ALL.length)], Role.REGULAR, -1);
		return d;
	}

	public static SoldierEntity spawn(ServerWorld w, Vec3d at, Faction f, Role r, int site) {
		SoldierEntity s = ModEntities.SOLDIER.create(w, SpawnReason.EVENT);
		if (s == null) return null;
		s.refreshPositionAndAngles(at.x, at.y, at.z, w.getRandom().nextFloat() * 360F, 0);
		s.enlist(f, r, site);
		return w.spawnEntity(s) ? s : null;
	}

	public Text title() {
		return Text.literal(switch (role()) {
			case MILITIA -> "Militia";
			case REGULAR -> "Soldier";
			case ELITE -> "Elite soldier";
			case OFFICER -> "Officer";
			case MEDIC -> "Medic";
			case SNIPER -> "Sniper";
			case GUNNER -> "Gunner";
			case CIVILIAN -> "Resident";
			case TRADER -> "Trader";
			case OFFICIAL -> "Government official";
			case DOCTOR -> "Doctor";
			case PRISONER -> "Prisoner";
			case REFUGEE, FAKE -> "Refugee";
			case DESERTER -> "Deserter";
			case WOUNDED -> "Wounded soldier";
			case HITCHHIKER -> "Someone";
		});
	}

	public static List<Role> army(WarRoster size) {
		return size.roles;
	}

	/** What a squad is made of, by the size of the town that sends it. */
	public enum WarRoster {
		VILLAGE(Role.MILITIA, Role.MILITIA, Role.OFFICER, Role.MILITIA, Role.MEDIC, Role.MILITIA),
		CITY(Role.REGULAR, Role.OFFICER, Role.REGULAR, Role.MEDIC, Role.REGULAR, Role.GUNNER, Role.REGULAR, Role.SNIPER),
		BIG(Role.ELITE, Role.OFFICER, Role.REGULAR, Role.ELITE, Role.MEDIC, Role.GUNNER, Role.SNIPER, Role.ELITE, Role.REGULAR, Role.GUNNER);

		public final List<Role> roles;

		WarRoster(Role... r) {
			roles = List.of(r);
		}
	}

	@Override
	protected void dropLoot(ServerWorld world, DamageSource source, boolean causedByPlayer) { }

	@Override
	public boolean isPushable() {
		return !isShade() && super.isPushable() && stance() != LYING && stance() != DOWN;
	}

	public boolean blockAhead(BlockPos p) {
		return !getEntityWorld().getBlockState(p).getCollisionShape(getEntityWorld(), p).isEmpty();
	}

	public boolean feeds() {
		return faction() == Faction.HEARTHLESS && getMainHandStack().isOf(Items.BONE);
	}
}
