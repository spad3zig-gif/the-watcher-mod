package com.doctornowhere.mission;

import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Life;
import com.doctornowhere.war.TownPlan;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import com.doctornowhere.war.WarSave;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Blocks;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Items;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * Land that belongs to players: squares in and around towns, bought from an official. Nothing is built on it by anybody
 * but them. The town never uses it, other players cannot touch it, and the war does not break what stands there.
 */
public final class Estates {
	private Estates() {}

	/** A square somebody could buy. */
	public record Offer(int x, int z, int half, int price, boolean inside, String where, int i, int j) {}

	private static void say(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.GRAY), false);
	}

	// ---------------------------------------------------------------- whose it is

	public static WarSave.Estate at(double x, double z) {
		War war = War.get();
		if (war == null) return null;
		for (WarSave.Estate e : war.save.estates) if (Math.abs(x - e.x - 0.5) <= e.half + 0.5 && Math.abs(z - e.z - 0.5) <= e.half + 0.5) return e;
		return null;
	}

	public static List<WarSave.Estate> of(ServerPlayerEntity p) {
		War war = War.get();
		return war == null ? List.of() : war.save.estates.stream().filter(e -> e.owner.equals(p.getUuidAsString())).toList();
	}

	/** Not while the town belongs to somebody who shoots at them. */
	private static boolean stands(War war, WarSave.Estate e) {
		Site s = war.map.byId(e.site);
		if (s == null || war.town(s).overrun) return false;
		ServerPlayerEntity p = war.server.getPlayerManager().getPlayer(java.util.UUID.fromString(e.owner));
		return p == null || !war.angryTo(war.owner(s), p);
	}

	private static boolean may(ServerPlayerEntity p, WarSave.Estate e) {
		if (e.owner.equals(p.getUuidAsString()) || e.friends.contains(p.getUuidAsString()) || p.isCreative()) return true;
		for (ServerPlayerEntity o : Squads.of(p)) if (e.owner.equals(o.getUuidAsString())) return true;
		return false;
	}

	/** Whether shells, fire and giants leave this alone. */
	public static boolean spared(BlockPos p) {
		War war = War.get();
		if (war == null || war.save.estates.isEmpty() || !DnConfig.get().missions.landSafe) return false;
		WarSave.Estate e = at(p.getX() + 0.5, p.getZ() + 0.5);
		return e != null && stands(war, e);
	}

	public static void register() {
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) -> !(player instanceof ServerPlayerEntity p) || allowed(p, world, pos));
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
			boolean puts = p.getStackInHand(hand).getItem() instanceof BlockItem;
			BlockPos at = puts && p.isSneaking() ? hit.getBlockPos().offset(hit.getSide()) : hit.getBlockPos();
			return allowed(p, world, at) && (!puts || allowed(p, world, hit.getBlockPos().offset(hit.getSide()))) ? ActionResult.PASS : ActionResult.FAIL;
		});
	}

	private static boolean allowed(ServerPlayerEntity p, net.minecraft.world.World world, BlockPos at) {
		War war = War.get();
		if (war == null || world != war.world || war.save.estates.isEmpty() || !DnConfig.get().missions.landSafe) return true;
		WarSave.Estate e = at(at.getX() + 0.5, at.getZ() + 0.5);
		if (e == null || may(p, e) || !stands(war, e)) return true;
		p.sendMessage(Text.literal("This is " + e.name + "'s land.").formatted(Formatting.RED), true);
		return false;
	}

	// ---------------------------------------------------------------- buying

	private static int price(War war, Site s, boolean inside, ServerPlayerEntity p) {
		int base = s.size() == Size.VILLAGE ? 40 : s.size() == Size.CITY ? 75 : 130;
		return (int) Math.round(base * (inside ? 1.7 : 1) * (1 + 0.5 * of(p).size()) * DnConfig.get().missions.landPrice * (1 - 0.02 * Skill.TRADE.of(p)));
	}

	/** Up to two squares inside the walls that are only grass now, and up to three outside. */
	public static List<Offer> offers(War war, Site s, ServerPlayerEntity p) {
		List<Offer> out = new ArrayList<>();
		for (TownPlan.Lot l : TownPlan.of(s).all(TownPlan.Kind.GARDEN, TownPlan.Kind.YARD)) {
			if (out.size() >= 2 || at(l.cx() + 0.5, l.cz() + 0.5) != null) continue;
			out.add(new Offer(l.cx(), l.cz(), TownPlan.HALF_LOT, price(war, s, true, p), true, "inside the walls, " + side(s, l.cx(), l.cz()), 0, 0));
		}
		Campaign c = Campaign.get();
		if (c == null) return out;
		int n = 0;
		for (int[] q : c.growth.land(s, 14)) {
			if (n >= 3) break;
			int x = s.x() + q[0] * TownPlan.PITCH, z = s.z() + q[1] * TownPlan.PITCH;
			if (at(x + 0.5, z + 0.5) != null) continue;
			out.add(new Offer(x, z, 7, price(war, s, false, p), false, "outside, " + side(s, x, z), q[0], q[1]));
			n++;
		}
		return out;
	}

	private static String side(Site s, double x, double z) {
		String[] n = {"in the east", "in the south-east", "in the south", "in the south-west", "in the west", "in the north-west", "in the north", "in the north-east"};
		return n[Math.floorMod((int) Math.round(Math.atan2(z - s.z(), x - s.x()) / (Math.PI / 4)), 8)];
	}

	public static void page(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || !DnConfig.get().missions.land) return;
		Site s = war.siteAt(p);
		StringBuilder t = new StringBuilder();
		List<Missions.Card> all = new ArrayList<>();
		List<String[]> foot = new ArrayList<>();
		if (s != null && !war.angryTo(war.owner(s), p)) {
			t.append("Bare ground, and nothing on it. What you build there is your own business. Nobody else can touch it, and the town leaves it alone.");
			int i = 0;
			for (Offer f : offers(war, s, p)) {
				i++;
				all.add(new Missions.Card((f.inside ? "Inside the walls, " : "Outside the walls, ") + (f.half * 2 + 1) + " by " + (f.half * 2 + 1), f.where.substring(f.where.indexOf("in the")).replaceFirst("^i", "I") + ", at " + f.x + ", " + f.z + ", " + (int) Math.hypot(f.x - p.getX(), f.z - p.getZ()) + " blocks from here.", f.price + " emeralds", "dn act land look " + f.x + " " + f.z));
			}
			if (i == 0) t.append(" There is nothing for sale here just now.");
		} else t.append("Land is sold in towns, by the official in the hall.");
		for (WarSave.Estate e : of(p)) {
			Site x = war.map.byId(e.site);
			all.add(new Missions.Card("Yours, " + (e.half * 2 + 1) + " by " + (e.half * 2 + 1), "At " + e.x + ", " + e.z + (x == null ? "" : ", " + x.name()) + (stands(war, e) ? "." : ". Nobody respects it at the moment."), "", "", -1, true));
		}
		foot.add(new String[]{"Not now", ""});
		Missions.cards(p, "Land", t.toString(), all, foot);
	}

	public static void act(ServerPlayerEntity p, String line) {
		War war = War.get();
		if (war == null || !DnConfig.get().missions.land) return;
		String[] a = line.trim().split(" ");
		switch (a[0]) {
			case "buy", "show", "look" -> { // by where it is and not by its number: somebody else may have been quicker
				Site s = war.siteAt(p);
				if (s == null || a.length < 3 || war.angryTo(war.owner(s), p)) return;
				Offer f = null;
				for (Offer o : offers(war, s, p)) if ((o.x + " " + o.z).equals(a[1] + " " + a[2])) f = o;
				if (f == null) {
					say(p, "\"That one is gone.\"");
					return;
				}
				String at = f.x + " " + f.z;
				if (a[0].equals("buy")) buy(war, p, s, f);
				else if (a[0].equals("show")) {
					Net.data(p, "point", "{\"x\":" + f.x + ",\"z\":" + f.z + ",\"name\":\"For sale\"}");
					border(war.world, p, f.x, f.z, f.half);
					say(p, "The corners are lit, and the needle at the top of the screen points there. Come back to the official, or type /land, to buy it.");
				} else Missions.cards(p, "Land", (f.inside ? "Inside the walls. The town's people and its soldiers are all around you, and so is everybody who attacks it." : "Outside the walls. Cheaper, bigger, and nobody will hear you at night.") + " " + (f.half * 2 + 1) + " by " + (f.half * 2 + 1) + " blocks, " + f.where.substring(f.where.indexOf("in the")) + ".", List.of(), List.of(new String[]{"Buy it for " + f.price + " emeralds", "dn act land buy " + at}, new String[]{"Show me where it is", "dn act land show " + at}, new String[]{"Back", "dn act land"}, new String[]{"Not now", ""}));
			}
			case "sell" -> {
				WarSave.Estate e = at(p.getX(), p.getZ());
				if (e == null || !e.owner.equals(p.getUuidAsString())) {
					say(p, "Stand on the land you want to sell.");
					return;
				}
				war.save.estates.remove(e);
				Net.data(p, "point", "{}");
				Life.reward(p, e.paid / 2);
				say(p, "Sold, for " + e.paid / 2 + " emeralds. What stands on it stays there.");
			}
			case "trust" -> {
				ServerPlayerEntity o = a.length > 1 ? war.server.getPlayerManager().getPlayer(a[1]) : null;
				if (o == null || o == p) {
					say(p, "Nobody by that name is here.");
					return;
				}
				List<WarSave.Estate> mine = of(p);
				if (mine.isEmpty()) {
					say(p, "You have no land.");
					return;
				}
				boolean had = mine.get(0).friends.contains(o.getUuidAsString());
				for (WarSave.Estate e : mine) if (had) e.friends.remove(o.getUuidAsString());
				else if (!e.friends.contains(o.getUuidAsString())) e.friends.add(o.getUuidAsString());
				say(p, o.getGameProfile().name() + (had ? " can no longer build on your land." : " can build on your land now."));
			}
			default -> page(p);
		}
	}

	private static void buy(War war, ServerPlayerEntity p, Site s, Offer f) {
		if (of(p).size() >= DnConfig.get().missions.landMost) {
			say(p, "\"You have enough. Leave some for the others.\"");
			return;
		}
		if (!Life.pay(p, Items.EMERALD, f.price)) {
			say(p, "\"" + f.price + " emeralds. You have " + Life.count(p, Items.EMERALD) + ".\"");
			return;
		}
		WarSave.Estate e = new WarSave.Estate();
		e.x = f.x;
		e.z = f.z;
		e.half = f.half;
		e.site = s.id();
		e.paid = f.price;
		e.owner = p.getUuidAsString();
		e.name = p.getGameProfile().name();
		war.save.estates.add(e);
		if (!f.inside && Campaign.get() != null) Campaign.get().growth.theirs(s, f.i, f.j);
		stake(war.world, e);
		war.standing(p, war.owner(s), 6);
		com.doctornowhere.story.Story.did(p, "land");
		Net.sound(p, "minecraft:item.book.page_turn", p.getEyePos(), 1F, 0.8F);
		Net.data(p, "point", "{\"x\":" + f.x + ",\"z\":" + f.z + ",\"name\":\"Your land\"}");
		say(p, "\"Sign here.\" It is yours: " + f.x + ", " + f.z + ". The corners are marked. /land trust and a name lets somebody else build there, /land sell gives half of the money back.");
		war.news(e.name + " has bought land in " + s.name() + ".");
	}

	/** A post at each corner, and a name on one of them. */
	private static void stake(ServerWorld w, WarSave.Estate e) {
		for (int[] c : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
			int x = e.x + c[0] * e.half, z = e.z + c[1] * e.half;
			if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
			BlockPos p = new BlockPos(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			if (!w.getBlockState(p).isAir() && !w.getBlockState(p).isReplaceable()) continue;
			w.setBlockState(p, Blocks.OAK_FENCE.getDefaultState());
			if (!w.getBlockState(p.up()).isAir()) continue;
			if (c[0] < 0 || c[1] < 0) w.setBlockState(p.up(), Blocks.LANTERN.getDefaultState());
			else {
				w.setBlockState(p.up(), Blocks.OAK_SIGN.getDefaultState().with(net.minecraft.block.SignBlock.ROTATION, 14));
				if (w.getBlockEntity(p.up()) instanceof net.minecraft.block.entity.SignBlockEntity b) {
					var t = b.getFrontText().withMessage(1, Text.literal(e.name)).withMessage(2, Text.literal("private"));
					b.setText(t, true);
				}
			}
		}
	}

	/** Dots of light along the edge, for one pair of eyes. */
	private static void border(ServerWorld w, ServerPlayerEntity p, int x, int z, int half) {
		for (int i = 0; i < 12; i++) com.doctornowhere.war.Roads.later(i * 20, () -> {
			if (p.isRemoved()) return;
			for (int k = -half; k <= half; k++) for (int[] q : new int[][]{{k, -half}, {k, half}, {-half, k}, {half, k}}) {
				int a = x + q[0], b = z + q[1];
				if (w.isChunkLoaded(a >> 4, b >> 4)) w.spawnParticles(p, new DustParticleEffect(0xE0C060, 1.2F), true, true, a + 0.5, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, a, b) + 0.4, b + 0.5, 1, 0, 0.1, 0, 0);
			}
		});
	}

	/** Walking onto it, once a second. */
	static void second(War war) {
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			WarSave.Estate e = at(p.getX(), p.getZ());
			String now = e == null ? "" : e.owner;
			String was = LAST.put(p.getUuid(), now);
			if (e != null && !now.equals(was == null ? "" : was)) p.sendMessage(Text.literal(e.owner.equals(p.getUuidAsString()) ? "Your land" : e.name + "'s land").formatted(Formatting.GOLD), true);
		}
	}

	private static final java.util.Map<java.util.UUID, String> LAST = new java.util.HashMap<>();

	static void clear() {
		LAST.clear();
	}
}
