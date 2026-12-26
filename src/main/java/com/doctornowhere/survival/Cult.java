package com.doctornowhere.survival;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.CultLayout;
import com.doctornowhere.dream.DreamWorld;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.ForsakenEntity;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.Voices;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Forsaken do not kill anybody they can carry. You wake on the table, then before the pit, then in a cell. The worst of
 * it happens in the dark: what is shown is the room, the faces and what comes after.
 */
public final class Cult {
	public static final RegistryKey<World> WORLD = RegistryKey.of(RegistryKeys.WORLD, DoctorNowhereMod.id("cult"));

	private enum Stage { TAKEN, TABLE, RITUAL }

	private static final class Held {
		Stage stage = Stage.TAKEN;
		int ticks, choice, resisted, gave;
		boolean asked;
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static final Map<UUID, Integer> PICKING = new HashMap<>();
	/** There is one table. Whoever is not on it waits in a cell. */
	private static final java.util.Set<UUID> WAITING = new java.util.HashSet<>();
	private static final String[] ASK = {
			"The one with the soft voice wipes your forehead. \"Where do you sleep?\"",
			"Something is laid out on cloth, piece by piece. \"Who else is with you?\"",
			"\"Last one, sweetheart. Say you are ours.\""};

	private Cult() {}

	public static boolean isIn(ServerPlayerEntity p) {
		return p.getEntityWorld().getRegistryKey().equals(WORLD);
	}

	/** On the table or before the pit: cannot be hurt by anybody else, cannot move. */
	public static boolean held(ServerPlayerEntity p) {
		return HELD.containsKey(p.getUuid());
	}

	public static void clear() {
		HELD.clear();
		PICKING.clear();
		WAITING.clear();
	}

	private static ServerWorld base(ServerPlayerEntity p) {
		return Mc.world(p).getServer().getWorld(WORLD);
	}

	private static void put(ServerPlayerEntity p, ServerWorld w, BlockPos at, float yaw) {
		p.stopRiding();
		p.teleportTo(new TeleportTarget(w, Vec3d.ofBottomCenter(at), Vec3d.ZERO, yaw, 0F, TeleportTarget.NO_OP));
	}

	// ---------------------------------------------------------------- being taken

