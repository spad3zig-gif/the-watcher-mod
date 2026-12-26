package com.doctornowhere.war;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.ShellEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One battle for one town, fought by real soldiers while somebody watches: shelling, the assault, the streets, then a last
 * stand at the government hall. Holding ground wins it, not kills.
 */
public final class Battle {
	private static final int SHELLING = 20 * 30, LIMIT = 20 * 60 * 10;

	private final War war;
	private final ServerWorld w;
	public final Site site;
	public final Faction attacker, defender;
	private final Set<UUID> mine = new HashSet<>();
	private final List<Vec3d> points = new ArrayList<>();
	private final List<String> names = new ArrayList<>();
	private final double[] held;
	private final Set<UUID> helpedAttack = new HashSet<>(), helpedDefend = new HashSet<>();
	private final double from;
	/** Whether there is a way in by land. */
	private final boolean landed;
	private int rolled, age, left, total, vehicles, joined, quiet;
	private boolean over, dug;
	private float weak;

	Battle(War war, Site site, Faction attacker) {
		this.war = war;
		this.w = war.world;
		this.site = site;
		this.attacker = attacker;
		this.defender = war.owner(site);
		int army = DnConfig.get().war.armySize;
		total = left = switch (site.size()) {
			case VILLAGE -> Math.max(5, army / 2);
			case CITY -> army;
			case BIG -> (int) (army * 1.35);
		};
		vehicles = site.size() == Size.VILLAGE ? 0 : army <= 8 ? 1 : army <= 20 ? 2 : 4;
		if (war.town(site).sabotaged) total = left = (int) (total * 0.8);
		weak = com.doctornowhere.survival.Deeds.weaken(war, site);
		Site near = null;
		for (Site o : war.map.neighbors(site)) if (war.owner(o) == attacker) near = o;
		double want = near == null ? w.getRandom().nextDouble() * Math.PI * 2 : Math.atan2(near.z() - site.z(), near.x() - site.x()), dry = Double.NaN;
		for (int i = 0; i < 24 && Double.isNaN(dry); i++) { // the nearest side of town a truck could come up to
			double a = want + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 12;
			if (open(war, site, a)) dry = a;
		}
		landed = !Double.isNaN(dry);
		from = landed ? dry : want;
		int y = war.map.height(w, site);
		int r = site.size().radius;
		TownPlan plan = TownPlan.of(site);
		if (site.size() != Size.VILLAGE) {
			points.add(new Vec3d(site.x() + Math.cos(from) * (r - 9), y, site.z() + Math.sin(from) * (r - 9)));
			names.add("Gate");
			TownPlan.Lot radio = plan.first(TownPlan.Kind.RADIO);
			if (radio != null) {
				points.add(new Vec3d(radio.cx() + 8.5, y, radio.cz()));
				names.add("Radio tower");
			}
		}
		points.add(new Vec3d(site.x() + 0.5, y, site.z() + 8.5));
		names.add(site.size() == Size.VILLAGE ? "Square" : "Government hall");
		held = new double[points.size()];
		if (war.town(site).gate && held.length > 1) { // somebody left it open for them
			held[0] = 1;
			war.town(site).gate = false;
		}
		war.town(site).fought = war.day();
		siren();
	}

	private static boolean open(War war, Site site, double a) {
		int y = war.map.height(war.world, site);
		for (int d = site.size().radius + 12; d < site.size().radius + 48; d += 7) {
			int s = war.map.surface(war.world, (int) (site.x() + Math.cos(a) * d), (int) (site.z() + Math.sin(a) * d));
			if (s < 64 || Math.abs(s - y) > 16) return false;
		}
		return true;
	}

	private List<ServerPlayerEntity> audience() {
		return w.getPlayers(p -> site.distance(p.getX(), p.getZ()) < site.size().radius + 80);
	}

	private void siren() {
		Vec3d at = new Vec3d(site.x(), war.map.height(w, site) + 14, site.z());
		String s = attacker == Faction.FORSAKEN ? "forsaken_horn" : "air_raid";
		for (ServerPlayerEntity p : audience()) {
			Net.sound(p, s, at, 14F, 1F);
			p.sendMessage(Text.literal(War.title(attacker) + " are attacking " + site.name() + ".").formatted(Formatting.RED), false);
			p.sendMessage(Text.literal("Fight, leave, or get into a cellar.").formatted(Formatting.GRAY), false);
		}
	}

