package com.doctornowhere.mission;

import com.doctornowhere.entity.GiantEntity;
import com.doctornowhere.entity.Instinct;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.War;
import com.google.gson.JsonObject;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.List;

/** Where skills and roles make a difference, and how they are learned. */
public final class Skills {
	private Skills() {}

	/** What is left of a blow for somebody whose job it is to go in first. */
	public static float breach(ServerPlayerEntity p) {
		if (!Squads.is(p, Job.BREACHER)) return 1;
		for (LivingEntity e : Mc.world(p).getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(10), e -> e.isAlive() && (e instanceof SoldierEntity s && s.hates(p) || e instanceof WatcherEntity w && w.isHunting()))) if (e.squaredDistanceTo(p) < 100) return 0.75F;
		return 1;
	}

	/** How long it takes these hands to treat a wound. */
	public static int treat(LivingEntity by, int ticks) {
		return by instanceof PlayerEntity p ? Math.max(8, (int) (ticks * Skill.MEDICINE.less(p, 0.04) * (Squads.is(p, Job.MEDIC) ? 0.5 : 1))) : ticks;
	}

	/** How much of somebody there is to see. */
	public static double shows(ServerPlayerEntity p) {
		return Skill.STEALTH.less(p, 0.03) * (Squads.is(p, Job.SCOUT) ? 0.66 : 1);
	}

	/** Once a second for everybody. */
	public static void second(ServerPlayerEntity p) {
		if (p.isSprinting() && !p.isCreative()) {
			int l = Skill.ENDURANCE.of(p);
			if (l > 0) p.getHungerManager().addExhaustion(-0.022F * l); // running costs about half a point a second
			Skill.ENDURANCE.learn(p, 0.12);
		}
		if (p.isSneaking() && !p.isSpectator()) {
			boolean close = false;
			for (LivingEntity e : Mc.world(p).getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(26, 10, 26), LivingEntity::isAlive)) {
				if (e instanceof WatcherEntity w && w.real()) {
					Instinct i = w.instinct();
					close |= i != null && i.awareness() < 60;
				} else if (e instanceof SoldierEntity s && s.role().fights && s.getTarget() == null && (s.hates(p) || Missions.of(p) != null && Missions.of(p).foes().contains(s))) close = true;
			}
			if (close) Skill.STEALTH.learn(p, 0.6);
		}
		if (Squads.is(p, Job.SCOUT)) spot(p);
	}

	/** Whoever a scout has in his glass is marked for the others. */
	private static void spot(ServerPlayerEntity p) {
		ItemStack s = p.getMainHandStack();
		boolean glass = s.isOf(Items.SPYGLASS) && p.isUsingItem() || p.isSneaking() && s.getItem() instanceof GunItem g && (g.kind.scoped() || Attach.has(s, "scope"));
		if (!glass) return;
		Vec3d eye = p.getEyePos(), look = p.getRotationVec(1F), end = eye.add(look.multiply(120));
		var wall = p.getEntityWorld().raycast(new RaycastContext(eye, end, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, p));
		end = wall.getPos();
		var hit = ProjectileUtil.raycast(p, eye, end, new Box(eye, end).expand(1.5), e -> e instanceof LivingEntity && e.isAlive() && e != p && !(e instanceof PlayerEntity) && (e instanceof WatcherEntity || e instanceof GiantEntity || e instanceof SoldierEntity x && !friendly(x, p)), eye.squaredDistanceTo(end));
		if (hit == null) return;
		mark(Squads.of(p), hit.getEntity());
	}

	private static boolean friendly(SoldierEntity s, ServerPlayerEntity p) {
		Mission m = Missions.of(p);
		return m != null && m.foes().contains(s) ? false : s.friendly(p);
	}

	public static void mark(List<ServerPlayerEntity> all, Entity e) {
		JsonObject o = new JsonObject();
		o.addProperty("id", e.getId());
		o.addProperty("x", e.getX());
		o.addProperty("y", e.getY() + e.getHeight() + 0.5);
		o.addProperty("z", e.getZ());
		for (ServerPlayerEntity p : all) if (p.getEntityWorld() == e.getEntityWorld()) Net.data(p, "mark", o.toString());
	}

	// ---------------------------------------------------------------- the page

	public static void page(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null) return;
		StringBuilder t = new StringBuilder();
		for (Skill s : Skill.values()) {
			double xp = s.xp(p);
			int l = Skill.level(xp);
			double part = l >= Skill.MOST ? 1 : (xp - Skill.needs(l)) / (Skill.needs(l + 1) - Skill.needs(l));
			t.append(s.title).append(" ").append(l).append("  ").append("|".repeat((int) (part * 20))).append(".".repeat(20 - (int) (part * 20))).append("  ").append(s.does).append(". ").append(s.how).append(".\n");
		}
		Job j = Squads.job(p);
		t.append("\n").append(j == null ? "No role in a squad yet." : j.title + ": " + j.does).append("\nMissions done: ").append(war.person(p).missions).append(".");
		Missions.page(p, "What you have learned", t.toString(), List.of(new String[]{"Your squad and what you do in it", "dn act role"}, new String[]{"Close", ""}));
	}
}
