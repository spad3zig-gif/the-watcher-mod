package com.watcherbattles.mixin;

import com.watcherbattles.Kit;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class ItemMixin {
	@Inject(method = "finishUsing", at = @At("HEAD"), cancellable = true)
	private void battles$surgeon(World world, LivingEntity user, CallbackInfoReturnable<ItemStack> cir) {
		ItemStack me = (ItemStack) (Object) this;
		if (user instanceof ServerPlayerEntity p && Kit.is(me)) cir.setReturnValue(Kit.used(me, p));
	}
}
