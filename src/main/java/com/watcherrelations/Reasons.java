package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The Watcher only counts. This says what for: a line for the player, a moment after it has happened. */
public final class Reasons {
	private static final StackWalker WALK = StackWalker.getInstance();
	private static final int KEPT = 30;
	/** What The Watcher was doing when it changed the number: its class, and the part of it. */
	private static final Map<String, String> UP = new HashMap<>(), DOWN = new HashMap<>();
	private static final Map<String, Open> OPEN = new LinkedHashMap<>();

	static {
		up("Plans", "you found out about an attack on them in time");
		up("Supply.pay", "you brought their supplies through");
		up("Supply.sell", "you sold them what they needed");
		up("Estates", "you bought land in one of their towns");
		up("Mission", "you finished a mission for them");
		up("Rails.prize", "you brought them an enemy train");
		up("Rails.blame", "you broke an enemy's railway");
		up("Rails.mend", "you repaired their railway");
		up("Sea", "you broke the blockade of their harbor");
		up("Deeds", "you took part in the rites");
		up("Life.finish", "you did a job for them");
		up("Life.saved", "you saved one of theirs");
		up("Life.plans", "you brought them their enemy's plans");
		up("Battle", "you fought on their side in a battle");
		up("NestRaid", "you went down into the nest with them");
		up("Horde.fell", "you brought down the giant at their gates");
		up("Horde", "you held their town against the monsters");
		up("Legends", "you killed something they were afraid of");
		up("War.traded", "you traded with them");
		up("Rebellion", "you stood with them in the rebellion");
		down("Armories", "you were caught at their armory");
		down("Mission.lose", "a mission of theirs went wrong");
		down("Missions", "you gave up on a mission of theirs");
		down("Mission", "you worked for their enemy");
		down("Rails.climb", "you took one of their trains");
		down("Rails.prize", "you gave their train away");
		down("Rails.hit", "you shot at one of their trains");
		down("Rails", "you broke their railway");
		down("Sea.hit", "you shot at one of their ships");
		down("Sea", "you broke their blockade");
		down("Acts.quit", "you deserted");
		down("Acts", "you robbed one of theirs");
		down("War.crimeVehicle", "you shot at one of their vehicles");
		down("War.caught", "you were caught at something they do not like");
		down("Rebellion", "you stood against them in the rebellion");
	}

	private static final class Open {
		final Map<String, Integer> why = new HashMap<>();
		int by, was, wait, age;
	}

	private Reasons() {}

	private static void up(String k, String v) {
		UP.put(k, v);
	}

	private static void down(String k, String v) {
		DOWN.put(k, v);
	}

	private static String why(int by) {
		return WALK.walk(s -> s.filter(f -> f.getClassName().startsWith("com.doctornowhere.") || f.getClassName().startsWith("com.watcher"))
				.filter(f -> !f.getMethodName().equals("standing") && !f.getMethodName().contains("watcherRelations$") && !f.getClassName().endsWith(".Reasons")).findFirst().map(f -> {
					String c = f.getClassName().replaceAll("^.*\\.", "").replaceAll("\\$.*", ""), m = f.getMethodName().replaceAll("^lambda\\$(\\w+)\\$\\d+$", "$1");
					if (c.equals("War") && m.equals("crime")) return by <= -20 || by == -2 ? "you killed one of theirs" : "you hurt one of theirs";
					if (c.equals("Acts") && by > 0) return by >= 25 ? "you joined them" : by == 4 ? "you shared your bread" : "you let one of theirs go";
					Map<String, String> l = by > 0 ? UP : DOWN;
					String w = l.get(c + "." + m);
					if (w == null) w = l.get(c);
					return w != null ? w : f.getClassName().startsWith("com.watcherbattles") ? "what you did in the battle" : "something you did";
				}).orElse("something you did"));
	}

	/** From inside The Watcher, every time the number moves. */
	public static void moved(ServerPlayerEntity p, Faction f, int was, int is) {
		if (is == was || f.players()) return;
		Open o = OPEN.computeIfAbsent(p.getUuidAsString() + " " + f.id, k -> {
			Open n = new Open();
			n.was = was;
			return n;
		});
		o.by += is - was;
		o.wait = 0;
		o.why.merge(why(is - was), Math.abs(is - was), Integer::sum);
	}

	static void clear() {
		OPEN.clear();
	}

	/** Four times a second. Six shots at the same man are one line. */
	static void tick(MinecraftServer server) {
		if (OPEN.isEmpty() || server.getTicks() % 5 != 0) return;
		for (var it = OPEN.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Open o = e.getValue();
			if (++o.wait < 7 && ++o.age < 24) continue;
			it.remove();
			String[] k = e.getKey().split(" ");
			ServerPlayerEntity p = server.getPlayerManager().getPlayer(UUID.fromString(k[0]));
			Faction f = Faction.byId(k[1]);
			if (o.by == 0 || f == null || War.get() == null) continue;
			String why = o.why.containsKey("you killed one of theirs") ? "you killed one of theirs" : o.why.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("something you did");
			Data.Deed d = new Data.Deed();
			d.at = System.currentTimeMillis();
			d.faction = f.id;
			d.why = why;
			d.by = o.by;
			List<Data.Deed> l = Relations.data().deeds.computeIfAbsent(k[0], x -> new ArrayList<>());
			l.add(0, d);
			while (l.size() > KEPT) l.remove(l.size() - 1);
			Relations.changed();
			if (p != null && !Relations.data().quiet.contains(k[0])) p.sendMessage(line(f, o.by, why).append(news(p, f, o.was, o.was + o.by)), false);
		}
	}

	static MutableText line(Faction f, int by, String why) {
		return Text.literal(War.title(f)).withColor(RelationsCommand.readable(War.color(f))).append(Text.literal(" " + (by > 0 ? "+" : "") + by).formatted(by > 0 ? Formatting.GREEN : Formatting.RED)).append(Text.literal(": " + why + ".").formatted(Formatting.GRAY));
	}

	/** When it makes a difference to how they behave. */
	private static Text news(ServerPlayerEntity p, Faction f, int was, int is) {
		Boolean fixed = Relations.shoots(p, f);
		String s = "";
		if (was < 30 && is >= 30) s = " They greet you like a friend now.";
		else if (was > -50 && is <= -50 && !Boolean.FALSE.equals(fixed)) s = " They will shoot you on sight.";
		else if (was <= -50 && is > -50 && !f.hostileToStrangers() && !Boolean.TRUE.equals(fixed)) s = " They have stopped shooting at you on sight.";
		else if (was >= 30 && is < 30) s = " They are not as friendly as they were.";
		return Text.literal(s).formatted(is > was ? Formatting.GREEN : Formatting.RED);
	}
}
