package com.watcherrelations;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.TownPlan;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A town turning on whoever holds it: people gather in the square, some of the garrison change sides, and then it is fought
 * out from street to street. Where nobody is near enough to see, it is settled at once.
 */
public final class Rebellion {
	/** Ticks of shouting in the square before the first shot, and how long it may go on after that. */
	static final int GATHER = 20 * 20, LONGEST = 20 * 60 * 12;
	private static final Map<Integer, Rebellion> ALL = new HashMap<>();

	public enum End { WON, LOST, OFF }

	/** How many of them there are, and how well it goes when nobody is watching. */
	public enum Strength {
		SMALL("Small", 0.55, -0.2), NORMAL("Normal", 1, 0), STRONG("Strong", 1.6, 0.18), HUGE("Huge", 2.5, 0.35);

		public final String title;
		final double people, luck;

		Strength(String title, double people, double luck) {
			this.title = title;
			this.people = people;
			this.luck = luck;
		}

		Strength less() {
			return values()[Math.max(0, ordinal() - 1)];
		}
	}

	/** @param spreads whether the neighbours hear of it @param round how many towns away from the first one */
	public record Plan(Strength strength, boolean spreads, int round) {
		public static final Plan USUAL = new Plan(Strength.NORMAL, false, 0);
	}

	/** Word on its way to the next town. */
	private record Next(int town, Faction rebels, Plan plan, long at) {}

	private static final List<Next> NEXT = new ArrayList<>();
	private static final int FARTHEST = 3, MOST = 6;
	private static int spread;

	private final War war;
	private final ServerWorld w;
	public final WarMap.Site site;
	public final Faction owner, rebels;
	private final Vec3d square;
	public final Plan plan;
	/** Who has said which side they are on: true for the rebels. */
	private final Map<UUID, Boolean> chosen = new HashMap<>();
	private final Set<UUID> asked = new HashSet<>();
	private final List<SoldierEntity> people = new ArrayList<>();
	private final Set<UUID> forRebels = new HashSet<>(), forTown = new HashSet<>();
	/** Rebels and guards who have not been seen yet: still in the houses, and still in the barracks. */
	private int toCome, inBarracks;
	private int age, started, loyalAtFirst, winning, alone;
	private boolean over;

	private Rebellion(War war, WarMap.Site site, Faction rebels, Plan plan) {
		this.plan = plan;
		this.war = war;
		this.site = site;
		this.rebels = rebels;
		w = war.world;
		owner = war.owner(site);
		square = new Vec3d(site.x() + 0.5, war.map.height(w, site), site.z() + 8.5);
	}

	// ---------------------------------------------------------------- from outside

