package com.doctornowhere.client.mixin;

import com.doctornowhere.client.screen.SceneScreen;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a scene plays the camera goes where the scene says. */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	protected abstract void setPos(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Inject(method = "update", at = @At("TAIL"), require = 0)
	private void doctorNowhere$scene(World area, Entity focused, boolean thirdPerson, boolean inverse, float tick, CallbackInfo ci) {
		double[] k = SceneScreen.camera(tick);
		if (k == null) return;
		setRotation((float) k[3], (float) k[4]);
		setPos(k[0], k[1], k[2]);
	}
}
