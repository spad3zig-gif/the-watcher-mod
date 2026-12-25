package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Blast;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import java.util.List;
import java.util.ArrayList;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.PositionInterpolator;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

/** Tanks, helicopters, planes, trucks, warships, and guns bolted to the ground. Only a truck and a fixed gun take a player. */
public class VehicleEntity extends Entity {
	public enum Kind {
		TANK(600, 3.2F, 2.5F, 0.12), HELICOPTER(300, 3.4F, 2.8F, 0.55), PLANE(200, 3.6F, 1.6F, 1.7), GUN_TRUCK(150, 2.4F, 2.4F, 0.24), WARSHIP(800, 6F, 4F, 0.06),
		TRUCK(120, 2.4F, 2.2F, 0.42), GUN_NEST(80, 1.2F, 1.4F, 0), MORTAR(80, 1.2F, 1.1F, 0), ANTI_AIR(140, 1.6F, 1.8F, 0), TRAIN(9999, 2.8F, 2.8F, 0.6), PARKED(200, 3.2F, 2.4F, 0),
		/** Burnt out. Nobody is coming back for them. */
		HULK(120, 2.4F, 2.0F, 0), HULK_TANK(600, 3.2F, 2.2F, 0),
		/** On a parachute. */
		CRATE(60, 1.2F, 1.2F, 0),
		LOCO(500, 2.4F, 3.0F, 0), TENDER(300, 2.2F, 2.2F, 0), BOXCAR(200, 2.4F, 2.7F, 0), COACH(200, 2.4F, 2.7F, 0), FLATCAR(150, 2.2F, 1.2F, 0), GUNWAGON(700, 2.4F, 2.6F, 0), HANDCAR(40, 1.8F, 1.5F, 0),
		/** On the water. */
		STEAMER(700, 5F, 3.4F, 0), PATROL(240, 3F, 1.9F, 0.42);

		public boolean rails() {
			return ordinal() >= LOCO.ordinal() && ordinal() <= HANDCAR.ordinal();
		}

		public boolean floats() {
			return this == STEAMER || this == PATROL;
		}

		public boolean dead() {
			return this == HULK || this == HULK_TANK;
		}

		public final float health, width, height;
		public final double speed;

		Kind(float health, float width, float height, double speed) {
			this.health = health;
			this.width = width;
			this.height = height;
			this.speed = speed;
		}
	}

