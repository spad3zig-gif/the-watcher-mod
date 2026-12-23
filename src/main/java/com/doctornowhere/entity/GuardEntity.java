package com.doctornowhere.entity;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** A survivor who keeps watch with a crossbow. Shoots the Forsaken on sight and leaves you alone unless you start it. */
public class GuardEntity extends PillagerEntity {
	public GuardEntity(EntityType<? extends PillagerEntity> type, World world) {
		super(type, world);
		setAbleToJoinRaid(false);
	}

	@Override
	protected void initGoals() {
		super.initGoals();
		targetSelector.clear(g -> true);
		targetSelector.add(1, new RevengeGoal(this, GuardEntity.class, SurvivorEntity.class).setGroupRevenge());
		targetSelector.add(2, new ActiveTargetGoal<>(this, ForsakenEntity.class, true));
		targetSelector.add(2, new ActiveTargetGoal<>(this, CollectorEntity.class, true));
		targetSelector.add(3, new ActiveTargetGoal<>(this, net.minecraft.entity.mob.HostileEntity.class, 10, true, false, (t, w) -> !(t instanceof GuardEntity) && !(t instanceof WatcherEntity) && !(t instanceof net.minecraft.entity.mob.EndermanEntity) && !(t instanceof net.minecraft.entity.mob.ZombifiedPiglinEntity)));
	}

	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, @Nullable EntityData data) {
		EntityData d = super.initialize(world, difficulty, reason, data);
		setPatrolLeader(false);
		setAbleToJoinRaid(false);
		equipStack(EquipmentSlot.HEAD, ItemStack.EMPTY);
		setCustomName(Text.translatable("entity.doctor_nowhere.survivor_guard"));
		return d;
	}
}
