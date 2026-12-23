package com.doctornowhere.client.mixin;

import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How long the last lightning still lights the sky. */
@Mixin(ClientWorld.class)
public interface LightningAccessor {
	@Accessor("lightningTicksLeft")
	int doctorNowhere$lightning();
}
