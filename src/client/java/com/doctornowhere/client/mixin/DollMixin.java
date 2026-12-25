package com.doctornowhere.client.mixin;

import com.doctornowhere.client.world.Dolls;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.entity.EntityRenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Whoever is falling over as a body of his own is not also tipped over by the game. */
@Mixin(EntityRenderManager.class)
public abstract class DollMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
	private void doctorNowhere$doll(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
		if (Dolls.hides(entity)) cir.setReturnValue(false);
	}
}
