package com.doctornowhere.mission;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarMap.Site;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;

/** What there is to do for a squad, who offers it, and what is going on right now. */
public final class Missions {
	/** Where something happens, as seen from the town that asks. */
	enum Where { ENEMY, NEAR, ROAD, FRONT, TOWN }

	public enum Kind {
		//       title, what they say, pay, people, blocks away
		DUMP("The dump", "They keep their shells in one place and nobody covers them at night. Put a charge under it and be gone.", 95, "2 to 4", 260, Where.ENEMY, Raids.Dump::new),
		PRISONERS("Three of ours", "They took three of our people. They are still in that camp. Bring back as many as can walk.", 110, "2 to 4", 280, Where.ENEMY, Raids.Prisoners::new),
		OFFICER("Alive, if you can", "One of their officers knows where they will be next week. We would like to ask him. Dead he is worth half.", 120, "2 to 4", 270, Where.ENEMY, Raids.Officer::new),
		COMMANDER("The man in the middle", "Take their commander away and the rest will stand around for a month. He is never alone.", 115, "3 to 5", 290, Where.ENEMY, Raids.Commander::new),
		RECON("Only look", "Three places. Look at them for as long as it takes to count, and come back without anybody knowing.", 80, "1 to 3", 250, Where.ENEMY, Raids.Recon::new),
		MORTARS("Where it comes from", "Somebody drops shells on us every night from behind that hill. Make it stop.", 105, "2 to 5", 300, Where.ENEMY, Raids.Mortars::new),
		STEAL("Borrowed", "They have a truck with fuel in it. We have neither. Drive it home.", 100, "2 to 4", 280, Where.ENEMY, Raids.Steal::new),
		TANK("Steel", "One tank, on its own, in the open. That does not happen twice.", 130, "3 to 5", 260, Where.ENEMY, Raids.Tank::new),
		OUTPOST("Until somebody comes", "Four of ours are holding a post out there. Relief is six minutes away. They do not have six minutes.", 125, "2 to 5", 240, Where.NEAR, Front.Outpost::new),
		HILL("The hill", "Whoever stands on it sees everything. Take it, and stay on it until the flag is up.", 115, "3 to 5", 230, Where.NEAR, Front.Hill::new),
		AMBUSH("Two trucks", "Two of their trucks come down that road. We know when. Be there first.", 110, "2 to 5", 0, Where.ROAD, Front.Ambush::new),
		MINES("Somebody's road", "There are eight mines in that road and we did not put them there. Get them out before the bread comes through.", 85, "1 to 4", 0, Where.ROAD, Front.Mines::new),
		WIRE("Dead line", "Four telephone poles, and their whole line goes quiet. Somebody walks along it. Do not meet him.", 85, "1 to 3", 230, Where.ENEMY, Front.Wire::new),
		STRETCHER("Four men down", "Four of ours are lying out there and calling. There is a gun looking at the place.", 110, "2 to 5", 220, Where.NEAR, Front.Stretcher::new),
		SNIPER("One shot at a time", "He has had seven of us since Tuesday. He is somewhere up there and he moves after every third shot.", 105, "1 to 3", 240, Where.NEAR, Front.Sniper::new),
		COURIER("Through the lines", "This goes to the other town, on foot, by the short way. Do not open it. Do not lose it. They will be looking for you.", 100, "1 to 3", 0, Where.TOWN, Front.Courier::new),
		DROP("Bread and rounds", "A plane is going to drop three crates for the post out there. Get to them before the other side does.", 95, "2 to 5", 230, Where.NEAR, Front.Drop::new),
		WRECK("What the pilot had", "One of our planes is down. There was a case in it. Bring the case. Do not answer the radio.", 100, "1 to 4", 250, Where.NEAR, Dark.Wreck::new),
		MAST("Somebody has to", "The mast is dead and it has to be tonight. Three boxes at the bottom of it. They come when it hums.", 120, "2 to 5", 210, Where.NEAR, Dark.Mast::new),
		TAGS("Who they were", "Eight of ours never came back from there. We want the tags. Go by night, the snipers sleep then. Some say not everybody lies still.", 90, "1 to 4", 230, Where.NEAR, Dark.Tags::new),
		WATCH("Until it gets light", "Three men in a hole in the ground, and they will not do another night alone. Sit with them. Count them now and then.", 130, "1 to 4", 220, Where.NEAR, Dark.Watch::new),
		CANDLES("Candles", "They have two people with them and they have started singing. When the candles are down it is over.", 125, "2 to 5", 240, Where.NEAR, Dark.Candles::new),
		MILL("Something in the mill", "Nobody goes for flour any more. Whatever is in there, there is more than one. Take a light.", 115, "2 to 4", 220, Where.NEAR, Dark.Mill::new),
		EVACUATION("Everybody out", "Three farms, eight people, and something is coming down that valley. Get them to the truck.", 120, "2 to 5", 230, Where.NEAR, Dark.Evacuation::new);

