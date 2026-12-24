package com.watcherbattles;

import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Cult;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Opening;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Everything round a battle that is not the battle: how it opens, whose side each player is on, how they get to the line, who
 * goes back for the wounded, and that it takes as long as such a thing takes.
 */
public final class Fight {
	public enum Side { DEFEND, ATTACK, OUT }

	public enum Stage { SIREN, FILM, ASKING, DEPLOYING, FIGHTING }

	private static final int WHISTLE = 600;
	/** Every battle that is going on, by town. */
	private static final Map<Integer, Fight> ALL = new HashMap<>();
	private static Fight latest;

	final BattleView b;
	final ServerWorld w;
	final WarMap.Site site;
	final Faction us, them;
	final Plan plan;
	final Rescue rescue = new Rescue(this);
	/** Whether players take sides in it at all. */
	private final boolean rules = BattlesMod.settings().introAndSides;
	private final Map<UUID, Side> sides = new HashMap<>();
	private final Map<UUID, Integer> asked = new HashMap<>();
	private final Map<UUID, Long> told = new HashMap<>();
	private final Set<UUID> provoked = new HashSet<>(), fallen = new HashSet<>();
	private final List<Convoy> convoys = new ArrayList<>();
	private Stage stage = Stage.SIREN;
	private int clock, since, nextRelief, nextDraft;
	private boolean last;
	/** Ticks that this one goes on for at the very least. No two are the same length. */
	private final int hold = least() + (int) (Math.random() * (most() - least()) * 0.45);
	/** How much of a garrison the town had to begin with. The dead of one battle do not count against the next relief. */
	private double strong;
	/** Those who are still on the road: attackers and defenders. Nobody counts them for a battle that is small enough to be there from the start. */
	private int bankA, bankD;
	private final boolean big;

	private Fight(BattleView b) {
		this.b = b;
		w = b.battles$world();
		site = b.battles$site();
		us = b.battles$defender();
		them = b.battles$attacker();
		plan = Plan.make(b, this);
		strong = b.battles$war().town(site).strength;
		big = site.size() != WarMap.Size.VILLAGE && BattlesMod.army() > BattlesMod.size();
		if (big) bankA = bankD = BattlesMod.army() - BattlesMod.size();
	}

	public static Fight begin(BattleView b) {
		Fight[] out = new Fight[1];
		Guard.run("a battle", () -> out[0] = new Fight(b));
		if (out[0] != null) ALL.put(b.battles$site().id(), latest = out[0]);
		return out[0];
	}

	static void forget() {
		ALL.clear();
		latest = null;
	}

	public static Fight latest() {
		return latest;
	}

	public static Fight at(int town) {
		return ALL.get(town);
	}

	/** Whether there is an army that would send somebody out for them. */
	public static boolean helped(ServerPlayerEntity p) {
		if (BattlesMod.settings().soldiersRevive) for (Fight f : ALL.values()) if (f.rules && f.side(p) != Side.OUT && p.getEntityWorld() == f.w && f.site.distance(p.getX(), p.getZ()) < f.site.size().radius + 80) return true; // they may have no health left at this moment
		return false;
	}

	// ---------------------------------------------------------------- how long

	public static int least() {
		return Math.max(1, Math.min(60, BattlesMod.settings().minutesAtLeast)) * 1200;
	}

	public static int most() {
		return Math.max(least() + 1200, Math.min(90, BattlesMod.settings().minutesAtMost) * 1200);
	}

	/** Whether it is too early for anybody to have won. */
	public boolean holds() {
		return (b.battles$age() < hold || waiting() && b.battles$age() < longest() - 2400) && !audience().isEmpty();
	}

	/** Whether both sides still have people who have not been in it. */
	private boolean waiting() {
		return big && bankA > 0 && bankD > 0;
	}

	/** A thousand people take longer than a hundred. */
	public int longest() {
		return big ? Math.min(108000, (int) (most() * (1 + (BattlesMod.army() - 100) / 300.0))) : most();
	}

	/** For the tests, and for whoever asks. */
	public int[] onTheRoad() {
		return new int[]{bankA, bankD};
	}

	/** Ticks between one tank and the next. */
	public int vehicleGap() {
		return Math.max(500, hold / 8);
	}

	// ---------------------------------------------------------------- who

	List<ServerPlayerEntity> audience() {
		return w.getPlayers(p -> !p.isSpectator() && p.isAlive() && site.distance(p.getX(), p.getZ()) < site.size().radius + 80 && !Opening.waiting(p) && !Cult.isIn(p));
	}

