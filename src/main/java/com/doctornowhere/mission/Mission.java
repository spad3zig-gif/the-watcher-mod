package com.doctornowhere.mission;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.CorpseEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.GunItem;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Life;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap.Site;
import com.google.gson.JsonObject;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** One piece of work for a few people, from the moment somebody says yes until they are paid. */
public abstract class Mission {
	public enum State { ON, WON, LOST }

	protected War war;
	protected ServerWorld w;
	public Missions.Kind kind;
	/** Who pays, and who will not like it. */
	public Faction side, foe;
	public Site from, to;
	protected Random r;
	protected Props props;
	public final Set<UUID> crew = new LinkedHashSet<>();
	/** The middle of it, on the ground. */
	public Vec3d place;
	protected State state = State.ON;
	/** Seconds since everything was put there, and since it was taken on. */
	protected int t, age, ended, step;
	protected boolean staged;
	/** Seconds that are left, or -1. */
	protected int left = -1;
	/** Whether they know, and how close they are to knowing. */
	protected boolean alarm;
	protected double notice;
	protected int downs, bonus;
	protected final List<String> extras = new ArrayList<>();
	protected final List<SoldierEntity> foes = new ArrayList<>(), friends = new ArrayList<>(), hands = new ArrayList<>();
	protected final List<WatcherEntity> beasts = new ArrayList<>();
	protected final List<Entity> things = new ArrayList<>();
	private final Set<UUID> fallen = new java.util.HashSet<>();
	protected String goal = "";
	protected Vec3d target;
	protected int done, need;
	private double work;
	private String working;
	private int away, idle, moved;

	/** Everything that is there when they come close. */
	protected abstract void stage();

	/** Once a second from then on. */
	protected abstract void second();

	/** Before anybody is near, once a second. */
	protected void before() {
		goal = "Go there";
		target = place;
	}

	/** Whether they are not supposed to be seen. */
	protected boolean quiet() {
		return false;
	}

	/** Whether soldiers of their own side come along when there are only one or two of them. */
	protected boolean helped() {
		return !quiet();
	}

	// ---------------------------------------------------------------- the clock

	final void tick() {
		if (state != State.ON) {
			ended++;
			if (ended % 5 == 1) leave();
			return;
		}
		age++;
		List<ServerPlayerEntity> on = crew();
		if (on.isEmpty()) {
			if (++idle > 120) lose("Nobody was there any more.");
			return;
		}
		idle = 0;
		for (ServerPlayerEntity p : on) if (Survival.isDown(p) || !p.isAlive()) {
			if (fallen.add(p.getUuid())) downs++;
		} else fallen.remove(p.getUuid());
		if (!staged) {
			before();
			if (at(place, 96) && loaded(place, 34)) {
				if (!settle()) {
					Vec3d other = moved++ < 4 ? Missions.find(war, from, r.nextDouble() * Math.PI * 2, kind.distance * (0.7 + r.nextDouble() * 0.6), new java.util.Random(r.nextLong())) : null;
					if (other == null) {
						lose("There was nothing there. It happens.");
						return;
					}
					place = other;
					radio("Not there, somebody has it wrong. It is at " + (int) other.x + ", " + (int) other.z + ".");
					return;
				}
				staged = true;
				stage();
				if (helped()) come(on);
			} else if (age > 60 * 40) lose("It took too long. Somebody else went.");
		} else {
			t++;
			foes.removeIf(s -> s.isRemoved());
			if (left > 0) left--;
			if (quiet() && !alarm) watch(on);
			second();
			lead(on);
			if (state == State.ON && on.stream().allMatch(p -> p.squaredDistanceTo(place) > 330 * 330 && (target == null || p.squaredDistanceTo(target) > 330 * 330))) {
				if (++away == 20) tell("You are leaving. Go back, or it is over.", Formatting.RED);
				if (away > 60) lose("You left.");
			} else away = 0;
		}
		if (state == State.ON) show(on);
	}

