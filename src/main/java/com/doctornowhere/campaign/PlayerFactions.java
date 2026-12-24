package com.doctornowhere.campaign;

import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Sides that players start. Everything here asks who is asking: nobody takes over what somebody else has built. */
public final class PlayerFactions {
	public static final String[] EMBLEMS = {"plain", "cross", "stripes", "circle", "skull", "tower", "star", "wave"};

	private PlayerFactions() {}

	public static CampaignSave.Own of(Campaign c, ServerPlayerEntity p) {
		String id = p.getUuidAsString();
		for (CampaignSave.Own o : c.save.own) if (o.members.containsKey(id)) return o;
		return null;
	}

	public static CampaignSave.Own by(Campaign c, Faction f) {
		for (CampaignSave.Own o : c.save.own) if (o.slot == f.ordinal()) return o;
		return null;
	}

	static Faction side(CampaignSave.Own o) {
		return Faction.at(o.slot);
	}

	static boolean leads(CampaignSave.Own o, ServerPlayerEntity p) {
		return o != null && o.leader.equals(p.getUuidAsString());
	}

	static boolean trusted(CampaignSave.Own o, ServerPlayerEntity p) {
		return leads(o, p) || o != null && "officer".equals(o.members.get(p.getUuidAsString()));
	}

	/** @return what is wrong with it, or null when it is done */
	static String create(Campaign c, ServerPlayerEntity p, String name) {
		if (of(c, p) != null) return "You already belong to one. Leave it first.";
		name = name.trim().replaceAll("\\s+", " ");
		if (!name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} '\\-]{2,23}")) return "A name is 3 to 24 letters, numbers and spaces.";
		for (Faction f : Faction.EVERY) if ((!f.players() || by(c, f) != null) && War.title(f).replaceFirst("^The ", "").equalsIgnoreCase(name.replaceFirst("(?i)^The ", ""))) return "Somebody is called that already.";
		if (c.save.own.size() >= Math.min(c.settings().playerFactionLimit, Faction.EVERY.length - Faction.ALL.length)) return "There is no room for another side on this server.";
		Faction slot = null;
		for (Faction f : Faction.EVERY) if (f.players() && by(c, f) == null && slot == null) slot = f;
		if (slot == null) return "There is no room for another side on this server.";
		CampaignSave.Own o = new CampaignSave.Own();
		o.slot = slot.ordinal();
		o.name = name;
		o.leader = p.getUuidAsString();
		o.color = slot.color;
		o.members.put(o.leader, "officer");
		o.x = p.getX();
		o.z = p.getZ();
		o.founded = c.war.day();
		c.save.own.add(o);
		c.save.realms[o.slot] = new Realm();
		c.save.realms[o.slot].room(Faction.EVERY.length);
		for (Realm r : c.save.realms) if (r.ally.length > o.slot) {
			r.ally[o.slot] = false;
			r.truce[o.slot] = r.trade[o.slot] = 0;
			r.feeling[o.slot] = 0;
		}
		show(c, o);
		WarSave.Person w = c.war.person(p);
		w.faction = slot.id;
		w.joined = c.war.day();
		// the first ones who come along
		Army a = c.volunteers(slot, p.getX(), p.getZ(), 16);
		c.record("faction", p.getGameProfile().name() + " started " + name + " with " + a.size() + " people.");
		return null;
	}

	/** The rest of the war reads names and colors from its own file. */
	static void show(Campaign c, CampaignSave.Own o) {
		WarSave.Side s = c.war.save.sides[o.slot];
		s.name = o.name;
		s.color = o.color;
		s.returns = -1;
	}

	static String color(Campaign c, CampaignSave.Own o, String s) {
		int v;
		try {
			var named = net.minecraft.util.Formatting.byName(s.toLowerCase(Locale.ROOT));
			v = named != null && named.getColorValue() != null ? named.getColorValue() : Integer.parseInt(s.replaceFirst("^#", ""), 16) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return "Use a color like red, dark_green or #3A6EA5.";
		}
		o.color = v;
		show(c, o);
		return null;
	}

	static String join(Campaign c, CampaignSave.Own o, ServerPlayerEntity p) {
		if (of(c, p) != null) return "You already belong to one. Leave it first.";
		if (!o.invited.remove(p.getUuidAsString())) return "They have not asked you.";
		o.members.put(p.getUuidAsString(), "member");
		WarSave.Person w = c.war.person(p);
		w.faction = side(o).id;
		w.joined = c.war.day();
		return null;
	}