	void tell(ServerPlayerEntity p, String s, Formatting f) {
		p.sendMessage(Text.literal(s).formatted(f), false);
	}

	void tell(String s, Formatting f) {
		for (ServerPlayerEntity p : w.getPlayers(p -> site.distance(p.getX(), p.getZ()) < site.size().radius + 130)) tell(p, s, f);
	}

	/** Nobody has to say that they are for the town they are standing in. */
	public Side side(ServerPlayerEntity p) {
		return sides.getOrDefault(p.getUuid(), Side.DEFEND);
	}

	boolean ours(SoldierEntity s) {
		return s.site == site.id() && !s.attacker && s.faction() == us;
	}

	/** @return what The Watcher should think, or null to let it think for itself */
	public static Boolean hates(int town, boolean attacker, Faction f, boolean fights, ServerPlayerEntity p) {
		Fight g = ALL.get(town);
		if (g == null || !g.rules || p.isCreative() || p.isSpectator() || !p.isAlive() || Survival.untouchable(p)) return null;
		if (!attacker && f != g.us) return null;
		if (Survival.isDown(p)) return false; // they have others to shoot at
		return switch (g.side(p)) {
			case DEFEND -> attacker && fights;
			case ATTACK -> !attacker && fights;
			case OUT -> attacker && fights && g.provoked.contains(p.getUuid());
		};
	}

	/** Whether a player is not allowed to hurt this one: their own side, or the town they never said they were against. */
	public static boolean spared(int town, boolean attacker, Faction f, DamageSource source) {
		Fight g = ALL.get(town);
		if (g == null || !g.rules || !(source.getAttacker() instanceof ServerPlayerEntity p) || !attacker && f != g.us) return false;
		Side side = g.side(p);
		if (attacker && side == Side.OUT) g.provoked.add(p.getUuid());
		if (attacker ? side != Side.ATTACK : side == Side.ATTACK) return false;
		long now = g.w.getTime();
		if (now - g.told.getOrDefault(p.getUuid(), -100L) > 60) {
			g.told.put(p.getUuid(), now);
			p.sendMessage(Text.literal(side == Side.OUT ? "You said you would stay out of it." : "They are on your side.").formatted(Formatting.GRAY), true);
		}
		return true;
	}

	/** For who is holding the gate: a player counts for the side they picked. */
	public String colours(WarSave.Person person) {
		if (rules) for (ServerPlayerEntity p : w.getPlayers()) if (b.battles$war().person(p) == person) return side(p) == Side.ATTACK ? them.id : side(p) == Side.DEFEND ? us.id : person.faction;
		return person.faction;
	}

	// ---------------------------------------------------------------- before it starts

	/** @return whether the battle itself still has to wait */
	public boolean tick() {
		boolean[] wait = {false};
		clock++;
		since++;
		if (plan != null) plan.tick(stage == Stage.FIGHTING);
		if (!Guard.run("a battle", () -> wait[0] = stage != Stage.FIGHTING ? !opened() : !fighting())) stage = Stage.FIGHTING;
		return wait[0];
	}

	private void go(Stage next) {
		stage = next;
		since = 0;
	}

	/** @return whether the opening is over */
	private boolean opened() {
		List<ServerPlayerEntity> here = audience();
		if (clock % 20 == 0) for (ServerPlayerEntity p : here) Survival.safeFor(p, 60);
		switch (stage) {
			case SIREN -> {
				if (since < 40) return false;
				if (!rules || here.isEmpty()) {
					go(Stage.FIGHTING);
					return true;
				}
				for (ServerPlayerEntity p : here) intro(p);
				go(Stage.FILM);
			}
			case FILM -> {
				if (since < 214) return false;
				for (ServerPlayerEntity p : here) ask(p, 1);
				go(Stage.ASKING);
			}
			case ASKING -> {
				boolean all = true;
				for (ServerPlayerEntity p : here) all &= sides.containsKey(p.getUuid());
				if (!all && since < 20 * 25) return false;
				if (plan != null && plan.leads() && !plan.ready() && since < 20 * 35) return false; // still digging
				for (ServerPlayerEntity p : here) {
					if (!sides.containsKey(p.getUuid())) {
						sides.put(p.getUuid(), Side.DEFEND);
						p.closeHandledScreen(); // time is up
					}
					asked.put(p.getUuid(), 0);
					heal(p);
				}
				for (Side s : new Side[]{Side.DEFEND, Side.ATTACK}) {
					List<ServerPlayerEntity> l = new ArrayList<>(here);
					l.removeIf(p -> side(p) != s);
					if (!l.isEmpty()) convoys.add(new Convoy(this, s, l));
				}
				go(Stage.DEPLOYING);
			}
			case DEPLOYING -> {
				boolean moving = false;
				for (Convoy c : convoys) moving |= c.tick(since);
				if (moving) return false;
				convoys.clear();
				go(Stage.FIGHTING);
				return true;
			}
			default -> {
				return true;
			}
		}
		return false;
	}

