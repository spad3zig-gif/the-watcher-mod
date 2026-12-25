package com.doctornowhere.dream;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.survival.Scenes;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationPropertyHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Somebody who is alone in the halls meets a friend there: the right skin, the right name over the head, and no voice, which he explains with a
 * sign. He knows a room. It is only ever a figure in the game: it never writes, never speaks for anybody, and the end says that it was not him.
 */
public final class Friend {
	private static final String TAG = "dn_friend";
	private static final int Y = DreamLayout.FLOOR + 1, SIZE = 12, REEL = 640;
	private static final Map<UUID, Friend> ON = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	/** Whoever followed him is somebody he can look like. */
	private static final List<UUID> USED = new ArrayList<>();

	private enum Step { COMING, WAITING, WRITING, LEADING, INSIDE, REEL, LEAVING }

	private final UUID who;
	private final ServerWorld w;
	private final UUID face;
	private final String name;
	private final boolean asked;
	private final Random r;
	private LivingEntity body;
	private Step step = Step.COMING;
	private int t, lost, tries, crouch;
	private List<Vec3d> path = List.of();
	private BlockPos sign;
	private Room room;

	private Friend(ServerPlayerEntity p, ServerPlayerEntity like, boolean asked) {
		who = p.getUuid();
		w = Mc.world(p);
		face = like.getUuid();
		name = like.getGameProfile().name();
		this.asked = asked;
		r = p.getRandom();
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			for (Map.Entry<UUID, Friend> e : List.copyOf(ON.entrySet())) {
				try {
					if (!e.getValue().tick(s)) e.getValue().end();
				} catch (RuntimeException x) {
					com.doctornowhere.DoctorNowhereMod.LOGGER.warn("Somebody in the halls had to go", x);
					e.getValue().end();
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			List.copyOf(ON.values()).forEach(Friend::end);
			NEXT.clear();
			USED.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((e, world) -> {
			if (e.getCommandTags().contains(TAG) && ON.values().stream().noneMatch(f -> f.body == e)) e.discard();
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, source, amount) -> {
			if (!e.getCommandTags().contains(TAG)) return true;
			for (Friend f : ON.values()) if (f.body == e && source.getAttacker() instanceof ServerPlayerEntity && f.step != Step.REEL) f.step = Step.LEAVING;
			for (Friend f : ON.values()) if (f.body == e && source.getAttacker() instanceof ServerPlayerEntity p && f.step == Step.LEAVING) f.drop(p);
			return false;
		});
	}

	public static boolean with(ServerPlayerEntity p) {
		return ON.containsKey(p.getUuid());
	}

	/** For the tests: what is going on, in one word, and where. */
	public static String state(ServerPlayerEntity p) {
		Friend f = ON.get(p.getUuid());
		return f == null ? "gone" : f.step.name();
	}

	public static Vec3d where(ServerPlayerEntity p) {
		Friend f = ON.get(p.getUuid());
		return f == null || f.body == null ? null : Mc.pos(f.body);
	}

	/** Once a second for everybody in the halls. */
	static void second(ServerPlayerEntity p, HorrorDirector director, int seconds) {
		DnConfig cfg = DnConfig.get();
		ServerWorld w = Mc.world(p);
		if (!cfg.dream.falseFriend || seconds < 60 || with(p) || w.getRegistryKey() != DreamWorld.KEY || w.getPlayers().size() != 1 || p.isSpectator()) return;
		if (NEXT.getOrDefault(p.getUuid(), 0L) > w.getServer().getTicks() || p.getRandom().nextInt(30) != 0) return;
		for (WatcherEntity m : director.watchers()) if (m.getEntityWorld() == w && m.squaredDistanceTo(p) < 40 * 40) return;
		List<ServerPlayerEntity> others = new ArrayList<>(w.getServer().getPlayerManager().getPlayerList());
		others.removeIf(o -> o == p || o.isSpectator());
		if (others.isEmpty()) return;
		Collections.shuffle(others);
		ServerPlayerEntity like = others.stream().filter(o -> USED.contains(o.getUuid())).findFirst().orElse(others.get(0));
		start(p, like, false);
	}

	/** @return whether he is on his way */
	public static boolean start(ServerPlayerEntity p, ServerPlayerEntity like, boolean asked) {
		if (with(p)) return false;
		Friend f = new Friend(p, like, asked);
		if (!f.appear(p, like)) return false;
		ON.put(p.getUuid(), f);
		return true;
	}

	/** The film is over, or somebody has seen enough. */
	public static void seen(ServerPlayerEntity p) {
		Friend f = ON.get(p.getUuid());
		if (f != null && f.step == Step.REEL && f.t > 10) f.t = REEL;
	}

	// ---------------------------------------------------------------- the halls

	private boolean open(int x, int z) {
		if (!w.isChunkLoaded(x >> 4, z >> 4)) return false;
		BlockPos b = new BlockPos(x, Y, z);
		return empty(b) && empty(b.up()) && !w.getBlockState(b.down()).getCollisionShape(w, b.down()).isEmpty();
	}

	private boolean empty(BlockPos b) {
		BlockState s = w.getBlockState(b);
		return s.getCollisionShape(w, b).isEmpty() && s.getFluidState().isEmpty();
	}

	/** Every column that can be walked to, and from where. The value counts the steps. */
	private Map<Long, long[]> flood(int x0, int z0, int far) {
		Map<Long, long[]> seen = new HashMap<>();
		ArrayDeque<long[]> q = new ArrayDeque<>();
		seen.put(key(x0, z0), new long[]{x0, z0, 0});
		q.add(new long[]{x0, z0, 0});
		int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		while (!q.isEmpty() && seen.size() < 6000) {
			long[] c = q.poll();
			if (c[2] >= far) continue;
			for (int[] k : d) {
				int x = (int) c[0] + k[0], z = (int) c[1] + k[1];
				if (seen.containsKey(key(x, z)) || !open(x, z)) continue;
				seen.put(key(x, z), new long[]{c[0], c[1], c[2] + 1});
				q.add(new long[]{x, z, c[2] + 1});
			}
		}
		return seen;
	}

	private static long key(int x, int z) {
		return (long) x << 32 | z & 0xFFFFFFFFL;
	}

	/** From here to there around the corners, or nothing. */
	private List<Vec3d> route(Vec3d from, int x1, int z1, int far) {
		int x0 = MathHelper.floor(from.x), z0 = MathHelper.floor(from.z);
		Map<Long, long[]> m = flood(x1, z1, far);
		if (!m.containsKey(key(x0, z0))) return null;
		List<Vec3d> all = new ArrayList<>();
		int x = x0, z = z0;
		while (x != x1 || z != z1) {
			long[] c = m.get(key(x, z));
			x = (int) c[0];
			z = (int) c[1];
			all.add(new Vec3d(x + 0.5, Y, z + 0.5));
		}
		List<Vec3d> out = new ArrayList<>(); // no zigzag where one can simply walk
		Vec3d at = from;
		for (int i = 0; i < all.size(); ) {
			int j = i;
			while (j + 1 < all.size() && j - i < 14 && straight(at, all.get(j + 1))) j++;
			at = all.get(j);
			out.add(at);
			i = j + 1;
		}
		return out;
	}

	private boolean straight(Vec3d a, Vec3d b) {
		double n = a.distanceTo(b);
		for (double d = 0; d <= n; d += 0.3) {
			double x = a.x + (b.x - a.x) * d / n, z = a.z + (b.z - a.z) * d / n;
			for (int i = 0; i < 4; i++) if (!open(MathHelper.floor(x + (i % 2 == 0 ? 0.34 : -0.34)), MathHelper.floor(z + (i < 2 ? 0.34 : -0.34)))) return false;
		}
		return true;
	}

	private boolean appear(ServerPlayerEntity p, ServerPlayerEntity like) {
		if (p.getBlockY() != Y && p.getBlockY() != Y + 1) return false;
		List<Vec3d> spots = new ArrayList<>();
		for (Map.Entry<Long, long[]> e : flood(p.getBlockX(), p.getBlockZ(), 34).entrySet()) {
			if (e.getValue()[2] < 18) continue;
			Vec3d at = new Vec3d((int) (e.getKey() >> 32) + 0.5, Y, e.getKey().intValue() + 0.5);
			if (at.squaredDistanceTo(Mc.pos(p)) > 14 * 14) spots.add(at);
		}
		Collections.shuffle(spots);
		for (int i = 0; i < Math.min(40, spots.size()); i++) {
			Vec3d at = spots.get(i);
			if (Mc.clearLine(p, at.add(0, 1.5, 0)) || Mc.clearLine(p, at.add(0, 0.3, 0))) continue;
			NbtCompound n = new NbtCompound();
			ProfileComponent.CODEC.encodeStart(NbtOps.INSTANCE, ProfileComponent.ofStatic(like.getGameProfile())).result().ifPresent(e -> n.put("profile", e));
			n.putBoolean("immovable", true);
			n.putBoolean("hide_description", true);
			n.putBoolean("NoGravity", true);
			Entity e = EntityType.loadEntityWithPassengers(EntityType.MANNEQUIN, n, w, SpawnReason.EVENT, x -> x);
			if (!(e instanceof LivingEntity l)) return false;
			l.refreshPositionAndAngles(at.x, at.y, at.z, Mc.yawTo(at, Mc.pos(p)), 0);
			l.setCustomName(Text.literal(name));
			l.setCustomNameVisible(true);
			l.addCommandTag(TAG);
			for (EquipmentSlot s : EquipmentSlot.values()) if (s.isArmorSlot() && !like.getEquippedStack(s).isEmpty()) l.equipStack(s, like.getEquippedStack(s).copy());
			body = l;
			ON.put(who, this);
			if (w.spawnEntity(l)) return true;
			ON.remove(who);
			return false;
		}
		return false;
	}

	// ---------------------------------------------------------------- what he does

	private boolean tick(MinecraftServer server) {
		ServerPlayerEntity p = server.getPlayerManager().getPlayer(who);
		if (p == null || p.isRemoved() || !p.isAlive() || p.getEntityWorld() != w) return false;
		t++;
		if (step == Step.REEL) return reel(p);
		if (body == null || body.isRemoved()) return false;
		if (step != Step.LEAVING && !asked && (w.getPlayers().size() > 1 || server.getPlayerManager().getPlayer(face) == null)) go(Step.LEAVING); // the real one
		if (crouch > 0) body.setPose(--crouch % 10 >= 5 ? EntityPose.CROUCHING : EntityPose.STANDING);
		double d = body.distanceTo(p);
		boolean sees = Mc.clearLine(p, body.getEyePos());
		switch (step) {
			case COMING -> {
				if (d < 11 && sees) {
					go(Step.WAITING);
				} else {
					if (t % 20 == 1 || path.isEmpty()) path = or(route(Mc.pos(body), p.getBlockX(), p.getBlockZ(), 60));
					if (path.isEmpty() && t > 100) return false;
					walk(0.2);
				}
				if (t > 20 * 60) go(Step.LEAVING);
			}
			case WAITING -> {
				look(p.getEyePos());
				if (t == 14 || t % 130 == 90) greet();
				if (d < 6 && sees) go(Step.WRITING);
				else if (d > 17 || !sees) {
					if (++lost > 100) {
						lost = 0;
						go(++tries > 3 ? Step.LEAVING : Step.COMING);
					}
				} else if (t > 20 * 45) go(Step.COMING);
			}
			case WRITING -> {
				look(t < 46 ? Vec3d.ofCenter(spot(p)) : p.getEyePos());
				if (t == 4) body.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.OAK_SIGN));
				if (t == 24) write(p);
				if (t == 60) greet();
				if (t == 40) room = Room.find(this, p);
				if (t > 84) {
					if (room == null) {
						if (t % 40 == 0) room = Room.find(this, p);
						if (t > 400) go(Step.LEAVING);
					} else {
						room.build(w);
						path = or(route(Mc.pos(body), room.x(2), room.z(-1), 110));
						if (path.isEmpty()) return false;
						path.add(room.at(2.5, 1.5));
						path.add(room.at(6.5, 9.5));
						tries = 0;
						go(Step.LEADING);
					}
				}
			}
			case LEADING -> {
				if (path.isEmpty()) {
					look(room.at(6.5, 12).add(0, 1.6, 0)); // with his face to the wall
					if (room.inside(p, 3.2)) go(Step.INSIDE);
					else if (++lost > 20 * 60) go(Step.LEAVING);
				} else if (d > 10 || d > 5 && !sees) {
					look(p.getEyePos());
					if (++lost % 50 == 20) greet();
					if (lost > 20 * 14) { // come on
						lost = 0;
						if (++tries > 4) go(Step.LEAVING);
						else {
							List<Vec3d> back = route(Mc.pos(body), p.getBlockX(), p.getBlockZ(), 90);
							if (back == null) return false;
							Vec3d to = back.get(Math.max(0, back.size() / 2 - 1));
							List<Vec3d> on = route(to, room.x(2), room.z(-1), 120);
							if (on != null) {
								path = new ArrayList<>(back.subList(0, back.indexOf(to) + 1));
								path.addAll(on);
								path.add(room.at(2.5, 1.5));
								path.add(room.at(6.5, 9.5));
								hurry = 60;
							}
						}
					}
					if (hurry > 0 && --hurry > 0) walk(0.2);
				} else {
					if (lost > 0) lost--;
					walk(d < 4 ? 0.25 : 0.208);
					if (t % 45 == 30) turn = 14; // is he still there?
					if (turn > 0 && --turn > 0) body.setHeadYaw(MathHelper.wrapDegrees(Mc.yawTo(Mc.pos(body), Mc.pos(p))));
				}
			}
			case INSIDE -> {
				if (t == 1) {
					room.shut(w);
					sound("tape_glitch1", 0.8F);
				}
				if (t > 26 && t < 60) body.setHeadYaw(body.getBodyYaw() + (t - 26) * 5.2F); // too far round
				if (t == 44) sound("creak1", 1F);
				if (t == 62) {
					body.discard();
					Survival.safeFor(p, REEL + 60);
					com.doctornowhere.story.Story.did(p, "friend");
					if (DnConfig.get().survival.cutscenes) Net.data(p, "scene", "{\"reel\":\"shadow\"}");
					go(Step.REEL);
					if (!DnConfig.get().survival.cutscenes) t = REEL - 1;
				}
			}
			case LEAVING -> { // only while nobody looks, or with a crack in the tape
				if (!sees || t > 160) {
					if (sees) sound("tape_glitch2", 0.7F);
					return false;
				}
				look(p.getEyePos());
			}
			default -> { }
		}
		return true;
	}

