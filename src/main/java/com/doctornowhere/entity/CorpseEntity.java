package com.doctornowhere.entity;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.war.Faction;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Somebody who was alive a minute ago. Can be searched, dragged out of sight, and found by whoever feeds at night. */
public class CorpseEntity extends Entity {
	private static final TrackedData<Integer> FACTION = DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> ROLE = DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> LIMBS = DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> LOOK = DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.INTEGER);

	/** Which soldier this was, what he wore over his uniform, and who has hold of him. */
	private static final TrackedData<Integer> FROM = DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> KIT = DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> DRAGGER = DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.INTEGER);

	/** Only for showing: how it lies on whoever's screen this is. */
	public Object motion;
	private final List<ItemStack> pockets = new ArrayList<>();
	private UUID dragger;
	private boolean searched, found;
	/** Nobody heard this one go. */
	public boolean quiet;

	public CorpseEntity(EntityType<?> type, World world) {
		super(type, world);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder b) {
		b.add(FACTION, 0);
		b.add(ROLE, 0);
		b.add(LIMBS, 0);
		b.add(LOOK, 0);
		b.add(FROM, 0);
		b.add(KIT, 0);
		b.add(DRAGGER, 0);
	}

	public Faction faction() {
		return Faction.at(dataTracker.get(FACTION));
	}

	public SoldierEntity.Role role() {
		return SoldierEntity.Role.values()[Math.floorMod(dataTracker.get(ROLE), SoldierEntity.Role.values().length)];
	}

	public int limbs() {
		return dataTracker.get(LIMBS);
	}

	public int look() {
		return dataTracker.get(LOOK);
	}

	/** Where it really ended up on this screen, a step or two from where the server has it. */
	private net.minecraft.util.math.Vec3d lies;

	public boolean lies() {
		return lies != null;
	}

	public void lies(net.minecraft.util.math.Vec3d at) {
		lies = at;
		setBoundingBox(calculateBoundingBox());
	}

	@Override
	protected net.minecraft.util.math.Box calculateDefaultBoundingBox(net.minecraft.util.math.Vec3d at) {
		return super.calculateDefaultBoundingBox(lies == null ? at : lies);
	}

	public int from() {
		return dataTracker.get(FROM);
	}

	/** The lowest four bits are the kit, the fifth is for veterans. */
	public int kit() {
		return dataTracker.get(KIT);
	}

	/** The number of whoever drags it, or 0. */
	public int dragger() {
		return dataTracker.get(DRAGGER);
	}

	public static CorpseEntity leave(ServerWorld w, SoldierEntity s, List<ItemStack> pockets) {
		if (!DnConfig.get().environment.bloodLikeEffects && pockets.isEmpty()) return null;
		List<CorpseEntity> near = w.getEntitiesByClass(CorpseEntity.class, s.getBoundingBox().expand(64, 32, 64), e -> true);
		int most = DnConfig.get().performance.lowEnd ? 14 : 50;
		if (near.size() >= most) near.stream().max(java.util.Comparator.comparingInt(c -> c.age)).ifPresent(Entity::discard);
		CorpseEntity c = ModEntities.CORPSE.create(w, net.minecraft.entity.SpawnReason.EVENT);
		if (c == null) return null;
		c.dataTracker.set(FACTION, s.faction().ordinal());
		c.dataTracker.set(ROLE, s.role().ordinal());
		c.dataTracker.set(LIMBS, s.limbs());
		c.dataTracker.set(LOOK, s.look());
		c.dataTracker.set(FROM, s.getId());
		c.dataTracker.set(KIT, (s.role().fights ? s.kit() & 15 : 0) | (s.veteran() ? 16 : 0));
		c.pockets.addAll(pockets);
		c.quiet = s.getCommandTags().contains("quiet");
		c.refreshPositionAndAngles(s.getX(), s.getY() + 0.1, s.getZ(), s.getYaw(), 0);
		c.setVelocity(s.getVelocity().multiply(1.4));
		w.spawnEntity(c);
		return c;
	}

	@Override
	public void tick() {
		super.tick();
		if (getEntityWorld().isClient()) return;
		ServerWorld w = (ServerWorld) getEntityWorld();
		PlayerEntity p = dragger == null ? null : w.getPlayerByUuid(dragger);
		if (p != null && p.isAlive() && !p.hasVehicle() && !p.handSwinging && squaredDistanceTo(p) < 16) { // on a rope as long as an arm
			net.minecraft.util.math.Vec3d to = new net.minecraft.util.math.Vec3d(p.getX() - getX(), 0, p.getZ() - getZ());
			double far = to.length();
			if (far > 1.4) setVelocity(to.multiply((far - 1.4) / far * 0.55).add(0, p.getY() > getY() + 0.4 && horizontalCollision ? 0.42 : getVelocity().y, 0));
			else setVelocity(getVelocity().multiply(0.4, 1, 0.4));
			if (far > 0.3) setYaw((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
			p.setSprinting(false);
			if (age % 5 == 0) p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.SLOWNESS, 12, 1, true, false, false));
		} else if (dragger != null) {
			if (p != null) p.sendMessage(Text.literal("You let go."), true);
			dragger = null;
		}
		int by = dragger == null ? 0 : p.getId();
		if (by != dragger()) dataTracker.set(DRAGGER, by);
		if (isTouchingWater()) setVelocity(getVelocity().multiply(0.9).add(0, getFluidHeight(net.minecraft.registry.tag.FluidTags.WATER) > 0.25 ? 0.03 : -0.02, 0)); // it floats
		else if (!hasNoGravity()) setVelocity(getVelocity().add(0, -0.05, 0));
		move(MovementType.SELF, getVelocity());
		setVelocity(getVelocity().multiply(isOnGround() ? 0.5 : 0.96, 0.96, isOnGround() ? 0.5 : 0.96));
		int seconds = DnConfig.get().performance.lowEnd ? 60 : 20 * 50;
		if (age > seconds * 20) discard();
		// a body somebody comes across raises the alarm, unless it has been hidden
		if (quiet && !found && age % 40 == 0 && age > 60 && !isTouchingWater() && !w.getBlockState(getBlockPos()).isOf(net.minecraft.block.Blocks.TALL_GRASS)) {
			for (SoldierEntity s : w.getEntitiesByClass(SoldierEntity.class, getBoundingBox().expand(9), s -> s.faction() == faction() && s.stance() != SoldierEntity.LYING)) {
				if (!s.canSee(this)) continue;
				found = true;
				com.doctornowhere.war.War.alarm(s, this);
				break;
			}
		}
	}

	@Override
	public ActionResult interact(PlayerEntity player, Hand hand) {
		if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
		if (!(player instanceof ServerPlayerEntity p)) return ActionResult.SUCCESS;
		if (p.isSneaking()) {
			dragger = dragger == null ? p.getUuid() : null;
			p.sendMessage(Text.literal(dragger == null ? "You let go." : "You have hold of the body. Crouch and click it again, or hit something, to let go."), true);
			return ActionResult.SUCCESS;
		}
		if (searched) {
			p.sendMessage(Text.literal("Nothing left on them."), true);
			return ActionResult.SUCCESS;
		}
		searched = true;
		playSound(SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value(), 0.8F, 0.8F);
		if (role().fights && (quiet || random.nextInt(4) == 0)) {
			ItemStack u = new ItemStack(ModItems.UNIFORM);
			Attach.put(u, "faction", faction().id);
			pockets.add(u);
		}
		if (pockets.isEmpty()) p.sendMessage(Text.literal("Nothing useful."), true);
		for (ItemStack s : pockets) if (!p.giveItemStack(s)) p.dropItem(s, false);
		pockets.clear();
		return ActionResult.SUCCESS;
	}

	@Override
	public boolean damage(ServerWorld world, DamageSource source, float amount) {
		if (source.isIn(net.minecraft.registry.tag.DamageTypeTags.IS_EXPLOSION) && amount > 8) {
			for (int l : new int[]{SoldierEntity.LEFT_ARM, SoldierEntity.RIGHT_LEG}) if ((limbs() & l) == 0) dataTracker.set(LIMBS, limbs() | l);
			setVelocity(getVelocity().add(random.nextGaussian() * 0.3, 0.5, random.nextGaussian() * 0.3));
		}
		return false;
	}

	@Override
	public boolean canHit() {
		return !isRemoved();
	}

	@Override
	protected void readCustomData(ReadView view) { }

	@Override
	protected void writeCustomData(WriteView view) { }
}