	/** Over the roofs, and then low across what will be the field. */
	private void intro(ServerPlayerEntity p) {
		double a = plan != null ? plan.trench().from : b.battles$from(), r = site.size().radius, y = b.battles$war().map.height(w, site);
		double reach = Math.min(w.getServer().getPlayerManager().getViewDistance(), p.getViewDistance()) * 16 - 20;
		double dx = Math.cos(a), dz = Math.sin(a);
		Scenes.Film f = new Scenes.Film();
		f.at(0, site.x() - dx * r * 0.5, y + 24, site.z() - dz * r * 0.5, site.x() + dx * r, y + 4, site.z() + dz * r)
				.at(50, site.x() - dx * r * 0.1, y + 21, site.z() - dz * r * 0.1, site.x() + dx * (r + 20), y + 3, site.z() + dz * (r + 20))
				.at(98, site.x() + dx * r * 0.45, y + 19, site.z() + dz * r * 0.45, site.x() + dx * (r + 40), y + 2, site.z() + dz * (r + 40));
		boolean far = plan != null && plan.leads() && p.squaredDistanceTo(plan.trench().at(0, plan.home() + 8)) < reach * reach;
		if (plan != null && plan.leads()) {
			Trench t = plan.trench();
			double d = far ? plan.home() + 9 : -7, s = far ? 1 : -1, look = far ? 0 : plan.home();
			double[][] k = {{99, 16, 2.2}, {150, 6, 3.2}, {212, -5, 5}};
			for (double[] q : k) {
				Vec3d c = t.at(q[1], d + (q[0] - 99) * 0.02 * -s).add(0, q[2], 0), l = t.at(q[1] - 8, look).add(0, 1.5, 0);
				c = Trench.eye(w, c, l);
				f.at((int) q[0], c.x, c.y, c.z, l.x, l.y, l.z);
			}
		} else f.at(212, site.x() + dx * r * 0.8, y + 12, site.z() + dz * r * 0.8, site.x() + dx * (r + 60), y + 2, site.z() + dz * (r + 60));
		f.say(14, 92, site.name(), "Under attack").say(106, 206, War.title(them), "against " + War.title(us)).sound(2, "drone").sound(99, "blast_far").sound(150, "blast_far").play(p);
	}

	private void ask(ServerPlayerEntity p, int step) {
		asked.put(p.getUuid(), step);
		if (stage == Stage.FIGHTING) Survival.safeFor(p, 200); // while they are reading
		switch (step) {
			case 1 -> choice(p, War.title(them) + " are coming for " + site.name(), "Fight", "Stay out of it", "battle fight", "battle out");
			case 2 -> choice(p, "Whose side are you on?", "Defend the town", "Turn on them", "battle defend", "battle betray");
			case 3 -> choice(p, "They are still fighting for " + site.name(), "Go back in", "Stay out of it", "battle back", "battle out");
			default -> { }
		}
	}

	private static void choice(ServerPlayerEntity p, String text, String a, String b, String ca, String cb) {
		Net.data(p, "choice", "{\"text\":" + Talk.quote(text) + ",\"a\":" + Talk.quote(a) + ",\"b\":" + Talk.quote(b) + ",\"ca\":" + Talk.quote(ca) + ",\"cb\":" + Talk.quote(cb) + "}");
	}

