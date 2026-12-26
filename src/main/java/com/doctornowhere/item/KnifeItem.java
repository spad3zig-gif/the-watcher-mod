package com.doctornowhere.item;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.War;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

/** A knife. Crouched behind somebody who has not noticed you, it takes about two seconds and makes no sound. */
public class KnifeItem extends Item {
	public KnifeItem(Settings settings) {
		super(settings);
	}

	/** Whether this one could be taken from behind right now. */
	public static boolean unaware(PlayerEntity p, SoldierEntity e) {
		if (!p.isSneaking() || !e.isAlive() || e.getTarget() != null || e.role() == SoldierEntity.Role.HITCHHIKER) return false;
		Vec3d facing = Vec3d.fromPolar(0, e.getBodyYaw()), to = Mc.pos(p).subtract(Mc.pos(e)).multiply(1, 0, 1).normalize();
		return facing.dotProduct(to) < -0.35 && p.squaredDistanceTo(e) < 7;
	}

	/** @return true when the ordinary hit should not happen */
	public static boolean take(ServerPlayerEntity p, Entity target) {
		if (!(target instanceof SoldierEntity e) || !(p.getMainHandStack().getItem() instanceof KnifeItem) || !unaware(p, e)) return false;
		if (e.getCommandTags().contains("taken")) return true;
		e.addCommandTag("taken");
		e.stun(60);
		e.stance(SoldierEntity.HELD);
		e.getNavigation().stop();
		p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 3, false, false));
		Net.sound(p, "minecraft:entity.player.attack.weak", p.getEyePos(), 0.4F, 0.6F);
		com.doctornowhere.war.Roads.later(38, () -> {
			if (e.isRemoved() || !e.isAlive()) return;
			if (p.isRemoved() || !p.isAlive() || p.squaredDistanceTo(e) > 9 || !(p.getMainHandStack().getItem() instanceof KnifeItem)) { // got loose
				e.removeCommandTag("taken");
				e.stance(SoldierEntity.NORMAL);
				e.say("hurt", 1.6F);
				if (War.stray(e, p)) return;
				e.grudge(p, 90);
				War.crime(e, p, false);
				return;
			}
			e.addCommandTag("quiet");
			e.damage(Mc.world(p), Mc.world(p).getDamageSources().generic(), 10000F);
			if (e.isAlive()) e.damage(Mc.world(p), Mc.world(p).getDamageSources().generic(), 10000F);
			Net.sound(p, "gore", p.getEyePos(), 0.35F, 1.3F);
			p.sendMessage(Text.literal("Nobody heard. Crouch and drag the body out of sight."), true);
		});
		return true;
	}

	@Override
	public ActionResult useOnEntity(ItemStack stack, PlayerEntity user, LivingEntity entity, Hand hand) {
		return user instanceof ServerPlayerEntity p && take(p, entity) ? ActionResult.SUCCESS : ActionResult.PASS;
	}
}