	/** The army this is the front of, if there is one. */
	public com.doctornowhere.campaign.Engagement campaign;
	private int alone, behindA, behindB, heads = 1;

	/** An army that comes to a town nobody was in yet: its soldiers may still take their places. */
	boolean early() {
		return campaign != null && age < SHELLING;
	}

	/** How many of the army stand behind each one of them here. */
	public double weight(boolean attackers) {
		return attackers ? behindA / (double) Math.max(1, total) : behindB / (double) heads;
	}

	/** Picks up a siege where the numbers have left it. */
	void take(com.doctornowhere.campaign.Engagement e) {
		campaign = e;
		com.doctornowhere.campaign.Campaign c = com.doctornowhere.campaign.Campaign.get();
		if (c == null) return;
		behindA = e.count(c, true);
		behindB = e.count(c, false);
		heads = Math.max(1, war.soldiersFor(site));
		int wheels = e.vehicles(c, true);
		if (wheels > 0) vehicles = Math.max(vehicles, Math.min(6, (wheels + 1) / 2)); // they brought them along
		total = left = Math.max(4, (int) Math.round(total * Math.max(0.6, Math.min(1.8, behindA / (double) Math.max(1, behindB))))); // as many more, or as many fewer, as there really are
		works = e.wall > 0 && landed ? Siegeworks.of(war, site, from, e.wall) : null;
		if (works != null) works.shut();
		if (e.steps > 12) age = SHELLING - 300; // it has been going on for a while; time enough for people to be where they were
		for (int i = 0; i < held.length; i++) if (e.ground > (i + 1.0) / (held.length + 0.6)) held[i] = 1;
	}

	/** Nobody is here any more. The people go back to being numbers, and it goes on without anybody looking. */
	private void suspend() {
		over = true;
		war.battles.remove(site.id());
		for (UUID u : mine) if (w.getEntity(u) instanceof SoldierEntity s) s.discard();
		for (VehicleEntity v : w.getEntitiesByClass(VehicleEntity.class, new net.minecraft.util.math.Box(site.x() - 200, -64, site.z() - 200, site.x() + 200, 400, site.z() + 200), v -> v.site == site.id() && v.kind() != VehicleEntity.Kind.PARKED)) v.discard();
		if (works != null) {
			works.down();
			campaign.wall = works.stands();
		}
		double how = 0;
		for (double d : held) how += d / (held.length + 0.6);
		com.doctornowhere.campaign.Campaign c = com.doctornowhere.campaign.Campaign.get();
		if (c != null) c.suspended(campaign, how);
	}

	void joined(SoldierEntity s) {
		mine.add(s.getUuid());
		total++;
	}

	void died(SoldierEntity s) {
		if (mine.remove(s.getUuid())) return;
		quiet = 0;
	}

	/** Ground on their side of town that is loaded and dry. */
	private Vec3d edge(double extra) {
		Random r = w.getRandom();
		for (int i = 0; i < 20; i++) {
			double a = from + (r.nextDouble() - 0.5) * 0.9, d = site.size().radius + (landed && i < 14 ? extra + r.nextInt(14) : 2 + r.nextInt(3)); // or straight off the boats
			int x = (int) (site.x() + Math.cos(a) * d), z = (int) (site.z() + Math.sin(a) * d);
			if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
			int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (!w.getFluidState(new net.minecraft.util.math.BlockPos(x, y - 1, z)).isEmpty()) continue;
			return new Vec3d(x + 0.5, y, z + 0.5);
		}
		return null;
	}

	private final List<Vec3d> burning = new ArrayList<>();

	private boolean shells() {
		return attacker != Faction.FORSAKEN && attacker != Faction.HEARTHLESS && attacker != Faction.ALDER_RANGERS;
	}

