package com.watcherrelations.mixin;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.War;
import com.watcherrelations.Relations;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A trader who has been told whom to sell to. */
@Mixin(value = Talk.class, remap = false)
public abstract class TalkMixin {
	@Inject(method = "interact", at = @At("HEAD"), cancellable = true, remap = false)
	private static void watcherRelations$trade(SoldierEntity s, ServerPlayerEntity p, CallbackInfoReturnable<Boolean> cir) {
		if (s.role() != SoldierEntity.Role.TRADER || s.stance() == SoldierEntity.DOWN || s.stance() == SoldierEntity.SURRENDER || War.get() == null) return;
		Boolean b = Relations.door(p.getUuid(), s.faction(), Relations.Door.TRADE);
		if (b == null) return;
		if (!b) {
			s.say("warn", 1F);
			p.sendMessage(Text.literal("\"Not to you.\" " + War.title(s.faction()) + " do not sell you anything.").formatted(Formatting.GRAY), false);
		} else if (s.getCustomer() == null) {
			s.say("trade", 1F);
			s.setCustomer(p);
			s.sendOffers(p, Text.literal(War.title(s.faction())), 1);
		}
		cir.setReturnValue(true);
	}
}