	/** @return true if they are carried off instead of dying */
	public static boolean captures(ServerPlayerEntity p, DamageSource source) {
		boolean theirs = source.getAttacker() instanceof ForsakenEntity || source.getAttacker() instanceof SoldierEntity s && s.faction() == Faction.FORSAKEN;
		if (!DnConfig.get().survival.cultCaptures || HorrorDirector.get().data(p).safe) return false;
		if (isIn(p)) { // caught again, or killed trying to get out
			WarSave.Person me = War.get().person(p);
			if (!me.captive) return theirs && take(p);
			boolean loose = !inCell(p);
			if (theirs && loose && ++me.caught >= 2) { // the second time they have had enough of you
				me.caught = 0;
				pit(p, "They caught you again. \"We did ask nicely.\"");
				return true;
			}
			p.setHealth(4F);
			Survival.safeFor(p, 140);
			Net.effect(p, "blackout", 60);
			p.sendMessage(Text.literal(theirs && loose ? "They carry you back, very gently. \"Please do not do that again, sweetheart.\"" : "They patch you up and leave you where you were.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
			Roads.later(2, () -> {
				if (isIn(p) && p.isAlive()) cell(p, Mc.world(p), false);
			});
			return true;
		}
		War war = War.get();
		if (theirs && war != null && war.person(p).letGo >= 0 && war.world.getTime() - war.person(p).letGo < 24000) return false; // they have only just had you
		return theirs && take(p);
	}

	public static boolean take(ServerPlayerEntity p) {
		ServerWorld w = base(p);
		War war = War.get();
		if (w == null || war == null) return false;
		p.setHealth(4F);
		p.clearStatusEffects();
		p.extinguish();
		HorrorDirector.get().stop(p);
		WarSave.Person me = war.person(p);
		keep(p, me);
		me.captive = true;
		me.captiveNights = 0;
		me.captiveSince = war.day();
		me.doorMarks = 0;
		me.caught = 0;
		Injuries.stitch(p);
		if (busy(p)) { // a friend is on the table, and there is only one
			WAITING.add(p.getUuid());
			Survival.safeFor(p, 200);
			Net.effect(p, "taken", 90);
			Scenes.text(p, "", "They take your friend in first", 90);
			Roads.later(74, () -> {
				if (p.isAlive() && !p.isDisconnected()) cell(p, w, false);
			});
			return true;
		}
		HELD.put(p.getUuid(), new Held());
		Net.effect(p, "taken", 150);
		Scenes.text(p, "", "They are being very careful with you", 130);
		return true;
	}

	/** Whether somebody else is on the table, or on the way to it. */
	private static boolean busy(ServerPlayerEntity p) {
		for (var e : HELD.entrySet()) if (!e.getKey().equals(p.getUuid()) && e.getValue().stage != Stage.RITUAL && p.getEntityWorld().getServer().getPlayerManager().getPlayer(e.getKey()) != null) return true;
		return false;
	}

	/** Locked up. The guards have no reason to touch you, and nothing here can finish you off. */
	public static boolean lockedUp(ServerPlayerEntity p) {
		return isIn(p) && inCell(p) && War.get() != null && War.get().person(p).captive;
	}

	/** Somebody left in the middle of it and has come back. Without this they would be alone in the dark with nothing happening. */
	public static void joined(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || !war.person(p).captive || HELD.containsKey(p.getUuid())) return;
		if (isIn(p)) {
			boolean middle = p.squaredDistanceTo(Vec3d.ofBottomCenter(CultLayout.TABLE)) < 25 || p.squaredDistanceTo(Vec3d.ofBottomCenter(CultLayout.RITUAL)) < 9; // anywhere else, they were on their way out
			if (middle) Roads.later(20, () -> {
				if (isIn(p) && !HELD.containsKey(p.getUuid())) cell(p, Mc.world(p), false);
			});
		} else if (p.getEntityWorld() == war.world) {
			HELD.put(p.getUuid(), new Held());
			Net.effect(p, "taken", 150);
		} else free(p);
	}

	/** Everything you had goes into a chest you will have to come back for. */
	private static void keep(ServerPlayerEntity p, WarSave.Person me) {
		var ops = p.getRegistryManager().getOps(JsonOps.INSTANCE);
		var inv = p.getInventory();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (s.isEmpty()) continue;
			var out = ItemStack.CODEC.encodeStart(ops, s).result();
			if (out.isEmpty()) continue; // better left with them than lost
			me.kept.add(out.get().toString());
			inv.setStack(i, ItemStack.EMPTY);
		}
	}