		public final String title, brief, people;
		public final int pay, distance;
		final Where where;
		final Supplier<Mission> make;

		Kind(String title, String brief, int pay, String people, int distance, Where where, Supplier<Mission> make) {
			this.title = title;
			this.brief = brief;
			this.pay = pay;
			this.people = people;
			this.distance = distance;
			this.where = where;
			this.make = make;
		}
	}

	/** Something a town would like done today. */
	public record Offer(Kind kind, Faction side, Faction foe, Site from, Site to, Vec3d place) {}

	private static final List<Mission> ON = new ArrayList<>();
	private static final Map<String, List<Offer>> OFFERS = new HashMap<>();
	private static final Map<UUID, String> LAST = new HashMap<>(), ORDERS = new HashMap<>();

	private Missions() {}

	public static void clear() {
		ON.clear();
		OFFERS.clear();
		LAST.clear();
		ORDERS.clear();
		Squads.clear();
		Estates.clear();
		Drops.clear();
		Armories.clear();
	}

	public static Mission of(ServerPlayerEntity p) {
		for (Mission m : ON) if (m.state() == Mission.State.ON && m.crew.contains(p.getUuid())) return m;
		return null;
	}

	public static List<Mission> all() {
		return ON;
	}

	private static void say(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.GRAY), false);
	}

	/** The same sheet of paper as a conversation, with nobody behind it. */
	public static void page(ServerPlayerEntity p, String name, String text, List<String[]> options) {
		JsonObject j = new JsonObject();
		j.addProperty("name", name);
		j.addProperty("faction", "");
		j.addProperty("color", 0xC8B070);
		j.addProperty("id", -1);
		j.addProperty("text", text);
		JsonArray a = new JsonArray();
		for (String[] x : options) {
			JsonArray b = new JsonArray();
			b.add(x[0]);
			b.add(x[1]);
			a.add(b);
		}
		j.add("options", a);
		Net.data(p, "talk", j.toString());
	}

	/** One thing to choose from. @param bar how much of it there is, from 0 to 1, or less than 0 @param on whether it is the one somebody has now */
	public record Card(String title, String text, String right, String command, double bar, boolean on) {
		public Card(String title, String text, String right, String command) {
			this(title, text, right, command, -1, false);
		}
	}

	public static void cards(ServerPlayerEntity p, String name, String head, List<Card> all, List<String[]> foot) {
		JsonObject j = new JsonObject();
		j.addProperty("name", name);
		j.addProperty("head", head);
		JsonArray a = new JsonArray(), f = new JsonArray();
		for (Card c : all) {
			JsonObject o = new JsonObject();
			o.addProperty("t", c.title);
			o.addProperty("x", c.text);
			o.addProperty("r", c.right);
			o.addProperty("c", c.command);
			if (c.bar >= 0) o.addProperty("b", c.bar);
			o.addProperty("o", c.on);
			a.add(o);
		}
		for (String[] x : foot) {
			JsonArray b = new JsonArray();
			b.add(x[0]);
			b.add(x[1]);
			f.add(b);
		}
		j.add("cards", a);
		j.add("foot", f);
		Net.data(p, "cards", j.toString());
	}

	// ---------------------------------------------------------------- what is on offer

	/** Three a day in a village, four in a city, five in a big one. */
	public static List<Offer> offers(War war, Site s) {
		String key = s.id() + ":" + war.day() + ":" + war.owner(s).ordinal();
		List<Offer> had = OFFERS.get(key);
		if (had != null) return had;
		if (OFFERS.size() > 60) OFFERS.clear();
		Random r = new Random(WarMap.mix(s.seed(), (int) war.day(), 77));
		List<Offer> out = new ArrayList<>();
		List<Kind> kinds = new ArrayList<>(List.of(Kind.values()));
		java.util.Collections.shuffle(kinds, r);
		int want = 3 + s.size().ordinal();
		for (Kind k : kinds) {
			if (out.size() >= want) break;
			if (k == Kind.CANDLES && !DnConfig.get().war.enabled) continue;
			Offer o = offer(war, s, k, r);
			if (o != null) out.add(o);
		}
		OFFERS.put(key, out);
		return out;
	}

	/** The nearest side that would rather see this one gone. */
	private static Site against(War war, Site s) {
		Site best = null;
		for (Site o : war.map.sites) {
			Faction a = war.owner(s), b = war.owner(o);
			if (a == b || b == Faction.FORSAKEN || !war.rivals(a, b) || com.doctornowhere.campaign.Campaign.peace(a, b) || war.town(o).overrun) continue;
			if (best == null || o.distance(s.x(), s.z()) < best.distance(s.x(), s.z())) best = o;
		}
		return best;
	}

	public static Offer offer(War war, Site s, Kind k, Random r) {
		Site their = against(war, s);
		if (their == null) return null;
		Faction side = war.owner(s), foe = k == Kind.CANDLES ? Faction.FORSAKEN : war.owner(their);
		double toward = Math.atan2(their.z() - s.z(), their.x() - s.x());
		Site to = null;
		Vec3d place = null;
		if (k.where == Where.TOWN) {
			for (Site o : war.map.neighbors(s)) if (!war.town(o).overrun && !war.rivals(side, war.owner(o)) && (to == null || r.nextBoolean())) to = o;
			if (to != null) place = new Vec3d(to.x() + 0.5, war.map.height(war.world, to), to.z() + 0.5);
		} else if (k.where == Where.ROAD) {
			List<WarMap.Road> roads = new ArrayList<>(war.map.roads.stream().filter(x -> x.a().id() == s.id() || x.b().id() == s.id()).toList());
			java.util.Collections.shuffle(roads, r);
			for (WarMap.Road x : roads) {
				if (place != null) break;
				for (double f = 0.5; f > 0.25 && place == null; f -= 0.06) {
					double[] q = x.at(x.a().id() == s.id() ? f : 1 - f);
					if (war.map.near(q[0], q[1], 60) == null && dry(war, q[0], q[1], 14)) place = new Vec3d(q[0], war.map.surface(war.world, (int) q[0], (int) q[1]), q[1]);
				}
			}
		} else place = find(war, s, k.where == Where.ENEMY ? toward : toward + (r.nextDouble() - 0.5) * 4, k.distance * (0.85 + r.nextDouble() * 0.35), r);
		return place == null ? null : new Offer(k, side, foe, s, to, place);
	}

	private static boolean dry(War war, double x, double z, int reach) {
		int low = 999, high = -999;
		for (int[] o : new int[][]{{0, 0}, {reach, 0}, {-reach, 0}, {0, reach}, {0, -reach}}) {
			int g = war.map.surface(war.world, (int) x + o[0], (int) z + o[1]);
			low = Math.min(low, g);
			high = Math.max(high, g);
		}
		return low >= 64 && high - low < 9;
	}

	/** Dry and nearly level, away from towns and from where players live. */
	static Vec3d find(War war, Site s, double angle, double distance, Random r) {
		for (int i = 0; i < 30; i++) {
			double a = angle + (i % 2 == 0 ? 1 : -1) * (i / 2) * 0.24, d = s.size().radius + distance + (i % 5 - 2) * 18;
			double x = s.x() + Math.cos(a) * d, z = s.z() + Math.sin(a) * d;
			if (war.map.near(x, z, 45) != null || WarMap.wild(x, z) || !dry(war, x, z, 13) || com.doctornowhere.war.Ruins.near(war.world, war.map, x, z, 45) != null) continue;
			boolean home = false;
			for (ServerPlayerEntity p : war.world.getPlayers()) for (var h : HorrorDirector.get().data(p).homes) home |= Math.hypot(h.x - x, h.z - z) < 90;
			for (Mission m : ON) home |= m.state() == Mission.State.ON && Math.hypot(m.place.x - x, m.place.z - z) < 110;
			if (!home) return new Vec3d(Math.floor(x) + 0.5, war.map.surface(war.world, (int) Math.floor(x), (int) Math.floor(z)), Math.floor(z) + 0.5);
		}
		return null;
	}

	private static String side(double a) {
		String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
		return n[Math.floorMod((int) Math.round(a / (Math.PI / 4)), 8)];
	}

	/** The list, on the board or at the table of an official. */
	public static void board(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || !DnConfig.get().missions.enabled) return;
		Mission now = of(p);
		if (now != null) {
			page(p, now.kind.title, now.kind.brief + "\n\nYou are in the middle of it: " + now.goal + ".", List.of(new String[]{"Give up", "dn act mission quit"}, new String[]{"Back to it", ""}));
			return;
		}
		Site s = war.siteAt(p);
		if (s == null) {
			say(p, "Missions are given out in towns, at the notice board or by an official.");
			return;
		}
		if (war.angryTo(war.owner(s), p)) {
			say(p, "They have nothing for you here.");
			return;
		}
		List<Card> all = new ArrayList<>();
		for (Offer f : offers(war, s)) {
			String where = f.to != null ? "To " + f.to.name() + ", " + (int) f.to.distance(p.getX(), p.getZ()) + " blocks" : (int) Math.hypot(f.place.x - p.getX(), f.place.z - p.getZ()) + " blocks " + side(Math.atan2(f.place.z - p.getZ(), f.place.x - p.getX()));
			all.add(new Card(f.kind.title, f.kind.brief + "\n" + where + ". For " + f.kind.people + " people.", (int) (f.kind.pay * DnConfig.get().missions.pay) + " emeralds each", "dn act mission " + (all.size() + 1)));
		}
		int with = Squads.of(p).size();
		cards(p, "Missions in " + s.name(), (all.isEmpty() ? "Nothing today. Come back tomorrow. " : "") + (with > 1 ? "Your squad comes with you, all " + with + " of you." : "You would go alone, with two of their soldiers where it makes sense. /squad invite and a name brings a friend along."), all, List.of(new String[]{"Your squad and what you do in it", "dn act role"}, new String[]{"Not now", ""}));
	}

	public static void act(ServerPlayerEntity p, String what) {
		War war = War.get();
		if (war == null || !DnConfig.get().missions.enabled) return;
		String a = what.trim();
		if (a.isEmpty()) {
			board(p);
			return;
		}
		if (a.equals("quit")) {
			quit(p);
			return;
		}
		Site s = war.siteAt(p);
		int n;
		try {
			n = Integer.parseInt(a) - 1;
		} catch (NumberFormatException e) {
			return;
		}
		if (s == null || war.angryTo(war.owner(s), p)) return;
		List<Offer> l = offers(war, s);
		if (n < 0 || n >= l.size()) return;
		Offer o = l.get(n);
		String wrong = start(war, p, o);
		if (wrong != null) say(p, wrong);
		else l.remove(o); // somebody is doing it
	}

	/** @return what is in the way, or null */
	public static String start(War war, ServerPlayerEntity p, Offer o) {
		if (war.truce()) return "Nobody fights tonight.";
		List<ServerPlayerEntity> with = new ArrayList<>();
		for (ServerPlayerEntity q : Squads.of(p)) {
			if (of(q) != null) {
				if (q == p) return "One thing at a time.";
				continue;
			}
			if (q.getEntityWorld() == war.world && q.isAlive() && (q == p || q.distanceTo(p) < 160)) with.add(q);
		}
		if (ON.stream().filter(m -> m.state() == Mission.State.ON).count() >= DnConfig.get().missions.atOnce) return "Everybody who could show you the way is out with somebody else. Try again in a while.";
		Mission m = o.kind.make.get();
		m.war = war;
		m.w = war.world;
		m.kind = o.kind;
		m.side = o.side;
		m.foe = o.foe;
		m.from = o.from;
		m.to = o.to;
		m.place = o.place;
		m.target = o.place;
		m.r = war.world.getRandom();
		m.props = new Props(war, war.world.getRandom().nextLong());
		for (ServerPlayerEntity q : with) m.crew.add(q.getUuid());
		ON.add(m);
		for (ServerPlayerEntity q : with) {
			com.doctornowhere.survival.Scenes.text(q, o.kind.title, o.to != null ? "To " + o.to.name() : (int) Math.hypot(o.place.x - q.getX(), o.place.z - q.getZ()) + " blocks from here", 80, 0xD8C890);
			q.sendMessage(Text.literal("\"" + o.kind.brief + "\"").formatted(Formatting.GRAY, Formatting.ITALIC), false);
		}
		return null;
	}

	private static void quit(ServerPlayerEntity p) {
		Mission m = of(p);
		if (m == null) return;
		m.crew.remove(p.getUuid());
		Net.data(p, "mission", "{}");
		War.get().standing(p, m.side, -4);
		say(p, "You let it go. They will remember that for a day or two.");
		if (m.crew.isEmpty()) m.lose("Nobody was left.");
	}

	// ---------------------------------------------------------------- while it goes on

	/** What a leader has told his soldiers: follow, hold or attack. */
	static String order(ServerPlayerEntity p) {
		return ORDERS.getOrDefault(p.getUuid(), "follow");
	}

	public static void order(ServerPlayerEntity p, String o) {
		String a = o.trim();
		if (!List.of("follow", "hold", "attack").contains(a)) return;
		Mission m = of(p);
		if (m == null || m.hands.isEmpty()) {
			say(p, "There is nobody here to order around.");
			return;
		}
		ORDERS.put(p.getUuid(), a);
		p.sendMessage(Text.literal(a.equals("follow") ? "\"On me.\"" : a.equals("hold") ? "\"Stay there.\"" : "\"Go in front.\"").formatted(Formatting.GOLD), true);
		m.hands.stream().filter(Mission::up).findFirst().ifPresent(s -> s.say("join", 1.2F));
	}

	public static void second(War war) {
		Guard.run("squads", () -> Squads.second(war));
		Guard.run("land", () -> Estates.second(war));
		Guard.run("supply drops", () -> Drops.second(war));
		Guard.run("armories", () -> Armories.second(war));
		for (Mission m : List.copyOf(ON)) if (!Guard.run("the mission " + m.kind, m::tick)) {
			for (ServerPlayerEntity p : m.crew()) Net.data(p, "mission", "{}");
			m.drop();
			ON.remove(m);
		}
		ON.removeIf(Mission::gone);
		Guard.run("what missions leave behind", () -> Props.tidy(war, java.util.stream.Stream.concat(ON.stream().map(m -> m.props), Drops.props()).toList()));
	}

	public static void heard(Vec3d at, LivingEntity by, boolean silent) {
		for (Mission m : ON) m.heard(at, by, silent);
	}

	static void won(Mission m, String how) {
		DoctorNowhereMod.LOGGER.info("Mission {} done after {} s: {}", m.kind, m.age, how);
	}

	/** Something in the hand as well as the money, for about every second one. */
	static List<ItemStack> prize(Mission m, net.minecraft.util.math.random.Random r) {
		List<ItemStack> out = new ArrayList<>();
		if (r.nextInt(100) < 45) {
			GunItem.Kind[] k = {GunItem.Kind.RIFLE, GunItem.Kind.SMG, GunItem.Kind.SHOTGUN, GunItem.Kind.MACHINE_GUN, GunItem.Kind.SNIPER, GunItem.Kind.MARKSMAN};
			out.add(new ItemStack(ModItems.gun(k[r.nextInt(m.kind.pay > 110 ? 6 : 4)])));
		}
		if (m.kind.pay > 105 && r.nextInt(100) < 18) out.add(Armories.key());
		out.add(new ItemStack(r.nextBoolean() ? ModItems.ROUNDS : ModItems.SHELLS, 24 + r.nextInt(24)));
		out.add(new ItemStack(r.nextInt(3) == 0 ? ModItems.SMG_MAGAZINE : r.nextInt(3) == 0 ? ModItems.PISTOL_MAGAZINE : ModItems.RIFLE_MAGAZINE, 1 + r.nextInt(2)));
		if (r.nextInt(100) < 50) out.add(new ItemStack(ModItems.BANDAGE, 2 + r.nextInt(3)));
		if (r.nextInt(100) < 35) out.add(new ItemStack(m.kind.pay > 110 ? ModItems.CERAMIC_PLATE : ModItems.KEVLAR_FIBER, 2 + r.nextInt(3)));
		return out;
	}

	/** One of those who came along, or who is to be saved. */
	public static boolean friend(SoldierEntity s) {
		for (Mission m : ON) if (m.friends.contains(s) || m.hands.contains(s)) return true;
		return false;
	}

	/** Whether this soldier is somebody's mission. */
	public static boolean busy(SoldierEntity s) {
		for (Mission m : ON) if (m.foes.contains(s) || m.friends.contains(s) || m.hands.contains(s)) return true;
		return false;
	}

	/** Puts somebody right next to the start of a mission, to try it out. */
	public static String test(War war, ServerPlayerEntity p, String kind) {
		Kind k = null;
		for (Kind x : Kind.values()) if (x.name().equalsIgnoreCase(kind)) k = x;
		if (k == null) return "There is no such mission. " + String.join(", ", java.util.Arrays.stream(Kind.values()).map(x -> x.name().toLowerCase(java.util.Locale.ROOT)).toList());
		Mission had = of(p);
		if (had != null) had.lose("Something else came up.");
		Site s = war.map.nearest(p.getX(), p.getZ());
		Offer o = offer(war, s, k, new Random());
		if (o == null) return "There is no room for that around here.";
		return start(war, p, o);
	}

	static Vec3d beside(ServerPlayerEntity p, double angle, double distance) {
		return Mc.around(p, angle, distance);
	}
}
