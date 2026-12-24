package com.watcherbattles.mixin;

import com.doctornowhere.entity.WatcherEntity;
import com.watcherbattles.Hunters;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Watcher only makes it go away. Somebody ought to know that it is dead. */
@Mixin(WatcherEntity.class)
public abstract class MonsterMixin {
	@Inject(method = "damage", at = @At(value = "INVOKE", target = "Lcom/doctornowhere/entity/WatcherEntity;vanish()V", remap = false))
	private void battles$dead(ServerWorld w, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		Hunters.killed(w, (WatcherEntity) (Object) this, source.getAttacker());
	}
}