	static void register() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((e, source, amount) -> {
			if (e instanceof SoldierEntity s && source.getAttacker() instanceof ServerPlayerEntity p) for (Rebellion r : ALL.values()) {
				boolean rebel = r.people.contains(s);
				if (!rebel && !r.loyal(s)) continue;
				(rebel ? r.forTown : r.forRebels).add(p.getUuid());
				Boolean with = r.chosen.get(p.getUuid());
				if (with != null && with == rebel) { // one of their own
					r.chosen.put(p.getUuid(), !rebel);
					p.sendMessage(Text.literal(rebel ? "The rebels saw that. You are not one of them any more." : "The guards saw that. You are not one of them any more.").formatted(Formatting.DARK_RED), false);
				}
			}
			return true;
		});
	}

	public static Rebellion at(int town) {
		return ALL.get(town);
	}

	/** Whether the town's own soldiers have stopped being replaced: they are fighting for their lives. */
	public static boolean raging(int town) {
		Rebellion r = ALL.get(town);
		return r != null && r.age >= GATHER;
	}

	/** The one somebody is standing in, or beside. */
	static Rebellion around(ServerPlayerEntity p) {
		for (Rebellion r : ALL.values()) if (r.near(100).contains(p)) return r;
		return null;
	}

	/** @return whether this soldier shoots at somebody who has taken a side here, or null when it has nothing to do with that */
	public static Boolean shoots(SoldierEntity s, ServerPlayerEntity p) {
		if (ALL.isEmpty() || !s.role().fights) return null;
		for (Rebellion r : ALL.values()) {
			Boolean with = r.age < GATHER ? null : r.chosen.get(p.getUuid());
			if (with == null) continue;
			if (r.people.contains(s)) return !with;
			if (r.loyal(s)) return with;
		}
		return null;
	}

	/** @param rebels null for neither @return what to tell them */
	String choose(ServerPlayerEntity p, Boolean rebels) {
		if (rebels == null) {
			chosen.remove(p.getUuid());
			return "This is not your fight. Stay out of the street.";
		}
		if (chosen.containsKey(p.getUuid()) && age >= GATHER && chosen.get(p.getUuid()) != rebels) return "It is too late to change sides. They have all seen you.";
		chosen.put(p.getUuid(), rebels);
		return rebels ? "You are with the rebels in " + site.name() + ". The guards will shoot at you." : "You are with " + War.title(owner) + " in " + site.name() + ". The rebels will shoot at you.";
	}

	public Boolean side(UUID p) {
		return chosen.get(p);
	}

	/** Everybody near is asked once. */
	private void ask() {
		for (ServerPlayerEntity p : near(100)) if (!p.isSpectator() && asked.add(p.getUuid())) p.sendMessage(Text.literal("Which side are you on? ").formatted(Formatting.GOLD)
				.append(RebellionCommand.button("The rebels", 0xFF5555, "/uprising rebels", "Fight for " + War.title(rebels) + ". The guards will shoot at you."))
				.append(RebellionCommand.button("The town", 0x55AAFF, "/uprising town", "Fight for " + War.title(owner) + ". The rebels will shoot at you."))
				.append(RebellionCommand.button("Neither", 0xAAAAAA, "/uprising out", "Stay out of it")), false);
	}

	/** @return how many towns are still going to hear of one */
	public static int waiting() {
		return NEXT.size();
	}

	static List<Rebellion> all() {
		return List.copyOf(ALL.values());
	}

	/** @return how many towns were still going to hear of it */
	static int calm() {
		int n = NEXT.size();
		NEXT.clear();
		return n;
	}

	/** The neighbours under the same flag, once these have won. */
	private void spread() {
		if (!plan.spreads || plan.round >= FARTHEST) return;
		if (plan.round == 0) spread = 0;
		List<WarMap.Site> l = new ArrayList<>(war.map.neighbors(site));
		java.util.Collections.shuffle(l, new java.util.Random(w.getRandom().nextLong()));
		int n = 0;
		for (WarMap.Site t : l) {
			if (n >= 2 || spread >= MOST) break;
			if (war.owner(t) != owner || war.town(t).overrun || ALL.containsKey(t.id()) || NEXT.stream().anyMatch(x -> x.town == t.id()) || n > 0 && w.getRandom().nextInt(10) < 4) continue;
			NEXT.add(new Next(t.id(), rebels, new Plan(plan.strength.less(), true, plan.round + 1), w.getTime() + 20L * (45 + w.getRandom().nextInt(75))));
			n++;
			spread++;
		}
		if (n > 0) war.news("People in " + (n == 1 ? "a town" : n + " towns") + " near " + site.name() + " have heard what happened there.");
	}

	private static void travel() {
		War war = War.get();
		for (Next n : List.copyOf(NEXT)) {
			if (war.world.getTime() < n.at) continue;
			NEXT.remove(n);
			WarMap.Site s = war.map.byId(n.town);
			if (s == null || obstacle(war, s, n.rebels) != null) continue;
			for (ServerPlayerEntity p : war.world.getPlayers()) p.sendMessage(Text.literal("It has reached " + s.name() + ". They are rising there, too.").formatted(Formatting.GOLD), false);
			start(war, s, n.rebels, n.plan);
		}
	}

	static void clear() {
		NEXT.clear();
		ALL.clear();
	}

	/** Somebody has to give them guns: a neighbour with a grudge, or else the camps. */
	static Faction backer(War war, WarMap.Site s) {
		Faction o = war.owner(s);
		for (WarMap.Site n : war.map.neighbors(s)) {
			Faction f = war.owner(n);
			if (f != o && !f.hostileToStrangers() && !war.town(n).overrun) return f;
		}
		return o != Faction.FREE_CAMPS ? Faction.FREE_CAMPS : Faction.PALE_ROAD;
	}

	/** @return what is in the way, or null */
	static String obstacle(War war, WarMap.Site s, Faction by) {
		if (war.town(s).overrun) return "Nobody is left in " + s.name() + " to rebel. The monsters have it.";
		if (ALL.containsKey(s.id())) return "They are already rebelling in " + s.name() + ".";
		if (war.battles.containsKey(s.id())) return s.name() + " is already being fought over. Wait for the battle to end.";
		if (war.truce()) return "It is a truce night. Nobody on any side will fight until morning.";
		if (by == war.owner(s)) return War.title(by) + " already have " + s.name() + ". They cannot rebel against themselves.";
		return null;
	}

	/** @return whether it can be watched; if not, it is already over */
	static boolean start(War war, WarMap.Site s, Faction by, Plan plan) {
		Rebellion r = new Rebellion(war, s, by, plan);
		if (r.near(80).isEmpty()) {
			r.unseen();
			return false;
		}
		ALL.put(s.id(), r);
		r.gather();
		return true;
	}

	/** Nobody there to see it: a well supplied garrison in a big town is hard to throw out. */
	private void unseen() {
		double chance = Math.max(0.2, Math.min(0.85, 0.85 - war.town(site).strength / 250 - site.size().ordinal() * 0.08));
		boolean won = w.getRandom().nextDouble() < Math.max(0.05, Math.min(0.97, chance + plan.strength.luck));
		settle(won ? End.WON : End.LOST);
		if (won) spread();
	}

	static void tick() {
		if (War.get() == null) return;
		if (!NEXT.isEmpty()) Guard.run("the next rebellion", Rebellion::travel);
		if (ALL.isEmpty()) return;
		for (Rebellion r : List.copyOf(ALL.values())) if (!Guard.run("a rebellion", r::step)) r.finish(End.OFF);
	}

	// ---------------------------------------------------------------- who

	private List<ServerPlayerEntity> near(double beyond) {
		return w.getPlayers(p -> site.distance(p.getX(), p.getZ()) < site.size().radius + beyond);
	}

	private boolean loyal(SoldierEntity s) {
		return s.site == site.id() && !s.attacker && s.faction() == owner && s.role().fights;
	}

	private static boolean fit(SoldierEntity s) {
		return s.isAlive() && !s.isRemoved() && s.stance() != SoldierEntity.DOWN && s.stance() != SoldierEntity.SURRENDER;
	}

	private List<SoldierEntity> townspeople(java.util.function.Predicate<SoldierEntity> who) {
		int r = site.size().radius + 60;
		return w.getEntitiesByClass(SoldierEntity.class, new Box(site.x() - r, -64, site.z() - r, site.x() + r, 320, site.z() + r), s -> s.isAlive() && s.site == site.id() && who.test(s));
	}

	private void tell(String s, Formatting f) {
		for (ServerPlayerEntity p : near(100)) p.sendMessage(Text.literal(s).formatted(f), false);
	}

	private void sound(String id, float volume, float pitch) {
		for (ServerPlayerEntity p : near(100)) Net.sound(p, id, square.add(0, 6, 0), volume, pitch);
	}

	// ---------------------------------------------------------------- how it goes

	/** They put down what they are doing and walk to the square. */
	private void gather() {
		tell("Something is wrong in " + site.name() + ". People are coming out into the square, and they are not talking to the guards.", Formatting.GOLD);
		for (SoldierEntity s : townspeople(x -> x.role() == Role.CIVILIAN)) {
			s.stance(SoldierEntity.NORMAL);
			s.orders = square.add(w.getRandom().nextInt(11) - 5, 0, w.getRandom().nextInt(9) - 4);
		}
		ask();
	}

	private void step() {
		if (over) return;
		age++;
		if (age % 20 == 0) {
			ask(); // and whoever has only just come
			((Quiet) (Object) war).watcherRelations$noBattle(site.id()); // nobody else picks tonight to attack
			if (war.battles.containsKey(site.id()) || war.town(site).overrun || war.owner(site) != owner) { // something else has happened to it
				finish(End.OFF);
				return;
			}
		}
		if (age < GATHER) {
			if (age % 90 == 45) for (SoldierEntity s : townspeople(x -> x.role() == Role.CIVILIAN)) {
				s.say("angry", 1.8F);
				break;
			}
			if (age == GATHER - 100) {
				sound("bells", 5F, 1.15F);
				tell("Somebody has got hold of the bell.", Formatting.GOLD);
			}
			return;
		}
		if (age == GATHER) outbreak();
		if (age % 20 == 0) second();
	}

	private SoldierEntity arm(Vec3d at, Role role, float yaw) {
		SoldierEntity s = SoldierEntity.spawn(w, at, rebels, role, -1); // not one of the garrison's any more
		if (s == null) return null;
		s.setYaw(yaw);
		people.add(s);
		started++;
		return s;
	}

	/** Most of them have held a gun before. It has been that sort of war. */
	private Role role() {
		int k = w.getRandom().nextInt(10);
		return k == 0 ? Role.MEDIC : k < 4 ? Role.MILITIA : Role.REGULAR;
	}

	/** The first ones already have the guns under their coats. */
	private void outbreak() {
		List<SoldierEntity> guards = townspeople(this::loyal), folk = townspeople(x -> x.role() == Role.CIVILIAN);
		int pool = Math.max(6, (int) Math.round(guards.size() * 2.4 * plan.strength.people)), first = Math.max(4, (int) Math.round(guards.size() * 0.9 * Math.sqrt(plan.strength.people)));
		java.util.Collections.shuffle(folk, new java.util.Random(w.getRandom().nextLong()));
		for (SoldierEntity s : folk) {
			if (started >= first || w.getRandom().nextInt(10) < 3) continue; // some of them only want to go home
			SoldierEntity r = arm(Mc.pos(s), role(), s.getYaw());
			if (r == null) continue;
			if (started % 6 == 1) r.say("angry", 2F);
			s.discard();
		}
		int turned = 0;
		for (SoldierEntity s : guards) if (started < first && s.role() != Role.OFFICER && s.role() != Role.SNIPER && s.getVehicle() == null && w.getRandom().nextInt(4) == 0) {
			if (arm(Mc.pos(s), s.role(), s.getYaw()) == null) continue;
			s.discard();
			turned++;
		}
		toCome = Math.max(0, pool - started);
		for (int i = 0; i < 6 && started < first && toCome > 0; i++) houses(Math.min(toCome, Math.min(3, first - started))); // not enough of them were in the square
		loyalAtFirst = Math.max(1, guards.size() - turned);
		inBarracks = (int) Math.round(guards.size() * 0.8);
		for (ServerPlayerEntity p : near(100)) Scenes.text(p, "Rebellion", site.name() + " has risen against " + War.title(owner), 130, 0xC0392B);
		sound("bells", 6F, 0.9F);
		tell(War.title(rebels) + " have been handing out guns." + (turned == 0 ? "" : turned == 1 ? " One of the guards has changed sides." : " " + turned + " of the guards have changed sides."), Formatting.RED);
	}

	/** Some of them come out of one of the houses. */
	private void houses(int n) {
		List<TownPlan.Lot> homes = TownPlan.of(site).all(TownPlan.Kind.HOUSE, TownPlan.Kind.TALL, TownPlan.Kind.INN, TownPlan.Kind.WORKSHOP);
		TownPlan.Lot l = homes.isEmpty() ? null : homes.get(w.getRandom().nextInt(homes.size()));
		Vec3d at = l == null ? square : new Vec3d(l.cx() + 0.5, square.y, l.cz() + 0.5);
		for (int i = n; i > 0; i--) {
			toCome--;
			Mc.standNear(w, at.add(w.getRandom().nextInt(5) - 2, 0, w.getRandom().nextInt(5) - 2), 2F).ifPresent(v -> arm(v, role(), 0));
		}
	}

	private void second() {
		people.removeIf(s -> !s.isAlive() || s.isRemoved());
		List<SoldierEntity> loyal = townspeople(s -> loyal(s) && fit(s)), up = new ArrayList<>(people);
		up.removeIf(s -> !fit(s));
		// more of them out of the houses
		if (toCome > 0 && age % 160 == 0 && up.size() < Math.min(60, Math.max(6, loyal.size() * 1.25) * Math.sqrt(plan.strength.people))) {
			houses(Math.min(toCome, 3 + 2 * plan.strength.ordinal()));
		}
		// and the other half of the garrison out of bed
		if (inBarracks > 0 && age % 160 == 80 && loyal.size() < loyalAtFirst) {
			TownPlan.Lot l = TownPlan.of(site).first(TownPlan.Kind.BARRACKS);
			Vec3d at = l == null ? square : new Vec3d(l.cx() + 0.5, square.y, l.cz() + 0.5);
			List<Role> roster = SoldierEntity.WarRoster.valueOf(site.size().name()).roles;
			for (int i = Math.min(inBarracks, 4); i > 0; i--) {
				inBarracks--;
				int k = inBarracks;
				Mc.standNear(w, at.add(w.getRandom().nextInt(7) - 3, 0, w.getRandom().nextInt(7) - 3), 2F).ifPresent(v -> {
					SoldierEntity s = SoldierEntity.spawn(w, v, owner, roster.get(k % roster.size()), site.id());
					if (s != null) war.garrisonAdd(site, s);
				});
			}
		}
		// nobody stands about while the other side is still in the next street
		if (age % 80 == 0 && !loyal.isEmpty() && !up.isEmpty()) {
			for (SoldierEntity s : up) if (s.getTarget() == null && s.orders == null) s.orders = Mc.pos(loyal.get(w.getRandom().nextInt(loyal.size())));
			for (SoldierEntity s : loyal) if (s.getTarget() == null && s.orders == null && w.getRandom().nextInt(2) == 0) s.orders = Mc.pos(up.get(w.getRandom().nextInt(up.size())));
		}
		if (age % 200 == 0 && !up.isEmpty()) up.get(w.getRandom().nextInt(up.size())).say("fight", 1.8F);
		for (int i = 0; i < 3; i++) { // barricades burning, without setting light to the town
			double a = site.seed() % 7 + i * 2.1, r = site.size().radius * 0.45;
			int x = (int) (site.x() + Math.cos(a) * r), z = (int) (site.z() + Math.sin(a) * r);
			if (w.isChunkLoaded(x >> 4, z >> 4)) w.spawnParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, false, x, w.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z) + 0.3, z, 2, 0.6, 0.2, 0.6, 0.012);
		}
		int left = up.size() + toCome, guards = loyal.size() + inBarracks;
		if (age % 60 == 0) for (ServerPlayerEntity p : near(100)) p.sendMessage(Text.literal("Rebels: " + left + "   " + War.title(owner) + ": " + guards).formatted(Formatting.GOLD), true);
		alone = near(100).isEmpty() ? alone + 1 : 0;
		boolean won = guards <= loyalAtFirst * 0.15 && left > guards, lost = left <= Math.max(1, loyalAtFirst * 0.15) && guards >= left;
		winning = won || lost ? winning + 1 : 0;
		if (winning >= 4) finish(won ? End.WON : End.LOST);
		else if (alone > 20 || age > GATHER + LONGEST) finish(left > guards ? End.WON : End.LOST);
	}

	// ---------------------------------------------------------------- how it ends

	/** What the map and everybody's opinion make of it. */
	private void settle(End how) {
		if (how == End.OFF) return;
		boolean won = how == End.WON;
		if (won) { // from the inside it only takes one
			WarSave.Town t = war.town(site);
			t.streakBy = rebels.ordinal();
			t.streak = Math.max(0, site.size().winsNeeded - 1);
		}
		war.resolve(site, rebels, won, false);
		war.news(won ? "The people of " + site.name() + " threw out " + War.title(owner) + "." : "There was a rebellion in " + site.name() + ". " + War.title(owner) + " put it down.");
		war.write();
	}

	public void finish(End how) {
		if (over) return;
		over = true;
		ALL.remove(site.id());
		settle(how);
		if (how == End.WON) spread();
		List<ServerPlayerEntity> seen = near(100);
		if (how == End.WON) {
			for (ServerPlayerEntity p : seen) {
				Net.sound(p, "battle_won", p.getEyePos(), 1F, 1F);
				Scenes.fallen(p, site, rebels, war.map.height(w, site));
			}
			tell(site.name() + " has thrown out " + War.title(owner) + ". It belongs to " + War.title(rebels) + " now.", Formatting.GREEN);
		} else if (how == End.LOST) {
			for (ServerPlayerEntity p : seen) Net.sound(p, "battle_lost", p.getEyePos(), 1F, 1F);
			tell("The rebellion in " + site.name() + " is over. " + War.title(owner) + " still have the town.", Formatting.RED);
		} else tell("The people of " + site.name() + " are going home.", Formatting.GRAY);
		if (how != End.OFF) for (ServerPlayerEntity p : seen) {
			Boolean with = chosen.get(p.getUuid());
			boolean won = how == End.WON, helped = (won ? forRebels : forTown).contains(p.getUuid());
			Faction f = won ? rebels : owner, g = won ? owner : rebels;
			if (with != null && with != won) { // on the wrong side of it
				war.standing(p, f, -20);
				war.outrage(p, f, 180);
				p.sendMessage(Text.literal("You were on the wrong side. " + War.title(f) + " know your face.").formatted(Formatting.RED), false);
				continue;
			}
			if (!helped && with == null) continue;
			war.standing(p, f, with == null ? 15 : helped ? 25 : 8);
			if (with != null && helped) {
				com.doctornowhere.survival.Life.reward(p, 10 + 8 * plan.strength.ordinal());
				war.standing(p, g, -10);
			}
			p.sendMessage(Text.literal(War.title(f) + " will remember that you were there.").formatted(Formatting.GRAY), false);
		}
		int cheers = 0;
		for (SoldierEntity s : people) if (s.isAlive()) {
			s.setTarget(null);
			if (how == End.WON) {
				s.orders = square.add(w.getRandom().nextInt(13) - 6, 0, w.getRandom().nextInt(11) - 5);
				if (cheers < 4 && fit(s)) Roads.later(40 + 70 * cheers++, () -> {
					if (s.isAlive()) s.say("win", 1.8F);
				});
				Roads.later(20 * 50 + w.getRandom().nextInt(20 * 30), s::discard); // back to their houses, while the new garrison takes over
			} else {
				double a = w.getRandom().nextDouble() * Math.PI * 2, d = site.size().radius + 70;
				s.orders = new Vec3d(site.x() + Math.cos(a) * d, s.getY(), site.z() + Math.sin(a) * d);
				Roads.later(20 * 35 + w.getRandom().nextInt(200), s::discard);
			}
		}
	}

	/** Rebels standing and still to come, and the garrison the same way. */
	public int[] count() {
		int n = 0;
		for (SoldierEntity s : people) if (fit(s)) n++;
		return new int[]{n, toCome, townspeople(s -> loyal(s) && fit(s)).size(), inBarracks};
	}

	public String describe() {
		int[] n = count();
		return site.name() + ": " + (age < GATHER ? "they are gathering in the square" : n[0] + n[1] + " rebels against " + (n[2] + n[3]) + " of " + War.title(owner)) + ", backed by " + War.title(rebels) + (plan.strength == Strength.NORMAL ? "" : ", " + plan.strength.title.toLowerCase(java.util.Locale.ROOT)) + (plan.spreads ? ", and it can spread" : "") + ".";
	}
}
