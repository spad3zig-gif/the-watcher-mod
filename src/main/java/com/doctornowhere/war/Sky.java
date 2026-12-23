package com.doctornowhere.war;

import com.doctornowhere.util.Mc;
import net.minecraft.server.network.ServerPlayerEntity;

/** The weather nobody forecast, and the moon. */
public final class Sky {
	private Sky() {}

	private static int roll(War war) {
		return (int) Math.floorMod(WarMap.mix(war.map.seed, (int) (war.world.getTimeOfDay() / 6000), 77), 100);
	}

	/** clear, ash, black, fog or snow. Changes four times a day. */
	public static String now(War war) {
		if (forced != null) return forced;
		if (war.truce()) return "fog";
		int k = roll(war);
		if (war.winter()) return k < 60 ? "snow" : "clear";
		return k < 7 ? "ash" : k < 13 ? "black" : k < 21 ? "fog" : "clear";
	}

	private static String forced;
	private static Boolean moon;

	/** For the commands. */
	public static void force(String what) {
		forced = what == null || what.equals("auto") ? null : what;
	}

	public static void forceMoon(Boolean open) {
		moon = open;
	}

	/** On some nights the moon is an eye, and it is open. */
	public static boolean open(War war) {
		return war.world.isNight() && (moon != null ? moon : war.day() == war.save.moonDay);
	}

	/** Whether it can see this player. */
	public static boolean sees(War war, ServerPlayerEntity p) {
		return open(war) && Mc.isOutside(p) && !now(war).equals("fog");
	}

	/** Whether they are standing in fog thick enough to lose the direction of things. */
	public static boolean lost(ServerPlayerEntity p) {
		War war = War.get();
		return war != null && p.getEntityWorld() == war.world && now(war).equals("fog") && Mc.isOutside(p);
	}

	/** Every second, for everybody outside. */
	public static void second(War war, ServerPlayerEntity p) {
		if (p.getEntityWorld() != war.world || !Mc.isOutside(p) || p.isCreative()) return;
		String s = now(war);
		if (s.equals("black") && war.person(p).bleeding && p.age % 40 < 20) p.damage(war.world, Ballistics.source(war.world, Ballistics.BLED, null), 0.5F);
		if (s.equals("black") && p.getRandom().nextInt(240) == 0) for (int i = 0; i < p.getInventory().size(); i++) {
			var st = p.getInventory().getStack(i);
			if (st.isOf(net.minecraft.item.Items.BREAD) && st.getCount() > 1) {
				st.decrement(1);
				p.getInventory().insertStack(new net.minecraft.item.ItemStack(net.minecraft.item.Items.ROTTEN_FLESH));
				p.sendMessage(net.minecraft.text.Text.literal("The rain has got into the food."), true);
				break;
			}
		}
	}
}