	private int hurry, turn;

	private boolean reel(ServerPlayerEntity p) {
		if (t < REEL) {
			if (room != null && !room.inside(p, 0)) p.requestTeleport(room.at(6.5, 5.5).x, Y, room.at(6.5, 5.5).z);
			return true;
		}
		USED.remove(who);
		USED.add(who);
		DreamWorld.startOver(p);
		HorrorDirector.get().later(who, 70, () -> Scenes.text(p, "That was not " + name + ".", "", 90));
		return false;
	}

	private void go(Step s) {
		step = s;
		t = 0;
		path = s == Step.LEADING ? path : List.of();
		if (s != Step.COMING) lost = 0;
	}

	private void end() {
		ON.remove(who, this);
		NEXT.put(who, w.getServer().getTicks() + 20L * 60 * 15);
		if (body != null) body.discard();
		if (room != null) room.gone(w);
		if (sign != null) w.setBlockState(sign, original(sign), Block.NOTIFY_LISTENERS);
	}

	/** Hit him, and there is nothing left to pretend. */
	private void drop(ServerPlayerEntity p) {
		Vec3d at = Mc.pos(body);
		HorrorDirector.get().later(who, 1, () -> {
			if (body.isRemoved()) return;
			end();
			sound(p, "tape_glitch3", 1F);
			sound(p, "sting", 0.8F);
			HorrorDirector.get().spawn(p, Creature.THE_UNDERSTUDY, at, WatcherEntity.Mode.HUNT, 20 * 40, true);
		});
	}

