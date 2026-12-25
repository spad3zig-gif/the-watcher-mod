package com.doctornowhere.client.mixin;

import com.doctornowhere.client.render.Lens;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.memory.ObjectAllocator;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The world is finished and the hand is not drawn yet. */
@Mixin(value = WorldRenderer.class, priority = 2000)
public abstract class WorldLensMixin {
	@Inject(method = "render", at = @At("RETURN"), require = 0)
	private void doctorNowhere$lens(ObjectAllocator allocator, RenderTickCounter counter, boolean outline, Camera camera, Matrix4f position, Matrix4f basic, Matrix4f projection, GpuBufferSlice fog, Vector4f air, boolean sky, CallbackInfo ci) {
		com.doctornowhere.client.render.Pace.picture(projection);
		Lens.world(camera, position, projection, air, counter.getTickProgress(false));
	}
}
