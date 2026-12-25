package com.doctornowhere.client.mixin;

import com.doctornowhere.client.gun.GunHold;
import com.doctornowhere.item.GunItem;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.ArmedEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** And the gun itself, as everybody else sees it. */
@Mixin(HeldItemFeatureRenderer.class)
public abstract class GunHeldMixin {
	@Inject(method = "renderItem", at = @At("HEAD"), cancellable = true, require = 0)
	private void doctorNowhere$gun(ArmedEntityRenderState state, ItemRenderState item, ItemStack stack, Arm arm, MatrixStack matrices, OrderedRenderCommandQueue queue, int light, CallbackInfo ci) {
		if (!(stack.getItem() instanceof GunItem) || !(state instanceof PlayerEntityRenderState p) || arm != state.mainArm) return;
		if (((FeatureRenderer<?, ?>) (Object) this).getContextModel() instanceof BipedEntityModel<?> m && GunHold.draw(p, m, matrices, queue, light)) ci.cancel();
	}
}