	private void greet() {
		crouch = 20;
		body.swingHand(Hand.MAIN_HAND);
	}

	private void look(Vec3d at) {
		Vec3d e = body.getEyePos();
		float yaw = Mc.yawTo(e, at), pitch = (float) -Math.toDegrees(Math.atan2(at.y - e.y, Math.hypot(at.x - e.x, at.z - e.z)));
		body.setHeadYaw(body.getHeadYaw() + MathHelper.clamp(MathHelper.wrapDegrees(yaw - body.getHeadYaw()), -18, 18));
		body.setPitch(MathHelper.clamp(pitch, -50, 50));
		float b = MathHelper.wrapDegrees(yaw - body.getBodyYaw());
		if (Math.abs(b) > 20) face(body.getBodyYaw() + MathHelper.clamp(b, -14, 14));
	}

	private void face(float yaw) {
		body.setBodyYaw(yaw);
		body.setYaw(yaw);
	}

	private void walk(double speed) {
		if (path.isEmpty()) return;
		Vec3d at = Mc.pos(body), to = path.get(0);
		double dx = to.x - at.x, dz = to.z - at.z, n = Math.hypot(dx, dz);
		if (n <= speed) {
			path = new ArrayList<>(path.subList(1, path.size()));
			body.setPosition(to.x, Y, to.z);
			return;
		}
		body.setPosition(at.x + dx / n * speed, Y, at.z + dz / n * speed);
		float yaw = Mc.yawTo(at, to), b = MathHelper.wrapDegrees(yaw - body.getBodyYaw());
		face(body.getBodyYaw() + MathHelper.clamp(b, -22, 22));
		body.setHeadYaw(body.getBodyYaw());
		body.setPitch(0);
		if (t % 7 == 0) {
			BlockPos under = BlockPos.ofFloored(at.x, Y - 1, at.z);
			var s = w.getBlockState(under).getSoundGroup();
			w.playSound(null, at.x, at.y, at.z, s.getStepSound(), SoundCategory.PLAYERS, s.getVolume() * 0.15F, s.getPitch());
		}
	}