	private void show(List<ServerPlayerEntity> on) {
		for (ServerPlayerEntity p : on) {
			JsonObject o = new JsonObject();
			o.addProperty("t", kind.title);
			o.addProperty("g", goal);
			if (target != null) {
				o.addProperty("x", target.x);
				o.addProperty("y", target.y);
				o.addProperty("z", target.z);
			}
			if (need > 0) {
				o.addProperty("d", done);
				o.addProperty("n", need);
			}
			if (left >= 0) o.addProperty("s", left);
			o.addProperty("a", !quiet() || !staged ? 0 : alarm ? 3 : notice > 55 ? 2 : notice > 15 ? 1 : 0);
			o.addProperty("w", work > 0 ? Math.min(1, work) : 0);
			Net.data(p, "mission", o.toString());
		}
		work = working == null ? 0 : work;
		working = null;
	}

	// ---------------------------------------------------------------- who is in it

	/** Whoever is alive, connected and in this world. */
	public List<ServerPlayerEntity> crew() {
		List<ServerPlayerEntity> out = new ArrayList<>();
		for (UUID u : crew) {
			ServerPlayerEntity p = war.server.getPlayerManager().getPlayer(u);
			if (p != null && p.isAlive() && p.getEntityWorld() == w && !p.isSpectator()) out.add(p);
		}
		return out;
	}

	protected boolean at(Vec3d v, double reach) {
		for (ServerPlayerEntity p : crew()) if (Math.hypot(p.getX() - v.x, p.getZ() - v.z) < reach) return true;
		return false;
	}

	protected ServerPlayerEntity nearest(Vec3d v) {
		ServerPlayerEntity best = null;
		for (ServerPlayerEntity p : crew()) if (best == null || p.squaredDistanceTo(v) < best.squaredDistanceTo(v)) best = p;
		return best;
	}

	protected void tell(String s, Formatting... f) {
		for (ServerPlayerEntity p : crew()) p.sendMessage(Text.literal(s).formatted(f.length == 0 ? new Formatting[]{Formatting.GOLD} : f), false);
	}

	/** On the radio, from whoever pays. */
	protected void radio(String s) {
		for (ServerPlayerEntity p : crew()) {
			Net.sound(p, "radio", p.getEyePos(), 0.5F, 1.1F);
			p.sendMessage(Text.literal("[" + War.title(side) + "] ").formatted(Formatting.GOLD).append(Text.literal(s).formatted(Formatting.GRAY)), false);
		}
	}

