package com.doctornowhere.mission;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.network.Net;
import com.doctornowhere.war.War;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** What somebody gets better at by doing it. Ten levels, each a little further away than the last. */
public enum Skill {
	SHOOTING("Shooting", "steadier aim, quicker reload", "Hit what you shoot at"),
	MEDICINE("Medicine", "treat wounds faster, bandages do more", "Treat wounds, yours or anybody's"),
	STEALTH("Stealth", "seen and heard less", "Stay close to an enemy or a monster that has no idea"),
	MECHANICS("Mechanics", "repair, set, open and defuse faster", "Repair, set charges, open locks, defuse mines"),
	ENDURANCE("Endurance", "monsters hurt you less, you run longer", "Run, and live through being hurt"),
	TRADE("Bargaining", "better pay for missions and work", "Finish work and missions");

	public static final int MOST = 10;
	public final String title, does, how;

	Skill(String title, String does, String how) {
		this.title = title;
		this.does = does;
		this.how = how;
	}

	/** What it takes to get to a level from nothing: 30, 90, 180, 300 ... 1650. */
	public static int needs(int level) {
		return 15 * level * (level + 1);
	}

	public static int level(double xp) {
		int l = 0;
		while (l < MOST && xp >= needs(l + 1)) l++;
		return l;
	}

	public double xp(PlayerEntity p) {
		War war = War.get();
		return war == null || !(p instanceof ServerPlayerEntity s) ? 0 : war.person(s).skills.getOrDefault(name(), 0.0);
	}

	/** 0 when skills are switched off. */
	public int of(PlayerEntity p) {
		return DnConfig.get().missions.skills ? level(xp(p)) : 0;
	}

	/** Something to multiply by: 1 at the start, and so much less with every level. */
	public double less(PlayerEntity p, double each) {
		return 1 - of(p) * each;
	}

	public void learn(PlayerEntity who, double amount) {
		War war = War.get();
		if (war == null || !(who instanceof ServerPlayerEntity p) || p.isCreative() || p.isSpectator() || !DnConfig.get().missions.skills || amount <= 0) return;
		var all = war.person(p).skills;
		double was = all.getOrDefault(name(), 0.0), now = Math.min(needs(MOST), was + amount * DnConfig.get().missions.skillSpeed);
		if (now == was) return;
		all.put(name(), now);
		int l = level(now);
		if (l <= level(was)) return;
		Net.sound(p, "minecraft:entity.player.levelup", p.getEyePos(), 0.35F, 0.7F);
		p.sendMessage(Text.literal(title + " " + l).formatted(Formatting.GOLD).append(Text.literal(l == MOST ? ": nobody does it better. " : ": " + does + ".").formatted(Formatting.GRAY)), false);
	}
}
