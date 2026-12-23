package com.doctornowhere.client.mixin;

import com.doctornowhere.client.ScreenEffects;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.Vec2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Being held down: you can look about, and that is all. Without this the server has to keep dragging you back. */
@Mixin(KeyboardInput.class)
public abstract class HeldMixin extends Input {
	@Inject(method = "tick", at = @At("TAIL"), require = 0)
	private void doctorNowhere$held(CallbackInfo ci) {
		if (!ScreenEffects.held()) return;
		playerInput = PlayerInput.DEFAULT;
		movementVector = Vec2f.ZERO;
	}
}