	private BlockPos spot(ServerPlayerEntity p) {
		Vec3d a = Mc.pos(body), b = Mc.pos(p), k = b.subtract(a).normalize();
		return BlockPos.ofFloored(a.x + k.x * 1.7, Y, a.z + k.z * 1.7);
	}

	private void write(ServerPlayerEntity p) {
		BlockPos b = spot(p);
		if (!w.getBlockState(b).isAir() || p.getBoundingBox().intersects(new net.minecraft.util.math.Box(b))) {
			b = null;
			for (BlockPos c : BlockPos.iterateOutwards(BlockPos.ofFloored(Mc.pos(body)), 2, 0, 2)) {
				if (b == null && open(c.getX(), c.getZ()) && !c.equals(body.getBlockPos()) && !c.equals(p.getBlockPos())) b = c.toImmutable();
			}
		}
		if (b == null) return;
		sign = b;
		body.swingHand(Hand.MAIN_HAND);
		body.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		w.setBlockState(b, Blocks.OAK_SIGN.getDefaultState().with(Properties.ROTATION, RotationPropertyHelper.fromYaw(Mc.yawTo(Vec3d.ofCenter(b), Mc.pos(p)))));
		if (w.getBlockEntity(b) instanceof SignBlockEntity s) {
			s.changeText(x -> x.withMessage(1, Text.literal("my vc broke")).withMessage(2, Text.literal("just follow")).withColor(net.minecraft.util.DyeColor.WHITE).withGlowing(true), true); // to be read through the tape
			s.setWaxed(true);
		}
		w.playSound(null, b, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1F, 0.8F);
	}