	private static final TrackedData<Integer> KIND = DataTracker.registerData(VehicleEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> FACTION = DataTracker.registerData(VehicleEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Float> TURRET = DataTracker.registerData(VehicleEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> BARREL = DataTracker.registerData(VehicleEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> HEALTH = DataTracker.registerData(VehicleEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Boolean> FALLING = DataTracker.registerData(VehicleEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	/** How fast the rotor turns, from 0 to 1. Whoever comes to fight has it turning already. */
	private static final TrackedData<Float> ROTOR = DataTracker.registerData(VehicleEntity.class, TrackedDataHandlerRegistry.FLOAT);

	private final PositionInterpolator interpolator = new PositionInterpolator(this, 4);
	public Vec3d orders;
	public int site = -1;
	public boolean attacker;
	/** On its way somewhere with people in the back, and not to be driven by them. */
	public boolean convoy;
	/** Part of a train: which line it is on. Whoever runs the line moves it. */
	public boolean onRails;
	public int train = -1;
	/** Which ship it is, 0 for the boats of a blockade. Whoever runs the sea moves it. */
	public int ship = -1;
	/** How often somebody will still find something in it. */
	public int stores;
	/** Put together again by somebody, and his to drive. */
	public boolean ours;
	/** What has gone into a wreck: scrap, parts, plates, fuel. */
	private final int[] mended = new int[4];
	private int hands;
	private int reload, burst, bombs = 6, fuel = 1200, stuck;
	private double circle, steer;
	private LivingEntity target;
	private Vec3d pivot;
	/** For drawing: rotor and wheel angles. */
	public float spin, lastSpin;

	public VehicleEntity(EntityType<?> type, World world) {
		super(type, world);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder b) {
		b.add(KIND, 0);
		b.add(FACTION, 0);
		b.add(TURRET, 0F);
		b.add(BARREL, 0F);
		b.add(HEALTH, 100F);
		b.add(FALLING, false);
		b.add(ROTOR, 1F);
	}

	public Kind kind() {
		return Kind.values()[Math.floorMod(dataTracker.get(KIND), Kind.values().length)];
	}

	public Faction faction() {
		return Faction.at(dataTracker.get(FACTION));
	}

	public float turret() {
		return dataTracker.get(TURRET);
	}

	public float barrel() {
		return dataTracker.get(BARREL);
	}

	public float health() {
		return dataTracker.get(HEALTH);
	}

	public float rotor() {
		return dataTracker.get(ROTOR);
	}

	/** One that nobody has flown for years. It needs fuel, and somebody with scrap and patience. */
	public void grounded(float share) {
		ours = true;
		fuel = 0;
		dataTracker.set(ROTOR, 0F);
		dataTracker.set(HEALTH, kind().health * share);
	}

	public boolean falling() {
		return dataTracker.get(FALLING);
	}

	@Override
	public void onTrackedDataSet(TrackedData<?> data) {
		super.onTrackedDataSet(data);
		if (KIND.equals(data)) calculateDimensions();
	}

	@Override
	public EntityDimensions getDimensions(EntityPose pose) {
		Kind k = kind();
		return EntityDimensions.fixed(k.width, k.height);
	}

	@Override
	public PositionInterpolator getInterpolator() {
		return interpolator;
	}

	public static VehicleEntity spawn(ServerWorld w, Vec3d at, Kind k, Faction f, float yaw) {
		VehicleEntity v = ModEntities.VEHICLE.create(w, net.minecraft.entity.SpawnReason.EVENT);
		if (v == null) return null;
		v.dataTracker.set(KIND, k.ordinal());
		v.dataTracker.set(FACTION, f.ordinal());
		v.dataTracker.set(HEALTH, k.health);
		v.dataTracker.set(TURRET, yaw);
		v.calculateDimensions();
		v.refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0);
		w.spawnEntity(v);
		return v;
	}

	/** One that has already burnt, lying at this angle. */
	public static VehicleEntity hulk(ServerWorld w, Vec3d at, Kind k, Faction f, float yaw, float roll) {
		VehicleEntity v = spawn(w, at, k, f, yaw);
		if (v == null) return null;
		v.dataTracker.set(HEALTH, k.health * 0.1F);
		v.dataTracker.set(BARREL, roll);
		return v;
	}

	// ---------------------------------------------------------------- riding

	private boolean seats() {
		Kind k = kind();
		return k == Kind.TRUCK || k == Kind.GUN_NEST || k == Kind.MORTAR || k == Kind.ANTI_AIR || k == Kind.TRAIN || k == Kind.STEAMER || k.rails() && k != Kind.TENDER && !falling();
	}

	/** Known on both sides: a soldier is at the wheel. */
	public boolean convoy() {
		if (convoy) return true;
		if (kind() == Kind.TRUCK) for (Entity e : getPassengerList()) if (e instanceof SoldierEntity) return true;
		return false;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return !kind().dead() && kind() != Kind.CRATE && getPassengerList().size() < (kind() == Kind.TRUCK ? convoy ? 6 : 4 : kind() == Kind.TRAIN ? 6 : seats(kind()));
	}

	private static final net.minecraft.util.Identifier BEHIND = com.doctornowhere.DoctorNowhereMod.id("behind_it");

	/** Far enough back to see where it is going. */
	private void camera(Entity e, boolean on) {
		if (kind() != Kind.HELICOPTER && !kind().floats() || !(e instanceof ServerPlayerEntity p)) return;
		net.minecraft.registry.Registries.ATTRIBUTE.getEntry(net.minecraft.util.Identifier.ofVanilla("camera_distance")).ifPresent(a -> {
			var i = p.getAttributeInstance(a);
			if (i == null) return;
			i.removeModifier(BEHIND);
			if (on) i.addTemporaryModifier(new net.minecraft.entity.attribute.EntityAttributeModifier(BEHIND, 7, net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_VALUE));
		});
	}

	@Override
	protected void addPassenger(Entity passenger) {
		super.addPassenger(passenger);
		camera(passenger, true);
	}

	@Override
	protected void removePassenger(Entity passenger) {
		super.removePassenger(passenger);
		camera(passenger, false);
	}

	@Override
	protected Vec3d getPassengerAttachmentPos(Entity passenger, EntityDimensions dimensions, float scale) {
		int i = Math.max(0, getPassengerList().indexOf(passenger));
		boolean convoy = convoy();
		if (convoy) { // the game always counts players before anybody else, and the soldier drives
			i = 0;
			for (Entity e : getPassengerList()) {
				if (e == passenger) break;
				if (!(e instanceof SoldierEntity)) i++;
			}
		}
		if ((kind().rails() || kind() == Kind.STEAMER) && !(passenger instanceof SoldierEntity)) { // the ones who live here sit at the other end
			i = 0;
			for (Entity e : getPassengerList()) {
				if (e == passenger) break;
				if (!(e instanceof SoldierEntity)) i++;
			}
		} else if (kind() == Kind.COACH || kind() == Kind.BOXCAR || kind() == Kind.FLATCAR || kind() == Kind.STEAMER) {
			int k = 0;
			for (Entity e : getPassengerList()) {
				if (e == passenger) break;
				if (e instanceof SoldierEntity) k++;
			}
			i = Math.max(0, seats(kind()) - 1 - k);
		}
		Vec3d seat = convoy ? passenger instanceof SoldierEntity ? new Vec3d(0.45, 0.05, 0.5) : new Vec3d(i % 2 == 0 ? -0.5 : 0.5, 0.85, -1.0 - i / 2 * 0.75) : switch (kind()) {
			case TRUCK -> new Vec3d(i % 2 == 0 ? 0.45 : -0.45, i < 2 ? 0.55 : 0.75, i < 2 ? 0.55 : -1.1);
			case TRAIN -> new Vec3d(i % 2 == 0 ? 0.6 : -0.6, 0.4, -2 + i);
			case LOCO -> new Vec3d(i % 2 == 0 ? -0.5 : 0.5, 0.75, -1.9);
			case COACH -> new Vec3d(i % 2 == 0 ? 0.55 : -0.55, 0.62, 2.1 - i / 2 * 1.1);
			case BOXCAR -> new Vec3d(i % 2 == 0 ? 0.55 : -0.55, 0.55, 0.5 - i / 2 * 0.95);
			case FLATCAR -> new Vec3d(i % 2 == 0 ? 0.1 : -0.75, 0.62, 1.7 - i / 2 * 1.3);
			case GUNWAGON -> new Vec3d(i % 2 == 0 ? 0.35 : -0.35, i == 0 ? 1.6 : 1.45, i == 0 ? 0.6 : -0.7 - i * 0.5);
			case STEAMER -> new Vec3d(i % 2 == 0 ? 1.15 : -1.15, 1.95, 3.6 - i / 2 * 1.25);
			case PATROL -> i == 0 ? new Vec3d(0.25, 0.95, 0.5) : new Vec3d(i % 2 == 0 ? 0.55 : -0.55, 0.9, i == 1 ? 1.9 : -1.4);
			case HANDCAR -> new Vec3d(i % 2 == 0 ? 0.35 : -0.35, 0.62, i < 2 ? 0.62 : -0.62);
			case GUN_NEST, ANTI_AIR -> new Vec3d(0, 0.1, -0.9);
			case TANK -> new Vec3d(-0.32, 1.35, -0.25); // half out of the hatch
			case HELICOPTER -> i < 2 ? new Vec3d(i == 0 ? 0.28 : -0.28, 0.55, 1.15) : new Vec3d(i == 2 ? 0.5 : -0.5, 0.6, -0.25);
			default -> new Vec3d(0, 0.1, -0.8);
		};
		return seat.rotateY((float) Math.toRadians(-getYaw()));
	}

	@Override
	public ActionResult interact(PlayerEntity player, Hand hand) {
		if (!(player instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
		ItemStack s = p.getStackInHand(hand);
		if (kind().dead()) return mend(p, s) ? ActionResult.SUCCESS : ActionResult.PASS;
		if (kind() == Kind.STEAMER) {
			if (falling() || p.isSneaking() || !canAddPassenger(p)) return ActionResult.PASS;
			String to = com.doctornowhere.sea.Sea.climb(p, this);
			if (to != null) {
				p.startRiding(this);
				p.sendMessage(Text.literal(to), true);
			}
			return ActionResult.SUCCESS;
		}
		if (kind() == Kind.PATROL && !ours && ship < 0) ours = true; // nobody is on it any more
		if (kind() == Kind.PATROL && ours) {
			if (s.isOf(ModItems.FUEL)) {
				fuel += 2400;
				s.decrement(1);
				p.sendMessage(Text.literal("Fuel: " + fuel / 24 + "%"), true);
			} else if (s.isOf(ModItems.SCRAP_METAL) && health() < kind().health) {
				s.decrement(1);
				dataTracker.set(HEALTH, Math.min(kind().health, health() + (float) (14 / com.doctornowhere.mission.Skill.MECHANICS.less(p, 0.05))));
				p.sendMessage(Text.literal("Hull: " + (int) (health() / kind().health * 100) + "%"), true);
			} else if (!p.isSneaking() && canAddPassenger(p)) {
				boolean first = getPassengerList().isEmpty();
				p.startRiding(this);
				p.sendMessage(Text.literal(first ? "Movement keys to steer, sprint for full speed. Jump fires the gun, with your machine gun rounds. Fuel: " + fuel / 24 + "%" : "Hold on to something."), true);
			}
			return ActionResult.SUCCESS;
		}
		if (kind() == Kind.PATROL) return ActionResult.PASS;
		if (ours && (kind() == Kind.TANK || kind() == Kind.HELICOPTER) && !s.isOf(ModItems.CHARGE)) {
			boolean heli = kind() == Kind.HELICOPTER;
			if (s.isOf(ModItems.FUEL)) {
				fuel += 2400;
				s.decrement(1);
				p.sendMessage(Text.literal("Fuel: " + fuel / 24 + "%"), true);
			} else if (s.isOf(ModItems.SCRAP_METAL) && health() < kind().health) {
				s.decrement(1);
				dataTracker.set(HEALTH, Math.min(kind().health, health() + (float) ((heli ? 9 : 20) / com.doctornowhere.mission.Skill.MECHANICS.less(p, 0.05))));
				p.sendMessage(Text.literal((heli ? "Hull: " : "Armor: ") + (int) (health() / kind().health * 100) + "%"), true);
			} else if (heli && health() < kind().health * 0.5F) {
				p.sendMessage(Text.literal("Hull: " + (int) (health() / kind().health * 100) + "%. It will not fly like this. Scrap metal, a lot of it, until half of it holds."), true);
			} else if (heli && !p.isSneaking() && canAddPassenger(p)) {
				boolean pilot = getPassengerList().isEmpty();
				p.startRiding(this);
				p.sendMessage(Text.literal(pilot ? fuel <= 0 ? "The tank is dry. It needs fuel: about four minutes in the air for a can." : "Give it ten seconds. Jump: up. Sprint: down. Movement keys for the rest. Fuel: " + fuel / 24 + "%" : getPassengerList().size() == 2 ? "Hold jump to fire the gun at what you look at. It takes your machine gun rounds." : "Hold on to something."), true);
			} else if (!p.isSneaking() && canAddPassenger(p)) {
				p.startRiding(this);
				p.sendMessage(Text.literal("Movement keys to drive, jump fires the gun (one rocket each), sprint the machine gun. Fuel: " + fuel / 24 + "%"), true);
			}
			return ActionResult.SUCCESS;
		}
		if (kind() == Kind.PARKED || kind() == Kind.TANK) {
			if (s.isOf(ModItems.CHARGE)) return War.plant(this, p, s) ? ActionResult.SUCCESS : ActionResult.PASS;
			return ActionResult.PASS;
		}
		if (kind() == Kind.TRUCK && s.isOf(ModItems.FUEL)) {
			fuel += 2400;
			s.decrement(1);
			p.sendMessage(Text.literal("Fuel: " + fuel / 24 + "%"), true);
			return ActionResult.SUCCESS;
		}
		if (kind() == Kind.TRUCK && !convoy && p.isSneaking() && getPassengerList().isEmpty()) {
			ItemStack key = new ItemStack(ModItems.TRUCK_KEY);
			com.doctornowhere.item.Attach.put(key, "fuel", fuel);
			if (!p.giveItemStack(key)) p.dropItem(key, false);
			discard();
			return ActionResult.SUCCESS;
		}
		if (kind().rails()) {
			if (falling()) return search(p) ? ActionResult.SUCCESS : ActionResult.PASS;
			if (!seats() || kind() == Kind.HANDCAR || kind() == Kind.GUNWAGON || p.isSneaking() || !canAddPassenger(p)) return ActionResult.PASS;
			String to = com.doctornowhere.rail.Rails.climb(p, this);
			if (to != null) {
				p.startRiding(this);
				p.sendMessage(Text.literal(to), true);
			}
			return ActionResult.SUCCESS;
		}
		if (seats() && canAddPassenger(p) && !p.isSneaking()) {
			p.startRiding(this);
			p.sendMessage(Text.literal(switch (kind()) {
				case TRUCK -> convoy ? "You are in the back. Crouch to jump off." : "Drive with your movement keys. Fuel: " + fuel / 24 + "%";
				case TRAIN -> "The doors close behind you.";
				default -> "Hold jump to fire. Crouch to let go.";
			}), true);
			return ActionResult.SUCCESS;
		}
		return ActionResult.PASS;
	}

	/** Scrap, parts, plates and fuel, a handful at a time, until it is a machine again. */
	private boolean mend(ServerPlayerEntity p, ItemStack s) {
		if (!DnConfig.get().missions.repairs) return false;
		boolean tank = kind() == Kind.HULK_TANK, quick = com.doctornowhere.mission.Squads.is(p, com.doctornowhere.mission.Job.ENGINEER);
		int[] need = tank ? new int[]{28, 6, 4, 2} : new int[]{12, 3, 0, 1};
		net.minecraft.item.Item[] of = {ModItems.SCRAP_METAL, ModItems.GUN_PARTS, ModItems.CERAMIC_PLATE, ModItems.FUEL};
		String[] names = {"scrap metal", "gun parts", "ceramic plates", "fuel"};
		for (int i = 0; i < 4; i++) if (s.isOf(of[i]) && mended[i] < need[i] && age > hands) {
			hands = age + (quick ? 6 : 14);
			int n = Math.min(s.getCount(), Math.min(need[i] - mended[i], i == 0 ? quick ? 4 : 2 : 1));
			s.decrementUnlessCreative(n, p);
			mended[i] += n;
			p.swingHand(Hand.MAIN_HAND, true);
			com.doctornowhere.mission.Skill.MECHANICS.learn(p, 2);
			for (ServerPlayerEntity o : ((ServerWorld) getEntityWorld()).getPlayers()) if (o.squaredDistanceTo(this) < 24 * 24) Net.sound(o, "minecraft:block.anvil.use", Mc.pos(this), 0.5F, 0.8F + random.nextFloat() * 0.5F);
			break;
		}
		StringBuilder t = new StringBuilder();
		boolean done = true;
		for (int i = 0; i < 4; i++) if (mended[i] < need[i]) {
			done = false;
			t.append(t.isEmpty() ? "" : ", ").append(need[i] - mended[i]).append(" ").append(names[i]);
		}
		if (!done) {
			p.sendMessage(Text.literal("To run again it needs " + t + "."), true);
			return true;
		}
		VehicleEntity v = spawn((ServerWorld) getEntityWorld(), Mc.pos(this).add(0, 0.2, 0), tank ? Kind.TANK : Kind.TRUCK, com.doctornowhere.war.Faction.FREE_CAMPS, getYaw());
		if (v == null) return true;
		v.ours = true;
		v.fuel = 1200;
		if (tank) v.dataTracker.set(HEALTH, v.kind().health * 0.6F);
		com.doctornowhere.mission.Skill.MECHANICS.learn(p, tank ? 60 : 25);
		p.sendMessage(Text.literal(tank ? "It starts. It is yours. Do not ask who was in it before." : "It starts. It is yours.").formatted(net.minecraft.util.Formatting.GOLD), false);
		discard();
		return true;
	}

	private static int seats(Kind k) {
		return switch (k) {
			case LOCO -> 2;
			case COACH -> 10;
			case BOXCAR, FLATCAR -> 6;
			case GUNWAGON, HANDCAR, HELICOPTER -> 4;
			case TENDER -> 0;
			case STEAMER -> 14;
			case PATROL -> 4;
			default -> 1;
		};
	}

	/** Going through what has fallen out. */
	private boolean search(ServerPlayerEntity p) {
		if (stores <= 0 || age <= hands) return false;
		hands = age + 14;
		stores--;
		ItemStack s = com.doctornowhere.rail.Rails.stores(this);
		p.swingHand(Hand.MAIN_HAND, true);
		p.sendMessage(Text.literal(s.getCount() + " " + s.getName().getString() + (stores == 0 ? ". That was all of it." : "")), true);
		if (!p.giveItemStack(s)) p.dropItem(s, false);
		return true;
	}

	// ---------------------------------------------------------------- on rails

	public void railTo(double x, double y, double z, float yaw, float pitch) {
		if (falling()) return;
		setVelocity(x - getX(), y - getY(), z - getZ());
		setPosition(x, y, z);
		setYaw(yaw);
		setPitch(pitch);
	}

	private Vec3d slide;
	private double drop;
	private float turned;

	/** Off the line, to one side. @param roll how far it goes over; @param aside in blocks; @param turn how far it swings round; @param on how much further it slides */
	public void derail(float roll, double aside, float turn, double on) {
		if (falling()) return;
		Vec3d f = Vec3d.fromPolar(0, getYaw());
		slide = new Vec3d(-f.z, 0, f.x).multiply(aside / 16).add(f.multiply(on / 9));
		turned = turn / 16;
		dataTracker.set(BARREL, roll);
		dataTracker.set(FALLING, true);
		drop = 0;
		reload = 16;
	}

	/** Coming to rest. */
	private void lie(ServerWorld w) {
		if (reload > 0 && slide != null) {
			reload--;
			setYaw(getYaw() + turned);
			setPosition(getX() + slide.x, getY(), getZ() + slide.z);
			w.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 0.5, getZ(), 2, 1.2, 0.2, 1.2, 0.02);
		}
		double floor = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, getBlockX(), getBlockZ());
		if (getY() > floor + 0.05 && Math.abs(getY() - floor) < 40) {
			drop = Math.min(0.9, drop + 0.05);
			setPosition(getX(), Math.max(floor, getY() - drop), getZ());
		} else if (getY() < floor && floor - getY() < 1.5) setPosition(getX(), Math.min(floor, getY() + 0.2), getZ());
		if (kind() == Kind.LOCO && age % 3 == 0) w.spawnParticles(ParticleTypes.CLOUD, getX(), getY() + 1, getZ(), 2, 1, 0.4, 1, 0.03);
		if (age % 11 == 0) w.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 2, 1, 0.3, 1, 0.02);
	}

	/** The cannon on an armored car, with somebody in it. */
	public void wagon(ServerWorld w) {
		if (age % 20 < 5) look(w);
		if (reload > 0) reload -= 5;
		if (target == null) {
			dataTracker.set(TURRET, turret() + MathHelper.clamp(MathHelper.wrapDegrees(getYaw() - turret()), -6, 6));
			return;
		}
		Vec3d f = Vec3d.fromPolar(0, getYaw()), gun = Mc.pos(this).add(f.multiply(1.0)).add(0, 2.25, 0), d = Mc.pos(target).add(0, 0.8, 0).subtract(gun);
		float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), off = MathHelper.wrapDegrees(yaw - turret());
		dataTracker.set(TURRET, turret() + MathHelper.clamp(off, -12, 12));
		dataTracker.set(BARREL, MathHelper.clamp((float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))) - 2, -20, 8));
		if (Math.abs(off) > 6 || reload > 0) return;
		reload = 130 + random.nextInt(60);
		Vec3d dir = d.normalize(), from = gun.add(dir.multiply(2.6));
		ShellEntity.launch(w, this, from, dir.add((random.nextDouble() - 0.5) * 0.05, 0.02, (random.nextDouble() - 0.5) * 0.05).normalize().multiply(2.6), ShellEntity.Kind.TANK);
		w.spawnParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 12, 0.2, 0.2, 0.2, 0.05);
		for (ServerPlayerEntity o : w.getPlayers()) if (o.squaredDistanceTo(this) < 200 * 200) Net.sound(o, "cannon", from, 9F, 0.95F);
	}

