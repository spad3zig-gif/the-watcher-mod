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
		if (k == null) {
			int low = thirdPerson ? 0 : com.doctornowhere.client.ScreenEffects.lying();
			Camera c = (Camera) (Object) this;
			if (low == 0) {
				float[] hand = thirdPerson ? null : com.doctornowhere.client.world.Tape.hand(tick);
				if (hand != null) setRotation(c.getYaw() + hand[0], Math.max(-90, Math.min(90, c.getPitch() + hand[1])));
				return;
			}
			var at = c.getCameraPos();
			if (low == 2) setRotation(c.getYaw(), Math.max(-80, Math.min(10, c.getPitch() * 0.7F - 24)));
			setPos(at.x, at.y - (low == 2 ? 1.22 : 0.95), at.z);
			return;
		}
		setRotation((float) k[3], (float) k[4]);
		setPos(k[0], k[1], k[2]);
	}
}