	private void sound(String id, float volume) {
		ServerPlayerEntity p = w.getServer().getPlayerManager().getPlayer(who);
		if (p != null) sound(p, id, volume);
	}

	private static void sound(ServerPlayerEntity p, String id, float volume) {
		new com.doctornowhere.event.HorrorContext(HorrorDirector.get(), p, HorrorDirector.get().data(p)).sound(id, p.getEyePos(), volume);
	}

	private static List<Vec3d> or(List<Vec3d> l) {
		return l == null ? new ArrayList<>() : new ArrayList<>(l);
	}

	private static BlockState original(BlockPos b) {
		return DreamLayout.at(b.getX(), b.getY(), b.getZ(), DnConfig.get().environment.bloodLikeEffects);
	}

	// ---------------------------------------------------------------- the room

	/** Twelve by twelve blocks of the halls with one door. It is there for as long as it is needed, and then the halls are what they were. */
	private static final class Room {
		private final int bx, bz, side;

		private Room(int bx, int bz, int side) {
			this.bx = bx;
			this.bz = bz;
			this.side = side;
		}

		/** Seen from the door: i to the right, j into the room. */
		private int x(int i, int j) {
			return bx + switch (side) {
				case 0 -> i;
				case 1 -> SIZE - j;
				case 2 -> SIZE - i;
				default -> j;
			};
		}

		private int z(int i, int j) {
			return bz + switch (side) {
				case 0 -> j;
				case 1 -> i;
				case 2 -> SIZE - j;
				default -> SIZE - i;
			};
		}

		/** In front of the door. */
		int x(int i) {
			return x(i, -1);
		}

		int z(int unused) {
			return z(2, -1);
		}

		Vec3d at(double i, double j) {
			int a = (int) Math.floor(i), b = (int) Math.floor(j);
			return new Vec3d(x(a, b) + 0.5, Y, z(a, b) + 0.5);
		}

