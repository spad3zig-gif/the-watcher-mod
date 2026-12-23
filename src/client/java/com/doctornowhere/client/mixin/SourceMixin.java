package com.doctornowhere.client.mixin;

import com.doctornowhere.client.world.Echo;
import net.minecraft.client.sound.Source;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives each sound the walls and the room it is in, just before it is heard. */
@Mixin(Source.class)
public abstract class SourceMixin {
	@Shadow
	@Final
	private int pointer;
	@Unique
	private Vec3d doctorNowhere$at;

	@Inject(method = "setPosition", at = @At("HEAD"), require = 0)
	private void doctorNowhere$where(Vec3d at, CallbackInfo ci) {
		doctorNowhere$at = at;
	}

	@Inject(method = "play", at = @At("HEAD"), require = 0)
	private void doctorNowhere$through(CallbackInfo ci) {
		Echo.apply(pointer, doctorNowhere$at);
	}
}
