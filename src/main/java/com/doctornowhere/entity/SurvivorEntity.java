package com.doctornowhere.entity;

import com.doctornowhere.item.ModItems;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.EscapeDangerGoal;
import net.minecraft.entity.ai.goal.FleeEntityGoal;
import net.minecraft.entity.ai.goal.LookAtCustomerGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.StopFollowingCustomerGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.passive.WanderingTraderEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** Lives in a camp, sells guns, runs from everything else. Never wanders off for good. */
public class SurvivorEntity extends WanderingTraderEntity {
	private int talkCooldown;

	public SurvivorEntity(EntityType<? extends WanderingTraderEntity> type, World world) {
		super(type, world);
		setDespawnDelay(0);
	}

	@Override
	protected void initGoals() {
		goalSelector.add(0, new SwimGoal(this));
		goalSelector.add(1, new StopFollowingCustomerGoal(this));
		goalSelector.add(1, new FleeEntityGoal<>(this, ForsakenEntity.class, 10F, 0.55, 0.75));
		goalSelector.add(1, new FleeEntityGoal<>(this, CollectorEntity.class, 12F, 0.55, 0.75));
		goalSelector.add(1, new FleeEntityGoal<>(this, WatcherEntity.class, 14F, 0.55, 0.8));
		goalSelector.add(1, new EscapeDangerGoal(this, 0.7));
		goalSelector.add(1, new LookAtCustomerGoal(this));
		goalSelector.add(8, new WanderAroundFarGoal(this, 0.35, 0.4F));
		goalSelector.add(9, new LookAtEntityGoal(this, PlayerEntity.class, 6F));
	}

	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, @Nullable EntityData data) {
		EntityData d = super.initialize(world, difficulty, reason, data);
		setCustomName(Text.translatable("entity.doctor_nowhere.survivor"));
		setDespawnDelay(0);
		return d;
	}

	@Override
	protected void fillRecipes(ServerWorld world) {
		TradeOfferList o = getOffers();
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 14), Optional.empty(), new ItemStack(ModItems.PISTOL), 2, 5, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 4), Optional.empty(), new ItemStack(ModItems.ROUNDS, 16), 10, 2, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 22), Optional.of(new TradedItem(Items.IRON_INGOT, 4)), new ItemStack(ModItems.SHOTGUN), 2, 8, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 5), Optional.empty(), new ItemStack(ModItems.SHELLS, 8), 10, 2, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 30), Optional.of(new TradedItem(Items.DIAMOND, 2)), new ItemStack(ModItems.RIFLE), 1, 12, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 2), Optional.empty(), new ItemStack(Items.BREAD, 6), 12, 1, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 3), Optional.empty(), new ItemStack(Items.TORCH, 16), 12, 1, 0.05F));
		sniper(o);
		// what they want in return
		o.add(new TradeOffer(new TradedItem(Items.ROTTEN_FLESH, 20), Optional.empty(), new ItemStack(Items.EMERALD), 16, 2, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.IRON_INGOT, 5), Optional.empty(), new ItemStack(Items.EMERALD, 2), 12, 2, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.GUNPOWDER, 6), Optional.empty(), new ItemStack(Items.EMERALD), 12, 2, 0.05F));
	}

	private static void sniper(TradeOfferList o) {
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 44), Optional.of(new TradedItem(Items.DIAMOND, 4)), new ItemStack(ModItems.SNIPER), 1, 15, 0.05F));
		o.add(new TradeOffer(new TradedItem(Items.EMERALD, 6), Optional.empty(), new ItemStack(ModItems.SNIPER_ROUNDS, 4), 8, 3, 0.05F));
	}

	@Override
	public ActionResult interactMob(PlayerEntity player, Hand hand) {
		if (player instanceof ServerPlayerEntity p && talkCooldown <= 0 && random.nextInt(2) == 0) {
			talkCooldown = 20 * 30;
			Voices.play(p, "survivor.trade" + (1 + random.nextInt(4)), com.doctornowhere.util.Mc.pos(this).add(0, 1.6, 0), 1F);
		}
		// survivors met before there were snipers start stocking them too
		if (!getEntityWorld().isClient() && getOffers().stream().noneMatch(o -> o.getSellItem().isOf(ModItems.SNIPER))) sniper(getOffers());
		return super.interactMob(player, hand);
	}

	@Override
	public void tick() {
		super.tick();
		if (talkCooldown > 0) talkCooldown--;
	}
}