	protected void sound(String id, Vec3d at, float volume, float pitch, double reach) {
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(at) < reach * reach) Net.sound(p, id, at, volume, pitch);
	}

	/** More of them when there are more of you. */
	protected int more(int base, double each) {
		return Math.max(1, (int) Math.round((base + each * (crew.size() - 1)) * switch (DnConfig.get().war.difficulty) {
			case "story" -> 0.75;
			case "nightmare" -> 1.35;
			default -> 1;
		}));
	}

	// ---------------------------------------------------------------- places

	protected Vec3d ground(double x, double z) {
		return new Vec3d(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
	}

	/** The same, but not in a pond. */
	protected Vec3d dry(Vec3d c, double angle, double distance) {
		for (int i = 0; i < 14; i++) {
			Vec3d v = around(c, angle + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * 0.45, i < 8 ? distance : distance + 5);
			BlockPos b = BlockPos.ofFloored(v);
			if (w.getFluidState(b).isEmpty() && w.getFluidState(b.down()).isEmpty() && w.getFluidState(b.up()).isEmpty() && Math.abs(v.y - c.y) < 7) return v;
		}
		return c;
	}

	protected Vec3d around(Vec3d c, double angle, double distance) {
		return ground(c.x + Math.cos(angle) * distance, c.z + Math.sin(angle) * distance);
	}

	protected boolean loaded(Vec3d v, int reach) {
		for (int a = -reach; a <= reach; a += reach) for (int b = -reach; b <= reach; b += reach) if (!w.isChunkLoaded((int) Math.floor(v.x + a) >> 4, (int) Math.floor(v.z + b) >> 4)) return false;
		return true;
	}

	/** Moves it a little until there is nothing of anybody's in the way. */
	private boolean settle() {
		if (!moves()) return true;
		for (int i = 0; i < 44; i++) {
			double a = i * 2.4, d = i * 1.5;
			if (!loaded(place.add(Math.cos(a) * d, 0, Math.sin(a) * d), 18)) continue;
			Vec3d c = around(place, a, d);
			if (free(c, 11)) {
				place = c;
				return true;
			}
		}
		return false;
	}

	/** Whether it can be put somewhere a few steps further on. */
	protected boolean moves() {
		return true;
	}

	/** Dry ground that nobody has built on. */
	protected boolean free(Vec3d c, int reach) {
		int low = 999, high = -999, wet = 0, odd = 0, all = 0;
		for (int a = -reach; a <= reach; a += 2) for (int b = -reach; b <= reach; b += 2) {
			BlockPos p = BlockPos.ofFloored(ground(c.x + a, c.z + b));
			low = Math.min(low, p.getY());
			high = Math.max(high, p.getY());
			all++;
			for (int k = -1; k < 3; k++) {
				var s = w.getBlockState(p.up(k));
				if (!s.getFluidState().isEmpty()) {
					if (Math.abs(a) < 6 && Math.abs(b) < 6) return false;
					wet++;
					break;
				}
				if (com.doctornowhere.campaign.Growth.natural(s)) continue;
				if (s.hasBlockEntity() || !s.isOf(net.minecraft.block.Blocks.MOSSY_COBBLESTONE) && !s.isOf(net.minecraft.block.Blocks.ICE) && !s.isIn(net.minecraft.registry.tag.BlockTags.SMALL_FLOWERS) && ++odd > 2) return false; // somebody has built here
			}
		}
		if (high - low > 9 || wet * 6 > all) return false;
		for (ServerPlayerEntity p : w.getPlayers()) for (var h : HorrorDirector.get().data(p).homes) if (Math.hypot(h.x - c.x, h.z - c.z) < 60) return false;
		return war.map.near(c.x, c.z, 12) == null;
	}

	// ---------------------------------------------------------------- people and things

	/** Somewhere near there where somebody can stand: a tree or a boulder is no reason to stay at home. */
	private java.util.Optional<Vec3d> room(Vec3d want) {
		var at = Mc.standNear(w, want, 2F);
		for (int i = 0; i < 24 && at.isEmpty(); i++) {
			double a = i * 2.4, d = 1.5 + i * 0.35;
			at = Mc.standNear(w, ground(want.x + Math.cos(a) * d, want.z + Math.sin(a) * d), 2F);
		}
		return at;
	}

	protected SoldierEntity foe(Role role, Vec3d want) {
		var at = room(want);
		SoldierEntity s = at.isEmpty() ? null : SoldierEntity.spawn(w, at.get(), foe, role, -3);
		if (s == null) return null;
		s.foe = p -> crew.contains(p.getUuid()) && (alarm || !quiet());
		s.station(at.get(), 0.8);
		foes.add(s);
		return s;
	}

	protected SoldierEntity friend(Role role, Vec3d want) {
		var at = room(want);
		SoldierEntity s = at.isEmpty() ? null : SoldierEntity.spawn(w, at.get(), side, role, -3);
		if (s == null) return null;
		s.foe = p -> false;
		s.station(at.get(), 1);
		friends.add(s);
		return s;
	}

	/** Somebody of that side who has nothing to do with the fighting. */
	protected SoldierEntity person(Faction f, Role role, Vec3d want) {
		var at = room(want);
		SoldierEntity s = at.isEmpty() ? null : SoldierEntity.spawn(w, at.get(), f, role, -3);
		if (s == null) return null;
		s.foe = p -> false;
		things.add(s);
		return s;
	}

	protected WatcherEntity beast(Creature c, Vec3d want, WatcherEntity.Mode mode) {
		List<ServerPlayerEntity> on = crew();
		var at = Mc.standNear(w, want, c.height);
		if (on.isEmpty() || at.isEmpty() || !DnConfig.get().creature(c).enabled) return null;
		WatcherEntity m = HorrorDirector.get().spawn(on.get(r.nextInt(on.size())), c, at.get(), mode, 20 * 60 * 6, true);
		if (m != null) beasts.add(m);
		return m;
	}

	protected VehicleEntity vehicle(VehicleEntity.Kind k, Faction f, Vec3d at, float yaw) {
		VehicleEntity v = VehicleEntity.spawn(w, at, k, f, yaw);
		if (v != null) things.add(v);
		return v;
	}

	protected static boolean up(SoldierEntity s) {
		return s != null && s.isAlive() && !s.isRemoved() && s.stance() != SoldierEntity.DOWN && s.stance() != SoldierEntity.SURRENDER;
	}

	protected int standing(List<SoldierEntity> l) {
		return (int) l.stream().filter(Mission::up).count();
	}

	/** A camp: tents in a half circle, a fire, a wall of sandbags, people at the fire and people walking round it. */
	protected void camp(int tents, int people) {
		props.clearing(place.x, place.z, 15);
		double face = Math.atan2(from.z() - place.z, from.x() - place.x);
		props.fire(place.x, place.z);
		for (int i = 0; i < tents; i++) {
			double a = face + Math.PI + (i - (tents - 1) / 2.0) * 0.95;
			var open = net.minecraft.util.math.Direction.getFacing(-Math.cos(a), 0, -Math.sin(a));
			props.tent(place.x + Math.cos(a) * 9, place.z + Math.sin(a) * 9, open, i % 2 == 0 ? net.minecraft.block.Blocks.GREEN_WOOL : net.minecraft.block.Blocks.BROWN_WOOL);
		}
		for (int i = 0; i < 9; i++) {
			double a = face + (i - 4) * 0.17;
			if (i != 4) props.on(place.x + Math.cos(a) * 13, place.z + Math.sin(a) * 13, com.doctornowhere.block.ModBlocks.SANDBAGS.getDefaultState());
		}
		props.lamp(place.x + Math.cos(face + 0.8) * 7, place.z + Math.sin(face + 0.8) * 7);
		for (int i = 0; i < people; i++) {
			boolean walks = i % 2 == 1;
			SoldierEntity s = foe(i == 0 ? Role.GUNNER : i % 5 == 3 ? Role.ELITE : Role.REGULAR, around(place, i * 2.1, walks ? 15 : 4));
			if (s != null && walks) rounds.add(s);
			else if (s != null) s.setBodyYaw((float) (i * 120));
		}
	}

	/** Those who walk round the camp. */
	protected final List<SoldierEntity> rounds = new ArrayList<>();

	protected void walk(double radius) {
		if (t % 7 != 1) return;
		int i = 0;
		for (SoldierEntity s : rounds) if (up(s) && s.getTarget() == null) {
			double a = t * 0.045 + i++ * Math.PI * 2 / Math.max(1, rounds.size());
			s.station(around(place, a, radius), 0.65);
		}
	}

	/** Soldiers who come along when there are too few of you, and more of them for a leader. */
	private void come(List<ServerPlayerEntity> on) {
		boolean leader = on.stream().anyMatch(p -> Squads.is(p, Job.LEADER));
		int n = Math.max(0, 3 - on.size()) + (leader ? 2 : 0);
		if (!DnConfig.get().missions.helpers) n = 0;
		ServerPlayerEntity p = on.get(0);
		for (int i = 0; i < n; i++) {
			SoldierEntity s = friend(i == 1 ? Role.MEDIC : Role.REGULAR, Mc.around(p, 160 + i * 20, 7));
			if (s == null) continue;
			friends.remove(s);
			s.outfit(2, i == 0);
			hands.add(s);
		}
		if (!hands.isEmpty()) tell(hands.size() == 1 ? "One of theirs is waiting for you here. He goes where you go." : hands.size() + " of theirs are waiting for you here. They go where you go.", Formatting.GRAY);
	}

	private void lead(List<ServerPlayerEntity> on) {
		hands.removeIf(s -> !s.isAlive() || s.isRemoved());
		if (hands.isEmpty() || t % 2 == 0) return;
		ServerPlayerEntity p = on.stream().filter(x -> Squads.is(x, Job.LEADER)).findFirst().orElse(on.get(0));
		String o = Missions.order(p);
		int i = 0;
		for (SoldierEntity s : hands) if (up(s)) {
			i++;
			if (o.equals("hold")) continue;
			follow(s, p, i, o.equals("attack") ? -7 : 3.5);
		}
	}

	/** How close a follower has come so far, and when that was: one who is stuck behind a wall or water must not hold everybody up. */
	private final java.util.Map<java.util.UUID, double[]> behind = new java.util.HashMap<>();

	/** A few steps behind somebody, or in front with a negative distance. */
	protected void follow(SoldierEntity s, ServerPlayerEntity p, int i, double back) {
		double a = Math.toRadians(p.getYaw()), side = (i % 2 == 0 ? 1 : -1) * (1.5 + i * 0.7);
		Vec3d at = new Vec3d(p.getX() + Math.sin(a) * back - Math.cos(a) * side, p.getY(), p.getZ() - Math.cos(a) * back - Math.sin(a) * side);
		if (s.squaredDistanceTo(p) > 40 * 40 && !Mc.watched(w, Mc.pos(s))) Mc.standNear(w, Mc.around(p, 180, 12), 2F).ifPresent(q -> s.refreshPositionAndAngles(q.x, q.y, q.z, 0, 0));
		double d = Math.sqrt(s.squaredDistanceTo(p));
		double[] m = behind.computeIfAbsent(s.getUuid(), u -> new double[]{d, t});
		if (d < 9 || d < m[0] - 1.5) {
			m[0] = Math.max(d, 9);
			m[1] = t;
		} else if (d > m[0] + 6) m[0] = d;
		if (t - m[1] > (Mc.watched(w, Mc.pos(s)) ? 20 : 8)) {
			m[0] = 9;
			m[1] = t;
			Mc.standNear(w, Mc.around(p, 180, 9), 2F).ifPresent(q -> s.refreshPositionAndAngles(q.x, q.y, q.z, s.getYaw(), 0));
		}
		s.station(at, s.squaredDistanceTo(p) > 14 * 14 ? 1.5 : 1.15);
	}

	// ---------------------------------------------------------------- hands on something

	/**
	 * Crouch next to something for so many seconds. @return whether it is done
	 */
	protected boolean work(Vec3d at, double reach, int seconds, String what) {
		ServerPlayerEntity by = null;
		boolean close = false;
		for (ServerPlayerEntity p : crew()) if (p.squaredDistanceTo(at) < reach * reach && !Survival.isDown(p)) {
			close = true;
			if (p.isSneaking()) by = p;
		}
		if (by == null) {
			if (close) {
				for (ServerPlayerEntity p : crew()) if (p.squaredDistanceTo(at) < reach * reach) p.sendMessage(Text.literal("Crouch: " + what).formatted(Formatting.YELLOW), true);
			}
			return false;
		}
		if (working == null && work >= 1) work = 0;
		working = what;
		boolean care = what.startsWith("treat") || what.startsWith("bandage");
		work += (Squads.is(by, care ? Job.MEDIC : Job.ENGINEER) ? 2.0 : 1.0) / Math.max(1, seconds) / (care ? Skill.MEDICINE : Skill.MECHANICS).less(by, 0.05);
		by.swingHand(net.minecraft.util.Hand.MAIN_HAND, true);
		sound("minecraft:block.smithing_table.use", at, 0.5F, 1.4F + r.nextFloat() * 0.3F, 14);
		by.sendMessage(Text.literal(what + " " + "|".repeat(Math.min(20, (int) (work * 20)))).formatted(Formatting.YELLOW), true);
		if (work < 1) return false;
		(care ? Skill.MEDICINE : Skill.MECHANICS).learn(by, 5);
		return true;
	}

	protected void clearWork() {
		work = 0;
		working = null;
	}

	// ---------------------------------------------------------------- being seen

	private void watch(List<ServerPlayerEntity> on) {
		double most = 0;
		for (SoldierEntity s : foes) if (up(s)) {
			for (ServerPlayerEntity p : on) {
				double reach = seen(p), d = s.distanceTo(p);
				if (d > reach) continue;
				Vec3d look = s.getRotationVector(0, s.getHeadYaw()), way = p.getEyePos().subtract(s.getEyePos()).normalize();
				if (d > 4 && look.dotProduct(way) < 0.25 || !s.canSee(p)) continue;
				most = Math.max(most, 12 + 45 * (1 - d / reach));
				if (r.nextInt(3) == 0) s.getLookControl().lookAt(p);
			}
			if (s.hurtTime > 0) most = 100; // he is still able to shout
		}
		notice = most > 0 ? notice + most : Math.max(0, notice - 7);
		if (notice >= 100) raise();
	}

	/** From how far somebody can be made out. */
	public static double seen(ServerPlayerEntity p) {
		boolean dark = p.getEntityWorld().getLightLevel(p.getBlockPos()) < 6;
		return 30 * (p.isSneaking() ? 0.45 : 1) * (dark ? 0.6 : 1) * (p.isSprinting() ? 1.25 : 1) * Skills.shows(p);
	}

	/** Somebody has shot, or something has gone off. */
	public void heard(Vec3d at, LivingEntity by, boolean silent) {
		if (state != State.ON || !staged || !quiet() || alarm || !(by instanceof ServerPlayerEntity p) || !crew.contains(p.getUuid())) return;
		for (SoldierEntity s : foes) if (up(s) && s.squaredDistanceTo(at) < (silent ? 9 * 9 : 75 * 75)) {
			raise();
			return;
		}
	}

	protected void raise() {
		if (alarm) return;
		alarm = true;
		notice = 100;
		sound("minecraft:block.bell.use", place, 4F, 1.3F, 110);
		tell("They know you are here.", Formatting.RED);
		for (SoldierEntity s : foes) if (up(s)) {
			s.station(null, 1);
			ServerPlayerEntity p = nearest(Mc.pos(s));
			if (p != null && s.squaredDistanceTo(p) < 70 * 70) s.setTarget(p);
		}
		foes.stream().filter(Mission::up).findFirst().ifPresent(s -> s.say("warn", 2F));
	}

	// ---------------------------------------------------------------- how it ends

	protected void win(String how) {
		if (state != State.ON) return;
		state = State.WON;
		Missions.won(this, how);
		if (quiet() && !alarm) {
			bonus += 30;
			extras.add("nobody noticed");
		}
		if (downs == 0) {
			bonus += 10;
			extras.add("nobody went down");
		}
		for (ServerPlayerEntity p : crew()) {
			double much = kind.pay * DnConfig.get().missions.pay * (1 + bonus / 100.0) * (1 + 0.04 * Skill.TRADE.of(p));
			int pay = Math.max(1, (int) Math.round(much));
			Life.reward(p, pay);
			war.standing(p, side, 14);
			if (foe != null && war.rivals(side, foe) && foe != Faction.FORSAKEN) war.standing(p, foe, -4);
			Skill.TRADE.learn(p, 14);
			Net.data(p, "mission", "{}");
			Net.sound(p, "battle_won", p.getEyePos(), 0.6F, 1.1F);
			Scenes.text(p, kind.title, pay + " emeralds", 110, 0xD8C890);
			p.sendMessage(Text.literal(how).formatted(Formatting.GRAY, Formatting.ITALIC), false);
			p.sendMessage(Text.literal(pay + " emeralds" + (extras.isEmpty() ? "" : ", with something extra: " + String.join(", ", extras) + ".")).formatted(Formatting.GOLD), false);
			for (ItemStack s : Missions.prize(this, r)) if (!p.giveItemStack(s)) p.dropItem(s, false);
			war.person(p).missions++;
			com.doctornowhere.story.Story.did(p, "mission");
			com.doctornowhere.story.Story.did(p, "work");
		}
		for (ServerPlayerEntity p : crew()) if (side.id.equals(war.person(p).faction)) { // once for all of them
			com.doctornowhere.story.Ending.job(p, side, foe);
			break;
		}
		war.news(war.title(side) + ": " + how);
	}

	protected void lose(String why) {
		if (state != State.ON) return;
		state = State.LOST;
		for (ServerPlayerEntity p : crew()) {
			Net.data(p, "mission", "{}");
			Net.sound(p, "battle_lost", p.getEyePos(), 0.5F, 1F);
			Scenes.text(p, kind.title, why, 100, 0x8A1010);
			war.standing(p, side, -2);
		}
	}

	/** People walk off when it is over, and are gone once nobody looks. */
	private void leave() {
		props.let();
		List<Entity> all = new ArrayList<>(things);
		all.addAll(foes);
		all.addAll(friends);
		all.addAll(hands);
		for (Entity e : all) {
			if (e.isRemoved()) continue;
			if (e instanceof SoldierEntity s && s.isAlive()) s.station(null, 1);
			if (e instanceof VehicleEntity v && v.hasPlayerRider()) continue;
			boolean near = false;
			for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(e) < (Mc.isLookingAt(p, e, 0.3) ? 90 * 90 : 22 * 22)) near = true;
			if (!near || ended > 60 * 5) e.discard();
		}
		for (WatcherEntity b : beasts) if (b.isAlive() && !b.isRemoved() && b.instinct() != null) b.instinct().goHome();
	}

	boolean gone() {
		return ended > 60 * 5 + 5 || ended > 20 && things.stream().allMatch(Entity::isRemoved) && foes.stream().allMatch(Entity::isRemoved) && friends.stream().allMatch(Entity::isRemoved) && hands.stream().allMatch(Entity::isRemoved);
	}

	/** Everything away at once. */
	void drop() {
		for (List<? extends Entity> l : List.of(things, foes, friends, hands, beasts)) l.forEach(Entity::discard);
		props.let();
	}

	public State state() {
		return state;
	}

	public boolean alarm() {
		return alarm;
	}

	public String describe() {
		return kind + " " + state + ", staged " + staged + " " + t + " s, \"" + goal + "\" " + done + "/" + need + ", step " + step + ", alarm " + alarm + " " + (int) notice + ", foes " + standing(foes) + " of " + foes.size() + ", friends " + standing(friends) + " of " + friends.size() + ", hands " + hands.size() + ", beasts " + beasts.stream().filter(b -> b.isAlive() && !b.isRemoved()).count() + (left >= 0 ? ", " + left + " s left" : "");
	}

	public List<SoldierEntity> foes() {
		return foes;
	}

	public String goal() {
		return goal;
	}

	public Vec3d target() {
		return target;
	}

	/** Something lying there that used to be a soldier. */
	protected CorpseEntity body(Faction f, Vec3d at) {
		SoldierEntity s = SoldierEntity.spawn(w, at, f, Role.REGULAR, -3);
		if (s == null) return null;
		CorpseEntity c = CorpseEntity.leave(w, s, List.of());
		s.discard();
		if (c != null) {
			c.quiet = true;
			things.add(c);
		}
		return c;
	}

	protected static ItemStack gun(GunItem.Kind k) {
		return new ItemStack(ModItems.gun(k));
	}

	protected void hand(Item i, int n) {
		for (ServerPlayerEntity p : crew()) {
			ItemStack s = new ItemStack(i, n);
			if (!p.giveItemStack(s)) p.dropItem(s, false);
		}
	}

	protected static String clock(int s) {
		return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
	}

	protected static double wrap(double a) {
		return MathHelper.wrapDegrees(a);
	}

	protected void later(int ticks, Runnable what) {
		Roads.later(ticks, () -> {
			if (state == State.ON) what.run();
		});
	}
}
