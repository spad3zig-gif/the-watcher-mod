package com.doctornowhere.survival;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.CorpseLoot;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarSave;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * What a player can choose in a conversation. The client only ever sends the choice, as a command anybody could type;
 * whether it is allowed is worked out here.
 */
public final class Acts {
	private Acts() {}

	private static void say(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.GRAY), false);
	}

	private static boolean bread(ServerPlayerEntity p) {
		for (int i = 0; i < p.getInventory().size(); i++) {
			ItemStack s = p.getInventory().getStack(i);
			if (s.isOf(Items.BREAD)) {
				s.decrementUnlessCreative(1, p);
				return true;
			}
		}
		say(p, "You have no bread.");
		return false;
	}

	/** @return whether anything came of it */
	public static boolean act(ServerPlayerEntity p, String line) {
		War war = War.get();
		if (war == null) return false;
		String[] a = line.trim().split(" ", 2);
		String rest = a.length > 1 ? a[1] : "";
		int id = -1;
		try {
			id = Integer.parseInt(rest.trim());
		} catch (NumberFormatException ignored) { }
		SoldierEntity s = id < 0 ? null : Talk.near(p, id);
		switch (a[0]) {
			case "start", "wait", "ready" -> Opening.act(p, a[0]);
			case "resist" -> Cult.choose(p, true);
			case "give" -> Cult.choose(p, false);
			case "slip" -> Injuries.slip(p);
			case "out" -> Injuries.out(p);
			case "check" -> Checkup.open(p);
			case "warroom" -> com.doctornowhere.campaign.WarRoom.open(p, rest.isEmpty());
			case "checked" -> Checkup.close(p);
			case "treat" -> {
				return Checkup.treat(p, rest);
			}
			case "walkie" -> Life.walkie(p, rest);
			case "work" -> Life.work(p);
			case "sea" -> com.doctornowhere.sea.Sea.act(p, rest);
			case "rail" -> com.doctornowhere.rail.Rails.act(p, rest);
			case "mission" -> com.doctornowhere.mission.Missions.act(p, rest);
			case "role" -> com.doctornowhere.mission.Squads.choose(p, rest);
			case "squad" -> com.doctornowhere.mission.Squads.act(p, rest);
			case "order" -> com.doctornowhere.mission.Missions.order(p, rest);
			case "land" -> com.doctornowhere.mission.Estates.act(p, rest);
			case "armory" -> com.doctornowhere.mission.Armories.act(p, rest);
			case "skills" -> com.doctornowhere.mission.Skills.page(p);
			case "done" -> Life.done(p);
			case "reload" -> com.doctornowhere.item.Loading.begin(p, true);
			case "goals" -> com.doctornowhere.story.Story.act(p, rest);
			case "live" -> Life.live(p, true);
			case "moveout" -> Life.live(p, false);
			case "point" -> {
				WarSave.Person w = war.person(p);
				w.pointAt = w.pointAt == id || !w.heard.contains(id) ? -1 : id;
				var to = war.map.byId(w.pointAt);
				Net.data(p, "point", to == null ? "{}" : "{\"x\":" + to.x() + ",\"z\":" + to.z() + ",\"name\":" + Talk.quote(to.name()) + "}");
			}
			case "news" -> {
				if (war.save.news.isEmpty()) say(p, "\"Nothing has fallen today. Yet.\"");
				for (int i = Math.max(0, war.save.news.size() - 5); i < war.save.news.size(); i++) say(p, "- " + war.save.news.get(i));
			}
			case "sell" -> {
				String[] b = rest.trim().split(" ");
				try {
					SoldierEntity o = b.length == 2 ? Talk.near(p, Integer.parseInt(b[0])) : null;
					return o != null && !o.hates(p) && com.doctornowhere.campaign.Supply.sell(p, o, b[1]);
				} catch (NumberFormatException e) {
					return false;
				}
			}
			case "convoy_to" -> {
				String[] b = rest.trim().split(" ");
				try {
					SoldierEntity o = b.length == 2 ? Talk.near(p, Integer.parseInt(b[0])) : null;
					if (o == null || o.role() != Role.OFFICIAL && o.role() != Role.TRADER) return false;
					String wrong = com.doctornowhere.war.Convoys.start(war, p, o, Integer.parseInt(b[1]), false);
					if (wrong != null) say(p, wrong);
				} catch (NumberFormatException e) {
					return false;
				}
			}
			default -> {
				return s != null && with(p, s, a[0], war);
			}
		}
		return true;
	}

	private static boolean with(ServerPlayerEntity p, SoldierEntity s, String what, War war) {
		WarSave.Person w = war.person(p);
		Faction f = s.faction();
		boolean helpless = s.stance() == SoldierEntity.DOWN || s.stance() == SoldierEntity.SURRENDER || s.role() == Role.WOUNDED;
		switch (what) {
			case "join" -> {
				if (s.role() != Role.OFFICIAL || f.id.equals(w.faction) || w.deserterUntil > war.world.getTime()) return false;
				if (f.players()) { // that is for them to say, and not for a clerk
					say(p, "You would have to ask the people who started it.");
					return false;
				}
				if (w.faction != null) quit(p, war, w);
				w.faction = f.id;
				w.joined = war.day();
				war.standing(p, f, 25);
				w.wanted.remove(f.id);
				s.say("join", 1F);
				Scenes.oath(p, f);
				say(p, "You belong to " + War.title(f) + " now. Their enemies are yours. Their secret is not: " + f.secret + ".");
			}
			case "leave" -> {
				if (s.role() != Role.OFFICIAL || !f.id.equals(w.faction)) return false;
				quit(p, war, w);
			}
			case "convoy" -> {
				if (s.role() != Role.OFFICIAL) return false;
				com.doctornowhere.war.Convoys.ask(war, p, s);
			}
			case "goods" -> {
				if (s.role() != Role.OFFICIAL || s.hates(p)) return false;
				com.doctornowhere.campaign.Supply.goods(p, s);
			}
			case "escort" -> {
				if (s.role() != Role.OFFICIAL || s.hates(p)) return false;
				String wrong = com.doctornowhere.campaign.Supply.escort(p, s);
				if (wrong != null) say(p, wrong);
			}
			case "plans" -> Life.plans(p, s);
			case "heal", "mark", "favor" -> Life.heal(p, s, what);
			case "save" -> {
				if (!helpless) return false;
				for (int i = 0; i < p.getInventory().size(); i++) if (p.getInventory().getStack(i).isOf(ModItems.BANDAGE)) {
					p.getInventory().getStack(i).decrementUnlessCreative(1, p);
					Life.saved(p, s);
					return true;
				}
				say(p, "You have nothing to stop it with.");
			}
			case "spare" -> {
				if (!helpless) return false;
				s.stance(SoldierEntity.NORMAL);
				s.orders = Mc.around(p, 0, 60);
				Roads.later(200, s::discard);
				war.standing(p, f, 6);
				say(p, "He backs away with his hands up, and then he runs.");
				Life.remember(p, s, true);
			}
			case "rob" -> {
				if (!helpless) return false;
				for (ItemStack i : CorpseLoot.of(s)) if (!p.giveItemStack(i)) p.dropItem(i, false);
				s.addCommandTag("robbed");
				war.standing(p, f, -6);
				Life.remember(p, s, false);
				say(p, "He does not stop you. He just looks at your face.");
			}
			case "mercy" -> {
				if (!helpless) return false;
				Survival.sanity(p, -8);
				s.damage(Mc.world(p), com.doctornowhere.war.Ballistics.source(Mc.world(p), com.doctornowhere.war.Ballistics.MAULED, null), 10000F);
			}
			case "feed" -> {
				if (!bread(p)) return true;
				war.standing(p, f, 4);
				if (s.role() == Role.DESERTER) {
					for (SoldierEntity o : Mc.world(p).getEntitiesByClass(SoldierEntity.class, s.getBoundingBox().expand(16), o -> o.role() == Role.DESERTER)) {
						o.attacker = false;
						o.setTarget(null);
					}
					say(p, "They put the guns down to eat. One of them says you are all right.");
				} else say(p, "They split it between them and do not look up.");
			}
			case "ask" -> {
				if (s.role() == Role.PRISONER) say(p, "\"There is a hook with the keys on it, past the big hall, where they sleep. Or use the bone. Listen for six clicks.\"");
				else if (s.role() == Role.FAKE) Life.reveal(s, p);
				else {
					Life.rumor(p, war);
					var near = war.map.nearest(p.getX(), p.getZ());
					say(p, "\"" + near.name() + "? " + (war.town(near).overrun ? "Nobody goes there now." : War.title(war.owner(near)) + " hold it. For now.") + "\"");
				}
			}
			case "trade" -> {
				if (s.role() != Role.DESERTER || s.attacker) return false;
				s.setCustomer(p);
				s.sendOffers(p, Text.literal("Deserters"), 1);
			}
			case "closer" -> Life.reveal(s, p);
			case "ride", "drive" -> {
				if (s.role() != Role.HITCHHIKER) return false;
				boolean ride = what.equals("ride");
				s.discard();
				Survival.sanity(p, ride ? -10 : -3);
				if (ride) {
					Net.effect(p, "blackout", 50);
					say(p, "He sits behind you. He gives you directions. When you look, the seat is wet and nobody is in it.");
					p.giveItemStack(com.doctornowhere.war.Notes.item(p.getRandom().nextInt(com.doctornowhere.war.Notes.COUNT)));
				} else say(p, "In the mirror he is still waving. The road bends, and he is ahead of you.");
				Roads.later(20 * 40, () -> {
					var at = Roads.ahead(war, p, 34, 60);
					if (at != null && war.world.isNight()) SoldierEntity.spawn(war.world, at.add(2.5, 0, 0), Faction.PALE_ROAD, Role.HITCHHIKER, -1);
				});
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private static void quit(ServerPlayerEntity p, War war, WarSave.Person w) {
		Faction old = Faction.byId(w.faction);
		w.faction = null;
		w.deserterUntil = war.world.getTime() + 24000L * 3;
		if (old != null) {
			war.standing(p, old, -60);
			say(p, "You have left " + War.title(old) + ". They call that deserting. Stay away from them for a few days.");
		}
	}
}
