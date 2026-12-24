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
		c.save.realms[o.slot].feeling = new int[Faction.EVERY.length];
		c.save.realms[o.slot].ally = new boolean[Faction.EVERY.length];
		for (Realm r : c.save.realms) if (r.ally.length > o.slot) r.ally[o.slot] = false;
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
