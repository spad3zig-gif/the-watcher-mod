package com.doctornowhere.campaign;

import com.doctornowhere.campaign.City.District;
import com.doctornowhere.campaign.Realm.Tech;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;

/** What a town eats, makes and builds. Each town has its turn about once a minute. */
final class Economy {
	private Economy() {}

	/** @param besieged nothing comes in or goes out */
	static void turn(City c, WarMap.Site s, WarSave.Town t, Realm r, DnConfig.Campaign cfg, boolean besieged) {
		if (t.overrun) { // whoever could leave has left
			c.people *= 0.9;
			c.recruits = 0;
			c.damage = Math.min(100, c.damage + 1);
			return;
		}
		double farms = c.of(District.FARMS) * 640 * (1 + r.level(Tech.FARMING) * 0.12) * (1 - c.damage / 200) * (besieged ? 0.2 : 1);
		double work = (2 + c.of(District.WORKSHOPS) * 5) * (1 + r.level(Tech.INDUSTRY) * 0.12) * (1 - c.damage / 140);
		c.food = Math.max(0, Math.min(c.people * 14 + 200, c.food + farms + c.of(District.MARKET) * 260 * (besieged ? 0 : 1) - c.people * 0.98));
		c.materials = Math.min(4000 + c.people / 4, c.materials + work);
		boolean hungry = c.food < c.people * 0.5;
		double crowded = c.people / Math.max(1, c.housing);
		double aim = 50 + Math.min(18, c.of(District.MARKET) * 420.0 / Math.max(300, c.people) * 14) + (hungry ? -32 : 6) - c.damage * 0.4 - Math.max(0, crowded - 0.95) * 60 + t.strength * 0.08 - (besieged ? 14 : 0);
		c.prosperity += (Math.max(0, Math.min(100, aim)) - c.prosperity) * 0.12;
		double grow = hungry ? -0.012 : (c.prosperity - 44) / 100 * 0.013 * Math.max(-0.2, 1.08 - crowded);
		c.people = Math.max(20, Math.min(cfg.maxPopulation, c.people * (1 + grow * cfg.cityGrowth)));
		c.peak = Math.max(c.peak, (int) c.people);
		// people who can be spared, and somewhere to train them
		double most = Math.min(c.people * 0.2, c.people * 0.02 + c.of(District.BARRACKS) * 45); // and somebody has to stay at home
		if (!hungry && c.recruits < most) {
			double n = (0.4 + c.of(District.BARRACKS) * 1.4 + c.people * 0.0004) * cfg.recruitment;
			n = Math.min(Math.min(n, c.materials / 3), Math.max(0, c.people - 20) * 0.1);
			c.recruits += n;
			c.people -= n;
			c.materials -= n * 2; // boots, a coat, a rifle
		}
		r.treasury += c.people * 0.0006 * c.prosperity / 50 * (1 + r.level(Tech.INDUSTRY) * 0.05);
		r.research += (0.05 + c.of(District.OFFICES) * 0.35) * cfg.researchSpeed;
		if (!besieged && s.size() != WarMap.Size.VILLAGE && c.wall < 100 && c.materials > 12) { // stone by stone
			double n = Math.min(c.materials * 0.1, 26);
			c.materials -= n;
			c.wall = Math.min(100, c.wall + n * 0.3 * (1 + r.level(Tech.WALLS) * 0.15));
		}
		if (!besieged) build(c, crowded, hungry);
	}

	private static void build(City c, double crowded, boolean hungry) {
		if (c.damage > 8 && c.materials > 20) { // what is broken comes first
			double n = Math.min(c.materials * 0.1, 30);
			c.materials -= n;
			c.damage = Math.max(0, c.damage - n * 0.12);
			return;
		}
		if (c.building < 0) {
			double p = Math.max(1, c.people);
			District want = hungry || c.of(District.FARMS) * 640 + c.of(District.MARKET) * 260 < p * 1.03 ? District.FARMS : crowded > 0.93 ? p > 6000 && c.of(District.SUBURBS) < c.of(District.HOMES) ? District.SUBURBS : District.HOMES
					: c.of(District.MARKET) * 2600 < p ? District.MARKET : c.of(District.WORKSHOPS) * 2300 < p ? District.WORKSHOPS : c.of(District.BARRACKS) * 5200 < p ? District.BARRACKS : c.of(District.OFFICES) * 9000 < p ? District.OFFICES : null;
			if (want == null) return;
			c.building = want.ordinal();
			c.progress = 0;
		}
		double n = Math.min(c.materials * 0.22, 60);
		c.materials -= n;
		c.progress += n;
		if (c.progress < 90 + c.blocks() * 0.6) return;
		District d = District.values()[Math.min(c.building, District.values().length - 1)];
		c.districts[d.ordinal()]++;
		if (d == District.HOMES) c.housing += 430;
		if (d == District.SUBURBS) c.housing += 620;
		c.building = -1;
		c.level++;
		c.last = d.ordinal();
	}

	/** What each side cares about most. */
	static void study(Realm r, Faction f) {
		Tech now = Tech.values()[Math.floorMod(r.studying, Tech.values().length)];
		double cost = Realm.cost(r.level(now));
		if (r.level(now) < 8 && (r.research < cost || r.treasury < cost * 0.5)) return;
		if (r.level(now) < 8) {
			r.research -= cost;
			r.treasury -= cost * 0.5;
			r.tech[now.ordinal()]++;
		}
		Tech[] first = switch (f.look()) {
			case VESPER_INSTITUTE -> new Tech[]{Tech.MEDICINE, Tech.ARMOR};
			case IRONMOUTH_UNION -> new Tech[]{Tech.INDUSTRY, Tech.WALLS};
			case SALT_REPUBLIC, PALE_ROAD -> new Tech[]{Tech.SUPPLY, Tech.INDUSTRY};
			case NINTH_DIVISION, COLLECTORS -> new Tech[]{Tech.ARMS, Tech.ARMOR};
			case LANTERN_GUARD, HOLLOW_CROWN -> new Tech[]{Tech.WALLS, Tech.ARMS};
			case BLACK_ORCHARD, FREE_CAMPS, ALDER_RANGERS -> new Tech[]{Tech.FARMING, Tech.MEDICINE};
			default -> new Tech[]{Tech.ARMS, Tech.SUPPLY};
		};
		Tech best = null;
		double least = 1e9;
		for (Tech t : Tech.values()) {
			double k = Realm.cost(r.level(t)) * (t == first[0] ? 0.4 : t == first[1] ? 0.62 : 1 + t.ordinal() * 0.02);
			if (k < least) {
				least = k;
				best = t;
			}
		}
		r.studying = best.ordinal();
	}
}
