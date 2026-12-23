package com.doctornowhere.client.mixin;

import com.doctornowhere.client.world.Echo;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundSystem.class)
public abstract class SoundSystemMixin {
	@Inject(method = "play(Lnet/minecraft/client/sound/SoundInstance;)Lnet/minecraft/client/sound/SoundSystem$PlayResult;", at = @At("HEAD"), require = 0)
	private void doctorNowhere$starting(SoundInstance sound, CallbackInfoReturnable<SoundSystem.PlayResult> cir) {
		try {
			Echo.starting(sound);
		} catch (RuntimeException ignored) { } // some mods' sounds have no place until they are playing
	}
}
