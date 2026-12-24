package com.doctornowhere.campaign;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** What a player has made of themselves in somebody's army. Only counts while the server has ranks switched on. */
public final class Ranks {
	public static final String[] TITLES = {"Recruit", "Private", "Corporal", "Sergeant", "Lieutenant", "Captain", "Major", "General", "Leader"};
	private static final int[] MERIT = {0, 15, 45, 110, 240, 480, 900, 1600, 3000};
	/** How many people each of them may take along. */
	private static final int[] PEOPLE = {0, 0, 3, 8, 20, 60, 150, 1000, 1000};
	public static final int SERGEANT = 3, CAPTAIN = 5, MAJOR = 6, LEADER = 8;

	private Ranks() {}

	public static CampaignSave.Service of(Campaign c, ServerPlayerEntity p) {
		CampaignSave.Service s = c.save.service.computeIfAbsent(p.getUuidAsString(), k -> new CampaignSave.Service());
		String now = c.war.person(p).faction;
		if (now != null && !now.equals(s.served)) { // a new army only half believes what the last one says about them
			if (s.served != null) s.merit = s.merit * 2 / 5;
			s.served = now;
			s.rank = due(c, s.merit);
		}
		return s;
	}

	private static int due(Campaign c, int merit) {
		int k = 0;
		while (k + 1 < LEADER && merit * c.settings().promotionSpeed >= MERIT[k + 1]) k++;
		return k;
	}

	/** What they may do. Whoever started a side leads it; without ranks everybody is trusted with a squad. */
	public static int rank(Campaign c, ServerPlayerEntity p) {
		String mine = c.war.person(p).faction;
		if (mine == null) return 0;
		CampaignSave.Own o = PlayerFactions.of(c, p);
		if (o != null) return o.leader.equals(p.getUuidAsString()) ? LEADER : "officer".equals(o.members.get(p.getUuidAsString())) ? MAJOR : Math.max(SERGEANT, c.settings().playerRanks ? of(c, p).rank : 0);
		return c.settings().playerRanks ? of(c, p).rank : SERGEANT;
	}

	public static int people(int rank) {
		return PEOPLE[Math.max(0, Math.min(PEOPLE.length - 1, rank))];
	}

	public static void merit(Campaign c, ServerPlayerEntity p, int by) {
		if (!c.settings().playerRanks || c.war.person(p).faction == null) return;
		CampaignSave.Service s = of(c, p);
		s.merit = Math.max(0, s.merit + by);
		int now = due(c, s.merit);
		if (now <= s.rank) return;
		s.rank = now;
		p.sendMessage(Text.literal(War.title(Faction.byId(s.served)) + " have made you a " + TITLES[now] + "." + (people(now) > people(now - 1) ? c.settings().playerCommand ? " You may take " + people(now) + " people with you: /army" : "" : "")).formatted(Formatting.GOLD), false);
		c.record("promotion", p.getGameProfile().name() + " was made a " + TITLES[now] + " by " + War.title(Faction.byId(s.served)) + ".");
	}

	static void killed(Campaign c, ServerPlayerEntity p, SoldierEntity s) {
		if (!c.settings().playerRanks) return;
		Faction mine = Faction.byId(String.valueOf(c.war.person(p).faction));
		if (mine == null) return;
		if (Campaign.friends(mine, s.faction())) {
			merit(c, p, -15);
			return;
		}
		if (!s.role().fights) return;
		of(c, p).kills++;
		merit(c, p, switch (s.role()) {
			case MILITIA -> 2;
			case OFFICER -> 8;
			case ELITE, SNIPER, GUNNER -> 4;
			default -> 3;
		});
	}

	/** Having been there counts for something, and having won for more. */
	static void battle(Campaign c, Engagement e, boolean first) {
		if (!c.settings().playerRanks) return;
		for (ServerPlayerEntity p : c.world.getPlayers()) {
			if (Math.hypot(p.getX() - e.x, p.getZ() - e.z) > 160 || p.isSpectator()) continue;
			Faction mine = Faction.byId(String.valueOf(c.war.person(p).faction));
			if (mine == null || mine.ordinal() != e.a.faction && mine.ordinal() != e.b.faction) continue;
			of(c, p).battles++;
			merit(c, p, (mine.ordinal() == e.a.faction) == first ? 25 : 10);
		}
	}
}