	private static void giveBack(ServerPlayerEntity p) {
		WarSave.Person me = War.get().person(p);
		if (me.kept.isEmpty()) {
			p.sendMessage(Text.literal("Other people's things. None of it is yours."), true);
			return;
		}
		var ops = p.getRegistryManager().getOps(JsonOps.INSTANCE);
		for (String s : List.copyOf(me.kept)) ItemStack.CODEC.parse(ops, JsonParser.parseString(s)).result().ifPresent(i -> {
			if (!p.giveItemStack(i)) p.dropItem(i, false);
		});
		me.kept.clear();
		p.sendMessage(Text.literal("Everything is here. They folded your clothes.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
	}

	// ---------------------------------------------------------------- the table, the ritual

	public static void tick(ServerPlayerEntity p, War war) {
		Held h = HELD.get(p.getUuid());
		if (h != null) {
			hold(p, h, war);
			return;
		}
		if (!isIn(p)) return;
		if (p.age % 20 == 0) second(p, war);
	}

	private static void hold(ServerPlayerEntity p, Held h, War war) {
		h.ticks++;
		ServerWorld w = base(p);
		if (w == null) {
			HELD.remove(p.getUuid());
			return;
		}
		switch (h.stage) {
			case TAKEN -> {
				if (h.ticks == 30 || h.ticks == 60 || h.ticks == 95) Net.sound(p, "drag", p.getEyePos(), 1F, 0.9F);
				if (h.ticks < 130) return;
				h.stage = Stage.TABLE;
				h.ticks = 0;
				light(w);
				put(p, w, CultLayout.TABLE, 180F);
				p.networkHandler.requestTeleport(CultLayout.TABLE.getX() + 0.5, CultLayout.TABLE.getY() + 0.5, CultLayout.TABLE.getZ() + 0.5, 180F, -4F);
				Net.effect(p, "wake", 90);
			}
			case TABLE -> {
				BlockPos t = CultLayout.TABLE;
				if (h.ticks % 20 == 2) {
					Net.effect(p, "lying", 45);
					Net.effect(p, "held", 45);
				}
				if (h.choice == 0 && !h.asked && h.ticks == 14) {
					clearRoom(w, "table");
					gather(w, CultLayout.TABLE, new double[][]{{-1.0, -1.35}, {1.0, -1.35}, {0, -2.1}, {-2.0, -0.4}, {2.0, -0.4}}, true, "table", SoldierEntity.REACH);
				}
				if (p.squaredDistanceTo(Vec3d.ofBottomCenter(t)) > 0.6) p.networkHandler.requestTeleport(t.getX() + 0.5, t.getY() + 0.5, t.getZ() + 0.5, p.getYaw(), p.getPitch());
				if (h.ticks < 90) return;
				if (h.choice >= 3) {
					if (h.ticks > 200) {
						h.stage = Stage.RITUAL;
						h.ticks = 0;
						clearRoom(w, "table");
						put(p, w, CultLayout.RITUAL, 180F);
						Net.effect(p, "wake", 60);
					}
					return;
				}
				if (!h.asked) {
					h.asked = true;
					h.ticks = 90;
					line(p, "hi");
					Net.data(p, "choice", "{\"text\":" + com.doctornowhere.war.Talk.quote(ASK[h.choice]) + ",\"a\":\"Say nothing\",\"b\":\"Tell them\",\"ca\":\"dn act resist\",\"cb\":\"dn act give\"}");
				} else if (h.ticks > 90 + 20 * 14) choose(p, true); // silence is an answer
			}
			case RITUAL -> {
				BlockPos t = CultLayout.RITUAL;
				if (h.ticks == 1) Net.effect(p, "lying", 0);
				if (h.ticks % 20 == 2) Net.effect(p, "held", 45);
				if (h.ticks == 10) {
					clearRoom(w, "ritual");
					gather(w, CultLayout.RITUAL, new double[][]{{-4, -8.2}, {4, -8.2}, {-6.4, -6.6}, {6.4, -6.6}, {-7.6, -4}, {7.6, -4}, {-7.8, -1}, {7.8, -1}}, false, "ritual", SoldierEntity.WORSHIP);
				}
				if (p.squaredDistanceTo(Vec3d.ofBottomCenter(t)) > 1.2) p.networkHandler.requestTeleport(t.getX() + 0.5, t.getY(), t.getZ() + 0.5, p.getYaw(), p.getPitch());
				if (h.ticks == 34 || h.ticks == 104) line(p, "fight");
				if (h.ticks == 40) Net.sound(p, "chant", Vec3d.ofCenter(t.north(6)), 2F, 1F);
				if (h.ticks == 170) {
					Creature[] c = {Creature.PALE_WITNESS, Creature.THE_STITCHER, Creature.THE_CHOIR, Creature.THE_TENANT, Creature.THE_MOURNER};
					Creature k = c[p.getRandom().nextInt(c.length)];
					WatcherEntity m = HorrorDirector.get().spawn(p, k, Vec3d.ofBottomCenter(CultLayout.find('F', 0).south(1)), WatcherEntity.Mode.WATCH, 20 * 14, false);
					if (m != null) {
						m.hold();
						Voices.speak(m, p, "idle1");
					}
					WarSave.Person me = war.person(p);
					if (!me.marks.contains(k.id)) me.marks.add(k.id);
				}
				if (h.ticks == 250) {
					Net.effect(p, "dark", 60);
					Net.sound(p, "cry", p.getEyePos(), 1.2F, 1F);
					Net.effect(p, "blood", 160);
				}
				if (h.ticks == 330) {
					p.sendMessage(Text.literal("There is a mark on your shoulder that you did not have before. It is warm. A doctor might know how to take it off.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
					HorrorDirector.get().stop(p);
					clearRoom(w, "ritual");
					HELD.remove(p.getUuid());
					cell(p, w, true);
				}
			}
		}
	}

	public static void choose(ServerPlayerEntity p, boolean resist) {
		Held h = HELD.get(p.getUuid());
		if (h == null || h.stage != Stage.TABLE || !h.asked) return;
		h.asked = false;
		h.choice++;
		h.ticks = 0;
		Net.data(p, "close", "{}");
		if (resist) {
			h.resisted++;
			// the light goes; what happens is heard
			Net.effect(p, "blackout", 70);
			Net.sound(p, "table" + (1 + p.getRandom().nextInt(2)), p.getEyePos(), 1.2F, 1F);
			Roads.later(24, () -> Net.sound(p, "cry", p.getEyePos(), 1.4F, 0.95F));
			Roads.later(66, () -> {
				Net.effect(p, "blood", 34); // gone before the next question, which has to be read
				Net.effect(p, "shake", 20);
			});
			Injuries.hurtBadly(p, h.resisted > 1);
			Survival.sanity(p, -5);
			p.setHealth(Math.max(3F, p.getHealth() - 1F));
		} else {
			h.gave++;
			Survival.sanity(p, -16);
			Net.sound(p, "whisper", p.getEyePos(), 1F, 0.8F);
			String[] said = {"You tell them about your bed, and the way in.", "You give them a name. You are not sure whose.", "You say it. It is easy to say."};
			p.sendMessage(Text.literal(said[Math.min(2, h.choice - 1)]).formatted(Formatting.GRAY, Formatting.ITALIC), false);
			if (h.choice == 1) War.get().person(p).doorMarks = Math.max(1, War.get().person(p).doorMarks);
		}
	}

	private static void line(ServerPlayerEntity p, String cat) {
		com.doctornowhere.war.Talk.line(p, Faction.FORSAKEN, cat, p.getRandom().nextInt(2), p.getEyePos().add(p.getRandom().nextInt(3) - 1, 0.3, -1.2), 1.1F);
	}

	private static void gather(ServerWorld w, BlockPos c, double[][] at, boolean exact, String room, int stance) {
		for (double[] q : at) {
			Vec3d to = Vec3d.ofBottomCenter(c).add(q[0], 0, q[1]);
			var s = exact ? java.util.Optional.of(to) : Mc.standNear(w, to, 2F);
			if (s.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(w, s.get(), Faction.FORSAKEN, Role.CIVILIAN, -2);
			if (e == null) continue;
			e.stance(stance);
			e.addCommandTag("gathered");
			e.addCommandTag("gathered_" + room);
			e.setYaw(Mc.yawTo(s.get(), Vec3d.ofBottomCenter(c)));
			e.setHeadYaw(e.getYaw());
			e.setBodyYaw(e.getYaw());
		}
	}

	private static void clearRoom(ServerWorld w, String room) {
		for (SoldierEntity e : w.getEntitiesByClass(SoldierEntity.class, new Box(-10, 0, -10, 80, 100, 60), e -> e.getCommandTags().contains("gathered_" + room))) e.discard();
	}

	// ---------------------------------------------------------------- the cells

	/** @param first whether this is the end of being taken, or only being put back */
	private static void cell(ServerPlayerEntity p, ServerWorld w, boolean first) {
		int n = Math.floorMod(p.getUuid().hashCode(), 6);
		for (int k = 0; k < 6; k++) { // one each
			Vec3d c = Vec3d.ofBottomCenter(CultLayout.cell(n));
			if (w.getPlayers().stream().noneMatch(o -> o != p && o.squaredDistanceTo(c) < 16)) break;
			n = (n + 1) % 6;
		}
		Injuries.stitch(p);
		p.setHealth(Math.max(p.getHealth(), p.getMaxHealth() * 0.6F)); // they want you able to walk
		Survival.safeFor(p, 100);
		BlockPos at = CultLayout.cell(n);
		light(w);
		for (SoldierEntity e : w.getEntitiesByClass(SoldierEntity.class, new Box(at).expand(2.6, 2, 2.6), e -> true)) e.discard(); // and nobody else in it
		shut(w, n);
		put(p, w, at, n % 2 == 0 ? -90F : 90F);
		Net.effect(p, "lying", 0);
		Net.effect(p, "held", 0);
		Net.effect(p, "wake", 50);
		populate(w, n);
		forgive(p, w);
		if (first) Scenes.text(p, "The first night", "They come for you on the third", 100);
		if (!p.getInventory().contains(new ItemStack(ModItems.BONE_PICK))) {
			p.giveItemStack(new ItemStack(ModItems.BONE_PICK)); // left in the straw by somebody
			p.sendMessage(Text.literal("There is something thin and sharp in the straw. It might fit the lock.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
		}
	}

	private static void shut(ServerWorld w, int n) {
		BlockPos d = CultLayout.find('D', n);
		for (int k = 0; k < 2; k++) {
			BlockState s = w.getBlockState(d.up(k));
			if (s.getBlock() instanceof DoorBlock) w.setBlockState(d.up(k), s.with(Properties.OPEN, false));
		}
	}

	/** Nobody down here is angry with somebody who is where they ought to be. */
	private static void forgive(ServerPlayerEntity p, ServerWorld w) {
		for (SoldierEntity e : w.getEntitiesByClass(SoldierEntity.class, new Box(-10, 0, -10, 80, 100, 60), e -> true)) {
			e.grudge(null, 0);
			if (e.getTarget() == p) e.setTarget(null);
		}
	}

	/** Lamps in the passages, over each bed of straw and where they do their work, so there is something to see by. Worlds from before this get them too. */
	private static void light(ServerWorld w) {
		int y = CultLayout.FLOOR + 3;
		BlockState lamp = Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true);
		for (int i = 0; i < 6; i++) hang(w, CultLayout.cell(i).up(3), lamp);
		for (int[] q : new int[][]{{10, 21}, {17, 21}, {10, 24}, {17, 24}, {10, 27}, {17, 27}, {10, 30}, {17, 30}, {14, 19}, {14, 33}, {12, 7}, {18, 7}, {14, 11}, {14, 14}, {38, 21}, {38, 24}, {34, 30}, {48, 27}, {26, 16}, {44, 9}, {48, 4}, {5, 8}}) hang(w, new BlockPos(q[0], y, q[1]), lamp);
		BlockPos altar = CultLayout.find('F', 0);
		for (int[] q : new int[][]{{-3, 1}, {3, 1}, {-7, 4}, {7, 4}}) {
			BlockPos at = altar.add(q[0], 0, q[1]);
			if (w.getBlockState(at).isAir() && w.getBlockState(at.down()).isSolidBlock(w, at.down())) w.setBlockState(at, Blocks.LANTERN.getDefaultState());
		}
	}

	private static void hang(ServerWorld w, BlockPos at, BlockState lamp) {
		if (w.getBlockState(at).isAir() && w.getBlockState(at.up()).isSolidBlock(w, at.up())) w.setBlockState(at, lamp);
	}

	/** Guards on their rounds, and other people behind bars. Some of them are people. */
	private static void populate(ServerWorld w, int mine) {
		List<SoldierEntity> all = w.getEntitiesByClass(SoldierEntity.class, new Box(-10, 0, -10, 80, 100, 60), e -> true);
		if (all.stream().filter(e -> e.role().fights).count() < 5) for (BlockPos b : new BlockPos[]{CultLayout.HALL, CultLayout.HALL.south(6), new BlockPos(16, CultLayout.FLOOR, 16), new BlockPos(48, CultLayout.FLOOR, 8), new BlockPos(40, CultLayout.FLOOR, 26), new BlockPos(26, CultLayout.FLOOR, 8)})
			SoldierEntity.spawn(w, Vec3d.ofBottomCenter(b), Faction.FORSAKEN, Role.MILITIA, -4);
		if (all.stream().noneMatch(e -> e.role() == Role.PRISONER || e.role() == Role.FAKE)) for (int i = 0; i < 6; i++) if (i != mine) {
			Vec3d c = Vec3d.ofBottomCenter(CultLayout.cell(i));
			if (w.getPlayers().stream().anyMatch(o -> o.squaredDistanceTo(c) < 16)) continue; // a friend is in that one
			SoldierEntity e = SoldierEntity.spawn(w, c, Faction.ALL[w.getRandom().nextInt(15)], i == (mine + 3) % 6 ? Role.FAKE : Role.PRISONER, -4);
			if (e != null) e.stance(SoldierEntity.SITTING);
		}
	}

	private static void second(ServerPlayerEntity p, War war) {
		WarSave.Person me = war.person(p);
		ServerWorld w = Mc.world(p);
		if (p.getY() < CultLayout.FLOOR - 4) { // over the edge
			pit(p, "You fell.");
			return;
		}
		if (!me.captive) {
			populate(w, 99);
			return;
		}
		if (WAITING.contains(p.getUuid()) && !busy(p)) { // now it is your turn, unless you have found a way out
			WAITING.remove(p.getUuid());
			if (inCell(p)) {
				HELD.put(p.getUuid(), new Held());
				Net.effect(p, "taken", 150);
				Scenes.text(p, "", "They have come back for you", 120);
				return;
			}
		}
		if (inCell(p)) forgive(p, w);
		if (me.captiveSince > war.day()) me.captiveSince = war.day() - me.captiveNights; // somebody has turned the clock back
		int nights = (int) (war.day() - me.captiveSince);
		if (nights > me.captiveNights) {
			me.captiveNights = nights;
			if (nights >= 2) {
				Scenes.text(p, "The third night", "", 80);
				Roads.later(70, () -> pit(p, null));
			} else {
				Scenes.text(p, "The second night", "Tomorrow they take you to the pit", 100);
				Net.sound(p, "chant", p.getEyePos().add(20, 0, -10), 2F, 0.9F);
			}
		}
		// loose in the corridors: anybody who sees you comes for you
		if (!inCell(p)) for (SoldierEntity e : w.getEntitiesByClass(SoldierEntity.class, p.getBoundingBox().expand(p.isSneaking() ? 7 : 16), e -> e.role().fights && e.canSee(p))) if (!p.isCreative()) e.grudge(p, 60);
		if (PICKING.containsKey(p.getUuid())) {
			int left = PICKING.merge(p.getUuid(), -1, Integer::sum);
			Net.sound(p, "minecraft:block.chain.step", p.getEyePos(), 0.5F, 1.5F);
			if (left <= 0) {
				PICKING.remove(p.getUuid());
				if (p.getRandom().nextInt(4) == 0) {
					p.sendMessage(Text.literal("It snapped. Look in the straw for another.").formatted(Formatting.RED), true);
					for (int i = 0; i < p.getInventory().size(); i++) if (p.getInventory().getStack(i).isOf(ModItems.BONE_PICK)) {
						p.getInventory().getStack(i).decrement(1);
						break;
					}
				} else openDoor(w, nearestDoor(p));
			}
		}
	}

	public static boolean inCell(ServerPlayerEntity p) {
		return p.getZ() > 19 && (p.getX() < 6.3 || p.getX() > 21.7 && p.getX() < 27);
	}

	private static BlockPos nearestDoor(ServerPlayerEntity p) {
		BlockPos best = null;
		for (int i = 0; i < 6; i++) {
			BlockPos d = CultLayout.find('D', i);
			if (best == null || p.squaredDistanceTo(Vec3d.ofCenter(d)) < p.squaredDistanceTo(Vec3d.ofCenter(best))) best = d;
		}
		return best;
	}

	private static void openDoor(ServerWorld w, BlockPos d) {
		if (d == null) return;
		for (int k = 0; k < 2; k++) {
			BlockState s = w.getBlockState(d.up(k));
			if (s.getBlock() instanceof DoorBlock) w.setBlockState(d.up(k), s.with(Properties.OPEN, true));
		}
		w.playSound(null, d, net.minecraft.sound.SoundEvents.BLOCK_IRON_DOOR_OPEN, net.minecraft.sound.SoundCategory.BLOCKS, 0.7F, 0.8F);
	}

	/** Right-clicks on things in the base. @return true if it was ours */
	public static boolean used(ServerPlayerEntity p, BlockPos at) {
		if (!isIn(p)) return false;
		BlockState s = Mc.world(p).getBlockState(at);
		if (s.isOf(Blocks.CHEST)) {
			giveBack(p);
			return true;
		}
		if (s.isOf(Blocks.TRIPWIRE_HOOK) || s.isOf(Blocks.BARREL)) {
			if (War.get().person(p).opened) return true;
			War.get().person(p).opened = true;
			p.sendMessage(Text.literal("A ring of keys. Every door in here."), true);
			for (int i = 0; i < 6; i++) openDoor(Mc.world(p), CultLayout.find('D', i));
			return true;
		}
		if (s.isOf(Blocks.IRON_DOOR)) {
			if (s.get(Properties.OPEN)) return true;
			if (War.get().person(p).opened || !War.get().person(p).captive) openDoor(Mc.world(p), Mc.world(p).getBlockState(at.down()).isOf(Blocks.IRON_DOOR) ? at.down() : at);
			else if (p.getInventory().contains(new ItemStack(ModItems.BONE_PICK))) {
				PICKING.put(p.getUuid(), 6);
				p.sendMessage(Text.literal("You work the pick into the lock."), true);
			} else p.sendMessage(Text.literal("Locked. There might be something in the straw."), true);
			return true;
		}
		if (s.isOf(Blocks.IRON_BARS) && inCell(p)) return Deeds.bars(p, at);
		if (s.isOf(Blocks.HAY_BLOCK) || s.isOf(Blocks.YELLOW_CARPET)) {
			if (!p.getInventory().contains(new ItemStack(ModItems.BONE_PICK)) && p.getRandom().nextInt(3) == 0) {
				p.giveItemStack(new ItemStack(ModItems.BONE_PICK));
				p.sendMessage(Text.literal("A finger bone, filed to a point."), true);
			}
			return true;
		}
		return false;
	}

	/** In from a shrine, or out to one. */
	public static void throughDoor(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || p.age % 10 != 0 || HELD.containsKey(p.getUuid())) return;
		ServerWorld w = base(p);
		if (w == null) return;
		if (isIn(p)) {
			WarMap.Site s = home(war, p);
			boolean was = war.person(p).captive;
			free(p);
			Vec3d at = outside(war, s);
			p.teleportTo(new TeleportTarget(war.world, at, Vec3d.ZERO, p.getYaw(), 0F, TeleportTarget.NO_OP));
			Net.effect(p, "wake", 40);
			if (was) p.sendMessage(Text.literal(war.person(p).kept.isEmpty() ? "Out." : "Out. Your things are still down there.").formatted(Formatting.GRAY), false);
			return;
		}
		if (p.getEntityWorld() != war.world) return;
		p.teleportTo(new TeleportTarget(w, Vec3d.ofBottomCenter(CultLayout.ENTRY), Vec3d.ZERO, 90F, 0F, TeleportTarget.NO_OP));
		Net.effect(p, "wake", 40);
		p.sendMessage(Text.literal("It smells of candle wax and something kept too long.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
	}

	private static WarMap.Site home(War war, ServerPlayerEntity p) {
		WarMap.Site best = null;
		for (WarMap.Site s : war.map.sites) if (s.home() == Faction.FORSAKEN && (best == null || Math.hypot(s.x(), s.z()) < Math.hypot(best.x(), best.z()))) best = s;
		return best == null ? war.map.sites.get(0) : best;
	}

	/** Dry ground a little way out of their town. */
	private static Vec3d outside(War war, WarMap.Site s) {
		Vec3d best = null;
		for (int d : new int[]{26, 40, 12, 60, -6}) for (int i = 0; i < 12; i++) {
			double a = Math.PI * 2 * i / 12;
			int x = s.x() + (int) (Math.cos(a) * (s.size().radius + d)), z = s.z() + (int) (Math.sin(a) * (s.size().radius + d));
			if (d > 0 && war.map.surface(war.world, x, z) < 64) continue;
			war.world.getChunk(x >> 4, z >> 4);
			int y = war.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
			best = new Vec3d(x + 0.5, y, z + 0.5);
			if (war.world.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) return best;
		}
		return best;
	}

	private static void free(ServerPlayerEntity p) {
		WarSave.Person me = War.get().person(p);
		me.captive = false;
		me.caught = 0;
		WAITING.remove(p.getUuid());
		me.captiveNights = 0;
		me.opened = false;
		if (War.get().world != null) me.letGo = War.get().world.getTime();
		PICKING.remove(p.getUuid());
	}

	/** At once, with everything you had. @return whether they had you */
	public static boolean release(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || !war.person(p).captive && !isIn(p) && !HELD.containsKey(p.getUuid())) return false;
		HELD.remove(p.getUuid());
		clearRooms(p);
		HorrorDirector.get().stop(p);
		if (!war.person(p).kept.isEmpty()) giveBack(p);
		free(p);
		for (String s : new String[]{"lying", "held"}) Net.effect(p, s, 0);
		Net.data(p, "close", "{}");
		p.setHealth(Math.max(p.getHealth(), p.getMaxHealth() * 0.6F));
		Survival.safeFor(p, 200);
		if (isIn(p)) p.teleportTo(new TeleportTarget(war.world, outside(war, home(war, p)), Vec3d.ZERO, p.getYaw(), 0F, TeleportTarget.NO_OP));
		Net.effect(p, "wake", 40);
		return true;
	}

	/** Whoever stood around the table has nothing to stand around any more. */
	private static void clearRooms(ServerPlayerEntity p) {
		ServerWorld w = base(p);
		if (w == null || !HELD.isEmpty()) return;
		clearRoom(w, "table");
		clearRoom(w, "ritual");
	}

	/** Down. It is a long way, and there is somewhere at the bottom. */
	public static void pit(ServerPlayerEntity p, String why) {
		if (!isIn(p)) return;
		free(p);
		p.setHealth(p.getMaxHealth());
		if (why != null) p.sendMessage(Text.literal(why).formatted(Formatting.DARK_RED), false);
		Net.effect(p, "silence", 1);
		Net.sound(p, "chant", p.getEyePos(), 1.4F, 0.7F);
		RegistryKey<World>[] all = keys();
		DreamWorld.enter(p, all[p.getRandom().nextInt(all.length)], null, null);
		if (!DreamWorld.isIn(p)) p.teleportTo(p.getRespawnTarget(true, TeleportTarget.NO_OP));
	}

	@SuppressWarnings("unchecked")
	private static RegistryKey<World>[] keys() {
		return new RegistryKey[]{DreamWorld.KEY, DreamWorld.ELSEWHERE, DreamWorld.ELSEWHERE};
	}

	// ---------------------------------------------------------------- from your own bed

	/** Marks first: the door, the wall, the bed. Then they come while you sleep. */
	public static boolean marksAtHome(ServerPlayerEntity p, War war) {
		if (!DnConfig.get().survival.takenFromBed || !DnConfig.get().survival.cultCaptures) return false;
		WarSave.Person me = war.person(p);
		if ("forsaken".equals(me.faction) || HorrorDirector.get().data(p).homes.isEmpty()) return false;
		if (me.doorMarks == 0 && p.getRandom().nextInt(9) > 0) return false;
		if (me.doorMarks >= 3) return true;
		me.doorMarks++;
		HorrorContext x = new HorrorContext(HorrorDirector.get(), p, HorrorDirector.get().data(p));
		com.doctornowhere.event.Gore.walls(x, p.getBlockPos(), 6, me.doorMarks, 4, 60 * 20);
		p.sendMessage(Text.literal(me.doorMarks == 1 ? "There is a mark on your door." : me.doorMarks == 2 ? "The mark is on the inside now." : "The mark is beside your bed.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
		return true;
	}

	public static void slept(ServerPlayerEntity p) {
		War war = War.get();
		if (war == null || war.person(p).doorMarks < 3 || !DnConfig.get().survival.takenFromBed) return;
		p.wakeUp(false, true);
		take(p);
	}

	/** Moving house or standing guard is enough to make them give up. */
	public static void discouraged(ServerPlayerEntity p) {
		WarSave.Person me = War.get().person(p);
		if (me.doorMarks > 0) me.doorMarks--;
	}

}
