package com.doctornowhere.mixin;

import com.doctornowhere.item.GunItem;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Somebody with a gun in his hand does not swing it: the game's own "swing" is his finger on the trigger. */
@Mixin(ServerPlayNetworkHandler.class)
public abstract class TriggerMixin {
	@Shadow
	public ServerPlayerEntity player;

	@Inject(method = "onHandSwing", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerPlayerEntity;swingHand(Lnet/minecraft/util/Hand;)V"), cancellable = true)
	private void doctorNowhere$trigger(HandSwingC2SPacket packet, CallbackInfo ci) {
		if (packet.getHand() != Hand.MAIN_HAND || !(player.getMainHandStack().getItem() instanceof GunItem)) return;
		ci.cancel();
		com.doctornowhere.util.Guard.run("a trigger", () -> GunItem.trigger(player));
	}
}
