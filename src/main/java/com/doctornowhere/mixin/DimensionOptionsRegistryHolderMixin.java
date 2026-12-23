package com.doctornowhere.mixin;

import com.doctornowhere.DoctorNowhereMod;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.serialization.Lifecycle;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.dimension.DimensionOptionsRegistryHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft calls any world with an extra dimension experimental and warns about it on every load. This vouches for ours only;
 * another mod's dimension still triggers the warning. If the game changes underneath it, it does nothing and the warning returns.
 */
@Mixin(DimensionOptionsRegistryHolder.class)
public abstract class DimensionOptionsRegistryHolderMixin {
	@Unique
	private static final RegistryKey<DimensionOptions> DREAM = RegistryKey.of(RegistryKeys.DIMENSION, DoctorNowhereMod.id("dream"));
	@Unique
	private static final RegistryKey<DimensionOptions> ELSEWHERE = RegistryKey.of(RegistryKeys.DIMENSION, DoctorNowhereMod.id("elsewhere"));

	@Unique
	private static final RegistryKey<DimensionOptions> INTAKE = RegistryKey.of(RegistryKeys.DIMENSION, DoctorNowhereMod.id("intake"));

	@Inject(method = "getLifecycle", at = @At("HEAD"), cancellable = true, require = 0)
	private static void doctorNowhere$dreamIsStable(RegistryKey<DimensionOptions> key, DimensionOptions options, CallbackInfoReturnable<Lifecycle> cir) {
		if (key.equals(DREAM) || key.equals(ELSEWHERE) || key.equals(INTAKE)) cir.setReturnValue(Lifecycle.stable());
	}

	@ModifyExpressionValue(method = "toConfig", at = @At(value = "INVOKE", target = "Ljava/util/List;size()I"), require = 0)
	private int doctorNowhere$dontCountTheDream(int size, Registry<DimensionOptions> existing) {
		return size - (existing.contains(DREAM) ? 1 : 0) - (existing.contains(ELSEWHERE) ? 1 : 0) - (existing.contains(INTAKE) ? 1 : 0);
	}
}
