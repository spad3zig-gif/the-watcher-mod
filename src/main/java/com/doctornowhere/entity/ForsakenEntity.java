package com.doctornowhere.entity;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** People who stayed outside too long. They sing, they raid villages and camps, and they do not burn. */
public class ForsakenEntity extends ZombieEntity {
	/** One voice at a time, however many of them there are. */
	private static long lastSpoke;

	public ForsakenEntity(EntityType<? extends ZombieEntity> type, World world) {
		super(type, world);
	}

	@Override
	protected void initCustomGoals() {
		super.initCustomGoals();
		targetSelector.add(3, new ActiveTargetGoal<>(this, SurvivorEntity.class, false));
		targetSelector.add(3, new ActiveTargetGoal<>(this, GuardEntity.class, true));
		targetSelector.add(3, new ActiveTargetGoal<>(this, CollectorEntity.class, true));
	}

	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, @Nullable EntityData data) {
		EntityData d = super.initialize(world, difficulty, reason, new ZombieEntity.ZombieData(false, false));
		setBaby(false);
		setCanBreakDoors(true);
		return d;
	}

	@Override
	protected void initEquipment(Random random, LocalDifficulty difficulty) {
		int r = random.nextInt(10);
		if (r < 3) equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
		else if (r < 5) equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
		else if (r < 6) equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_HOE));
	}

	@Override
	protected boolean burnsInDaylight() {
		return false;
	}

	@Override
	protected boolean canConvertInWater() {
		return false;
	}

	@Override
	public void tick() {
		super.tick();
		if (getEntityWorld().isClient() || age % 40 != 0 || random.nextInt(9) != 0) return;
		PlayerEntity near = getEntityWorld().getClosestPlayer(this, 18);
		long now = getEntityWorld().getTime();
		if (near instanceof ServerPlayerEntity p && getTarget() != null && Math.abs(now - lastSpoke) > 240) {
			lastSpoke = now;
			Voices.play(p, "forsaken.line" + (1 + random.nextInt(6)), com.doctornowhere.util.Mc.pos(this).add(0, 1.7, 0), 1.2F);
		}
	}
}
