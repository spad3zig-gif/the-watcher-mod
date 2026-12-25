package com.doctornowhere.client.mixin;

import com.doctornowhere.client.gun.GunView;
import com.doctornowhere.item.GunItem;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A gun is held in two hands, and drawn with them. */
@Mixin(HeldItemRenderer.class)
public abstract class GunHandMixin {
	@Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true, require = 0)
	private void doctorNowhere$gun(AbstractClientPlayerEntity player, float tick, float pitch, Hand hand, float swing, ItemStack item, float equip, MatrixStack matrices, OrderedRenderCommandQueue queue, int light, CallbackInfo ci) {
		if (hand == Hand.MAIN_HAND) {
			if (GunView.draw(player, tick, item, matrices, queue, light)) ci.cancel();
		} else if (player.getMainHandStack().getItem() instanceof GunItem g && !(g.kind == GunItem.Kind.PISTOL && !item.isEmpty() && !GunView.loading())) ci.cancel(); // the other hand is on the gun
	}
}