	/** What a player answered. Only ever counts if they were asked just now. */
	static boolean answer(ServerPlayerEntity p, String what) {
		for (Fight f : ALL.values()) {
			int step = f.asked.getOrDefault(p.getUuid(), 0);
			if (step == 0) continue;
			switch (what) {
				case "fight" -> {
					if (step != 1) return false;
					f.ask(p, 2);
					return true;
				}
				case "out" -> {
					f.pick(p, Side.OUT, "Then keep your head down.");
					return true;
				}
				case "defend", "betray" -> {
					if (step != 2) return false;
					boolean turn = what.equals("betray");
					f.pick(p, turn ? Side.ATTACK : Side.DEFEND, turn ? "You are with " + War.title(f.them) + " now. The town will know." : "You are with " + War.title(f.us) + ". You cannot hurt them until this is over.");
					return true;
				}
				case "back" -> {
					if (step != 3) return false;
					f.asked.put(p.getUuid(), 0);
					f.fallen.remove(p.getUuid());
					f.heal(p);
					f.toLine(p, 0);
					return true;
				}
				default -> {
					return false;
				}
			}
		}
		return false;
	}

	private void pick(ServerPlayerEntity p, Side s, String said) {
		asked.put(p.getUuid(), 0);
		fallen.remove(p.getUuid());
		sides.put(p.getUuid(), s);
		tell(p, said, Formatting.GRAY);
		if (stage == Stage.FIGHTING && s != Side.OUT) heal(p); // they came late, but they came
	}

	/** As good as new, whatever was wrong with them. */
	void heal(ServerPlayerEntity p) {
		if (Survival.isDown(p)) Survival.up(p);
		Injuries.cure(p);
		p.getHungerManager().setFoodLevel(20);
		p.getHungerManager().setSaturationLevel(6F);
		p.extinguish();
		for (StatusEffectInstance e : List.copyOf(p.getStatusEffects())) if (e.getEffectType().value().getCategory() == StatusEffectCategory.HARMFUL) p.removeStatusEffect(e.getEffectType());
	}

	/** Puts somebody among their own people, looking the right way. */
	void toLine(ServerPlayerEntity p, int i) {
		p.stopRiding();
		boolean attack = side(p) == Side.ATTACK;
		double s = (i % 2 == 0 ? 1 : -1) * (2 + (i + 1) / 2 * 2.4);
		Vec3d at, to;
		if (plan != null && plan.leads()) {
			at = attack ? plan.trench().near(plan.trench().saved.gather, s, plan.home() + 3) : plan.lost() && plan.fallen() ? inTown() : plan.trench().near(plan.trench().saved.covers, s, -4);
			to = plan.trench().at(s, attack ? 0 : plan.home());
		} else {
			at = inTown();
			to = b.battles$points().get(0);
		}
		p.networkHandler.requestTeleport(at.x, at.y, at.z, (float) Math.toDegrees(Math.atan2(-(to.x - at.x), to.z - at.z)), 0);
		Survival.safeFor(p, 60);
	}

	private Vec3d inTown() {
		Vec3d hall = b.battles$points().get(b.battles$points().size() - 1);
		return Mc.standNear(w, hall.add(w.getRandom().nextInt(9) - 4, 0, w.getRandom().nextInt(9) - 4), 2F).orElse(hall);
	}

	// ---------------------------------------------------------------- while it goes on

	/** @return always true: the battle goes on */
	private boolean fighting() {
		int age = b.battles$age();
		if (clock % 10 == 0 && BattlesMod.settings().soldiersRevive) rescue.tick();
		if (clock % 20 != 0) return true;
		if (rules) for (ServerPlayerEntity p : audience()) {
			if (fallen.contains(p.getUuid()) || asked.containsKey(p.getUuid())) continue; // they have been asked
			if (site.distance(p.getX(), p.getZ()) < site.size().radius + 50) ask(p, 1);
		}
		if (rules && clock % 60 == 0) for (UUID u : fallen) if (w.getPlayerByUuid(u) instanceof ServerPlayerEntity p && p.isAlive() && !p.isSpectator() && asked.getOrDefault(u, 0) == 0 && !DreamWorld.isIn(p) && !Cult.isIn(p)) ask(p, 3);
		if (age > WHISTLE) numbers(age);
		return true;
	}

	/** Called when somebody who had a side has died and come back somewhere else. */
	static void died(ServerPlayerEntity p) {
		for (Fight f : ALL.values()) if (f.rules && f.stage == Stage.FIGHTING && (f.side(p) != Side.OUT) && f.sides.containsKey(p.getUuid())) f.fallen.add(p.getUuid());
	}