	/** Somebody goes, or is sent. A side without a leader finds another, and without anybody it is over. */
	static void remove(Campaign c, CampaignSave.Own o, String id) {
		o.members.remove(id);
		WarSave.Person w = c.war.save.person(UUID.fromString(id));
		if (side(o).id.equals(w.faction)) w.faction = null;
		if (o.members.isEmpty()) {
			disband(c, o);
			return;
		}
		if (!o.leader.equals(id)) return;
		o.leader = o.members.entrySet().stream().filter(e -> e.getValue().equals("officer")).map(java.util.Map.Entry::getKey).findFirst().orElse(o.members.keySet().iterator().next());
		o.members.put(o.leader, "officer");
		ServerPlayerEntity n = c.war.server.getPlayerManager().getPlayer(UUID.fromString(o.leader));
		if (n != null) n.sendMessage(net.minecraft.text.Text.literal(o.name + " is yours to lead now.").formatted(net.minecraft.util.Formatting.GOLD), false);
	}

	/** Its towns go back to whoever built them. */
	static void disband(Campaign c, CampaignSave.Own o) {
		Faction f = side(o);
		for (String id : List.copyOf(o.members.keySet())) {
			WarSave.Person w = c.war.save.person(UUID.fromString(id));
			if (f.id.equals(w.faction)) w.faction = null;
		}
		for (Army a : List.copyOf(c.save.armies)) if (a.faction == o.slot && !a.garrison) {
			for (Engagement e : c.save.fights) {
				e.a.armies.remove((Integer) a.id);
				e.b.armies.remove((Integer) a.id);
			}
			c.disband(a);
		}
		for (WarMap.Site s : c.war.map.sites) if (c.war.owner(s) == f) c.war.town(s).owner = s.home().ordinal();
		c.save.own.remove(o);
		c.record("faction", o.name + " is no more.");
	}

	// ---------------------------------------------------------------- a flag, and a place to put it

	/** The dye that comes closest to their color. */
	static net.minecraft.util.DyeColor dye(CampaignSave.Own o) {
		net.minecraft.util.DyeColor best = net.minecraft.util.DyeColor.WHITE;
		double least = 1e9;
		for (net.minecraft.util.DyeColor d : net.minecraft.util.DyeColor.values()) {
			int a = d.getEntityColor(), x = (a >> 16 & 255) - (o.color >> 16 & 255), y = (a >> 8 & 255) - (o.color >> 8 & 255), z = (a & 255) - (o.color & 255);
			double k = x * x * 0.8 + y * y * 1.4 + z * z * 0.8;
			if (k < least) {
				least = k;
				best = d;
			}
		}
		return best;
	}

