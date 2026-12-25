package com.doctornowhere.survival;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.event.Gore;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarSave;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Bleeding, breaks and bullets, and what it takes to put them right. */
public final class Injuries {
	private static final Identifier LEG = DoctorNowhereMod.id("broken_leg"), JUMP = DoctorNowhereMod.id("broken_leg_jump"), ARM = DoctorNowhereMod.id("broken_arm"), HEAVY = DoctorNowhereMod.id("heavy_armor");
	/** Taking a bullet out: how far along, how many slips. */
	private static final class Surgery {
		ServerPlayerEntity by;
		int ticks, slips;
	}

	private static final Map<UUID, Surgery> SURGERY = new HashMap<>();

	private Injuries() {}

	private static WarSave.Person body(ServerPlayerEntity p) {
		return War.get() == null || !DnConfig.get().survival.injuries ? null : War.get().person(p);
	}

	private static void tell(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.RED), true);
	}

	public static void bleed(ServerPlayerEntity p) {
		WarSave.Person w = body(p);
		if (w == null || w.bleeding) return;
		w.bleeding = true;
		tell(p, "You are bleeding.");
	}

	public static void breakLeg(ServerPlayerEntity p) {
		WarSave.Person w = body(p);
		if (w == null || w.brokenLeg) return;
		w.brokenLeg = true;
		w.splintLeg = false;
		crack(p, "Your leg is broken.");
	}

	private static void breakArm(ServerPlayerEntity p, WarSave.Person w) {
		if (w.brokenArm) return;
		w.brokenArm = true;
		w.splintArm = false;
		crack(p, "Your arm is broken.");
	}

	private static void crack(ServerPlayerEntity p, String s) {
		tell(p, s);
		for (ServerPlayerEntity o : Mc.world(p).getPlayers()) if (o.squaredDistanceTo(p) < 256) Net.sound(o, "crunch", Mc.pos(p).add(0, 1, 0), 1.2F, 0.8F);
		Net.effect(p, "shake", 14);
	}

	/** @param chance how likely it is to do more than hurt */
	public static void shot(ServerPlayerEntity p, Ballistics.Part part, GunItem.Kind gun, boolean close, double chance) {
		WarSave.Person w = body(p);
		if (w == null) return;
		var r = p.getRandom();
		Net.effect(p, "shake", 8);
		if (r.nextDouble() >= chance) return; // a graze
		boolean big = gun.is(GunItem.Trait.HEAVY_PIERCE) || gun == GunItem.Kind.RIFLE || gun == GunItem.Kind.MACHINE_GUN;
		float through = 1 - Ballistics.stops(p, part);
		if (gun.scatter() && close) { // whoever lives through this is not walking away from it
			w.deepWound = true;
			if (r.nextBoolean()) breakLeg(p);
			else breakArm(p, w);
		}
		if (r.nextFloat() < through * 0.8F) bleed(p);
		if (!gun.is(GunItem.Trait.BURN) && !gun.is(GunItem.Trait.STUN) && !gun.is(GunItem.Trait.HEAVY_PIERCE) && r.nextFloat() < through * 0.35F) w.bullets = Math.min(4, w.bullets + 1);
		switch (part) {
			case HEAD -> w.concussion = 20 * 40;
			case CHEST -> {
				if (r.nextInt(2) == 0) w.ribs = true;
				else w.deepWound = true;
			}
			case STOMACH -> {
				w.deepWound = true;
				bleed(p);
			}
			case ARM -> {
				if (r.nextInt(big ? 2 : 3) == 0) breakArm(p, w);
			}
			case LEG -> {
				if (r.nextInt(big ? 2 : 3) == 0) breakLeg(p);
			}
		}
		Net.effect(p, "blood", 160);
	}

	/** Teeth and claws. */
	public static void mauled(ServerPlayerEntity p, float d) {
		WarSave.Person w = body(p);
		if (w == null) return;
		var r = p.getRandom();
		if (r.nextInt(3) > 0) bleed(p);
		if (d > 7 && r.nextInt(3) == 0) w.deepWound = true;
		if (d > 9 && r.nextInt(6) == 0) {
			if (r.nextBoolean()) breakArm(p, w);
			else breakLeg(p);
		}
	}

	public static void fell(ServerPlayerEntity p, float d) {
		if (d >= 6 && p.getRandom().nextInt(10) < d) breakLeg(p);
	}

	public static void hurtBadly(ServerPlayerEntity p, boolean resisted) {
		WarSave.Person w = body(p);
		if (w == null) return;
		if (p.getRandom().nextBoolean()) breakArm(p, w);
		else w.deepWound = true;
		if (resisted) w.ribs = true;
	}

	public static void clear(ServerPlayerEntity p) {
		if (War.get() == null) return;
		WarSave.Person w = War.get().person(p);
		w.bleeding = w.deepWound = w.brokenLeg = w.brokenArm = w.ribs = w.splintLeg = w.splintArm = false;
		w.bullets = w.concussion = w.painkillers = 0;
		SURGERY.remove(p.getUuid());
		apply(p, w);
	}

	/** Sewn up by somebody who is not a doctor: it stops, and that is all. */
	public static void stitch(ServerPlayerEntity p) {
		if (War.get() == null) return;
		WarSave.Person w = War.get().person(p);
		w.bleeding = false;
		w.concussion = 0;
		SURGERY.remove(p.getUuid());
		apply(p, w);
	}

	public static boolean hurt(ServerPlayerEntity p) {
		WarSave.Person w = War.get().person(p);
		return w.bleeding || w.deepWound || w.brokenLeg || w.brokenArm || w.ribs || w.bullets > 0 || w.concussion > 0 || p.getHealth() < p.getMaxHealth() || !w.marks.isEmpty();
	}

	// ---------------------------------------------------------------- treatment

	public static boolean wants(ServerPlayerEntity p, String kind) {
		WarSave.Person w = War.get() == null ? null : War.get().person(p);
		if (w == null) return false;
		return switch (kind) {
			case "bandage" -> w.bleeding || w.deepWound || p.getHealth() < p.getMaxHealth();
			case "splint" -> w.brokenLeg && !w.splintLeg || w.brokenArm && !w.splintArm;
			case "painkillers" -> w.painkillers < 200;
			default -> true;
		};
	}

	/** By somebody who gets better at it. */
	public static boolean treat(ServerPlayerEntity by, ServerPlayerEntity p, String kind) {
		if (!treat(p, kind)) return false;
		com.doctornowhere.mission.Skill.MEDICINE.learn(by, by == p ? 6 : 10);
		return true;
	}

	public static boolean treat(ServerPlayerEntity p, String kind) {
		WarSave.Person w = War.get().person(p);
		switch (kind) {
			case "bandage" -> {
				w.bleeding = false;
				com.doctornowhere.story.Story.did(p, "bandaged");
				p.heal(3F * (1 + 0.06F * com.doctornowhere.mission.Skill.MEDICINE.of(p)));
				if (w.bullets > 0) tell(p, "It has stopped, but there is still a bullet in there.");
				else p.sendMessage(Text.literal(w.deepWound ? "It will hold if you do not run on it." : "The bleeding has stopped."), true);
			}
			case "splint" -> {
				if (w.brokenLeg && !w.splintLeg) w.splintLeg = true;
				else if (w.brokenArm && !w.splintArm) w.splintArm = true;
				else return false;
				p.sendMessage(Text.literal("It will do until you find a doctor."), true);
				apply(p, w);
			}
			case "painkillers" -> {
				w.painkillers = 20 * 90;
				p.sendMessage(Text.literal("It goes quiet for a while."), true);
				apply(p, w);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	public static void cure(ServerPlayerEntity p) {
		clear(p);
		p.setHealth(p.getMaxHealth());
	}

	/** Starts digging for a bullet, in yourself or in somebody else. */
	public static boolean pliers(ServerPlayerEntity by, ServerPlayerEntity p) {
		WarSave.Person w = War.get() == null ? null : War.get().person(p);
		if (w == null || w.bullets <= 0) {
			by.sendMessage(Text.literal("There is no bullet to take out."), true);
			return false;
		}
		if (SURGERY.containsKey(p.getUuid())) return false;
		Surgery s = new Surgery();
		s.by = by;
		SURGERY.put(p.getUuid(), s);
		Net.effect(p, "surgery", 400);
		p.sendMessage(Text.literal(by == p ? "Keep the pliers in the circle. Hold still." : "Hold still. They are going in.").formatted(Formatting.RED), false);
		com.doctornowhere.war.Noise.make(Mc.world(p), Mc.pos(p), 30, p);
		return true;
	}

	public static boolean inSurgery(ServerPlayerEntity p) {
		return SURGERY.containsKey(p.getUuid());
	}

	/** The client says whether the hand slipped; it can only ever make things worse for itself. */
	public static void slip(ServerPlayerEntity p) {
		Surgery s = SURGERY.get(p.getUuid());
		if (s == null) return;
		s.slips++;
		p.damage(Mc.world(p), Ballistics.source(Mc.world(p), Ballistics.BLED, null), Math.min(2F, Math.max(0, p.getHealth() - 1.5F)));
		Net.sound(p, "gore", p.getEyePos(), 1F, 1.2F);
		Net.effect(p, "blood", 200);
		cry(p);
		if (s.slips >= 3) {
			SURGERY.remove(p.getUuid());
			Net.effect(p, "surgery", 0);
			Net.effect(p, "dark", 110);
			bleed(p);
			p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.BLINDNESS, 80, 0, false, false));
			p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.SLOWNESS, 80, 6, false, false));
		}
	}

	/** Finished: only counts if enough time has really passed. */
	public static void out(ServerPlayerEntity p) {
		Surgery s = SURGERY.get(p.getUuid());
		if (s == null || s.ticks < 20 * 9) return;
		SURGERY.remove(p.getUuid());
		WarSave.Person w = War.get().person(p);
		w.bullets--;
		w.bleeding = true;
		w.deepWound = true;
		cry(p);
		Net.effect(p, "surgery", 0);
		Net.sound(p, "minecraft:block.chain.place", p.getEyePos(), 0.7F, 1.8F);
		p.sendMessage(Text.literal(w.bullets > 0 ? "One is out. There is another. Bandage it first." : "It is out. Bandage it.").formatted(Formatting.GRAY), false);
	}

	private static void cry(ServerPlayerEntity p) {
		for (ServerPlayerEntity o : Mc.world(p).getPlayers()) if (o.squaredDistanceTo(p) < 40 * 40) Net.sound(o, "cry", p.getEyePos(), 1.4F, 0.94F + p.getRandom().nextFloat() * 0.12F);
		com.doctornowhere.war.Noise.make(Mc.world(p), Mc.pos(p), 40, p);
	}

	// ---------------------------------------------------------------- every second

	static void second(ServerPlayerEntity p, WarSave.Person w) {
		Surgery s = SURGERY.get(p.getUuid());
		if (s != null) {
			s.ticks += 20;
			if (s.by != p && (s.by.isRemoved() || s.by.squaredDistanceTo(p) > 16) || s.ticks > 600) {
				SURGERY.remove(p.getUuid());
				Net.effect(p, "surgery", 0);
			}
		}
		if (!DnConfig.get().survival.injuries) {
			clear(p);
			return;
		}
		if (w.concussion > 0) w.concussion -= 20;
		if (w.painkillers > 0) w.painkillers -= 20;
		boolean nightmare = DnConfig.get().war.difficulty.equals("nightmare"), story = DnConfig.get().war.difficulty.equals("story");
		if (w.deepWound && !w.bleeding && p.isSprinting() && p.getRandom().nextInt(8) == 0) bleed(p);
		if (w.bullets > 0 && !w.bleeding && p.getRandom().nextInt(300) == 0) {
			bleed(p);
			p.sendMessage(Text.literal("The bullet is moving.").formatted(Formatting.RED), true);
		}
		if (w.bleeding) {
			int every = (w.deepWound ? 2 : 4) * (story ? 2 : 1);
			if (p.age / 20 % every == 0 && !(p.getHealth() <= 3F && Cult.isIn(p))) p.damage(Mc.world(p), Ballistics.source(Mc.world(p), Ballistics.BLED, null), nightmare ? 1.5F : 1F);
			if (DnConfig.get().environment.bloodLikeEffects) Gore.drop(new HorrorContext(HorrorDirector.get(), p, HorrorDirector.get().data(p)), 2 + p.getRandom().nextInt(2));
			com.doctornowhere.war.Noise.make(Mc.world(p), Mc.pos(p), 12, p);
		}
		if (w.ribs && p.isSprinting() && p.getRandom().nextInt(10) == 0) {
			p.setSprinting(false);
			p.addExhaustion(1.5F);
			Net.sound(p, "breath", p.getEyePos(), 0.8F, 1.1F);
		}
		apply(p, w);
	}

	private static void apply(ServerPlayerEntity p, WarSave.Person w) {
		boolean dull = w.painkillers > 0;
		double leg = !w.brokenLeg || dull ? 0 : w.splintLeg ? -0.2 : -0.45;
		int weight = 0;
		for (int i = 0; i < 4; i++) {
			var slot = new net.minecraft.entity.EquipmentSlot[]{net.minecraft.entity.EquipmentSlot.HEAD, net.minecraft.entity.EquipmentSlot.CHEST, net.minecraft.entity.EquipmentSlot.LEGS, net.minecraft.entity.EquipmentSlot.FEET}[i];
			ItemStack s = p.getEquippedStack(slot);
			int t = ModItems.tier(s, slot);
			if (t == 2) weight += 1;
			if (t == 3) weight += 2;
		}
		set(p, EntityAttributes.MOVEMENT_SPEED, LEG, leg);
		set(p, EntityAttributes.MOVEMENT_SPEED, HEAVY, -0.015 * weight);
		set(p, EntityAttributes.JUMP_STRENGTH, JUMP, !w.brokenLeg || dull ? 0 : w.splintLeg ? -0.15 : -0.6);
		set(p, EntityAttributes.ATTACK_SPEED, ARM, !w.brokenArm || dull ? 0 : w.splintArm ? -0.2 : -0.45);
	}

	private static void set(ServerPlayerEntity p, RegistryEntry<net.minecraft.entity.attribute.EntityAttribute> a, Identifier id, double v) {
		EntityAttributeInstance i = p.getAttributeInstance(a);
		if (i == null) return;
		EntityAttributeModifier old = i.getModifier(id);
		if (v == 0) {
			if (old != null) i.removeModifier(id);
		} else if (old == null || old.value() != v) {
			i.removeModifier(id);
			i.addTemporaryModifier(new EntityAttributeModifier(id, v, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
