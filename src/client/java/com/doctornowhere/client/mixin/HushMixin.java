package com.doctornowhere.client.mixin;

import com.doctornowhere.client.ScreenEffects;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Near the Quiet, nothing makes a sound: not your steps, not your gun, not the friend next to you. */
@Mixin(SoundManager.class)
public abstract class HushMixin {
	@Inject(method = "play(Lnet/minecraft/client/sound/SoundInstance;)Lnet/minecraft/client/sound/SoundSystem$PlayResult;", at = @At("HEAD"), cancellable = true, require = 0)
	private void doctorNowhere$hush(SoundInstance sound, CallbackInfoReturnable<SoundSystem.PlayResult> cir) {
		if (ScreenEffects.hushed() && sound.getCategory() != net.minecraft.sound.SoundCategory.MASTER) cir.setReturnValue(SoundSystem.PlayResult.NOT_STARTED);
	}
}