	/** Their color as near as wool gets to it, and the emblem on top. */
	static net.minecraft.item.ItemStack banner(Campaign c, CampaignSave.Own o) {
		net.minecraft.util.DyeColor best = dye(o);
		boolean light = (o.color >> 16 & 255) * 0.3 + (o.color >> 8 & 255) * 0.59 + (o.color & 255) * 0.11 > 140;
		net.minecraft.util.DyeColor ink = light ? net.minecraft.util.DyeColor.BLACK : net.minecraft.util.DyeColor.WHITE;
		String[] on = switch (EMBLEMS[Math.floorMod(o.emblem, EMBLEMS.length)]) {
			case "cross" -> new String[]{"straight_cross", "border"};
			case "stripes" -> new String[]{"small_stripes"};
			case "circle" -> new String[]{"circle", "border"};
			case "skull" -> new String[]{"skull"};
			case "tower" -> new String[]{"stripe_center", "triangle_bottom", "stripe_top"};
			case "star" -> new String[]{"flower", "border"};
			case "wave" -> new String[]{"triangles_bottom", "stripe_middle"};
			default -> new String[]{"border"};
		};
		var look = c.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.BANNER_PATTERN);
		var all = new net.minecraft.component.type.BannerPatternsComponent.Builder();
		for (String s : on) look.getOptional(net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.BANNER_PATTERN, net.minecraft.util.Identifier.ofVanilla(s))).ifPresent(e -> all.add(e, ink));
		net.minecraft.item.ItemStack s = new net.minecraft.item.ItemStack(net.minecraft.block.BannerBlock.getForColor(best));
		s.set(net.minecraft.component.DataComponentTypes.BANNER_PATTERNS, all.build());
		s.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME, net.minecraft.text.Text.literal("Banner of " + o.name).styled(t -> t.withItalic(false).withColor(Campaign.bright(o.color))));
		return s;
	}

	/** A pole with the banner on it. Only where there is nothing yet. */
	private static void raise(Campaign c, CampaignSave.Own o) {
		var at = new net.minecraft.util.math.BlockPos.Mutable((int) Math.floor(o.x), o.y, (int) Math.floor(o.z));
		boolean room = false;
		for (int i = 0; i < 81 && !room; i++) { // a step or two to the side if there is a tree in the way
			int r = (int) Math.ceil((Math.sqrt(i + 1) - 1) / 2), dx = r == 0 ? 0 : (i * 7 % (2 * r + 1)) - r, dz = r == 0 ? 0 : (i * 5 % (2 * r + 1)) - r;
			at.set((int) Math.floor(o.x) + dx, o.y, (int) Math.floor(o.z) + dz);
			room = !c.world.getBlockState(at.setY(o.y - 1)).isReplaceable();
			for (int k = 0; k < 6 && room; k++) {
				var b = c.world.getBlockState(at.setY(o.y + k));
				room = b.isReplaceable() || b.isIn(net.minecraft.registry.tag.BlockTags.LEAVES);
			}
			if (!room) continue;
			o.x += dx;
			o.z += dz;
		}
		if (!room) return;
		for (int k = 0; k < 5; k++) c.world.setBlockState(at.setY(o.y + k), (k == 4 ? net.minecraft.block.Blocks.STRIPPED_SPRUCE_LOG : net.minecraft.block.Blocks.SPRUCE_FENCE).getDefaultState()); // a banner will not stand on a fence
		net.minecraft.item.ItemStack s = banner(c, o);
		at.setY(o.y + 5);
		c.world.setBlockState(at, ((net.minecraft.item.BlockItem) s.getItem()).getBlock().getDefaultState());
		if (c.world.getBlockEntity(at) instanceof net.minecraft.block.entity.BannerBlockEntity b) {
			b.readComponents(s);
			b.markDirty();
			c.world.updateListeners(at, c.world.getBlockState(at), c.world.getBlockState(at), 3);
		}
	}

	/** Somewhere of their own that is not a town. @return what is wrong, or null */
	static String base(Campaign c, CampaignSave.Own o, ServerPlayerEntity p) {
		if (p.getEntityWorld() != c.world) return "Not here.";
		WarMap.Site s = c.war.map.near(p.getX(), p.getZ(), 90);
		if (s != null) return "Too close to " + s.name() + ". Find somewhere of your own.";
		if (!c.world.isSkyVisible(p.getBlockPos().up())) return "It has to be under the open sky.";
		if (!com.doctornowhere.survival.Life.pay(p, net.minecraft.item.Items.EMERALD, 16)) return "It takes 16 emeralds: tents, tools, and a flag.";
		c.camp.tear(o, true); // whatever stood at the old place
		var f = p.getHorizontalFacing();
		o.x = p.getBlockX() + f.getOffsetX() * 2 + 0.5;
		o.z = p.getBlockZ() + f.getOffsetZ() * 2 + 0.5;
		o.y = p.getBlockY();
		o.base = true;
		o.food = Math.max(o.food, 40);
		raise(c, o);
		c.record("faction", o.name + " have put up their flag.");
		return null;
	}

	static boolean home(CampaignSave.Own o, double x, double z) {
		return o != null && o.base && Math.hypot(o.x - x, o.z - z) < 48;
	}

	/** Every forty seconds: people hear that there is a flag, and bread. */
	public static void second(Campaign c) {
		if (c.save.clock % 40 != 0) return;
		for (CampaignSave.Own o : c.save.own) if (o.base) {
			int towns = 0;
			for (WarMap.Site s : c.war.map.sites) if (c.war.owner(s).ordinal() == o.slot && !c.war.town(s).overrun) towns++;
			o.food = Math.max(0, o.food - o.folk * 0.06);
			if (o.food > o.folk + 4 && o.folk < 24 + towns * 12) o.folk++;
			else if (o.food <= 0 && o.folk > 0) o.folk--;
		}
	}

	/** A town with nobody left in it belongs to whoever is brave enough to stay. */
	static String claim(Campaign c, CampaignSave.Own o, ServerPlayerEntity p) {
		WarMap.Site s = c.war.siteAt(p);
		if (s == null) return "Stand inside a town.";
		if (c.war.owner(s) == side(o) && !c.war.town(s).overrun) {
			o.capital = s.id();
			o.x = s.x();
			o.z = s.z();
			return null;
		}
		if (!c.war.town(s).overrun) return s.name() + " belongs to " + War.title(c.war.owner(s)) + ". You would have to take it from them.";
		for (WatcherEntity m : HorrorDirector.get().watchers()) if (m.isAlive() && m.getEntityWorld() == c.world && s.distance(m.getX(), m.getZ()) < s.size().radius + 20) return "Something is still in here.";
		c.war.resolve(s, side(o), true, false);
		if (o.capital < 0) o.capital = s.id();
		City k = c.city(s.id());
		k.people = Math.max(k.people, 60);
		return null;
	}
}
