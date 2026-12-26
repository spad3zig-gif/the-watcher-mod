package com.doctornowhere.prison;

import com.doctornowhere.campaign.Campaign;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.mission.Job;
import com.doctornowhere.mission.Skill;
import com.doctornowhere.mission.Squads;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Injuries;
import com.doctornowhere.survival.Life;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.block.Blocks;
import net.minecraft.block.LightBlock;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Being a prisoner of war. It is mostly waiting. They count you twice a day, they lock you in at night, and nobody walks
 * out of the gate: of the ones who tried alone in 1943 perhaps one in thirty got home. The ways that worked were the slow
 * ones: a tunnel that thirty people dug, a walk away from a work party while somebody else made a scene, or a list with
 * names on it that two governments had signed.
 */
public final class Captivity {
	/** What the clock says in there. */
	enum Hour {
		MORNING("Roll call", "Stand on the square"), WORK("Work party", "Stay with the others at the stones"), NOON("Soup", "The kitchen has something warm"), FREE("Nothing", "Walk about. Keep away from the low wire"),
		EVENING("Roll call", "Stand on the square"), LATE("Nothing", "Be in a hut before the lamps go out"), NIGHT("Lights out", "Stay in the hut");

		final String title, goal;

		Hour(String title, String goal) {
			this.title = title;
			this.goal = goal;
		}
	}

	/** Who is running, and who is behind him. */
	private static final class Hunt {
		Compound c;
		int left, head = 100, lost, wet;
		final ArrayDeque<Vec3d> trail = new ArrayDeque<>();
		final List<SoldierEntity> men = new ArrayList<>();
		final List<WolfEntity> dogs = new ArrayList<>();
	}

	/** One camp with somebody in it, or near it. */
	private static final class Camp {
		final Compound c;
		final List<SoldierEntity> guards = new ArrayList<>(), prisoners = new ArrayList<>();
		final BlockPos[] beam = new BlockPos[4];
		Hour hour;
		int age, build, empty, alarm;
		/** Seconds since the last roll call began, and what they found. */
		int counting;

		Camp(Compound c) {
			this.c = c;
		}
	}

	private static final Map<Integer, Camp> CAMPS = new HashMap<>();
	private static final Map<UUID, Hunt> HUNTS = new HashMap<>();
	/** Players on the way there: seconds until the light comes back. */
	private static final Map<UUID, Integer> CARRIED = new HashMap<>();
	/** How many seconds somebody still sits in the cell. */
	private static final Map<UUID, Integer> LOCKED = new HashMap<>();
	/** Until when nobody has a look at him: he has only just been put where he is. */
	private static final Map<UUID, Long> QUIET = new HashMap<>();
	/** The night somebody was last thrown back into the hut. The next time it is the cell. */
	private static final Map<UUID, Long> THROWN = new HashMap<>();
	private static final Map<UUID, Integer> WARNED = new HashMap<>(), SEEN = new HashMap<>(), CUTTING = new HashMap<>(), HANDS = new HashMap<>(), AWAY = new HashMap<>();
	private static final Random R = new Random();
	private static final String[] TALK = {"Four seconds between the lamps on the north side. I have counted every night since March.", "Never run. They have orders for people who run.", "If you want to dig, ask in the first hut. Quietly. Under the stove.", "The boards of the beds are the best wood in this place.",
			"Do not carry the earth in your pockets. Walk it out in your trouser legs and let it go on the square.", "When they search the huts they always begin with the stove.", "The tall one with the dog likes to talk. While he talks he does not look.", "There is a list. Every few days somebody reads names from a list. Be on the list.",
			"A man got over the wire last winter. The dogs had him before noon.", "Walk through water. The dogs hate that.", "I had a watch when I came here.", "They count us again if the number is wrong. All night, if it is wrong.", "The stones do not need breaking. They need us tired.", "Somebody in the second hut counts higher than there are people."};

	private Captivity() {}