	public void fuel(int f) {
		fuel = f;
	}

	// ---------------------------------------------------------------- ticking

	@Override
	public void tick() {
		super.tick();
		lastSpin = spin;
		if (getEntityWorld().isClient()) {
			interpolator.tick();
			double moved = Math.hypot(getX() - lastX, getZ() - lastZ);
			spin += kind() == Kind.HELICOPTER ? 47 * rotor() : kind() == Kind.PLANE ? 47 : (float) (moved * 60);
			return;
		}
		ServerWorld w = (ServerWorld) getEntityWorld();
		if (kind().rails()) {
			if (!onRails) discard(); // from a save, or left behind by a line that is not there any more
			else if (falling()) lie(w);
			return;
		}
		if (kind() == Kind.STEAMER) {
			if (ship < 0) discard(); // from a save
			else engine(w);
			return;
		}
		if (kind() == Kind.PATROL) {
			if (falling()) under(w);
			else if (ship >= 0 && !ours) {
				engine(w);
				if (age % 20 == 0) look(w);
				if (reload > 0) reload--;
			} else boat(w);
			return;
		}
		if (falling()) {
			crash(w);
			return;
		}
		if (kind().dead()) {
			settle();
			if (age % 9 == 0 && (kind() == Kind.HULK_TANK || getId() % 3 != 0)) w.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1.5, getZ(), 1, 0.4, 0.1, 0.4, 0.012);
			if (kind() == Kind.HULK_TANK && age > 20 * 60 * 9 && mended[0] + mended[1] + mended[2] + mended[3] == 0) discard();
			return;
		}
		if (health() < kind().health * 0.4F && age % 4 == 0) w.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + kind().height, getZ(), 2, 0.4, 0.2, 0.4, 0.02);
		engine(w);
		if (kind() != Kind.TRUCK && kind() != Kind.TRAIN && kind() != Kind.CRATE && !ours && age % 20 == 0) look(w);
		if (reload > 0) reload--;
		switch (kind()) {
			case TANK, GUN_TRUCK -> {
				if (ours) tank(w);
				else ground(w);
			}
			case CRATE -> { // swinging a little on its lines
				boolean down = isOnGround(); // and it keeps pushing, or it would only be on the ground every other time somebody looks
				setVelocity(down ? 0 : Math.sin(age * 0.05) * 0.03, -0.16, down ? 0 : Math.cos(age * 0.04) * 0.03);
				move(MovementType.SELF, getVelocity());
				if (!down) setYaw(getYaw() + 0.6F);
			}
			case HELICOPTER -> {
				if (ours) fly(w);
				else helicopter(w);
			}
			case PLANE -> plane(w);
			case WARSHIP -> ship(w);
			case TRUCK -> {
				if (convoy) {
					if (com.doctornowhere.war.Convoys.ride(this) == null && age > 20 * 60) discard();
				} else if (getCommandTags().contains("dn_convoy")) discard(); // left over from before the world was closed
				else truck();
			}
			case GUN_NEST, MORTAR, ANTI_AIR -> manned(w);
			case TRAIN -> War.trainTick(this);
			default -> settle();
		}
		if (kind() != Kind.TRUCK && kind() != Kind.GUN_NEST && kind() != Kind.MORTAR && kind() != Kind.ANTI_AIR && kind() != Kind.PARKED && kind() != Kind.TRAIN && !ours && age > 20 * 60 * 12) discard();
	}

	private void engine(ServerWorld w) {
		String s = switch (kind()) {
			case TANK, WARSHIP -> ours && !hasPassengers() ? null : "engine_tank";
			case HELICOPTER -> rotor() < 0.15F ? null : "engine_heli";
			case PLANE -> "engine_plane";
			case GUN_TRUCK -> "engine_truck";
			case TRUCK -> hasPassengers() ? "engine_truck" : null;
			case CRATE -> null;
			case TRAIN, STEAMER -> "engine_train";
			case PATROL -> hasPassengers() ? "engine_truck" : null;
			default -> null;
		};
		int every = kind() == Kind.PLANE ? 40 : 30;
		if (s == null || age % every != 1) return;
		float v = kind() == Kind.HELICOPTER || kind() == Kind.PLANE || kind() == Kind.TRAIN ? 6F : 3F;
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(this) < 130 * 130) Net.sound(p, s, Mc.pos(this).add(0, 1, 0), kind() == Kind.HELICOPTER ? v * rotor() : v, kind() == Kind.HELICOPTER ? 0.6F + 0.4F * rotor() : 1F);
	}

	/** Who to shoot at. */
	private void look(ServerWorld w) {
		if (target != null && (!target.isAlive() || !enemy(target))) target = null;
		double reach = kind() == Kind.WARSHIP ? 120 : 60;
		LivingEntity best = null;
		double least = reach * reach;
		for (LivingEntity e : War.combatants(w)) {
			if (!enemy(e)) continue;
			double d = squaredDistanceTo(e) * (e instanceof GiantEntity ? 0.15 : 1); // first things first
			if (d < least && (kind() == Kind.HELICOPTER || kind() == Kind.WARSHIP || clear(w, e))) {
				least = d;
				best = e;
			}
		}
		if (best != null) target = best;
	}

	private boolean clear(ServerWorld w, LivingEntity e) {
		return w.raycast(new net.minecraft.world.RaycastContext(gunAt(), e.getEyePos(), net.minecraft.world.RaycastContext.ShapeType.COLLIDER, net.minecraft.world.RaycastContext.FluidHandling.NONE, this)).getType() == net.minecraft.util.hit.HitResult.Type.MISS;
	}

	private boolean enemy(LivingEntity e) {
		if (e instanceof SoldierEntity s) return s.stance() != SoldierEntity.SURRENDER && s.role().fights && War.sidesEnemies(faction(), attacker, site, s);
		if (e instanceof ServerPlayerEntity p) return War.angryVehicle(this, p);
		if (e instanceof GiantEntity) return faction() != Faction.FORSAKEN;
		return e instanceof WatcherEntity x && x.isHunting() && faction() != Faction.FORSAKEN;
	}

	private Vec3d gunAt() {
		return Mc.pos(this).add(0, kind().height * 0.85, 0);
	}

	/** Swings the gun round. @return whether it is on target */
	private boolean aim(LivingEntity t, float speed) {
		Vec3d d = t.getEyePos().add(0, -0.4, 0).subtract(gunAt());
		float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
		float off = MathHelper.wrapDegrees(yaw - turret());
		dataTracker.set(TURRET, turret() + MathHelper.clamp(off, -speed, speed));
		dataTracker.set(BARREL, barrel() + MathHelper.clamp(pitch - barrel(), -speed, speed));
		return Math.abs(off) < 4;
	}

	private void machineGun(ServerWorld w, LivingEntity t, double spread) {
		SoldierEntity ghost = War.gunner(w, faction(), this);
		if (ghost == null) return;
		Vec3d g = gunAt();
		Ballistics.shoot(w, ghost, g, t.getEyePos().add(0, -0.4, 0).subtract(g).normalize(), GunItem.Kind.MACHINE_GUN, spread, 0.8F, false);
	}

	private void ground(ServerWorld w) {
		if (target != null) {
			boolean on = aim(target, kind() == Kind.TANK ? 3 : 7);
			double d = distanceTo(target);
			if (on && kind() == Kind.TANK && reload <= 0 && d > 7) {
				reload = 110 + random.nextInt(50);
				Vec3d dir = getRotationVector(barrel(), turret()), from = gunAt().add(dir.multiply(3.4));
				double off = target instanceof ServerPlayerEntity ? 0.035 : 0.02;
				ShellEntity.launch(w, this, from, dir.add(random.nextGaussian() * off, 0.02 + random.nextGaussian() * off, random.nextGaussian() * off).normalize().multiply(2.6), ShellEntity.Kind.TANK);
				w.spawnParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 14, 0.2, 0.2, 0.2, 0.05);
				for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(this) < 200 * 200) Net.sound(p, "cannon", from, 10F, 1F);
			} else if (on && age % 4 == 0 && d < 42 && (burst = (burst + 1) % 26) < 8) machineGun(w, target, 0.045);
		}
		Vec3d to = orders;
		if (target != null && distanceTo(target) < 22) to = null; // close enough: stop and shoot
		drive(w, to, kind().speed);
	}

	private void drive(ServerWorld w, Vec3d to, double speed) {
		double fwd = 0;
		if (to != null && Math.hypot(to.x - getX(), to.z - getZ()) > 5) {
			float want = (float) Math.toDegrees(Math.atan2(-(to.x - getX()), to.z - getZ())) + (stuck > 0 ? 70 : 0);
			float off = MathHelper.wrapDegrees(want - getYaw());
			setYaw(getYaw() + MathHelper.clamp(off, -3.5F, 3.5F));
			fwd = Math.abs(off) < 50 ? speed : speed * 0.25;
		} else if (to != null) orders = null;
		if (stuck > 0) stuck--;
		double r = Math.toRadians(getYaw());
		if (fwd > 0 && !w.getFluidState(BlockPos.ofFloored(getX() - Math.sin(r) * 4, getY() - 0.5, getZ() + Math.cos(r) * 4)).isEmpty()) { // not into the river
			fwd = -speed * 0.5;
			if (stuck == 0) stuck = 40;
		}
		push(w, fwd);
	}

	private void settle() {
		setVelocity(0, isOnGround() ? -0.05 : getVelocity().y - 0.06, 0);
		move(MovementType.SELF, getVelocity());
	}

	private void push(ServerWorld w, double fwd) {
		double r = Math.toRadians(getYaw());
		Vec3d v = new Vec3d(-Math.sin(r) * fwd, isOnGround() ? -0.05 : Math.max(-1.5, getVelocity().y - 0.08), Math.cos(r) * fwd);
		setVelocity(v);
		move(MovementType.SELF, v);
		if (Math.abs(fwd) < 0.01) return;
		if (horizontalCollision) {
			boolean broke = false;
			if (DnConfig.get().war.blockDamage && kind() == Kind.TANK) { // through fences, trees and thin walls
				Vec3d f = Mc.pos(this).add(-Math.sin(r) * 2.2, 0, Math.cos(r) * 2.2);
				for (BlockPos p : BlockPos.iterate(BlockPos.ofFloored(f.add(-1.4, 0.1, -1.4)), BlockPos.ofFloored(f.add(1.4, 2.4, 1.4)))) {
					BlockState s = w.getBlockState(p);
					float h = s.getHardness(w, p);
					if (!s.isAir() && h >= 0 && h < 4) {
						w.breakBlock(p, false, this);
						broke = true;
					}
				}
			}
			if (!broke) stuck = 30;
		}
		if (kind() == Kind.TANK || kind() == Kind.GUN_TRUCK || kind() == Kind.TRUCK && Math.abs(fwd) > 0.2) for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(0.2, 0, 0.2), e -> e.isAlive() && !isConnectedThroughVehicle(e))) {
			if (e instanceof SoldierEntity s && (kind() == Kind.TRUCK ? s.role() == SoldierEntity.Role.HITCHHIKER : !War.sidesEnemies(faction(), attacker, site, s))) continue;
			if (e instanceof ServerPlayerEntity p && !(getFirstPassenger() instanceof ServerPlayerEntity) && (p.hasVehicle() || !enemy(p))) { // they do not run over people they have nothing against
				if (!p.hasVehicle()) {
					Vec3d side = Mc.pos(p).subtract(Mc.pos(this)).multiply(1, 0, 1).normalize();
					p.addVelocity(side.x * 0.25, 0.08, side.z * 0.25);
					p.knockedBack = p.velocityDirty = true;
				}
				continue;
			}
			e.damage(w, Ballistics.source(w, Ballistics.MAULED, getFirstPassenger() instanceof LivingEntity l ? l : this), kind() == Kind.TANK ? 18 : (float) (Math.abs(fwd) * 26));
		}
	}

	private void helicopter(ServerWorld w) {
		if (pivot == null) pivot = orders == null ? Mc.pos(this) : orders;
		if (target != null) pivot = pivot.lerp(Mc.pos(target), 0.02);
		circle += 0.022;
		double r = 20;
		int top = w.getTopY(Heightmap.Type.MOTION_BLOCKING, (int) Math.floor(getX()), (int) Math.floor(getZ()));
		Vec3d want = new Vec3d(pivot.x + Math.cos(circle) * r, Math.max(top + 13, pivot.y + 15), pivot.z + Math.sin(circle) * r), d = want.subtract(Mc.pos(this));
		double len = d.length();
		Vec3d v = d.multiply(Math.min(1, kind().speed / Math.max(0.01, len)));
		setVelocity(getVelocity().lerp(v, 0.12));
		move(MovementType.SELF, getVelocity());
		if (getVelocity().horizontalLengthSquared() > 0.002) setYaw(MathHelper.lerpAngleDegrees(0.15F, getYaw(), (float) Math.toDegrees(Math.atan2(-getVelocity().x, getVelocity().z))));
		if (target != null) {
			aim(target, 9);
			if (age % 3 == 0 && (burst = (burst + 1) % 40) < 14 && clear(w, target)) machineGun(w, target, 0.05);
		}
		if (attacker && len < 14 && bombs == 6) { // men on ropes
			bombs = 0;
			for (int i = 0; i < 4; i++) {
				Vec3d g = new Vec3d(getX() + random.nextInt(7) - 3, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) getX(), (int) getZ()), getZ() + random.nextInt(7) - 3);
				var spot = Mc.standNear(w, g, 2F);
				if (spot.isPresent()) War.reinforce(w, spot.get(), this);
			}
		}
		if (age > 20 * 160) {
			pivot = pivot.add(6, 0.6, 3);
			if (age > 20 * 200) discard();
		}
	}

	private void plane(ServerWorld w) {
		double r = Math.toRadians(getYaw());
		Vec3d v = new Vec3d(-Math.sin(r) * kind().speed, 0, Math.cos(r) * kind().speed);
		setPosition(getX() + v.x, getY(), getZ() + v.z);
		setVelocity(v);
		if (orders != null && bombs > 0 && Math.hypot(orders.x - getX(), orders.z - getZ()) < 34 && age % 5 == 0) {
			bombs--;
			ShellEntity.launch(w, this, Mc.pos(this).add(random.nextInt(5) - 2, -1.5, random.nextInt(5) - 2), v.multiply(0.5), ShellEntity.Kind.BOMB);
		}
		if (age > 20 * 14 || !w.isChunkLoaded(getBlockX() >> 4, getBlockZ() >> 4)) discard();
	}

	private void ship(ServerWorld w) {
		setVelocity(Vec3d.ZERO);
		if (target != null && reload <= 0) {
			aim(target, 4);
			reload = 90 + random.nextInt(60);
			Vec3d g = gunAt(), at = Mc.pos(target).add(random.nextGaussian() * 6, 0, random.nextGaussian() * 6);
			ShellEntity.lob(w, this, g, at, ShellEntity.Kind.MORTAR, (int) Math.max(30, distanceTo(target) * 0.8));
			for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(this) < 260 * 260) Net.sound(p, "cannon", g, 14F, 0.8F);
		}
	}

	private void truck() {
		double fwd = 0;
		if (getFirstPassenger() instanceof ServerPlayerEntity p && fuel > 0) {
			var in = p.getPlayerInput();
			steer = MathHelper.lerp(0.12, steer, in.forward() ? kind().speed * (in.sprint() ? 1.35 : 1) : in.backward() ? -kind().speed * 0.4 : 0);
			if (Math.abs(steer) > 0.02) setYaw(getYaw() + (in.left() ? -3.2F : in.right() ? 3.2F : 0) * (steer > 0 ? 1 : -1));
			if (Math.abs(steer) > 0.05 && --fuel == 0) p.sendMessage(Text.literal("Out of fuel."), true);
			if (fuel % 400 == 0 && fuel > 0 && Math.abs(steer) > 0.05) p.sendMessage(Text.literal("Fuel: " + fuel / 24 + "%"), true);
			fwd = steer;
		} else steer *= 0.9;
		push((ServerWorld) getEntityWorld(), Math.abs(fwd) < 0.01 ? steer : fwd);
	}

	/** A small gunboat with somebody of ours, or nobody, in it. */
	private void boat(ServerWorld w) {
		ServerPlayerEntity p = getFirstPassenger() instanceof ServerPlayerEntity q ? q : null;
		engine(w);
		var in = p == null ? null : p.getPlayerInput();
		boolean wet = !w.getFluidState(BlockPos.ofFloored(getX(), getY() + 0.05, getZ())).isEmpty() || !w.getFluidState(BlockPos.ofFloored(getX(), getY() - 0.4, getZ())).isEmpty();
		double want = in == null || fuel <= 0 || !wet ? 0 : in.forward() ? in.sprint() ? kind().speed : kind().speed * 0.62 : in.backward() ? -0.12 : 0;
		steer = MathHelper.lerp(want == 0 ? 0.03 : 0.035, steer, want);
		turning = MathHelper.lerp(0.09F, turning, in == null || in.left() == in.right() ? 0 : (in.left() ? -2.9F : 2.9F) * (float) MathHelper.clamp(Math.abs(steer) * 5, 0.12, 1));
		setYaw(getYaw() + turning);
		double top = Math.floor(getY() + 0.6);
		while (top < getY() + 3 && !w.getFluidState(BlockPos.ofFloored(getX(), top, getZ())).isEmpty()) top++; // the surface
		double lift = wet ? MathHelper.clamp((top - 0.12 + Math.sin(age * 0.07) * 0.05 - getY()) * 0.12, -0.1, 0.12) : -0.12;
		double a = Math.toRadians(getYaw());
		setPitch(MathHelper.lerp(0.1F, getPitch(), (float) (-steer * 11)));
		setVelocity(-Math.sin(a) * steer, lift, Math.cos(a) * steer);
		if (age % 5 == 0 && steer > 0.05 && com.doctornowhere.war.War.get() != null) com.doctornowhere.sea.Sea.bridge(com.doctornowhere.war.War.get(), this);
		move(MovementType.SELF, getVelocity());
		if (horizontalCollision && Math.abs(steer) > 0.16) {
			strike((float) (Math.abs(steer) * 70));
			steer *= -0.3;
		}
		if (Math.abs(steer) > 0.05) {
			if (age % 2 == 0 && fuel > 0 && --fuel == 0 && p != null) p.sendMessage(Text.literal("Out of fuel. It drifts."), true);
			if (age % 2 == 0) w.spawnParticles(ParticleTypes.SPLASH, getX() + Math.sin(a) * 3.2, getY() + 0.3, getZ() - Math.cos(a) * 3.2, (int) (4 + Math.abs(steer) * 24), 0.7, 0.05, 0.7, 0.1);
			if (age % 40 == 0) com.doctornowhere.war.Noise.make(w, Mc.pos(this), 40, p);
		}
		if (p == null) return;
		float off = MathHelper.wrapDegrees(p.getYaw() - turret());
		dataTracker.set(TURRET, turret() + MathHelper.clamp(off, -9, 9));
		dataTracker.set(BARREL, MathHelper.clamp(p.getPitch(), -35, 12));
		if (age % 20 == 0 && Math.abs(steer) > 0.05) p.sendMessage(Text.literal("Speed " + (int) (Math.abs(steer) * 72) + "   Fuel " + fuel / 24 + "%   Hull " + (int) (health() / kind().health * 100) + "%"), true);
		if (in.jump() && age % 3 == 0) {
			Vec3d dir = p.getRotationVector(), f = Vec3d.fromPolar(0, getYaw()), from = Mc.pos(this).add(f.multiply(1.8)).add(0, 1.55, 0).add(dir.multiply(1.6));
			if (GunItem.takeAmmo(p, GunItem.Kind.MACHINE_GUN)) Ballistics.shoot(w, p, from, dir, GunItem.Kind.MACHINE_GUN, 0.022, 1F, false);
			else if (age % 30 == 0) p.sendMessage(Text.literal("No machine gun rounds left."), true);
		}
	}

	/** The gun of a boat that keeps others away. */
	public void patrol(ServerWorld w) {
		if (target == null || !target.isAlive()) {
			dataTracker.set(TURRET, turret() + MathHelper.clamp(MathHelper.wrapDegrees(getYaw() - turret()), -5, 5));
			return;
		}
		Vec3d f = Vec3d.fromPolar(0, getYaw()), gun = Mc.pos(this).add(f.multiply(1.8)).add(0, 1.55, 0), d = target.getEyePos().subtract(gun);
		float off = MathHelper.wrapDegrees((float) Math.toDegrees(Math.atan2(-d.x, d.z)) - turret());
		dataTracker.set(TURRET, turret() + MathHelper.clamp(off, -7, 7));
		dataTracker.set(BARREL, MathHelper.clamp((float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))), -35, 12));
		if (Math.abs(off) > 8 || reload > 0 && burst <= 0 || !clear(w, target)) return;
		if (burst <= 0) burst = 7 + random.nextInt(6);
		if (age % 3 != 0) return;
		Vec3d dir = d.normalize();
		Ballistics.shoot(w, getFirstPassenger() instanceof LivingEntity e ? e : target, gun.add(dir.multiply(1.6)), dir, GunItem.Kind.MACHINE_GUN, 0.05, 0.6F, false);
		if (--burst == 0) reload = 50 + random.nextInt(50);
	}

	/** Whoever was on it is dead. It belongs to whoever swims out to it. */
	public void adrift() {
		ship = -1;
		ours = true;
		fuel = Math.max(fuel, 900);
	}

	private void under(ServerWorld w) {
		if (struck == 0) {
			struck = age;
			Vec3d at = Mc.pos(this).add(0, 0.8, 0);
			Blast.at(w, null, at, 2.5F, false, true);
			for (Entity e : java.util.List.copyOf(getPassengerList())) e.stopRiding();
			com.doctornowhere.campaign.Campaign.wrecked(this);
		}
		int t = age - struck;
		setPitch(Math.min(38, t * 0.4F));
		setPosition(getX(), getY() - 0.0004 * t, getZ());
		if (t % 3 == 0) w.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.4, getZ(), 3, 0.7, 0.3, 0.7, 0.02);
		if (t > 200) discard();
	}

	private double climb;
	private int struck;
	private float turning;

	/** With a player at the stick. It wants to be flown gently: it is slow to answer, and it does not like trees. */
	private void fly(ServerWorld w) {
		ServerPlayerEntity p = getFirstPassenger() instanceof ServerPlayerEntity q ? q : null;
		var in = p == null ? null : p.getPlayerInput();
		boolean on = p != null && fuel > 0, ground = isOnGround();
		float rotor = MathHelper.clamp(rotor() + (on ? 0.0055F : ground ? -0.004F : -0.0008F), 0, 1); // the air keeps it turning
		if (Math.abs(rotor - rotor()) > 1e-5) dataTracker.set(ROTOR, rotor);
		boolean lift = on && rotor > 0.88F;
		double want = !lift || in == null ? 0 : in.forward() ? 0.92 : in.backward() ? -0.35 : 0;
		steer = MathHelper.lerp(ground ? 0.12 : 0.024, steer, ground && !(in != null && in.jump()) ? 0 : want);
		double up = lift ? in.jump() ? 0.34 : in.sprint() ? -0.3 : 0 : ground ? 0 : -0.34;
		climb = MathHelper.lerp(0.06, climb, up);
		if (ground && climb < 0) climb = 0;
		turning = MathHelper.lerp(0.1F, turning, !lift || ground || in.left() == in.right() ? 0 : in.left() ? -3.2F : 3.2F);
		setYaw(getYaw() + turning);
		setPitch(MathHelper.lerp(0.12F, getPitch(), ground ? 0 : (float) (steer * 17)));
		int top = w.getTopYInclusive() + 30;
		if (getY() > top && climb > 0) climb = 0;
		double a = Math.toRadians(getYaw());
		Vec3d v = new Vec3d(-Math.sin(a) * steer, ground && climb < 0.02 ? -0.08 : climb, Math.cos(a) * steer);
		setVelocity(v);
		if (rotor > 0.4F && !ground) for (BlockPos b : BlockPos.iterate(BlockPos.ofFloored(getBoundingBox().getMinPos().add(v.x * 2 - 0.4, v.y, v.z * 2 - 0.4)), BlockPos.ofFloored(getBoundingBox().getMaxPos().add(v.x * 2 + 0.4, 0.6, v.z * 2 + 0.4)))) if (w.getBlockState(b).isIn(net.minecraft.registry.tag.BlockTags.LEAVES)) {
			w.breakBlock(b, false); // twigs do not stop it, trunks do
			steer *= 0.985;
		}
		move(MovementType.SELF, v);
		onLanding(); // nobody falls who sits in it
		if (horizontalCollision && Math.abs(steer) > 0.2) {
			strike((float) (Math.abs(steer) * 120));
			steer *= -0.25;
		} else if (verticalCollision && v.y < -0.24) strike((float) (-v.y * 130) - (fuel > 0 ? 0 : 14));
		if (verticalCollision) climb = 0;
		if (rotor > 0.5F && on && age % 2 == 0 && --fuel == 0) for (Entity e : getPassengerList()) if (e instanceof ServerPlayerEntity o) o.sendMessage(Text.literal("The engine stops. It is still turning. Look for somewhere flat.").formatted(net.minecraft.util.Formatting.RED), false);
		if (rotor > 0.3F && age % 40 == 0) com.doctornowhere.war.Noise.make(w, Mc.pos(this), 70 * rotor, p);
		int g = w.getTopY(Heightmap.Type.MOTION_BLOCKING, getBlockX(), getBlockZ());
		double high = getY() - g;
		if (rotor > 0.45F && high < 9 && age % 2 == 0) for (int i = 0; i < 5; i++) { // what lies about does not stay there
			double b = random.nextDouble() * Math.PI * 2, r = 2 + random.nextDouble() * 3;
			w.spawnParticles(ParticleTypes.CLOUD, getX() + Math.cos(b) * r, g + 0.2, getZ() + Math.sin(b) * r, 0, Math.cos(b), 0.12, Math.sin(b), 0.5 * rotor);
		}
		if (p != null && age % 8 == 0) p.sendMessage(Text.literal(rotor < 0.88F && on ? "Rotor " + (int) (rotor * 113) + "%" : "Height " + Math.max(0, (int) high) + "   Speed " + (int) (Math.abs(steer) * 72) + " km/h   Fuel " + fuel / 24 + "%   Hull " + (int) (health() / kind().health * 100) + "%"), true);
		// the second seat has the gun
		if (getPassengerList().size() > 1 && getPassengerList().get(1) instanceof ServerPlayerEntity o && o.getPlayerInput().jump() && age % 3 == 0) {
			Vec3d dir = o.getRotationVector(), from = Mc.pos(this).add(0, 0.6, 0).add(dir.multiply(3.2));
			if (GunItem.takeAmmo(o, GunItem.Kind.MACHINE_GUN)) Ballistics.shoot(w, o, from, dir, GunItem.Kind.MACHINE_GUN, 0.03, 1F, false);
			else if (age % 30 == 0) o.sendMessage(Text.literal("No machine gun rounds left."), true);
		}
	}

	/** Trees, walls, and the ground when it comes too fast. */
	private void strike(float amount) {
		if (amount < 4 || age < struck) return;
		struck = age + 12;
		for (Entity e : getPassengerList()) if (e instanceof ServerPlayerEntity p) {
			Net.effect(p, "shake", (int) Math.min(24, 6 + amount / 6));
			Net.sound(p, "minecraft:entity.iron_golem.damage", p.getEyePos(), 1F, 0.6F);
		}
		hurt(amount, null);
	}

	/** With a player in the hatch. */
	private void tank(ServerWorld w) {
		if (!(getFirstPassenger() instanceof ServerPlayerEntity p)) {
			steer *= 0.85;
			push(w, steer);
			return;
		}
		var in = p.getPlayerInput();
		steer = MathHelper.lerp(0.07, steer, fuel <= 0 ? 0 : in.forward() ? 0.19 : in.backward() ? -0.1 : 0);
		if (fuel > 0) setYaw(getYaw() + (in.left() ? -2F : in.right() ? 2F : 0));
		if ((Math.abs(steer) > 0.03 || in.left() || in.right()) && age % 2 == 0 && --fuel == 0) p.sendMessage(Text.literal("Out of fuel."), true);
		push(w, steer);
		float off = MathHelper.wrapDegrees(p.getYaw() - turret());
		dataTracker.set(TURRET, turret() + MathHelper.clamp(off, -4.5F, 4.5F));
		dataTracker.set(BARREL, MathHelper.clamp(p.getPitch(), -22, 10));
		Vec3d dir = getRotationVector(barrel(), turret()), from = gunAt().add(dir.multiply(3.4));
		if (in.jump() && reload <= 0) {
			if (!GunItem.takeAmmo(p, GunItem.Kind.ROCKET_LAUNCHER)) {
				reload = 20;
				p.sendMessage(Text.literal("No rockets left to load it with."), true);
				return;
			}
			reload = 80;
			ShellEntity.launch(w, this, from, dir.add(0, 0.015, 0).normalize().multiply(2.8), ShellEntity.Kind.TANK);
			w.spawnParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 14, 0.2, 0.2, 0.2, 0.05);
			for (ServerPlayerEntity o : w.getPlayers()) if (o.squaredDistanceTo(this) < 200 * 200) Net.sound(o, "cannon", from, 10F, 1F);
			Net.effect(p, "shake", 8);
		} else if (in.sprint() && age % 3 == 0 && GunItem.takeAmmo(p, GunItem.Kind.MACHINE_GUN)) Ballistics.shoot(w, p, gunAt().add(dir.multiply(1.3)), dir, GunItem.Kind.MACHINE_GUN, 0.02, 1F, false);
	}

	private void manned(ServerWorld w) {
		setVelocity(Vec3d.ZERO);
		if (!(getFirstPassenger() instanceof ServerPlayerEntity p)) {
			if (getFirstPassenger() instanceof SoldierEntity && target != null) {
				boolean on = aim(target, 8);
				if (on && kind() == Kind.GUN_NEST && age % 3 == 0 && (burst = (burst + 1) % 40) < 16) machineGun(w, target, 0.035);
				if (kind() == Kind.MORTAR && reload <= 0 && distanceTo(target) > 14) {
					reload = 100;
					ShellEntity.lob(w, this, gunAt(), Mc.pos(target).add(random.nextGaussian() * 4, 0, random.nextGaussian() * 4), ShellEntity.Kind.MORTAR, 50);
				}
			}
			if (!hasPassengers() && kind() == Kind.GUN_NEST && age > 100 && getCommandTags().contains("block")) discard(); // folds back into the block
			if (kind() == Kind.ANTI_AIR) for (VehicleEntity v : w.getEntitiesByClass(VehicleEntity.class, getBoundingBox().expand(90), v -> (v.kind() == Kind.HELICOPTER || v.kind() == Kind.PLANE) && v.attacker != attacker)) if (age % 6 == 0) {
				tracer(w, v.getBoundingBox().getCenter());
				if (random.nextInt(4) == 0) v.hurt(9, null);
				break;
			}
			return;
		}
		dataTracker.set(TURRET, p.getYaw());
		dataTracker.set(BARREL, p.getPitch());
		setYaw(p.getYaw());
		if (!p.getPlayerInput().jump()) return;
		Vec3d dir = p.getRotationVec(1F), g = gunAt().add(dir.multiply(1.2));
		if (kind() == Kind.MORTAR) {
			if (reload > 0) return;
			reload = 60;
			double reach = 20 + (90 - Math.abs(p.getPitch() + 45)) * 0.7;
			Vec3d flat = dir.multiply(1, 0, 1).normalize();
			ShellEntity.lob(w, this, g, Mc.pos(this).add(flat.multiply(reach)), ShellEntity.Kind.MORTAR, 55);
			for (ServerPlayerEntity o : w.getPlayers()) if (o.squaredDistanceTo(this) < 120 * 120) Net.sound(o, "gun_rocket", g, 5F, 0.8F);
		} else if (age % 2 == 0) {
			Ballistics.shoot(w, p, g, dir, GunItem.Kind.MACHINE_GUN, 0.018, kind() == Kind.ANTI_AIR ? 1.5F : 1F, false);
			Net.effect(p, "recoil_smg", 1);
		}
	}

	private void tracer(ServerWorld w, Vec3d to) {
		Vec3d g = gunAt();
		double len = g.distanceTo(to);
		for (double d = 2; d < len; d += 4) {
			Vec3d q = g.lerp(to, d / len);
			w.spawnParticles(ParticleTypes.END_ROD, q.x, q.y, q.z, 1, 0, 0, 0, 0);
		}
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(this) < 120 * 120) Net.sound(p, "gun_mg", g, 4F, 0.8F);
	}

	// ---------------------------------------------------------------- damage

	public void shot(LivingEntity by, GunItem.Kind gun, float amount) {
		float share = switch (kind()) {
			case TANK, WARSHIP, TRAIN -> 0F; // bullets ring off it
			case PARKED -> 0.05F;
			case HULK, HULK_TANK -> 0F;
			case HELICOPTER, PLANE -> gun == GunItem.Kind.MACHINE_GUN || gun.is(GunItem.Trait.HEAVY_PIERCE) ? 0.6F : 0.2F;
			default -> 0.5F;
		};
		if (share == 0) {
			((ServerWorld) getEntityWorld()).spawnParticles(ParticleTypes.CRIT, getX(), getY() + 1.4, getZ(), 4, 0.9, 0.5, 0.9, 0.1);
			return;
		}
		hurt(amount * share, by);
	}

	public void hurt(float amount, Entity by) {
		if (isRemoved() || falling() || kind() == Kind.TRAIN || kind() == Kind.CRATE || kind().dead()) return;
		float h = health() - amount;
		dataTracker.set(HEALTH, Math.max(0, h));
		if (by instanceof ServerPlayerEntity p) War.crimeVehicle(this, p);
		if (h > 0 || !(getEntityWorld() instanceof ServerWorld w)) return;
		if (kind() == Kind.HELICOPTER || kind() == Kind.PLANE || kind() == Kind.PATROL) {
			dataTracker.set(FALLING, true);
			return;
		}
		removeAllPassengers();
		Vec3d at = Mc.pos(this).add(0, 1, 0);
		Kind k = kind();
		Faction f = faction();
		discard();
		if (k == Kind.GUN_NEST || k == Kind.MORTAR || k == Kind.ANTI_AIR) return;
		Blast.at(w, null, at, k == Kind.TANK || k == Kind.PARKED ? 3.5F : 2.5F, false, true);
		War.wreck(w, at, k, f);
		com.doctornowhere.campaign.Campaign.wrecked(this);
		if (k == Kind.TANK || k == Kind.PARKED) hulk(w, at.add(0, -0.9, 0), Kind.HULK_TANK, f, getYaw(), random.nextInt(13) - 6);
	}

	private void crash(ServerWorld w) {
		setVelocity(getVelocity().multiply(0.99).add(0, -0.035, 0));
		setYaw(getYaw() + 14);
		setPosition(getX() + getVelocity().x, getY() + getVelocity().y, getZ() + getVelocity().z);
		w.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 6, 0.6, 0.6, 0.6, 0.05);
		w.spawnParticles(ParticleTypes.FLAME, getX(), getY() + 1, getZ(), 3, 0.5, 0.5, 0.5, 0.02);
		if (!w.getBlockState(getBlockPos()).isAir() || getY() < w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, getBlockX(), getBlockZ()) || age > 20 * 60 * 14) {
			Vec3d at = Mc.pos(this);
			Kind k = kind();
			Faction f = faction();
			List<ServerPlayerEntity> aboard = new ArrayList<>();
			for (Entity e : getPassengerList()) if (e instanceof ServerPlayerEntity p) aboard.add(p);
			removeAllPassengers();
			for (ServerPlayerEntity p : aboard) { // thrown clear, more or less
				double b = random.nextDouble() * Math.PI * 2;
				var spot = Mc.standNear(w, at.add(Math.cos(b) * 9, 1, Math.sin(b) * 9), 2F);
				spot.ifPresent(q -> p.networkHandler.requestTeleport(q.x, q.y, q.z, p.getYaw(), 30));
				p.onLanding();
				p.setHealth(Math.max(3F, p.getHealth() - 11));
				com.doctornowhere.survival.Survival.safeFor(p, 60);
				Net.effect(p, "blackout", 50);
				p.sendMessage(Text.literal("You are lying in the grass. Something behind you is burning.").formatted(net.minecraft.util.Formatting.GRAY), false);
			}
			discard();
			Blast.at(w, null, at, 4F, true, true);
			War.crashSite(w, at, k, f);
		}
	}

	@Override
	public boolean damage(ServerWorld world, DamageSource source, float amount) {
		if (kind().rails()) {
			if (train >= 0 && !falling()) com.doctornowhere.rail.Rails.hit(this, amount, source.getAttacker(), source.isIn(net.minecraft.registry.tag.DamageTypeTags.IS_EXPLOSION));
			return true;
		}
		if (kind() == Kind.STEAMER) {
			com.doctornowhere.sea.Sea.hit(this, amount, source.getAttacker(), source.isIn(net.minecraft.registry.tag.DamageTypeTags.IS_EXPLOSION));
			return true;
		}
		if (source.isIn(net.minecraft.registry.tag.DamageTypeTags.IS_EXPLOSION)) hurt(kind() == Kind.TANK || kind() == Kind.WARSHIP ? amount * 2.2F : amount * 1.6F, source.getAttacker());
		else if (source.getAttacker() instanceof PlayerEntity && kind() != Kind.TANK && kind() != Kind.WARSHIP && kind() != Kind.PARKED) hurt(amount * 0.3F, source.getAttacker());
		return true;
	}

	@Override
	public boolean canHit() {
		return !isRemoved();
	}

	@Override
	public boolean isCollidable(Entity e) {
		return kind() == Kind.PARKED || kind() == Kind.TRAIN || kind().dead() || kind().rails() && falling();
	}

	@Override
	public float getStepHeight() {
		return 1.3F;
	}

	@Override
	public boolean shouldRender(double distance) {
		return distance < 220 * 220;
	}

	@Override
	protected void readCustomData(ReadView view) {
		dataTracker.set(KIND, view.getInt("kind", Kind.TRUCK.ordinal()));
		dataTracker.set(FACTION, view.getInt("faction", 0));
		dataTracker.set(HEALTH, view.getFloat("health", 100));
		fuel = view.getInt("fuel", 0);
		dataTracker.set(BARREL, view.getFloat("roll", 0));
		ours = view.getBoolean("ours", false);
		if (ours) dataTracker.set(ROTOR, 0F);
		for (int i = 0; i < 4; i++) mended[i] = view.getInt("mended" + i, 0);
	}

	@Override
	protected void writeCustomData(WriteView view) {
		view.putInt("kind", kind().ordinal());
		view.putInt("faction", faction().ordinal());
		view.putFloat("health", health());
		view.putInt("fuel", fuel);
		if (kind().dead()) view.putFloat("roll", barrel());
		view.putBoolean("ours", ours);
		for (int i = 0; i < 4; i++) view.putInt("mended" + i, mended[i]);
	}

	/** Only a player's own truck is worth keeping. */
	@Override
	public boolean shouldSave() {
		return super.shouldSave() && (kind() == Kind.TRUCK || kind() == Kind.HULK || ours || kind() == Kind.HULK_TANK && mended[0] > 0);
	}
}
