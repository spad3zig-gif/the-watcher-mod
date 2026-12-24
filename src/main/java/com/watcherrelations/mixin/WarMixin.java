package com.watcherrelations.mixin;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.watcherrelations.Quiet;
import com.watcherrelations.Rebellion;
import com.watcherrelations.Relations;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** The war asks here first whether an admin has already decided. */
@Mixin(value = War.class, remap = false)
public abstract class WarMixin implements Quiet {
	@Shadow(remap = false)
	@Final
	private Map<Integer, Long> nextBattle;
	@Shadow(remap = false)
	@Final
	public ServerWorld world;

	@Inject(method = "unwelcome", at = @At("HEAD"), cancellable = true, remap = false)
	private void watcherRelations$shoots(Faction f, ServerPlayerEntity p, boolean attacking, boolean close, CallbackInfoReturnable<Boolean> cir) {
		Boolean b = Relations.shoots(p, f);
		if (b != null) cir.setReturnValue(b);
	}

	@Inject(method = "hostile", at = @At("HEAD"), cancellable = true, remap = false)
	private void watcherRelations$hostile(ServerPlayerEntity p, Faction f, CallbackInfoReturnable<Boolean> cir) {
		Boolean b = Relations.shoots(p, f);
		if (b != null) cir.setReturnValue(b);
	}

	/** The garrison does not get anybody new while the town is up in arms. */
	@Inject(method = "fill", at = @At("HEAD"), cancellable = true, remap = false)
	private void watcherRelations$rebellion(WarMap.Site s, @Coerce Object garrison, CallbackInfo ci) {
		if (Rebellion.raging(s.id())) ci.cancel();
	}

	@Override
	public void watcherRelations$noBattle(int town) {
		long now = world.getTime();
		nextBattle.merge(town, now + 20L * 60 * 5, Math::max);
	}
}
