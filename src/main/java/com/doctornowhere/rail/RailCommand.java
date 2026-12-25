package com.doctornowhere.rail;

import com.doctornowhere.item.ModItems;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/** /dn war rail: to see one of everything without waiting for it. */
public final class RailCommand {
	public static final List<String> ALL = List.of("goto", "train", "goods", "troops", "armored", "cut", "bridge", "raid", "kit", "status");

	private RailCommand() {}

	public static Rail nearest(War war, double x, double z) {
		Rail best = null;
		double least = 1e18;
		for (Rail r : Rails.all(war)) {
			if (r.closed) continue;
			Line.Link l = Rails.link(war, r);
			for (WarMap.Site s : new WarMap.Site[]{l.a(), l.b()}) {
				double d = s.distance(x, z) + (Rails.owner(war, r) == null ? 5000 : 0);
				if (d < least) {
					least = d;
					best = r;
				}
			}
		}
		return best;
	}

	public static String run(War war, ServerPlayerEntity p, String what) {
		if (!Rails.on()) return "Railways are switched off in the settings.";
		Rail r = nearest(war, p.getX(), p.getZ());
		if (r == null) return "There is no line anywhere near.";
		Line l = Rails.lineNow(war, r);
		boolean end = Math.hypot(l.xs[0] - p.getX(), l.zs[0] - p.getZ()) > Math.hypot(l.xs[l.n - 1] - p.getX(), l.zs[l.n - 1] - p.getZ());
		Faction f = Rails.owner(war, r) == null ? war.owner(end ? l.link.b() : l.link.a()) : Rails.owner(war, r);
		switch (what) {
			case "goto" -> {
				BlockPos b = Works.platform(l, end).get(3);
				p.networkHandler.requestTeleport(b.getX() + 0.5, b.getY() + 0.2, b.getZ() + 0.5, 0, 0);
				return "The station of " + (end ? l.link.b() : l.link.a()).name() + ". It is being built around you.";
			}
			case "train", "goods", "troops", "armored" -> {
				Rails.order(war, r, what.equals("train") ? Rail.Load.LOCAL : Rail.Load.valueOf(what.toUpperCase(java.util.Locale.ROOT)), end, f, 25);
				return "It leaves the station of " + (end ? l.link.b() : l.link.a()).name() + " in 25 seconds.";
			}
			case "cut", "bridge", "raid" -> {
				int c = l.near(p.getX(), p.getZ(), 200);
				if (c < 0) return "Stand near the line.";
				if (what.equals("raid")) {
					Rails.raid(war, r, Faction.FORSAKEN == f ? Faction.NINTH_DIVISION : Faction.FORSAKEN, (double) Math.min(l.n - 5, c + 20) / (l.n - 1));
					return "Somebody is on his way to the line.";
				}
				Rails.cutAt(war, r, c, what.equals("cut") ? 4 : 7, what.equals("bridge"), false);
				return "The line is cut.";
			}
			case "kit" -> {
				p.giveItemStack(new ItemStack(ModItems.CHARGE, 4));
				p.giveItemStack(new ItemStack(ModItems.RAILS, 16));
				return "Four charges and sixteen rails. Crouch to put a wire on a charge.";
			}
			default -> {
				return Rails.describe(r);
			}
		}
	}
}