	/** Neither side runs out of people before the last push. After that they have what they have. */
	private void numbers(int age) {
		int size = b.battles$size(), attackers = 0, defenders = 0;
		for (LivingEntity e : War.combatants(w)) if (e instanceof SoldierEntity s && s.isAlive() && s.role().fights && s.site == site.id() && s.stance() != SoldierEntity.SURRENDER) {
			if (s.attacker) attackers++;
			else if (s.faction() == us && s.stance() != SoldierEntity.DOWN) defenders++;
		}
		WarSave.Town town = b.battles$war().town(site);
		town.strength = Math.max(town.strength, strong * 0.5);
		if (big ? age >= hold - 2400 && !waiting() || age > longest() - 3000 : age >= hold - 2400) { // two minutes from the end of the beginning
			if (!last) {
				last = true;
				int more = Math.max(0, (int) (size * 0.7) - b.battles$left()), in = (int) Math.max(2, Math.min(size, size * strong / 100) - defenders);
				if (big) { // only the ones there are
					more = Math.min(more, bankA);
					in = Math.min(in, bankD);
					bankA -= more;
					bankD -= in;
				}
				b.battles$draft(more);
				relief(in);
				tell("Both sides are sending in the last of their reserves. Whoever breaks now has lost.", Formatting.GOLD);
			}
			return;
		}
		if (age >= nextDraft && attackers + b.battles$left() < size * 0.9) {
			nextDraft = age + 300;
			int n = Math.max(4, size / 4);
			if (big) {
				n = Math.min(n, bankA);
				bankA -= n;
			}
			b.battles$draft(n);
		}
		double want = Math.max(4, size * strong / 100);
		if (age >= nextRelief && defenders < want * 0.65 || defenders < Math.max(2, want * 0.2)) {
			nextRelief = age + (big ? 320 : 700);
			int n = (int) Math.max(3, Math.min(want - defenders, Math.max(4, size / 4.0)));
			if (big) {
				n = Math.min(n, bankD);
				bankD -= n;
			}
			relief(n);
		}
	}

	/** In by the gate on the quiet side of town. */
	private void relief(int n) {
		double a = b.battles$from() + Math.PI, r = site.size().radius - 9;
		Vec3d at = new Vec3d(site.x() + Math.cos(a) * r, b.battles$war().map.height(w, site), site.z() + Math.sin(a) * r);
		List<Role> roster = SoldierEntity.WarRoster.valueOf(site.size().name()).roles;
		int came = 0;
		for (int i = 0; i < n; i++) {
			var in = Mc.standNear(w, at.add(w.getRandom().nextInt(11) - 5, 0, w.getRandom().nextInt(11) - 5), 2F);
			if (in.isEmpty()) continue;
			SoldierEntity s = SoldierEntity.spawn(w, in.get(), us, roster.get((i + clock) % roster.size()), site.id());
			if (s == null) continue;
			b.battles$war().garrisonAdd(site, s);
			s.orders = b.battles$points().get(i % b.battles$points().size());
			if (plan != null && plan.leads()) plan.join(s);
			came++;
		}
		if (came > 0) tell(came + " more of " + War.title(us) + " have come in by the far gate.", Formatting.GREEN);
	}

	public void end(boolean won) {
		ALL.remove(site.id());
		Guard.run("a battle", () -> {
			for (Convoy c : convoys) c.drop();
			convoys.clear();
			rescue.clear();
			for (UUID u : asked.keySet()) if (asked.get(u) > 0 && w.getPlayerByUuid(u) instanceof ServerPlayerEntity p) p.closeHandledScreen();
			if (plan != null) plan.end(won);
		});
	}

	public Plan plan() {
		return plan;
	}

	/** Ticks since the first shell. */
	public int age() {
		return b.battles$age();
	}

	/** How many were on the ground and got up again. */
	public int saved() {
		return rescue.saved;
	}

	public Stage stage() {
		return stage;
	}

	public String describe() {
		int[] n = new int[2];
		for (LivingEntity e : War.combatants(w)) if (e instanceof SoldierEntity s && s.isAlive() && s.role().fights && s.site == site.id() && s.stance() != SoldierEntity.DOWN) n[s.attacker ? 0 : 1]++;
		return site.name() + ", " + stage + ", " + b.battles$age() / 1200 + " min " + b.battles$age() / 20 % 60 + " s, " + n[0] + " (and " + (b.battles$left() + bankA) + " to come) against " + n[1] + (big ? " (and " + bankD + " to come)" : "") + ", " + rescue.saved + " got back up, " + (plan == null ? "no trenches here" : plan.describe());
	}
}
