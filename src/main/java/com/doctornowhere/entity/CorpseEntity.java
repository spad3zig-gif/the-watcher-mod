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
	}

	public Faction faction() {
		return Faction.ALL[Math.floorMod(dataTracker.get(FACTION), Faction.ALL.length)];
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
		if (p != null && p.isAlive() && p.isSneaking() && squaredDistanceTo(p) < 16) {
			net.minecraft.util.math.Vec3d back = p.getRotationVec(1F).multiply(-1, 0, -1).normalize().multiply(1.1);
			net.minecraft.util.math.Vec3d to = new net.minecraft.util.math.Vec3d(p.getX() + back.x, p.getY(), p.getZ() + back.z);
			setVelocity(to.subtract(getX(), getY(), getZ()).multiply(0.4));
			setYaw(p.getYaw());
		} else dragger = null;
		if (!hasNoGravity()) setVelocity(getVelocity().add(0, -0.05, 0));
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
			p.sendMessage(Text.literal(dragger == null ? "You let go." : "You drag the body. Keep crouching."), true);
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
