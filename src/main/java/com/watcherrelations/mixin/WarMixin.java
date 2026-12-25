package com.watcherrelations.mixin;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.entity.SoldierEntity;
import com.watcherrelations.Quiet;
import com.watcherrelations.Rebellion;
import com.watcherrelations.Reasons;
import com.watcherrelations.Relations;
import com.watcherrelations.RelationsMod;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The war asks here first whether an admin has already decided. */
@Mixin(value = War.class, remap = false)
public abstract class WarMixin implements Quiet {
	@Shadow(remap = false)
	@Final
	private Map<Integer, Long> nextBattle;
	@Shadow(remap = false)
	@Final
	public ServerWorld world;

	@Shadow(remap = false)
	@Final
	private Map<Integer, ?> garrisons;

	@Shadow(remap = false)
	private void take(WarMap.Site s, Faction f) {
		throw new AssertionError();
	}

	@Shadow(remap = false)
	private void destroyed(Faction f, Faction by) {
		throw new AssertionError();
	}

	@Unique
	private int watcherRelations$was;

	@Inject(method = "standing", at = @At("HEAD"), remap = false)
	private void watcherRelations$before(ServerPlayerEntity p, Faction f, int by, CallbackInfo ci) {
		watcherRelations$was = Relations.standing(p, f);
	}

	@Inject(method = "standing", at = @At("RETURN"), remap = false)
	private void watcherRelations$after(ServerPlayerEntity p, Faction f, int by, CallbackInfo ci) {
		Reasons.moved(p, f, watcherRelations$was, Relations.standing(p, f));
	}

	/** In a rebellion somebody can have taken a side, and then only that counts. */
	@Inject(method = "angry", at = @At("HEAD"), cancellable = true, remap = false)
	private static void watcherRelations$sides(SoldierEntity s, ServerPlayerEntity p, CallbackInfoReturnable<Boolean> cir) {
		Boolean b = Rebellion.shoots(s, p);
		if (b != null) cir.setReturnValue(b);
	}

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

	@Override
	public void watcherRelations$take(WarMap.Site s, Faction f) {
		take(s, f);
	}

	@Override
	public void watcherRelations$destroyed(Faction f, Faction by) {
		destroyed(f, by);
	}

	@Override
	@SuppressWarnings("unchecked")
	public int watcherRelations$coats(WarMap.Site s, Faction f) {
		Object g = garrisons.get(s.id());
		if (g == null) return 0;
		int n = 0;
		try {
			Field people = g.getClass().getDeclaredField("people"), owner = g.getClass().getDeclaredField("owner");
			people.setAccessible(true);
			owner.setAccessible(true);
			List<UUID> l = (List<UUID>) people.get(g);
			for (int i = 0; i < l.size(); i++) if (world.getEntity(l.get(i)) instanceof SoldierEntity old && old.isAlive() && old.getVehicle() == null) {
				SoldierEntity e = SoldierEntity.spawn(world, new Vec3d(old.getX(), old.getY(), old.getZ()), f, old.role(), s.id());
				if (e == null) continue;
				e.setYaw(old.getYaw());
				old.getCommandTags().forEach(e::addCommandTag);
				old.discard();
				l.set(i, e.getUuid());
				n++;
			}
			owner.setInt(g, f.ordinal());
		} catch (ReflectiveOperationException e) { // then new people move in instead
			RelationsMod.LOGGER.warn("The people of {} go home, and others come: {}", s.name(), e.toString());
		}
		return n;
	}
}