	public static void register() {
		// with bare hands it would be the work of an evening, and nobody ever got out like that
		net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((w, player, pos, state, be) -> {
			if (!(player instanceof ServerPlayerEntity p) || p.isCreative() || !held(p)) return true;
			for (Compound.Data d : War.get().save.jails) if (Math.abs(pos.getX() - d.x) < 48 && Math.abs(pos.getZ() - d.z) < 48) {
				p.sendMessage(Text.literal("Not with your hands, and not like that."), true);
				return false;
			}
			return true;
		});
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, w, hand, hit) -> player instanceof ServerPlayerEntity p && w.getBlockState(hit.getBlockPos()).isOf(Blocks.CHEST) && box(p, hit.getBlockPos()) ? net.minecraft.util.ActionResult.SUCCESS : net.minecraft.util.ActionResult.PASS);
		net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.ALLOW_SETTING_SPAWN.register((player, pos) -> !(player instanceof ServerPlayerEntity p) || !held(p));
	}

	public static void clear() {
		for (Camp c : CAMPS.values()) dismiss(c);
		for (Hunt h : HUNTS.values()) callOff(h);
		CAMPS.clear();
		HUNTS.clear();
		CARRIED.clear();
		LOCKED.clear();
		QUIET.clear();
		THROWN.clear();
		WARNED.clear();
		SEEN.clear();
		CUTTING.clear();
		HANDS.clear();
		AWAY.clear();
	}

	private static boolean on() {
		return DnConfig.get().prison.enabled;
	}

	/** Whether men with dogs are after him. */
	public static boolean hunted(ServerPlayerEntity p) {
		return HUNTS.containsKey(p.getUuid());
	}

	public static boolean held(ServerPlayerEntity p) {
		War war = War.get();
		return war != null && war.person(p).jail >= 0;
	}

	private static void say(ServerPlayerEntity p, String s, Formatting f) {
		p.sendMessage(Text.literal(s).formatted(f), false);
	}

	private static void quote(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal("\"" + s + "\"").formatted(Formatting.GRAY, Formatting.ITALIC), false);
	}

	// ---------------------------------------------------------------- being taken

	/** @return true if they take him along instead of leaving him where he fell */
	public static boolean takes(ServerPlayerEntity p, DamageSource source) {
		War war = War.get();
		if (war == null || !on() || p.getEntityWorld() != war.world || HorrorDirector.get().data(p).safe) return false;
		WarSave.Person me = war.person(p);
		if (me.jail >= 0) { // nobody dies in there: it would have to be written down
			Hunt h = HUNTS.get(p.getUuid());
			Compound.Data home = war.save.jails.stream().filter(x -> x.site == me.jail).findFirst().orElse(null);
			boolean loose = h != null || home != null && far(p, new Compound(war, home)) > 60;
			mend(p);
			Survival.safeFor(p, 160);
			if (loose || home == null) back(p, h == null ? "They carried you back. Nobody says anything." : "The dogs stop when somebody whistles. You had " + (int) far(p, h.c) + " blocks.", true, true);
			else if (me.solitary > 0) { // his time goes on
				say(p, "Somebody comes in, puts a bandage on you and goes out again. They want you alive.", Formatting.GRAY);
				put(p, new Compound(war, home).spot(-14, 1, 4), 0);
			} else { // and it is no crime to be shot or to be ill
				Net.effect(p, "blackout", 50);
				quiet(p, 20 * 45);
				put(p, new Compound(war, home).spot(-10, 1, -9), 0);
				say(p, "You wake up on a bunk. Somebody has put a bandage on you.", Formatting.GRAY);
			}
			return true;
		}
		if (me.letGo >= 0 && war.world.getTime() - me.letGo < 24000) return false; // not twice in a day
		if (!(source.getAttacker() instanceof SoldierEntity s) || !s.role().fights || s.faction() == Faction.FORSAKEN || s.faction().players()) return false;
		if (R.nextDouble() > DnConfig.get().prison.chance) return false;
		// in the middle of a battle his own side is there to pick him up, and nobody drags him away from under their guns
		if (war.inBattle(p.getX(), p.getZ()) && !war.world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(45), o -> o.isAlive() && o.role().fights && !War.angry(o, p) && War.enemies(o, s)).isEmpty()) return false;
		boolean friend = Mc.world(p).getPlayers().stream().anyMatch(o -> o != p && o.isAlive() && !o.isSpectator() && !Survival.isDown(o) && o.squaredDistanceTo(p) < 50 * 50);
		return !friend && take(p, s.faction());
	}

	/** Whatever he was dying of is over, or he would be back in a minute. */
	private static void mend(ServerPlayerEntity p) {
		Injuries.stitch(p);
		p.clearStatusEffects();
		p.extinguish();
		p.fallDistance = 0;
		p.setHealth(Math.max(p.getHealth(), Math.max(8F, p.getMaxHealth() * 0.6F)));
		if (p.getHungerManager().getFoodLevel() < 8) p.getHungerManager().setFoodLevel(8);
	}

	/** Nobody counts him, sees him or shouts at him for a while. */
	public static void quiet(ServerPlayerEntity p, int ticks) {
		QUIET.put(p.getUuid(), p.getEntityWorld().getTime() + ticks);
	}

	/** Seconds he has left in the cell. */
	public static int left(ServerPlayerEntity p) {
		return LOCKED.getOrDefault(p.getUuid(), 0);
	}

	private static boolean quiet(ServerPlayerEntity p) {
		return QUIET.getOrDefault(p.getUuid(), 0L) > p.getEntityWorld().getTime();
	}

	/** The nearest city of theirs that has a place for one. */
	private static Compound.Data camp(War war, Faction f, double x, double z) {
		Compound.Data best = null;
		double least = 1e18;
		for (Compound.Data d : war.save.jails) if (war.owner(war.map.byId(d.site)) == f && Math.hypot(d.x - x, d.z - z) < least) {
			least = Math.hypot(d.x - x, d.z - z);
			best = d;
		}
		if (best != null && least < 2600) return best;
		List<WarMap.Site> towns = new ArrayList<>();
		for (WarMap.Site s : war.map.sites) if (s.size() != WarMap.Size.VILLAGE && war.owner(s) == f && !war.town(s).overrun) towns.add(s);
		towns.sort(java.util.Comparator.comparingDouble(s -> s.distance(x, z)));
		for (WarMap.Site s : towns.subList(0, Math.min(5, towns.size()))) {
			Compound.Data d = Compound.place(war, s);
			if (d == null) continue;
			war.save.jails.add(d);
			return d;
		}
		return best;
	}

	/** Hands up. */
	public static boolean take(ServerPlayerEntity p, Faction f) {
		War war = War.get();
		Compound.Data d = camp(war, f, p.getX(), p.getZ());
		if (d == null) return false;
		WarSave.Person me = war.person(p);
		p.setHealth(6F);
		p.clearStatusEffects();
		p.extinguish();
		p.stopRiding();
		HorrorDirector.get().stop(p);
		keep(p, me);
		me.jail = d.site;
		com.doctornowhere.story.Story.did(p, "jailed");
		me.jailSide = f.ordinal();
		me.jailDay = war.day();
		me.jailTries = 0;
		me.solitary = 0;
		Injuries.stitch(p);
		Survival.safeFor(p, 20 * 14);
		CARRIED.put(p.getUuid(), 9);
		Net.effect(p, "blackout", 20 * 10);
		Scenes.text(p, "", "Somebody turns you over with his boot. \"This one is alive.\"", 100);
		enter(war, d);
		war.news(p.getGameProfile().name() + " is a prisoner of " + War.title(f) + ".");
		return true;
	}

	/** Everything goes into a box with his name on it. */
	private static void keep(ServerPlayerEntity p, WarSave.Person me) {
		var ops = p.getRegistryManager().getOps(JsonOps.INSTANCE);
		var inv = p.getInventory();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (s.isEmpty()) continue;
			var out = ItemStack.CODEC.encodeStart(ops, s).result();
			if (out.isEmpty()) continue;
			me.jailed.add(out.get().toString());
			inv.setStack(i, ItemStack.EMPTY);
		}
	}

	private static void giveBack(ServerPlayerEntity p, WarSave.Person me) {
		var ops = p.getRegistryManager().getOps(JsonOps.INSTANCE);
		for (String s : List.copyOf(me.jailed)) ItemStack.CODEC.parse(ops, JsonParser.parseString(s)).result().ifPresent(i -> {
			if (!p.giveItemStack(i)) p.dropItem(i, false);
		});
		me.jailed.clear();
	}

	private static Camp enter(War war, Compound.Data d) {
		return CAMPS.computeIfAbsent(d.site, k -> {
			Camp c = new Camp(new Compound(war, d));
			c.build = d.built ? -1 : 0;
			return c;
		});
	}

	private static void put(ServerPlayerEntity p, Vec3d at, float yaw) {
		p.stopRiding();
		p.networkHandler.requestTeleport(at.x, at.y, at.z, yaw, 0);
	}

	// ---------------------------------------------------------------- time

	static Hour hour(ServerWorld w) {
		long t = Math.floorMod(w.getTimeOfDay(), 24000L);
		return t >= 23300 || t < 700 ? Hour.MORNING : t < 5200 ? Hour.WORK : t < 6500 ? Hour.NOON : t < 10700 ? Hour.FREE : t < 11900 ? Hour.EVENING : t < 13200 ? Hour.LATE : Hour.NIGHT;
	}

	/** Often: the lights, and everything that moves. */
	public static void tick(War war) {
		if (CAMPS.isEmpty()) return;
		int t = war.server.getTicks();
		for (Camp c : CAMPS.values()) {
			if (c.build >= 0) {
				if (t % 2 == 0 && c.c.build(c.build++)) c.build = -1;
				continue;
			}
			if (t % 3 == 0 && !c.guards.isEmpty()) Guard.run("searchlights", () -> lights(war, c, t));
		}
	}

	public static void second(War war) {
		if (!on()) return;
		// camps are there for whoever comes near, prisoner or not
		for (Compound.Data d : war.save.jails) if (!CAMPS.containsKey(d.site)) for (ServerPlayerEntity p : war.world.getPlayers()) if (Math.hypot(p.getX() - d.x, p.getZ() - d.z) < 150) {
			enter(war, d);
			break;
		}
		CAMPS.values().removeIf(c -> {
			boolean near = false;
			for (ServerPlayerEntity p : war.world.getPlayers()) near |= Math.hypot(p.getX() - c.c.d.x, p.getZ() - c.c.d.z) < 190 || CARRIED.containsKey(p.getUuid()) && war.person(p).jail == c.c.d.site;
			c.empty = near ? 0 : c.empty + 1;
			if (c.empty < 20) return false;
			dismiss(c);
			return true;
		});
		for (Camp c : List.copyOf(CAMPS.values())) if (c.build < 0) Guard.run("a camp", () -> run(war, c));
		for (ServerPlayerEntity p : List.copyOf(war.world.getPlayers())) {
			WarSave.Person me = war.person(p);
			if (me.jail < 0) {
				Guard.run("surrender", () -> surrender(p, war));
				continue;
			}
			Compound.Data d = war.save.jails.stream().filter(x -> x.site == me.jail).findFirst().orElse(null);
			if (d == null) {
				me.jail = -1;
				continue;
			}
			Camp c = enter(war, d);
			Integer in = CARRIED.get(p.getUuid());
			if (in != null) {
				if (in > 1) CARRIED.put(p.getUuid(), in - 1);
				else if (c.build < 0) wake(p, war, c, me);
				else Net.effect(p, "blackout", 60);
				continue;
			}
			if (c.build >= 0 || c.hour == null || !p.isAlive()) continue;
			Guard.run("a prisoner", () -> prisoner(war, c, p, me));
		}
		for (var e : List.copyOf(HUNTS.entrySet())) { // a hunt that ends takes itself off the list
			ServerPlayerEntity p = war.server.getPlayerManager().getPlayer(e.getKey());
			Hunt h = e.getValue();
			if (p == null) callOff(h);
			if (p == null || Guard.get("a hunt", () -> hunt(war, p, h), true)) HUNTS.remove(e.getKey(), h);
		}
	}

	private static void wake(ServerPlayerEntity p, War war, Camp c, WarSave.Person me) {
		CARRIED.remove(p.getUuid());
		c.guards.removeIf(s -> !s.isAlive() || s.isRemoved());
		if (c.guards.size() < 5) { // somebody has been here since. There are always more of them
			dismiss(c);
			c.hour = null;
			c.age = 0;
		}
		boolean first = me.jailTries == 0 && me.solitary == 0;
		if (me.solitary > 0) put(p, c.c.spot(me.solitary % 2 == 0 ? -18 : -14, 1, 4), 0);
		else { // where he ought to be at this time of the day, and not out in the light
			Hour h = hour(war.world);
			if (h == Hour.NIGHT || h == Hour.LATE) put(p, c.c.spot(-10, 1, -9), 0);
			else if (h == Hour.MORNING || h == Hour.EVENING) put(p, c.c.spot(0, 0, 3), 180);
			else put(p, c.c.spot(17, 1, 5), 90);
			quiet(p, 20 * 45);
		}
		p.setHealth(Math.max(p.getHealth(), 8F));
		Survival.safeFor(p, 60);
		if (!first) return;
		Scenes.text(p, "Prisoner of war", "Day 1", 90, 0xB8B0A0);
		say(p, "You are in a camp of " + War.title(Faction.at(me.jailSide)) + ", near " + war.map.byId(c.c.d.site).name() + ". What you had on you is in a box in the office outside the gate.", Formatting.GRAY);
		say(p, "They count you in the morning and before dark. Be on the square, keep away from the low wire, and be in a hut at night.", Formatting.GRAY);
		say(p, "In " + DnConfig.get().prison.exchangeDays + " days or so there may be an exchange. Or you find another way. Talk to the others: crouch next to one.", Formatting.GRAY);
	}

	// ---------------------------------------------------------------- the camp itself

	private static final int[][] TOWERS = {{-26, -19}, {26, -19}, {-26, 19}, {26, 19}};

	private static SoldierEntity spawn(War war, Vec3d at, Faction f, Role r) {
		SoldierEntity s = SoldierEntity.spawn(war.world, at, f, r, -3);
		if (s != null) s.foe = q -> false;
		return s;
	}

	private static void dismiss(Camp c) {
		c.guards.forEach(net.minecraft.entity.Entity::discard);
		c.prisoners.forEach(net.minecraft.entity.Entity::discard);
		c.guards.clear();
		c.prisoners.clear();
		War war = War.get();
		if (war != null) for (int i = 0; i < 4; i++) if (c.beam[i] != null && war.world.getBlockState(c.beam[i]).isOf(Blocks.LIGHT)) war.world.setBlockState(c.beam[i], Blocks.AIR.getDefaultState());
		java.util.Arrays.fill(c.beam, null);
	}

	private static void run(War war, Camp c) {
		Compound k = c.c;
		Faction f = war.owner(war.map.byId(k.d.site));
		if (c.hour == null) for (int u = -30; u <= 30; u += 15) for (int v = -30; v <= 45; v += 15) if (!war.world.shouldTickEntityAt(k.at(u, 0, v))) return; // whoever stands on ground that is not there is gone again at once
		c.age++;
		if (c.alarm > 0) c.alarm--;
		c.guards.removeIf(s -> !s.isAlive() || s.isRemoved());
		c.prisoners.removeIf(s -> !s.isAlive() || s.isRemoved());
		Hour now = hour(war.world);
		if (c.hour == null) { // somebody has just come near: everybody is where they would be
			c.hour = now;
			int more = DnConfig.get().prison.guards < 1 ? 0 : 1;
			for (int[] t : TOWERS) guard(war, c, f, Role.SNIPER, k.spot(t[0] + (t[0] > 0 ? -1 : 1), 9, t[1]));
			for (int i = 0; i < 2 + more; i++) guard(war, c, f, i == 0 ? Role.OFFICER : Role.REGULAR, k.spot(-8 + i * 7, 0, 11));
			for (int i = 0; i < 2; i++) guard(war, c, f, Role.REGULAR, k.spot(i == 0 ? -3 : 3, 0, 24));
			List<Faction> others = new ArrayList<>();
			for (Faction o : Faction.EVERY) if (o != f && !o.players() && o != Faction.FORSAKEN) others.add(o);
			for (int i = 0; i < 9; i++) {
				SoldierEntity s = spawn(war, k.spot(-6 + i * 1.5, 1, 1 + i % 3), others.get(R.nextInt(others.size())), Role.PRISONER);
				if (s != null) c.prisoners.add(s);
			}
			k.huts(now != Hour.NIGHT);
			k.gate(now == Hour.WORK);
		}
		if (now != c.hour) change(war, c, now);
		boolean locked = mine(war, c).stream().anyMatch(p -> war.person(p).solitary > 0); // a cell that nobody has to be in is open
		k.cell(0, !locked);
		k.cell(1, !locked);
		boolean fight = false;
		for (SoldierEntity s : c.guards) fight |= s.getTarget() != null || s.hurtTime > 0;
		if (fight && c.alarm < 20) alarm(war, c, "Everybody down! They are at the fence!");
		// where everybody goes
		for (int i = 0; i < c.guards.size(); i++) {
			SoldierEntity s = c.guards.get(i);
			if (s.getTarget() != null) continue;
			if (s.role() == Role.SNIPER) continue;
			Vec3d to = null;
			if (i == 4) to = now == Hour.MORNING || now == Hour.EVENING ? k.spot(0, 0, -2) : now == Hour.WORK ? k.quarrySpot(3, -6) : null;
			if (i == 5 && now == Hour.WORK) to = k.quarrySpot(-10, 4);
			if (to == null && i < 7) { // the rounds, never at quite the same time
				double a = c.age * 0.045 + i * 2.2 + Math.sin(c.age * 0.013 + i) * 0.7;
				to = k.spot(Math.cos(a) * 17.5, 0, Math.sin(a) * 11.2);
			}
			if (to != null && c.age % 2 == i % 2) s.station(to, 0.75);
		}
		for (int i = 0; i < c.prisoners.size(); i++) {
			SoldierEntity s = c.prisoners.get(i);
			Vec3d to = switch (now) {
				case MORNING, EVENING -> k.spot(-6 + i % 5 * 3, 0, 2 + i / 5 * 3);
				case WORK -> k.quarrySpot(-6 + i % 4 * 4, -3 + i / 4 * 4);
				case NOON -> k.spot(9 - i % 3 * 2, 0, -8 + i);
				case NIGHT -> k.spot(i < 5 ? -16 + i * 2 : 1 + (i - 5) * 2, 1, -9);
				default -> k.spot(-9 + Math.floorMod(i * 7 + c.age / 40 * (i + 1), 19), 0, -2 + Math.floorMod(i * 5 + c.age / 55 * (i + 2), 11));
			};
			if (c.age % 3 == i % 3) s.station(to, 0.7);
			if (now == Hour.WORK && c.age % 4 == i % 4 && s.squaredDistanceTo(to) < 9) {
				s.swingHand(net.minecraft.util.Hand.MAIN_HAND);
				war.world.playSound(null, s.getBlockPos(), net.minecraft.sound.SoundEvents.BLOCK_STONE_HIT, net.minecraft.sound.SoundCategory.BLOCKS, 0.6F, 0.7F);
			}
		}
	}

	private static void guard(War war, Camp c, Faction f, Role r, Vec3d at) {
		SoldierEntity s = spawn(war, at, f, r);
		if (s == null) return;
		s.foe = p -> war.person(p).jail < 0 && war.angryTo(f, p) || HUNTS.containsKey(p.getUuid());
		s.station(at, 0.8);
		c.guards.add(s);
	}

	private static List<ServerPlayerEntity> mine(War war, Camp c) {
		List<ServerPlayerEntity> out = new ArrayList<>();
		for (ServerPlayerEntity p : war.world.getPlayers()) if (war.person(p).jail == c.c.d.site && !CARRIED.containsKey(p.getUuid())) out.add(p);
		return out;
	}

	private static void sound(War war, Camp c, String s, float volume, float pitch) {
		Vec3d at = c.c.spot(0, 4, 14);
		for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(at) < 160 * 160) Net.sound(p, s, at, volume, pitch);
	}

	/** One part of the day is over. */
	private static void change(War war, Camp c, Hour now) {
		Hour was = c.hour;
		c.hour = now;
		Compound k = c.c;
		List<ServerPlayerEntity> all = mine(war, c);
		if (was == Hour.MORNING || was == Hour.EVENING) count(war, c, all, was);
		if (was == Hour.WORK) for (ServerPlayerEntity p : all) { // back, two by two
			if (HUNTS.containsKey(p.getUuid())) continue;
			double d = far(p, k);
			if (d > 85) escaped(war, c, p, "At the gate they count, and count again.");
			else if (k.beyond(p.getX(), p.getZ(), Compound.IN_U, Compound.IN_V)) put(p, k.spot(0, 0, 12), 180);
		}
		switch (now) {
			case MORNING, EVENING -> {
				sound(war, c, "minecraft:block.bell.use", 4F, 0.8F);
				for (ServerPlayerEntity p : all) say(p, "Roll call. Everybody on the square.", Formatting.GOLD);
				if (now == Hour.MORNING) {
					k.huts(true);
					k.restock();
					k.mend();
					for (ServerPlayerEntity p : all) morning(war, c, p);
				}
			}
			case WORK -> {
				k.gate(true);
				for (ServerPlayerEntity p : all) if (war.person(p).solitary == 0) say(p, "The work party goes out: down the road, to the stones. Whoever stays in is noticed.", Formatting.GRAY);
			}
			case NOON -> {
				k.gate(false);
				for (ServerPlayerEntity p : all) {
					p.getHungerManager().add(6, 0.4F);
					quote(p, "Soup. Do not ask.");
				}
			}
			case NIGHT -> {
				sound(war, c, "minecraft:block.bell.use", 2F, 0.6F);
				for (ServerPlayerEntity p : all) {
					say(p, "Lights out. The doors of the huts are shut, and the lamps on the towers go on.", Formatting.GRAY);
					if (war.person(p).solitary == 0 && !hut(k, p) && !HUNTS.containsKey(p.getUuid()) && !k.beyond(p.getX(), p.getZ(), Compound.IN_U, Compound.IN_V) && p.getY() > k.d.y - 2) put(p, k.spot(-10, 1, -9), 0);
				}
				k.huts(false);
			}
			default -> { }
		}
	}

	/** Whether he is inside one of the huts. */
	private static boolean hut(Compound k, ServerPlayerEntity p) {
		double u = p.getX() - k.d.x - 0.5, v = p.getZ() - k.d.z - 0.5;
		return v > -12.6 && v < -5.4 && (u > -19.6 && u < -5.4 || u > -2.6 && u < 12.6);
	}

	private static void count(War war, Camp c, List<ServerPlayerEntity> all, Hour which) {
		boolean wrong = false;
		for (ServerPlayerEntity p : all) {
			WarSave.Person me = war.person(p);
			if (me.solitary > 0 || HUNTS.containsKey(p.getUuid()) || quiet(p)) continue;
			if (c.c.beyond(p.getX(), p.getZ(), Compound.OUT_U, Compound.OUT_V)) {
				escaped(war, c, p, "They count three times. One is missing.");
				wrong = true;
			} else if (c.c.beyond(p.getX(), p.getZ(), 11, 11) || hut(c.c, p) || p.getY() < c.c.d.y - 1.5) {
				wrong = true;
				if (++me.jailMissed >= 2) {
					me.jailMissed = 0;
					back(p, "Twice they have had to look for you. Now they know where you are.", true, false);
				} else {
					say(p, "They had to look for you. That was the first time. There will not be a third.", Formatting.RED);
					if (p.getY() > c.c.d.y - 1.5) put(p, c.c.spot(0, 0, 3), 180);
				}
			} else if (c.c.d.earth > 3 && R.nextInt(100) < 18 + c.c.d.earth * 4) { // somebody has earth on his boots
				say(p, "One of them looks at your boots for a long time.", Formatting.RED);
				Roads.later(20 * 25, () -> search(war, c));
			}
		}
		if (!wrong) for (ServerPlayerEntity p : all) if (war.person(p).solitary == 0) quote(p, "All here. Dismissed.");
	}

	/** The cell is over: in the morning, or when the time is up. He never has to find the door himself. */
	private static void letOut(Camp c, ServerPlayerEntity p, WarSave.Person me) {
		me.solitary = me.jailMissed = 0;
		UUID id = p.getUuid();
		LOCKED.remove(id);
		AWAY.remove(id);
		WARNED.remove(id);
		SEEN.remove(id);
		quiet(p, 20 * 60);
		c.c.cell(0, true);
		c.c.cell(1, true);
		Hour h = hour(Mc.world(p));
		if (h == Hour.NIGHT || h == Hour.LATE) {
			put(p, c.c.spot(-10, 1, -9), 0);
			say(p, "They take you across to the hut and shut the door behind you.", Formatting.GRAY);
		} else {
			put(p, c.c.spot(-9, 0, 1), -90);
			say(p, "The door of the cell opens. Nobody looks at you. Go and stand with the others.", Formatting.GRAY);
		}
	}

	/** Every morning. */
	private static void morning(War war, Camp c, ServerPlayerEntity p) {
		WarSave.Person me = war.person(p);
		if (me.solitary > 0) letOut(c, p, me);
		if (me.jailDay > war.day()) me.jailDay = war.day(); // somebody has turned the clock back
		long days = war.day() - me.jailDay;
		Faction mine = Faction.byId(me.faction == null ? "" : me.faction);
		boolean friends = mine != null && Campaign.friends(mine, Faction.at(me.jailSide));
		if (days >= DnConfig.get().prison.exchangeDays + Math.min(me.jailTries, 3) || friends || war.truce()) {
			Roads.later(20 * 12, () -> {
				if (held(p) && !HUNTS.containsKey(p.getUuid()) && p.isAlive()) exchanged(war, p, me);
			});
			say(p, "An officer has a list. He reads slowly.", Formatting.GOLD);
		} else Scenes.text(p, "", "Day " + (days + 1), 60, 0xB8B0A0);
		if (c.c.d.dug > 2 && c.c.d.searched < war.day() && R.nextInt(100) < 12 + c.c.d.earth * 5) {
			c.c.d.searched = war.day();
			Roads.later(20 * 50, () -> search(war, c));
		}
	}

	/** They always begin with the stove. */
	private static void search(War war, Camp c) {
		if (c.c.d.dug < 2) return;
		boolean found = R.nextInt(100) < 28 + c.c.d.earth * 7;
		for (ServerPlayerEntity p : mine(war, c)) say(p, found ? "They are in the first hut with iron bars, and they have found the hole under the stove. Two of them are laughing." : "They search the first hut. They knock on the floor, and on the wall, and go.", found ? Formatting.RED : Formatting.GRAY);
		if (!found) return;
		c.c.fillIn();
		for (ServerPlayerEntity p : mine(war, c)) if (war.person(p).solitary == 0 && R.nextBoolean()) back(p, "Somebody has to have done it. Today it is you.", true, false);
	}

	// ---------------------------------------------------------------- one prisoner

	private static double far(ServerPlayerEntity p, Compound k) {
		return Math.hypot(p.getX() - k.d.x, p.getZ() - k.d.z);
	}

	private static void prisoner(War war, Camp c, ServerPlayerEntity p, WarSave.Person me) {
		Compound k = c.c;
		UUID id = p.getUuid();
		Hunt h = HUNTS.get(id);
		show(war, c, p, me);
		if (h != null || p.isCreative() || p.isSpectator()) return;
		if (war.owner(war.map.byId(k.d.site)).ordinal() != me.jailSide || c.guards.isEmpty() && c.age > 10) { // whoever kept them there is gone
			free(war, p, me, "There is nobody at the gate any more.", true);
			return;
		}
		double out = far(p, k);
		// in the tunnel, and not just in a valley beside the camp
		boolean under = p.getY() < k.d.y - 1.5 && Math.abs(p.getX() - k.d.x - 0.5 - Compound.DIG_U) < 3 && p.getZ() - k.d.z > Compound.END_V - 3 && p.getZ() - k.d.z < Compound.DIG_V + 4;
		if (me.solitary > 0) {
			if (LOCKED.merge(id, Math.max(10, DnConfig.get().prison.cellSeconds), (a, b) -> a - 1) <= 0) {
				letOut(c, p, me);
				return;
			}
			if (Math.abs(p.getX() - k.d.x + 16) > 5 || Math.abs(p.getZ() - k.d.z - 5) > 4) back(p, null, false, false);
			if (p.age % 400 < 20) quote(p, TALK[R.nextInt(TALK.length)]);
			return;
		}
		// a long way out and nobody has shouted: now it is only a question of when they count
		if (out > 95 && !under) {
			int n = AWAY.merge(id, 1, Integer::sum);
			if (n == 1) say(p, "Nobody has shouted. They will know at the next roll call. Go.", Formatting.GREEN);
			if (n > (c.hour == Hour.WORK ? 50 : 110)) escaped(war, c, p, "Far behind you a siren starts.");
			if (out > 620 || home(war, p, me)) free(war, p, me, "You are out.", false);
			return;
		}
		AWAY.remove(id);
		boolean work = c.hour == Hour.WORK && p.getZ() > k.d.z + 12 && Math.hypot(p.getX() - k.d.x, p.getZ() - k.d.z - 40) < 55;
		boolean beyond = k.beyond(p.getX(), p.getZ(), Compound.WARN_U, Compound.WARN_V) && !under && !(c.hour == Hour.WORK && Math.abs(p.getX() - k.d.x) < 4 && p.getZ() > k.d.z);
		boolean dark = c.hour == Hour.NIGHT;
		boolean seen = seen(war, c, p, dark);
		if (work && seen) SEEN.put(id, 0);
		if (work) { // with a guard and a half for nine people
			int un = seen ? 0 : SEEN.merge(id, 1, Integer::sum);
			if (un == 9) say(p, "Nobody is looking at you.", Formatting.GREEN);
			if (seen && Math.hypot(p.getX() - k.d.x, p.getZ() - k.d.z - 54) > 26 && p.getZ() > k.d.z + 30) warn(war, c, p, "Back to the others!");
			else WARNED.remove(id);
			return;
		}
		if (beyond && seen && !quiet(p)) warn(war, c, p, "Back from the wire!");
		else if (dark && !hut(k, p) && !under && seen && !quiet(p)) {
			Long before = THROWN.put(id, war.day());
			if (before == null || before != war.day()) { // once
				Net.effect(p, "blackout", 40);
				quiet(p, 20 * 10);
				put(p, k.spot(-10, 1, -9), 0);
				say(p, "The light stays on you. Somebody takes you by the collar and throws you back into the hut. \"Next time it is the cell.\"", Formatting.RED);
				return;
			}
			alarm(war, c, null);
			back(p, "The light stays on you. Somebody takes you by the collar.", true, true);
			return;
		} else if (!beyond) WARNED.remove(id);
		cutting(war, c, p, dark);
		if (Math.abs(p.getX() - k.at(Compound.DIG_U, 0, 0).getX() - 0.5) < 2.4 && Math.abs(p.getZ() - k.at(0, 0, Compound.DIG_V).getZ() - 0.5) < 2.4 || under) digging(war, c, p, me, dark);
		// the earth goes where everybody walks
		if (k.d.earth > 0 && p.age % 100 < 20 && !dark && !k.beyond(p.getX(), p.getZ(), 9, 9) && (Math.abs(p.getX() - p.lastX) > 0.01 || Math.abs(p.getZ() - p.lastZ) > 0.01 || p.getVelocity().horizontalLength() > 0.01)) {
			k.d.earth--;
			p.sendMessage(Text.literal(k.d.earth == 0 ? "That was the last of the earth." : "You let a little earth run out of your trouser leg. " + k.d.earth + " bags left.").formatted(Formatting.GRAY), true);
		}
		// people talk to somebody who sits down next to them
		if (p.isSneaking() && p.age % 80 < 20) for (SoldierEntity s : c.prisoners) if (s.squaredDistanceTo(p) < 6) {
			quote(p, TALK[R.nextInt(TALK.length)]);
			break;
		}
	}

	/** Whether any of them could see him just now. */
	private static boolean seen(War war, Camp c, ServerPlayerEntity p, boolean dark) {
		for (BlockPos b : c.beam) if (dark && b != null && Math.hypot(b.getX() + 0.5 - p.getX(), b.getZ() + 0.5 - p.getZ()) < 4.4 && Mc.isOutside(p)) return true;
		double show = Skill.STEALTH.less(p, 0.04) * (Squads.is(p, Job.SCOUT) ? 0.8 : 1) * (p.isSneaking() ? 0.62 : 1);
		for (SoldierEntity s : c.guards) {
			double reach = (s.role() == Role.SNIPER ? dark ? 15 : 60 : dark ? 11 : c.hour == Hour.WORK ? 19 : 30) * show;
			if (s.squaredDistanceTo(p) > reach * reach) continue;
			Vec3d look = s.getRotationVector(0, s.getHeadYaw()), way = p.getEyePos().subtract(s.getEyePos()).normalize();
			if ((s.role() == Role.SNIPER || look.dotProduct(way) > 0.15 || s.squaredDistanceTo(p) < 9) && s.canSee(p)) return true;
		}
		return false;
	}

	/** Once in words, once over his head, and then not over his head. */
	private static void warn(War war, Camp c, ServerPlayerEntity p, String what) {
		int n = WARNED.merge(p.getUuid(), 1, Integer::sum);
		SoldierEntity by = c.guards.stream().min(java.util.Comparator.comparingDouble(s -> s.squaredDistanceTo(p))).orElse(null);
		if (by == null) return;
		if (n == 1 || n == 3) {
			say(p, "\"" + what + "\"", Formatting.RED);
			by.say("warn", 2F);
		} else if (n >= 5 && n % 2 == 1) {
			Vec3d from = by.getEyePos();
			for (ServerPlayerEntity q : war.world.getPlayers()) if (q.squaredDistanceTo(from) < 120 * 120) Net.sound(q, "gun_rifle", from, 4F, 1F);
			if (n >= 7) p.damage(war.world, Ballistics.source(war.world, Ballistics.BULLET, by), 6F);
			else say(p, "The shot goes over your head. The next one will not.", Formatting.RED);
			if (n == 7) alarm(war, c, null);
		}
	}

	private static void alarm(War war, Camp c, String s) {
		if (c.alarm > 30) return;
		c.alarm = 70;
		sound(war, c, "air_raid", 3F, 1.1F);
		if (s != null) for (ServerPlayerEntity p : mine(war, c)) quote(p, s);
	}

	/** Pliers, two fences, and a thicket between them. */
	private static void cutting(War war, Camp c, ServerPlayerEntity p, boolean dark) {
		UUID id = p.getUuid();
		boolean has = p.getMainHandStack().isOf(ModItems.PLIERS);
		BlockPos bar = null;
		if (has && p.isSneaking()) for (BlockPos b : BlockPos.iterateOutwards(p.getBlockPos(), 1, 1, 1)) if (war.world.getBlockState(b).isOf(Blocks.IRON_BARS)) {
			bar = b.toImmutable();
			break;
		}
		if (bar == null) {
			CUTTING.remove(id);
			return;
		}
		int n = CUTTING.merge(id, Squads.is(p, Job.ENGINEER) ? 2 : 1, Integer::sum);
		p.sendMessage(Text.literal("the wire " + "|".repeat(Math.min(20, n))).formatted(Formatting.YELLOW), true);
		war.world.playSound(null, bar, net.minecraft.sound.SoundEvents.BLOCK_CHAIN_BREAK, net.minecraft.sound.SoundCategory.BLOCKS, 0.35F, 1.4F);
		if (n < 14) return;
		CUTTING.remove(id);
		while (war.world.getBlockState(bar.down()).isOf(Blocks.IRON_BARS)) bar = bar.down();
		c.c.cut(bar);
		for (BlockPos b : BlockPos.iterate(bar.add(-1, 0, -1), bar.add(1, 1, 1))) if (war.world.getBlockState(b).isOf(com.doctornowhere.block.ModBlocks.BARBED_WIRE)) war.world.setBlockState(b, Blocks.AIR.getDefaultState());
		Skill.MECHANICS.learn(p, 8);
		say(p, "It is open. In the morning they will see it.", Formatting.GRAY);
	}

	/** Under the stove, on your stomach, with a spoon and a tin. */
	private static void digging(War war, Camp c, ServerPlayerEntity p, WarSave.Person me, boolean dark) {
		Compound k = c.c;
		UUID id = p.getUuid();
		if (!p.isSneaking()) {
			HANDS.remove(id);
			if (p.age % 60 < 20 && k.d.dug < Compound.LENGTH) p.sendMessage(Text.literal(!dark ? "Not while they can walk in." : k.d.dug == 0 ? "The boards under the stove are loose. Crouch to dig." : "Crouch to dig. " + (100 * k.d.dug / Compound.LENGTH) + "% of the way, " + k.d.boards + " boards.").formatted(Formatting.YELLOW), true);
			return;
		}
		if (k.d.dug >= Compound.LENGTH) return;
		if (!dark) {
			if (R.nextInt(12) == 0 && seen(war, c, p, false)) back(p, "In the middle of the day. With the door open.", true, true);
			return;
		}
		// boards first: they come out of the beds
		if (k.d.boards <= 0 && k.d.dug > Compound.DEEP) {
			int n = HANDS.merge(id, 1, Integer::sum);
			p.sendMessage(Text.literal("taking boards out of a bed " + "|".repeat(Math.min(20, n * 2))).formatted(Formatting.YELLOW), true);
			if (n < 10) return;
			HANDS.remove(id);
			k.d.boards += 3;
			war.world.playSound(null, p.getBlockPos(), net.minecraft.sound.SoundEvents.BLOCK_WOOD_BREAK, net.minecraft.sound.SoundCategory.BLOCKS, 0.4F, 0.8F);
			return;
		}
		int night = me.jailDug == war.day() ? me.jailAir : 0;
		int air = DnConfig.get().prison.nightDig;
		if (night >= air) {
			p.sendMessage(Text.literal("The candle has gone out, and there is no air left down there. Tomorrow night.").formatted(Formatting.GRAY), true);
			return;
		}
		me.jailDug = war.day();
		me.jailAir = night + 1;
		boolean others = c.prisoners.size() > 3; // one digs, one pulls the tin, one looks out of the window
		k.d.work += (others ? 1.25 : 0.7) * (Squads.is(p, Job.ENGINEER) ? 1.4 : 1) / Skill.MECHANICS.less(p, 0.03);
		p.swingHand(net.minecraft.util.Hand.MAIN_HAND, true);
		war.world.playSound(null, p.getBlockPos(), net.minecraft.sound.SoundEvents.BLOCK_GRAVEL_BREAK, net.minecraft.sound.SoundCategory.BLOCKS, 0.35F, 0.6F);
		double each = 100.0 / Compound.LENGTH * DnConfig.get().prison.tunnel * 4.2;
		p.sendMessage(Text.literal("digging, " + 100 * k.d.dug / Compound.LENGTH + "%. Air for " + (air - night) + " seconds more tonight. Earth: " + k.d.earth + " bags").formatted(Formatting.YELLOW), true);
		if (k.d.work < each) return;
		k.d.work = 0;
		k.dig();
		if (k.d.dug % 3 == 0) k.d.earth++;
		if (k.d.dug % 4 == 0 && k.d.dug > Compound.DEEP) k.d.boards--;
		Skill.MECHANICS.learn(p, 2);
		if (k.d.dug < Compound.LENGTH) return;
		k.through();
		for (ServerPlayerEntity q : mine(war, c)) say(q, "The last spadeful is grass. There is air coming down. Now, and quietly.", Formatting.GREEN);
		for (int i = 0; i < Math.min(5, c.prisoners.size()); i++) { // and they come too
			SoldierEntity s = c.prisoners.get(i);
			Roads.later(20 * (14 + i * 9), () -> {
				if (!s.isAlive() || s.isRemoved()) return;
				Vec3d e = Vec3d.ofBottomCenter(k.tunnel(Compound.LENGTH - 1).up());
				s.station(null, 1);
				s.requestTeleport(e.x, e.y, e.z);
				s.orders = e.add(R.nextInt(41) - 20, 0, -120);
				c.prisoners.remove(s);
				Roads.later(20 * 50, s::discard);
			});
		}
	}

	private static void show(War war, Camp c, ServerPlayerEntity p, WarSave.Person me) {
		if (com.doctornowhere.mission.Missions.of(p) != null) return;
		JsonObject o = new JsonObject();
		Hunt h = HUNTS.get(p.getUuid());
		long t = Math.floorMod(war.world.getTimeOfDay(), 24000L);
		if (h != null) {
			o.addProperty("t", "They are looking for you");
			o.addProperty("g", h.lost > 0 ? "They have lost your trail" : "Water, distance, and no straight lines");
			o.addProperty("s", h.left);
			o.addProperty("a", 3);
		} else if (me.solitary > 0) {
			o.addProperty("t", "The cell");
			o.addProperty("g", "They let you out when the time is up, or in the morning");
			o.addProperty("s", LOCKED.getOrDefault(p.getUuid(), DnConfig.get().prison.cellSeconds));
			o.addProperty("a", 0);
		} else {
			Hour x = hour(war.world);
			long end = switch (x) {
				case MORNING -> 700;
				case WORK -> 5200;
				case NOON -> 6500;
				case FREE -> 10700;
				case EVENING -> 11900;
				case LATE -> 13200;
				default -> 23300;
			};
			o.addProperty("t", "Day " + (war.day() - me.jailDay + 1) + ": " + x.title);
			o.addProperty("g", far(p, c.c) > 95 ? "Get away from here before they count" : x.goal);
			o.addProperty("s", Math.floorMod(end - t, 24000) / 20);
			o.addProperty("a", 0);
			if (x == Hour.MORNING || x == Hour.EVENING) {
				Vec3d s = c.c.spot(0, 0, 3);
				o.addProperty("x", s.x);
				o.addProperty("y", s.y);
				o.addProperty("z", s.z);
			}
		}
		o.addProperty("w", 0);
		Net.data(p, "mission", o.toString());
	}

	/** Into the stone hut. @param why what they say, or null @param cell whether he stays there @param tried whether he was trying to get away: then his name is a day further down the list */
	private static void back(ServerPlayerEntity p, String why, boolean cell, boolean tried) {
		War war = War.get();
		WarSave.Person me = war.person(p);
		Hunt h = HUNTS.remove(p.getUuid());
		if (h != null) callOff(h);
		Compound.Data d = war.save.jails.stream().filter(x -> x.site == me.jail).findFirst().orElse(null);
		if (d == null) return;
		if (cell) {
			me.solitary = 1;
			LOCKED.remove(p.getUuid());
			if (tried) me.jailTries++;
			AWAY.remove(p.getUuid());
			WARNED.remove(p.getUuid());
			Net.effect(p, "blackout", 70);
			CARRIED.put(p.getUuid(), 4);
			var inv = p.getInventory();
			for (int i = 0; i < inv.size(); i++) if (inv.getStack(i).isOf(ModItems.PLIERS)) inv.setStack(i, ItemStack.EMPTY); // that is where they look first
		} else put(p, new Compound(war, d).spot(-18, 1, 4), 0);
		if (why != null) say(p, why, Formatting.RED);
		enter(war, d);
	}

	// ---------------------------------------------------------------- the lights

	private static void lights(War war, Camp c, int t) {
		boolean on = c.hour == Hour.NIGHT || war.world.isNight() || c.alarm > 0 && !war.world.isDay();
		for (int i = 0; i < 4; i++) {
			BlockPos was = c.beam[i];
			if (!on) {
				if (was != null && war.world.getBlockState(was).isOf(Blocks.LIGHT)) war.world.setBlockState(was, Blocks.AIR.getDefaultState());
				c.beam[i] = null;
				continue;
			}
			int[] w = TOWERS[i];
			boolean man = c.guards.size() > i && c.guards.stream().anyMatch(s -> s.role() == Role.SNIPER && Math.abs(s.getX() - c.c.d.x - w[0]) < 4 && Math.abs(s.getZ() - c.c.d.z - w[1]) < 4);
			if (!man) continue; // nobody turns it
			// along the fence and across the square, slowly, and each at its own pace
			double a = t * (0.0105 + i * 0.0011) * (c.alarm > 0 ? 2 : 1) + i * 1.7, u = w[0] * 0.62 + Math.sin(a) * 15, v = w[1] * 0.55 + Math.sin(a * 0.63 + i) * 10;
			BlockPos p = c.c.at((int) Math.round(u), 1, (int) Math.round(v));
			if (!p.equals(was)) {
				if (was != null && war.world.getBlockState(was).isOf(Blocks.LIGHT)) war.world.setBlockState(was, Blocks.AIR.getDefaultState());
				c.beam[i] = p;
				if (war.world.getBlockState(p).isAir()) war.world.setBlockState(p, Blocks.LIGHT.getDefaultState().with(LightBlock.LEVEL_15, 15));
			}
			if (t % 6 == 0) {
				Vec3d from = c.c.spot(w[0] + (w[0] > 0 ? -2 : 2), 10.5, w[1] + (w[1] > 0 ? -1 : 1)), to = Vec3d.ofCenter(p), d = to.subtract(from);
				for (int k = 1; k < 9; k++) {
					Vec3d q = from.add(d.multiply(k / 9.0));
					war.world.spawnParticles(ParticleTypes.WHITE_ASH, q.x, q.y, q.z, 2, 0.12, 0.12, 0.12, 0);
				}
				war.world.spawnParticles(ParticleTypes.END_ROD, to.x, to.y - 0.6, to.z, 1, 1.1, 0.05, 1.1, 0);
			}
		}
	}

	// ---------------------------------------------------------------- the hunt

	private static void escaped(War war, Camp c, ServerPlayerEntity p, String how) {
		if (HUNTS.containsKey(p.getUuid())) return;
		AWAY.remove(p.getUuid());
		Hunt h = new Hunt();
		h.c = c.c;
		h.left = 60 * 6;
		h.head = (int) Math.max(18, 46 - DnConfig.get().prison.guards * 12);
		HUNTS.put(p.getUuid(), h);
		say(p, how, Formatting.RED);
		say(p, DnConfig.get().prison.dogs ? "They have dogs. Dogs lose a trail in water." : "They are coming after you.", Formatting.RED);
		sound(war, c, "air_raid", 4F, 1F);
		alarm(war, c, null);
	}

	private static void callOff(Hunt h) {
		h.men.forEach(net.minecraft.entity.Entity::discard);
		h.dogs.forEach(net.minecraft.entity.Entity::discard);
	}

	/** Whether he has got to people who are glad to see him. */
	private static boolean home(War war, ServerPlayerEntity p, WarSave.Person me) {
		WarMap.Site s = war.siteAt(p);
		return s != null && war.owner(s).ordinal() != me.jailSide && !war.angryTo(war.owner(s), p);
	}

	/** @return whether it is over */
	/** Somewhere to stand around there, however steep the country is. */
	private static java.util.Optional<Vec3d> footing(War war, Vec3d at, float height) {
		for (int i = 0; i < 24; i++) {
			int x = net.minecraft.util.math.MathHelper.floor(at.x + (i == 0 ? 0 : R.nextGaussian() * (2 + i * 0.6))), z = net.minecraft.util.math.MathHelper.floor(at.z + (i == 0 ? 0 : R.nextGaussian() * (2 + i * 0.6)));
			if (!war.world.isChunkLoaded(x >> 4, z >> 4)) continue;
			var v = Mc.standNear(war.world, new Vec3d(x + 0.5, war.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5), height);
			if (v.isPresent()) return v;
		}
		return Mc.standNear(war.world, at, height);
	}

	private static boolean hunt(War war, ServerPlayerEntity p, Hunt h) {
		WarSave.Person me = war.person(p);
		if (me.jail < 0 || !p.isAlive()) {
			callOff(h);
			return true;
		}
		h.left--;
		Vec3d at = Mc.pos(p);
		if (h.trail.isEmpty() || h.trail.getLast().squaredDistanceTo(at) > 9) h.trail.add(at);
		// a stream, for long enough
		h.wet = p.isTouchingWater() ? h.wet + 1 : Math.max(0, h.wet - 1);
		if (h.wet >= 6) {
			h.wet = 0;
			h.trail.clear();
			if (h.lost <= 0) say(p, "Somewhere behind you the dogs begin to run in circles.", Formatting.GREEN);
			h.lost = 45;
		}
		if (h.lost > 0) h.lost--;
		if (home(war, p, me) || far(p, h.c) > 900 || h.left <= 0 && h.men.stream().noneMatch(s -> s.isAlive() && s.squaredDistanceTo(p) < 50 * 50)) {
			callOff(h);
			free(war, p, me, home(war, p, me) ? "Somebody gives you a blanket and asks for your name." : "You have not heard the dogs for a long time.", false);
			return true;
		}
		if (h.head > 0) {
			h.head--;
			if (h.head == 0) {
				Vec3d from = h.trail.isEmpty() ? at : h.trail.getFirst();
				double a = Math.atan2(h.c.d.z - at.z, h.c.d.x - at.x);
				Vec3d back = from.squaredDistanceTo(at) > 50 * 50 && from.squaredDistanceTo(at) < 110 * 110 ? from : at.add(Math.cos(a) * 62, 0, Math.sin(a) * 62);
				Faction f = Faction.at(me.jailSide);
				int n = (int) Math.max(2, Math.round(3 * DnConfig.get().prison.guards));
				for (int i = 0; i < n; i++) {
					var v = footing(war, back.add(i * 1.6 - 2, 0, i % 2 * 2), 2F);
					SoldierEntity s = v.isEmpty() ? null : SoldierEntity.spawn(war.world, v.get(), f, i == 0 ? Role.OFFICER : Role.REGULAR, -3);
					if (s == null) continue;
					s.foe = q -> q == p;
					h.men.add(s);
				}
				if (DnConfig.get().prison.dogs) for (int i = 0; i < 2; i++) {
					var v = footing(war, back.add(i * 2 - 1, 0, -2), 1.2F);
					WolfEntity d = v.isEmpty() ? null : net.minecraft.entity.EntityType.WOLF.create(war.world, net.minecraft.entity.SpawnReason.EVENT);
					if (d == null) continue;
					d.refreshPositionAndAngles(v.get().x, v.get().y, v.get().z, 0, 0);
					d.addCommandTag("camp_dog");
					war.world.spawnEntity(d);
					h.dogs.add(d);
				}
				if (h.men.isEmpty()) h.head = 10;
			}
			return false;
		}
		h.men.removeIf(s -> !s.isAlive() || s.isRemoved());
		h.dogs.removeIf(s -> !s.isAlive() || s.isRemoved());
		if (h.men.isEmpty() && h.left > 40) h.head = 40; // there are more of them
		// the dogs follow where he has been, and the others follow the dogs
		Vec3d lead = h.dogs.isEmpty() ? h.men.isEmpty() ? null : Mc.pos(h.men.getFirst()) : Mc.pos(h.dogs.getFirst());
		if (lead == null) return false;
		Vec3d l = lead;
		while (h.trail.size() > 1 && h.trail.getFirst().squaredDistanceTo(l) < 6 * 6) h.trail.removeFirst();
		Vec3d to = h.lost > 0 ? l.add(R.nextInt(25) - 12, 0, R.nextInt(25) - 12) : h.trail.isEmpty() ? at : h.trail.getFirst();
		for (WolfEntity d : h.dogs) {
			double q = d.squaredDistanceTo(p);
			if (h.lost <= 0 && q < 14 * 14) {
				d.setTarget(p);
				if (q < 5 && h.left % 2 == 0) d.tryAttack(war.world, p);
			} else {
				d.setTarget(null);
				d.getNavigation().startMovingTo(to.x, to.y, to.z, 1.25);
			}
			if (h.left % 7 == 0) for (ServerPlayerEntity o : war.world.getPlayers()) if (o.squaredDistanceTo(d) < 90 * 90) Net.sound(o, "minecraft:entity.wolf.growl", Mc.pos(d), 3F, 0.8F);
		}
		for (SoldierEntity s : h.men) if (s.getTarget() == null) {
			s.station(null, 1);
			s.getNavigation().startMovingTo(l.x, l.y, l.z, 1.15);
		}
		// too far behind: they come by another road
		if (h.lost <= 0 && l.squaredDistanceTo(at) > 120 * 120 && h.left > 60 && R.nextInt(8) == 0) {
			callOff(h);
			h.men.clear();
			h.dogs.clear();
			h.head = 14;
			h.trail.clear();
		}
		return false;
	}

	// ---------------------------------------------------------------- out

	private static void exchanged(War war, ServerPlayerEntity p, WarSave.Person me) {
		Net.effect(p, "blackout", 60);
		Faction mine = me.faction == null ? null : Faction.byId(me.faction);
		WarMap.Site best = null;
		for (WarMap.Site s : war.map.sites) if (war.owner(s).ordinal() != me.jailSide && !war.town(s).overrun && (mine == null ? !war.angryTo(war.owner(s), p) : war.owner(s) == mine) && (best == null || s.distance(p.getX(), p.getZ()) < best.distance(p.getX(), p.getZ()))) best = s;
		WarMap.Site to = best == null ? war.map.nearest(p.getX(), p.getZ()) : best;
		Roads.later(30, () -> {
			if (me.jail < 0 || p.isDisconnected()) return;
			Vec3d at = ground(war, to);
			p.fallDistance = 0;
			Survival.safeFor(p, 200);
			if (p.getEntityWorld() == war.world) put(p, at, 180);
			else p.teleportTo(new net.minecraft.world.TeleportTarget(war.world, at, Vec3d.ZERO, 180F, 0F, net.minecraft.world.TeleportTarget.NO_OP));
			for (int t : new int[]{10, 30, 60, 120}) Roads.later(t, () -> { // and if the ground was not there after all
				if (p.isAlive() && p.getEntityWorld() == war.world && p.getY() < at.y - 9 && Math.hypot(p.getX() - at.x, p.getZ() - at.z) < 60) {
					p.fallDistance = 0;
					put(p, ground(war, to), 180);
				}
			});
			giveBack(p, me);
			free(war, p, me, "One name for another. They have even folded your clothes.", false);
			Scenes.text(p, "Exchanged", to.name(), 110, 0xD8C890);
		});
	}

	/** Firm ground in the middle of a town, which nobody may have seen yet. */
	private static Vec3d ground(War war, WarMap.Site to) {
		int x = to.x() + 3, z = to.z() + 9;
		war.world.getChunk(x >> 4, z >> 4); // the height of ground that is not there is the bottom of the world
		int y = war.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
		if (y <= war.world.getBottomY() + 2) y = war.map.height(war.world, to);
		Vec3d at = new Vec3d(x + 0.5, y, z + 0.5);
		return Mc.standNear(war.world, at, 2F).orElse(at);
	}

	/** At once, with everything he had, and to a town that has nothing against him. @return whether there was anything to let him out of */
	public static boolean letGo(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || war.person(p).jail < 0) return false;
		CARRIED.remove(p.getUuid());
		exchanged(war, p, war.person(p));
		return true;
	}

	/** @param raid whether the box in the office is close by */
	private static void free(War war, ServerPlayerEntity p, WarSave.Person me, String how, boolean raid) {
		int side = me.jailSide;
		long days = war.day() - me.jailDay;
		me.jail = -1;
		me.solitary = me.jailTries = me.jailMissed = 0;
		me.letGo = war.world.getTime();
		LOCKED.remove(p.getUuid());
		QUIET.remove(p.getUuid());
		THROWN.remove(p.getUuid());
		AWAY.remove(p.getUuid());
		WARNED.remove(p.getUuid());
		SEEN.remove(p.getUuid());
		Hunt h = HUNTS.remove(p.getUuid());
		if (h != null || how.equals("You are out.")) com.doctornowhere.story.Story.did(p, "escaped");
		if (h != null) callOff(h);
		Net.data(p, "mission", "{}");
		say(p, how, Formatting.GREEN);
		if (!me.jailed.isEmpty()) say(p, raid ? "Your things are in the chest in the office, outside the gate." : "Your things are still in the office of that camp. If you ever want them back, bring friends.", Formatting.GRAY);
		if (!me.jailed.isEmpty() || raid) {
			Scenes.text(p, "Free", days <= 0 ? "" : days == 1 ? "after one night" : "after " + days + " nights", 110, 0xD8C890);
			Life.reward(p, (int) (45 * DnConfig.get().missions.pay));
			war.news(p.getGameProfile().name() + " has got away from a camp of " + War.title(Faction.at(side)) + ". Somebody there will have to explain that.");
		}
		p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.RESISTANCE, 200, 1));
	}

	/** The chest in the office. @return whether it was that one */
	public static boolean box(ServerPlayerEntity p, BlockPos at) {
		War war = War.get();
		if (war == null || p.getEntityWorld() != war.world) return false;
		for (Compound.Data d : war.save.jails) if (new Compound(war, d).at(-12, 1, 24).equals(at)) {
			WarSave.Person me = war.person(p);
			if (me.jailed.isEmpty()) {
				p.sendMessage(Text.literal("Boxes with names on them. None of them is yours."), true);
				return true;
			}
			giveBack(p, me);
			say(p, "All of it is here, with a label on it.", Formatting.GREEN);
			return true;
		}
		return false;
	}

	/** Money for a name on the list. */
	public static void ransom(ServerPlayerEntity by, ServerPlayerEntity who) {
		War war = War.get();
		if (war == null || !held(who)) {
			say(by, "Nobody holds them.", Formatting.GRAY);
			return;
		}
		WarSave.Person me = war.person(who);
		int price = (int) (70 * DnConfig.get().missions.pay);
		WarMap.Site s = war.siteAt(by);
		if (s == null || war.angryTo(war.owner(s), by)) {
			say(by, "Ask in a town. Somebody there knows somebody who knows them.", Formatting.GRAY);
			return;
		}
		if (!Life.pay(by, Items.EMERALD, price)) {
			say(by, "They want " + price + " emeralds for " + who.getGameProfile().name() + ".", Formatting.GRAY);
			return;
		}
		say(by, "\"It may take until morning.\"", Formatting.GRAY);
		me.jailDay = war.day() - 1000;
		say(who, "Somebody has paid for you. In the morning they will read your name.", Formatting.GREEN);
	}

	private static final Map<UUID, Integer> KNEEL = new HashMap<>();

	/** Empty hands, on your knees, in front of them. */
	private static void surrender(ServerPlayerEntity p, War war) {
		if (!p.isSneaking() || !p.getMainHandStack().isEmpty() || !p.getOffHandStack().isEmpty() || p.isCreative() || p.isSpectator() || com.doctornowhere.mission.Missions.of(p) != null) {
			KNEEL.remove(p.getUuid());
			return;
		}
		SoldierEntity by = null;
		for (SoldierEntity s : war.world.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(26), s -> s.isAlive() && s.role().fights && s.getTarget() == p && s.faction() != Faction.FORSAKEN && !s.faction().players())) by = s;
		if (by == null) {
			KNEEL.remove(p.getUuid());
			return;
		}
		int n = KNEEL.merge(p.getUuid(), 1, Integer::sum);
		if (n == 1) p.sendMessage(Text.literal("Stay like that and they will take you alive.").formatted(Formatting.YELLOW), true);
		if (n >= 4) {
			KNEEL.remove(p.getUuid());
			take(p, by.faction());
		}
	}

	/** For the test. */
	public static String describe(ServerPlayerEntity p) {
		War war = War.get();
		WarSave.Person me = war.person(p);
		Camp c = CAMPS.get(me.jail);
		Hunt h = HUNTS.get(p.getUuid());
		return me.jail < 0 ? "free" : "prisoner of " + Faction.at(me.jailSide).id + " since day " + me.jailDay + ", tries " + me.jailTries + ", cell " + me.solitary + (c == null ? ", no camp" : ", " + (c.build >= 0 ? "being built" : hour(war.world) + ", " + c.guards.size() + " guards, " + c.prisoners.size() + " others, " + (int) far(p, c.c) + " from the middle, tunnel " + c.c.d.dug + " of " + Compound.LENGTH + ", earth " + c.c.d.earth + ", boards " + c.c.d.boards)) + (h == null ? "" : ", hunted by " + h.men.size() + " and " + h.dogs.size() + " dogs, " + h.left + " s left" + (h.lost > 0 ? ", trail lost" : ""));
	}

	/** Out of there without another word. For the tests, and for whoever runs the server. */
	public static void release(ServerPlayerEntity p) {
		War war = War.get();
		if (war != null && held(p)) free(war, p, war.person(p), "The gate is open.", true);
	}

	public static Compound compound(ServerPlayerEntity p) {
		Camp c = CAMPS.get(War.get().person(p).jail);
		return c == null ? null : c.c;
	}
}