		/** Whether somebody is at least this far behind the door. */
		boolean inside(ServerPlayerEntity p, double deep) {
			double lx = p.getX() - bx, lz = p.getZ() - bz, j = switch (side) {
				case 0 -> lz;
				case 1 -> SIZE + 1 - lx;
				case 2 -> SIZE + 1 - lz;
				default -> lx;
			};
			return lx > 0.9 && lz > 0.9 && lx < SIZE + 0.1 && lz < SIZE + 0.1 && j >= deep;
		}

		static Room find(Friend f, ServerPlayerEntity p) {
			boolean gore = DnConfig.get().environment.bloodLikeEffects;
			Map<Long, long[]> walk = f.flood(f.body.getBlockX(), f.body.getBlockZ(), 78);
			List<Room> all = new ArrayList<>();
			int cx = Math.floorDiv(p.getBlockX(), 6), cz = Math.floorDiv(p.getBlockZ(), 6);
			for (int a = -11; a <= 9; a++) for (int b = -11; b <= 9; b++) {
				int bx = (cx + a) * 6, bz = (cz + b) * 6, mx = Math.floorMod(bx, DreamLayout.CELL), mz = Math.floorMod(bz, DreamLayout.CELL);
				if (mx < 6 || mz < 6 || mx + SIZE > DreamLayout.CELL - 6 || mz + SIZE > DreamLayout.CELL - 6 || DreamLayout.zone(bx + 6, bz + 6, gore) != DreamLayout.Zone.HALLS) continue;
				double far = Math.hypot(bx + 6.5 - p.getX(), bz + 6.5 - p.getZ());
				if (far < 21 || far > 58) continue;
				BlockPos exit = DreamLayout.nearestExit(bx + 6, bz + 6);
				if (exit.getSquaredDistance(bx + 6, Y, bz + 6) < 16 * 16) continue;
				for (int s = 0; s < 4; s++) {
					Room q = new Room(bx, bz, s);
					long[] k = walk.get(key(q.x(2, -1), q.z(2, -1)));
					if (k == null || k[2] < 18 || !f.open(q.x(3, -1), q.z(3, -1)) || q.seen(p)) continue;
					all.add(q);
				}
			}
			Collections.shuffle(all);
			for (Room q : all) { // the way there must not lead through it
				q.build(f.w);
				List<Vec3d> way = f.route(Mc.pos(f.body), q.x(2, -1), q.z(2, -1), 100);
				if (way != null && way.size() > 2) return q;
				q.gone(f.w);
			}
			return null;
		}

		private boolean seen(ServerPlayerEntity p) {
			for (int i = 0; i <= SIZE; i += 3) for (int j = 0; j <= SIZE; j += 3) if (Mc.clearLine(p, new Vec3d(bx + i + 0.5, Y + 1.5, bz + j + 0.5))) return true;
			return false;
		}

		private void each(TriInt f) {
			for (int i = 0; i <= SIZE; i++) for (int j = 0; j <= SIZE; j++) for (int y = Y; y <= DreamLayout.FLOOR + 5; y++) f.at(i, y, j);
		}

		void build(ServerWorld w) {
			BlockState wall = ModBlocks.WALLPAPER.getDefaultState();
			each((i, y, j) -> {
				BlockPos b = new BlockPos(x(i, j), y, z(i, j));
				boolean edge = i == 0 || j == 0 || i == SIZE || j == SIZE, door = j == 0 && (i == 2 || i == 3) && y < Y + 3;
				if (y == DreamLayout.FLOOR + 5) {
					if (w.getBlockState(b).isOf(ModBlocks.LAMP)) w.setBlockState(b, ModBlocks.LAMP_OFF.getDefaultState(), Block.NOTIFY_LISTENERS);
				} else w.setBlockState(b, edge && !door ? wall : i == 6 && j == 1 && y == Y ? Blocks.LANTERN.getDefaultState() : Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
			});
		}

		void shut(ServerWorld w) {
			for (int i = 2; i <= 3; i++) for (int y = Y; y < Y + 3; y++) w.setBlockState(new BlockPos(x(i, 0), y, z(i, 0)), ModBlocks.WALLPAPER.getDefaultState(), Block.NOTIFY_LISTENERS);
		}

		void gone(ServerWorld w) {
			each((i, y, j) -> {
				BlockPos b = new BlockPos(x(i, j), y, z(i, j));
				w.setBlockState(b, original(b), Block.NOTIFY_LISTENERS);
			});
		}
	}

	private interface TriInt {
		void at(int i, int y, int j);
	}
}