	/** Every side has its own way of doing this. */
	private void style() {
		Random r = w.getRandom();
		if (w.isNight() && age % 420 == 0) { // light, for a few seconds
			Vec3d c = points.get(r.nextInt(points.size()));
			ShellEntity.launch(w, null, c.add(r.nextInt(21) - 10, 4, r.nextInt(21) - 10), new Vec3d(0, 1.1, 0), ShellEntity.Kind.FLARE);
		}
		if (shells() && r.nextInt(site.size() == Size.VILLAGE ? 16 : 8) == 0) war.bombard(site, null); // strays, all through it
		if (r.nextInt(3) == 0) burning.add(points.get(r.nextInt(points.size())).add(r.nextInt(41) - 20, 0, r.nextInt(41) - 20));
		while (burning.size() > (DnConfig.get().performance.lowEnd ? 3 : 9)) burning.remove(0);
		for (Vec3d c : burning) if (w.isChunkLoaded((int) c.x >> 4, (int) c.z >> 4)) {
			int top = w.getTopY(Heightmap.Type.MOTION_BLOCKING, (int) c.x, (int) c.z);
			w.spawnParticles(net.minecraft.particle.ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, false, c.x, top + 0.4, c.z, 3, 0.5, 0.2, 0.5, 0.012);
			w.spawnParticles(net.minecraft.particle.ParticleTypes.LARGE_SMOKE, true, false, c.x, top + 0.3, c.z, 5, 0.7, 0.2, 0.7, 0.02);
		}
		if (attacker == Faction.BLACK_ORCHARD && age % 360 == 0) {
			Vec3d c = points.get(Math.min(points.size() - 1, r.nextInt(points.size())));
			Blast.gas(w, c.add(r.nextInt(15) - 7, 0.4, r.nextInt(15) - 7), null);
		}
		if (attacker == Faction.IRONMOUTH_UNION && !dug && left >= 4 && age > SHELLING + 240) {
			dug = true;
			Vec3d hall = points.get(points.size() - 1);
			var in = Mc.standNear(w, hall.add(r.nextInt(17) - 8, 0, 6 + r.nextInt(8)), 2F);
			if (in.isEmpty()) return;
			Vec3d at = in.get();
			for (int i = 0; i < 6; i++) Roads.later(i * 18, () -> {
				w.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(net.minecraft.particle.ParticleTypes.BLOCK, net.minecraft.block.Blocks.COBBLESTONE.getDefaultState()), at.x, at.y + 0.2, at.z, 40, 1.4, 0.1, 1.4, 0);
				w.playSound(null, net.minecraft.util.math.BlockPos.ofFloored(at), net.minecraft.sound.SoundEvents.BLOCK_DEEPSLATE_BREAK, net.minecraft.sound.SoundCategory.BLOCKS, 2F, 0.6F);
			});
			tell("Something is digging under the square.", Formatting.RED);
			Roads.later(120, () -> {
				if (over) return;
				Blast.at(w, null, at.add(0, -1, 0), 3F, true, false);
				Roads.later(14, () -> {
					if (!over) come(at, 5);
				});
			});
		}
	}

	private void wave(int n) {
		come(edge(16), n);
	}

	private void come(Vec3d at, int n) {
		if (at == null) {
			quiet += 60;
			return;
		}
		List<Role> roster = SoldierEntity.WarRoster.valueOf(site.size().name()).roles;
		SoldierEntity leader = null;
		for (int i = 0; i < n && left > 0; i++) {
			var spot = Mc.standNear(w, at.add(w.getRandom().nextInt(9) - 4, 0, w.getRandom().nextInt(9) - 4), 2F);
			if (spot.isEmpty()) continue;
			SoldierEntity s = SoldierEntity.spawn(w, spot.get(), attacker, roster.get((joined + i) % roster.size()), site.id());
			if (s == null) continue;
			s.attacker = true;
			War.dress(s);
			if (leader == null) leader = s;
			s.leader = leader;
			s.orders = shut() ? works.camp(joined) : points.get(Math.min(points.size() - 1, i % 3 == 0 ? points.size() - 1 : 0));
			mine.add(s.getUuid());
			left--;
			joined++;
		}
	}

	private void vehicle() {
		Random r = w.getRandom();
		Vec3d hall = points.get(points.size() - 1);
		int k = r.nextInt(10);
		boolean tanks = attacker == Faction.COLLECTORS || attacker == Faction.NINTH_DIVISION || attacker == Faction.IRONMOUTH_UNION || attacker == Faction.HOLLOW_CROWN || attacker == Faction.VESPER_INSTITUTE;
		boolean air = attacker == Faction.COLLECTORS || attacker == Faction.NINTH_DIVISION || attacker == Faction.FREE_CAMPS || attacker == Faction.GLASS_EYE || attacker == Faction.VESPER_INSTITUTE || attacker == Faction.SALT_REPUBLIC;
		if (attacker == Faction.FORSAKEN || attacker == Faction.HEARTHLESS || attacker == Faction.ALDER_RANGERS) return;
		if (attacker == Faction.DROWNED_FLEET && !shipped) {
			shipped = true;
			VehicleEntity ship = Wilds.ship(war, site, attacker);
			if (ship != null) {
				ready(ship, null);
				return;
			}
		}
		if (air && k < 4 && w.getEntitiesByClass(VehicleEntity.class, new net.minecraft.util.math.Box(site.x() - 120, -64, site.z() - 120, site.x() + 120, 320, site.z() + 120), v -> v.kind() == VehicleEntity.Kind.HELICOPTER).size() < 2) {
			boolean plane = attacker != Faction.COLLECTORS && r.nextBoolean();
			double d = plane ? 110 : 80;
			Vec3d at = new Vec3d(site.x() + Math.cos(from) * d, war.map.height(w, site) + (plane ? 44 : 26), site.z() + Math.sin(from) * d);
			float yaw = (float) Math.toDegrees(Math.atan2(-(site.x() - at.x), site.z() - at.z));
			ready(VehicleEntity.spawn(w, at, plane ? VehicleEntity.Kind.PLANE : VehicleEntity.Kind.HELICOPTER, attacker, yaw), hall);
			return;
		}
		if (!landed && attacker != Faction.DROWNED_FLEET) return;
		Vec3d at = edge(20);
		if (at == null) return;
		ready(VehicleEntity.spawn(w, at.add(0, 0.5, 0), tanks && k < 8 ? VehicleEntity.Kind.TANK : VehicleEntity.Kind.GUN_TRUCK, attacker, (float) Math.toDegrees(from) + 90), hall);
	}

	private void ready(VehicleEntity v, Vec3d to) {
		if (v == null) return;
		v.attacker = true;
		v.site = site.id();
		v.orders = to;
	}

	private boolean shipped;
	private Siegeworks works;

	public Siegeworks works() {
		return works;
	}

	/** Whether the wall still keeps them out. */
	private boolean shut() {
		return works != null && !works.open();
	}

	/** The town answers with what it has. */
	private void answer() {
		if (war.town(site).silentUntil > war.day()) {
			tell("Nobody is answering the radio in " + site.name() + ".", Formatting.GRAY);
			return;
		}
		if (defender == Faction.DROWNED_FLEET) {
			VehicleEntity ship = Wilds.ship(war, site, defender);
			if (ship != null) ship.site = site.id();
		}
		if (war.town(site).sabotaged || defender == Faction.FORSAKEN || defender == Faction.HEARTHLESS || defender == Faction.ALDER_RANGERS) return;
		TownPlan.Lot yard = TownPlan.of(site).first(TownPlan.Kind.YARD);
		int y = war.map.height(w, site);
		if (yard != null) {
			VehicleEntity v = VehicleEntity.spawn(w, new Vec3d(yard.cx() + 0.5, y + 0.3, yard.cz() - 4), defender == Faction.PALE_ROAD || defender == Faction.FREE_CAMPS ? VehicleEntity.Kind.GUN_TRUCK : VehicleEntity.Kind.TANK, defender, 0);
			if (v != null) {
				v.site = site.id();
				v.orders = points.get(0);
			}
		}
		if (site.size() == Size.BIG) {
			VehicleEntity g = VehicleEntity.spawn(w, new Vec3d(site.x() - 7.5, y + 0.1, site.z() + 8.5), VehicleEntity.Kind.ANTI_AIR, defender, 0);
			if (g != null) war.garrisonAdd(site, g);
		}
	}

	void tick() {
		if (over) return;
		if (campaign != null) {
			if (audience().isEmpty()) { // nothing is decided while the land is being put away
				if (++alone > 300) suspend();
				return;
			}
			if (alone > 0) { // they are back before anybody else was sent home; whoever was put away with the land comes again
				alone = 0;
				for (var it = mine.iterator(); it.hasNext(); ) if (w.getEntity(it.next()) == null) {
					it.remove();
					left++;
				}
			}
		}
		age++;
		Random r = w.getRandom();
		if (age < SHELLING) {
			if (age > 80 && age % 45 == 0 && attacker != Faction.FORSAKEN && attacker != Faction.HEARTHLESS && attacker != Faction.ALDER_RANGERS && site.size() != Size.VILLAGE) war.bombard(site, null);
			if (age == 60) { // indoors, and down if they can
				TownPlan.Lot in = TownPlan.of(site).first(TownBuilder.shelter(site));
				if (in != null) for (LivingEntity e : War.combatants(w)) if (e instanceof SoldierEntity s && s.site == site.id() && (s.role() == Role.CIVILIAN || s.role() == Role.DOCTOR)) {
					s.stance(SoldierEntity.NORMAL);
					s.orders = new Vec3d(in.cx() + 0.5 + w.getRandom().nextInt(5) - 2, war.map.height(w, site), in.cz() + 0.5 + w.getRandom().nextInt(5) - 2);
				}
			}
			if (age == 40 && weak < 1) {
				int n = 0;
				for (LivingEntity e : War.combatants(w)) if (e instanceof SoldierEntity s && s.site == site.id() && s.role().fights && !s.attacker) {
					s.setHealth(s.getHealth() * weak);
					s.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.SLOWNESS, 20 * 240, 0, false, false));
					n++;
				}
				if (n > 0) tell("Half the wall is on its knees. It was something they ate.", Formatting.GRAY);
			}
			if (age == SHELLING - 200) answer();
			return;
		}
		if (shut()) {
			if (works.waited == 0) {
				if (Siegeworks.dugIn()) works.atOnce();
				else tell("The gates are shut. They are bringing up guns for the wall.", Formatting.GOLD);
			}
			boolean fell = shut() && works.tick(mine.size());
			if (campaign != null) campaign.wall = works.stands();
			if (!shut()) {
				if (fell) tell("The wall is down!", Formatting.RED);
				points.set(0, works.gap());
				names.set(0, "Breach");
				works.down();
				int i = 0;
				for (UUID u : mine) if (w.getEntity(u) instanceof SoldierEntity s) s.orders = points.get(i++ % 4 == 3 ? points.size() - 1 : 0);
				com.doctornowhere.campaign.Campaign c = com.doctornowhere.campaign.Campaign.get();
				if (c != null && campaign != null && fell) c.stormed(campaign);
			}
		}
		if (age % 20 != 0) return;
		style();
		int alive = 0;
		for (var it = mine.iterator(); it.hasNext(); ) {
			if (w.getEntity(it.next()) instanceof SoldierEntity s && s.isAlive()) {
				if (s.stance() != SoldierEntity.SURRENDER) alive++;
			} else it.remove();
		}
		int most = Math.max(4, DnConfig.get().war.armySize);
		if (left > 0 && alive < most * 0.75 && age % 100 == 0) wave(Math.min(8, most - alive));
		if (vehicles > 0 && age >= SHELLING + 160 + rolled * 500) {
			rolled++;
			vehicles--;
			vehicle();
		}
		List<LivingEntity> all = War.combatants(w);
		int defenders = 0;
		for (LivingEntity e : all) if (e instanceof SoldierEntity s && s.role().fights && s.site == site.id() && !s.attacker && s.stance() != SoldierEntity.DOWN && s.stance() != SoldierEntity.SURRENDER) defenders++;
		int lost = 0;
		for (int i = 0; i < held.length; i++) {
			int a = 0, d = 0;
			for (LivingEntity e : all) {
				if (e.squaredDistanceTo(points.get(i)) > 13 * 13) continue;
				if (e instanceof SoldierEntity s && s.role().fights && s.stance() != SoldierEntity.DOWN && s.stance() != SoldierEntity.SURRENDER) {
					if (s.attacker) a++;
					else if (s.faction() == defender) d++;
				} else if (e instanceof ServerPlayerEntity p) {
					String f = war.person(p).faction;
					if (attacker.id.equals(f)) a++;
					else if (!war.owner(site).hostileToStrangers() || defender.id.equals(f)) d++;
					(attacker.id.equals(f) ? helpedAttack : helpedDefend).add(p.getUuid());
				}
			}
			double was = held[i];
			held[i] = Math.max(0, Math.min(1, held[i] + (shut() ? 0 : a > d ? 1 / 14.0 : d > a ? -1 / 10.0 : 0))); // nobody holds a gate from the wrong side of the wall
			if (was < 1 && held[i] >= 1) {
				tell(names.get(i) + " lost.", Formatting.RED);
				for (UUID u : mine) if (w.getEntity(u) instanceof SoldierEntity s) s.orders = points.get(Math.min(points.size() - 1, i + 1));
			} else if (was >= 1 && held[i] < 1) tell(names.get(i) + " taken back.", Formatting.GREEN);
			if (held[i] >= 1) lost++;
		}
		if (age % 60 == 0) {
			StringBuilder b = new StringBuilder(shut() ? "Wall: " + (int) works.stands() + "%   " : "");
			for (int i = 0; i < held.length; i++) b.append(names.get(i)).append(held[i] >= 1 ? ": lost   " : held[i] > 0 ? ": " + (int) (held[i] * 100) + "%   " : ": held   ");
			for (ServerPlayerEntity p : audience()) p.sendMessage(Text.literal(b.append(defenders).append(" against ").append(alive + left).toString()).formatted(Formatting.GOLD), true);
		}
		// those who have run out of orders press on to the middle
		if (age % 200 == 0 && !shut()) for (UUID u : mine) if (w.getEntity(u) instanceof SoldierEntity s && s.orders == null && s.getTarget() == null) s.orders = points.get(r.nextInt(points.size())).add(r.nextInt(9) - 4, 0, r.nextInt(9) - 4);
		if (audience().isEmpty()) quiet += 20;
		if (alive == 0 && left > 0) quiet += 20;
		boolean won = lost == held.length || defenders == 0 && age > SHELLING + 400 && alive > 0;
		boolean broken = alive + left <= total * 0.14 && age > SHELLING + 200;
		if (won) end(true);
		else if (broken) end(false);
		else if (age > LIMIT && (works == null || age - works.waited > LIMIT) || quiet > 600) end(alive + left > defenders * 1.3);
	}

	/** For the tests. */
	public double[] held() {
		return held;
	}

	private void tell(String s, Formatting f) {
		for (ServerPlayerEntity p : audience()) p.sendMessage(Text.literal(s).formatted(f), false);
	}

	public void end(boolean won) {
		if (over) return;
		over = true;
		if (works != null) {
			works.down();
			if (campaign != null) campaign.wall = works.stands();
		}
		war.battles.remove(site.id());
		war.battleEnded(site, attacker);
		boolean fell = war.resolve(site, attacker, won, true);
		com.doctornowhere.campaign.Campaign camp = com.doctornowhere.campaign.Campaign.get();
		if (campaign != null && camp != null) camp.finish(campaign, won);
		for (VehicleEntity v : w.getEntitiesByClass(VehicleEntity.class, new net.minecraft.util.math.Box(site.x() - 200, -64, site.z() - 200, site.x() + 200, 400, site.z() + 200), v -> v.site == site.id() && v.kind() != VehicleEntity.Kind.PARKED)) Roads.later(200, v::discard);
		for (ServerPlayerEntity p : audience()) {
			Net.sound(p, won ? "battle_lost" : "battle_won", p.getEyePos(), 1F, 1F);
			p.sendMessage(Text.literal(fell ? site.name() + " has fallen to " + War.title(attacker) + "." : won ? War.title(attacker) + " won, but the town still stands. One more loss and it is gone." : site.name() + " held.").formatted(won ? Formatting.RED : Formatting.GREEN), false);
			boolean helped = (won ? helpedAttack : helpedDefend).contains(p.getUuid());
			com.doctornowhere.story.Story.did(p, "battle");
			if (helped && (fell || !won)) com.doctornowhere.story.Story.did(p, fell ? "taken" : "held");
			Faction side = won ? attacker : defender;
			if (helped && !war.angryTo(side, p)) {
				war.standing(p, side, 15);
				p.sendMessage(Text.literal(War.title(side) + " will remember that you were there.").formatted(Formatting.GRAY), false);
			}
			p.sendMessage(Text.literal("The field is open for about five minutes before they secure it.").formatted(Formatting.GRAY), false);
			if (fell) com.doctornowhere.survival.Scenes.fallen(p, site, attacker, war.map.height(w, site));
		}
		for (UUID u : mine) if (w.getEntity(u) instanceof SoldierEntity s) {
			if (won) {
				s.attacker = false;
				s.orders = null;
				s.post = Mc.pos(s);
				if (fell) war.garrisonAdd(site, s);
				else Roads.later(20 * 60, s::discard);
			} else {
				s.setTarget(null);
				double a = from;
				s.orders = new Vec3d(site.x() + Math.cos(a) * (site.size().radius + 70), s.getY(), site.z() + Math.sin(a) * (site.size().radius + 70));
				Roads.later(20 * 50, s::discard);
			}
		}
		if (fell) for (LivingEntity e : War.combatants(w)) if (e instanceof SoldierEntity s && s.site == site.id() && s.faction() == defender && s.isAlive()) {
			if (s.role().fights && w.getRandom().nextInt(3) == 0) {
				s.stance(SoldierEntity.SURRENDER);
				Roads.later(20 * 240, s::discard);
			} else {
				s.orders = new Vec3d(site.x() - Math.cos(from) * (site.size().radius + 60), s.getY(), site.z() - Math.sin(from) * (site.size().radius + 60));
				Roads.later(20 * 45, s::discard);
			}
		}
		Faction glad = won ? attacker : defender;
		int cheers = 0;
		for (LivingEntity e : War.combatants(w)) if (e instanceof SoldierEntity s && s.isAlive() && s.faction() == glad && s.squaredDistanceTo(site.x(), s.getY(), site.z()) < 160 * 160 && s.stance() != SoldierEntity.DOWN) {
			s.feel(SoldierEntity.HAPPY, 20 * 60);
			if (cheers < 4 && s.role().fights && audience().stream().anyMatch(p -> p.squaredDistanceTo(s) < 30 * 30)) Roads.later(30 + 75 * cheers++, () -> {
				if (s.isAlive()) s.say("win", 1.6F);
			});
		}
		Roads.wounded(war, site, defender, attacker);
		if (fell) after();
	}

	/** What the winners do with it. */
	private void after() {
		Random r = w.getRandom();
		Vec3d square = points.get(points.size() - 1);
		if (attacker == Faction.HEARTHLESS) { // they take the dead with them
			for (com.doctornowhere.entity.CorpseEntity c : w.getEntitiesByClass(com.doctornowhere.entity.CorpseEntity.class, new net.minecraft.util.math.Box(site.x() - 110, -64, site.z() - 110, site.x() + 110, 320, site.z() + 110), c -> true)) c.discard();
			tell("They have carried off the dead. All of them.", Formatting.DARK_RED);
			return;
		}
		List<TownPlan.Lot> homes = TownPlan.of(site).all(TownPlan.Kind.HOUSE);
		boolean kind = attacker == Faction.FREE_CAMPS || attacker == Faction.PALE_ROAD || attacker == Faction.LANTERN_GUARD || attacker == Faction.SALT_REPUBLIC;
		if (!kind) for (int i = 0; i < 2 && !homes.isEmpty(); i++) {
			TownPlan.Lot l = homes.get(r.nextInt(homes.size()));
			Roads.later(100 + i * 160, () -> Blast.fire(w, new Vec3d(l.cx() + 0.5, war.map.height(w, site) + 1, l.cz() + 0.5), 4, null));
		}
		for (int i = 0; i < (kind ? 2 : 5); i++) {
			var s = Mc.standNear(w, square.add(r.nextInt(13) - 6, 0, r.nextInt(9) - 2), 1F);
			if (s.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(w, s.get(), defender, r.nextInt(3) == 0 ? Role.CIVILIAN : Role.MILITIA, -3);
			if (e != null) e.damage(w, w.getDamageSources().genericKill(), 10000F);
		}
		// and a line of people walking out ahead of two guns
		Vec3d out = new Vec3d(site.x() + Math.cos(from) * (site.size().radius + 80), square.y, site.z() + Math.sin(from) * (site.size().radius + 80));
		for (int i = 0; i < 5; i++) {
			var s = Mc.standNear(w, square.add(Math.cos(from) * -i * 2, 0, Math.sin(from) * -i * 2), 2F);
			if (s.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(w, s.get(), i < 3 ? defender : attacker, i < 3 ? Role.PRISONER : Role.REGULAR, i < 3 ? -4 : -1);
			if (e == null) continue;
			e.orders = out;
			Roads.later(20 * 70, e::discard);
		}
	}
}
