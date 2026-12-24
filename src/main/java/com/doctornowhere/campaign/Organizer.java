package com.doctornowhere.campaign;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Who answers to whom. A handful of people needs one leader; a thousand need divisions. This is worked out again whenever the
 * numbers have moved far enough, and people stay with the squad they know for as long as there is one.
 */
public final class Organizer {
	private static final String[] ORDINAL = {"1st", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th", "9th", "10th"};

	private Organizer() {}

	/** 0 squads under one commander, 1 companies, 2 divisions, 3 divisions and a second in command. */
	public static int tier(int people) {
		return people <= 40 ? 0 : people <= 150 ? 1 : people <= 500 ? 2 : 3;
	}

	public static String title(int tier) {
		return new String[]{"Squads under one commander", "Companies", "Divisions", "Divisions under a high command"}[Math.max(0, Math.min(3, tier))];
	}

	private static String nth(int i) {
		return i < ORDINAL.length ? ORDINAL[i] : (i + 1) + "th";
	}

	/** Puts new people where they are missing first, and into squads of their own after that. */
	static void enlist(Army a, List<Long> men, CampaignSave save) {
		int full = tier(a.size() + men.size()) == 0 ? 8 : 10, i = 0;
		for (Squad s : a.squads) while (s.size() < full && i < men.size()) s.men.add(men.get(i++));
		while (i < men.size()) {
			Squad s = new Squad();
			s.id = save.nextSquad++;
			while (s.size() < full && i < men.size()) s.men.add(men.get(i++));
			a.squads.add(s);
		}
		a.most = Math.max(a.most, a.size());
	}

	/** @return whether anything had to change */
	static boolean sort(Army a, CampaignSave save, int temper, Random r) {
		boolean changed = false;
		// squads that are not squads any more join the next one
		List<Squad> weak = new ArrayList<>();
		for (Squad s : a.squads) if (s.size() == 0 || s.size() < 4 && a.squads.size() > 1 && !s.shown) weak.add(s);
		for (Squad s : weak) {
			if (s.size() >= 4) continue; // others have joined it in the meantime
			if (s.size() > 0) {
				Squad to = a.squads.stream().filter(o -> o != s && o.size() > 0 && o.size() + s.size() <= 12).min(Comparator.comparingInt((Squad o) -> o.group == s.group ? 0 : 1).thenComparingInt(Squad::size)).orElse(null);
				if (to == null) continue;
				to.morale = (to.morale * to.size() + s.morale * s.size()) / (to.size() + s.size());
				for (int i = 0; i < s.size(); i++) to.men.add(s.men.get(i));
			}
			a.squads.remove(s);
			changed = true;
		}
		int people = a.size(), tier = tier(people), companies = tier == 0 ? 0 : Math.max(1, (a.squads.size() + 3) / 4);
		long have = a.groups.stream().filter(g -> g.level == 1).count();
		if (tier != a.tier || Math.abs(have - companies) > Math.max(0, companies / 5)) {
			regroup(a, tier, companies, save, temper, r);
			changed = true;
		}
		changed |= officers(a, save, temper, r);
		return changed;
	}

	private static void regroup(Army a, int tier, int companies, CampaignSave save, int temper, Random r) {
		List<Integer> known = new ArrayList<>(); // officers who had something to lead, the best first
		for (Group g : a.groups) if (save.officers.containsKey(g.officer)) known.add(g.officer);
		known.sort(Comparator.comparingInt(i -> -save.officers.get(i).experience));
		a.groups.clear();
		a.tier = tier;
		int divisions = tier < 2 ? 0 : Math.max(2, (companies + 2) / 4);
		for (int i = 0; i < divisions; i++) {
			Group g = new Group();
			g.level = 2;
			g.name = nth(i) + " Division";
			a.groups.add(g);
		}
		for (int i = 0; i < companies; i++) {
			Group g = new Group();
			g.parent = divisions == 0 ? -1 : i * divisions / companies;
			g.name = nth(i) + " Company";
			a.groups.add(g);
		}
		a.squads.sort(Comparator.comparingInt(s -> s.group < 0 ? Integer.MAX_VALUE : s.group)); // those who were together stay together
		for (int i = 0; i < a.squads.size(); i++) {
			Squad s = a.squads.get(i);
			s.group = companies == 0 ? -1 : divisions + Math.min(companies - 1, i * companies / a.squads.size());
			s.reserve = false;
		}
		// the last part of every army waits behind the rest
		int keep = tier == 0 ? Math.max(a.squads.size() / 4, a.squads.size() > 2 ? 1 : 0) : (int) Math.ceil(companies * 0.25);
		if (tier == 0) for (int i = 0; i < keep; i++) a.squads.get(a.squads.size() - 1 - i).reserve = true;
		else for (Squad s : a.squads) if (s.group >= divisions + companies - keep) s.reserve = true;
		for (int i = 0; i < a.groups.size() && i < known.size(); i++) a.groups.get(i).officer = known.get(i);
		for (int i = a.groups.size(); i < known.size(); i++) save.officers.remove(known.get(i));
	}

	/** Nobody is left without somebody to follow. @return whether anybody was promoted */
	private static boolean officers(Army a, CampaignSave save, int temper, Random r) {
		boolean changed = false;
		if (!save.officers.containsKey(a.commander)) {
			a.commander = succeed(a, save, temper, r);
			changed = true;
		}
		if (a.tier >= 3 && !save.officers.containsKey(a.second)) {
			a.second = promote(a, save, 45, temper, r);
			changed = true;
		}
		for (Group g : a.groups) if (!save.officers.containsKey(g.officer)) {
			g.officer = promote(a, save, g.level == 2 ? 40 : 24, temper, r);
			g.defiant = false;
			changed = true;
		}
		return changed;
	}

	/** The second in command, or the most experienced of the others, or somebody who has never done this. */
	private static int succeed(Army a, CampaignSave save, int temper, Random r) {
		if (save.officers.containsKey(a.second)) {
			int k = a.second;
			a.second = -1;
			return k;
		}
		Group best = null;
		int most = -1;
		for (Group g : a.groups) {
			Officer o = save.officers.get(g.officer);
			if (o == null) continue;
			int k = g.level * 20 + o.experience + o.intelligence / 2;
			if (k > most) {
				most = k;
				best = g;
			}
		}
		if (best != null) {
			int k = best.officer;
			best.officer = -1;
			return k;
		}
		return promote(a, save, a.most > 60 ? 38 : 26, temper, r);
	}

	/** Somebody out of the ranks. What he knows of leading people is what he has seen of it. */
	private static int promote(Army a, CampaignSave save, int base, int temper, Random r) {
		Squad from = null;
		long best = 0;
		int most = -1;
		for (Squad s : a.squads) {
			long t = s.leader();
			if (t == 0) continue;
			int k = Trooper.xp(t) + Trooper.skill(t) - (Trooper.rank(t) > 3 ? 1000 : 0);
			if (k > most) {
				most = k;
				best = t;
				from = s;
			}
		}
		Officer o = Officer.born(save.nextOfficer++, from == null ? base : Math.max(base / 2, Math.min(80, base / 2 + Trooper.xp(best) / 4)), temper, r);
		if (from != null) {
			o.name = Trooper.name(best);
			from.men.set(from.men.find(Trooper.id(best)), Trooper.role(Trooper.rank(best, 4), 6));
		}
		save.officers.put(o.id, o);
		return o.id;
	}

	/** Two armies of the same side that have met become one. */
	static void join(Army a, Army b) {
		for (Squad s : b.squads) {
			s.group = -1;
			a.squads.add(s);
		}
		a.supplies = (a.supplies * Math.max(1, a.size() - b.size()) + b.supplies * b.size()) / Math.max(1, a.size());
		a.kills += b.kills;
		a.lost += b.lost;
		b.squads = new ArrayList<>();
		a.most = Math.max(a.most, a.size());
		a.tier = -1;
	}
}
