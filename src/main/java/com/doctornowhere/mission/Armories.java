package com.doctornowhere.mission;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Life;
import com.doctornowhere.war.Blast;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.TownPlan;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import com.doctornowhere.war.WarSave;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The good things of a big city are behind an iron door. A key, a favor, patience, or a charge opens it. */
public final class Armories {
	/** Until when a door stands open. */
	private static final Map<BlockPos, Long> OPEN = new HashMap<>();
	private static final Map<UUID, Pick> PICK = new HashMap<>();

	private static final class Pick {
		final BlockPos door;
		double done;

		Pick(BlockPos door) {
			this.door = door;
		}
	}

	private Armories() {}

	static void clear() {
		OPEN.clear();
		PICK.clear();
	}

	private static void say(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.GRAY), false);
	}

	public static ItemStack key() {
		ItemStack s = new ItemStack(ModItems.NOTE);
		Attach.put(s, "kind", "armory_key");
		s.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Armory key").styled(x -> x.withItalic(false)));
		return s;
	}

	private static boolean isKey(ItemStack s) {
		return s.isOf(ModItems.NOTE) && Attach.text(s, "kind").equals("armory_key");
	}

	private static BlockPos door(War war, Site s, TownPlan.Lot l) {
		return new BlockPos(l.doorX(), war.map.height(war.world, s), l.doorZ());
	}

	/** The armory whose door or wall this is, in a big city that somebody holds. */
	private static TownPlan.Lot of(War war, BlockPos at) {
		if (!DnConfig.get().missions.lockedArmories) return null;
		Site s = war.map.near(at.getX(), at.getZ(), 0);
		if (s == null || s.size() != Size.BIG || war.town(s).overrun) return null;
		TownPlan.Lot l = TownPlan.of(s).at(at.getX() + 0.5, at.getZ() + 0.5);
		int up = at.getY() - war.map.height(war.world, s);
		return l != null && l.kind() == TownPlan.Kind.ARMORY && up >= -1 && up < 6 ? l : null;
	}

	public static void register() {
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			War war = War.get();
			if (!(player instanceof ServerPlayerEntity p) || war == null || world != war.world || !world.getBlockState(hit.getBlockPos()).isOf(Blocks.IRON_DOOR) || hand != net.minecraft.util.Hand.MAIN_HAND) return ActionResult.PASS;
			if (of(war, hit.getBlockPos()) == null || OPEN.values().stream().anyMatch(t -> t > war.world.getTime()) && world.getBlockState(hit.getBlockPos()).get(DoorBlock.OPEN)) return ActionResult.PASS;
			page(p, war);
			return ActionResult.SUCCESS;
		});
		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> { // through the wall is not quieter
			War war = War.get();
			if (!(player instanceof ServerPlayerEntity p) || p.isCreative() || war == null || world != war.world || state.hasBlockEntity() || state.getHardness(world, pos) < 0.4F || of(war, pos) == null) return;
			if (p.getRandom().nextInt(3) == 0) caught(war, p, "Somebody has heard the wall.");
		});
	}

	// ---------------------------------------------------------------- once a second

	static void second(War war) {
		long now = war.world.getTime();
		OPEN.entrySet().removeIf(e -> {
			if (e.getValue() > now) return false;
			open(war.world, e.getKey(), false);
			return true;
		});
		for (ServerPlayerEntity p : List.copyOf(war.world.getPlayers())) if (PICK.containsKey(p.getUuid())) pick(war, p, PICK.get(p.getUuid()));
		if (!DnConfig.get().missions.lockedArmories || now % 100 >= 20) return;
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			Site s = war.map.near(p.getX(), p.getZ(), 30);
			if (s == null || s.size() != Size.BIG || war.town(s).overrun || war.battles.containsKey(s.id())) continue;
			for (TownPlan.Lot l : TownPlan.of(s).all(TownPlan.Kind.ARMORY)) if (war.world.isChunkLoaded(l.cx() >> 4, l.cz() >> 4) && war.world.isChunkLoaded(l.doorX() >> 4, l.doorZ() >> 4)) fit(war, s, l);
		}
	}

	/** An iron door where there was a wooden one, and once a week something worth locking up. */
	private static void fit(War war, Site s, TownPlan.Lot l) {
		ServerWorld w = war.world;
		BlockPos d = door(war, s, l);
		BlockState is = w.getBlockState(d);
		if (is.getBlock() instanceof DoorBlock && !is.isOf(Blocks.IRON_DOOR)) {
			for (int k = 0; k < 2; k++) {
				BlockState x = w.getBlockState(d.up(k));
				if (x.getBlock() instanceof DoorBlock) w.setBlockState(d.up(k), Blocks.IRON_DOOR.getStateWithProperties(x).with(DoorBlock.OPEN, false), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
			}
		} else if (is.isAir() && w.getBlockState(d.up()).isAir() && war.day() - war.save.armories.getOrDefault("blown " + d.asLong(), -9L) >= 2 && w.getBlockState(d.up(2)).isOpaqueFullCube()) { // they have put in a new one
			BlockState x = Blocks.IRON_DOOR.getDefaultState().with(DoorBlock.FACING, l.face().getOpposite());
			w.setBlockState(d, x, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
			w.setBlockState(d.up(), x.with(DoorBlock.HALF, net.minecraft.block.enums.DoubleBlockHalf.UPPER), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
		}
		String key = "stock " + d.asLong();
		if (war.day() - war.save.armories.getOrDefault(key, -99L) < 7 || !w.getPlayers(p -> l.x0() - 1 <= p.getX() && p.getX() <= l.x1() + 2 && l.z0() - 1 <= p.getZ() && p.getZ() <= l.z1() + 2).isEmpty()) return;
		war.save.armories.put(key, war.day());
		java.util.Random r = new java.util.Random(s.seed() ^ war.day() * 31 ^ l.index());
		int n = 0;
		for (int x = l.x0() + 1; x < l.x1() && n < 3; x++) for (int z = l.z0() + 1; z < l.z1() && n < 3; z++) {
			BlockPos p = new BlockPos(x, d.getY(), z);
			boolean box = w.getBlockState(p).isOf(Blocks.BARREL);
			if (!box && (!w.getBlockState(p).isAir() || !w.getBlockState(p.up()).isAir() || !w.getBlockState(p.down()).isOpaqueFullCube() || p.isWithinDistance(d, 3) || (x + z) % 2 == 0)) continue;
			if (!box) w.setBlockState(p, Blocks.BARREL.getDefaultState().with(net.minecraft.block.BarrelBlock.FACING, net.minecraft.util.math.Direction.UP));
			if (w.getBlockEntity(p) instanceof LootableContainerBlockEntity c && c.isEmpty()) {
				List<ItemStack> in = Loot.town(n == 0 ? Loot.Kind.VAULT : Loot.Kind.ARMORY, r);
				in.addAll(Loot.town(Loot.Kind.ARMORY, r));
				for (ItemStack i : in) c.setStack(r.nextInt(27), i);
			}
			n++;
			z += 2;
		}
	}

	private static void open(ServerWorld w, BlockPos d, boolean yes) {
		boolean any = false;
		for (int k = 0; k < 2; k++) {
			BlockState s = w.getBlockState(d.up(k));
			if (!s.isOf(Blocks.IRON_DOOR) || s.get(DoorBlock.OPEN) == yes) continue;
			w.setBlockState(d.up(k), s.with(DoorBlock.OPEN, yes), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
			any = true;
		}
		if (any) w.playSound(null, d, yes ? net.minecraft.sound.SoundEvents.BLOCK_IRON_DOOR_OPEN : net.minecraft.sound.SoundEvents.BLOCK_IRON_DOOR_CLOSE, net.minecraft.sound.SoundCategory.BLOCKS, 1.2F, 0.8F);
	}

	private static void unlock(War war, BlockPos d) {
		OPEN.put(d, war.world.getTime() + 20 * 100);
		open(war.world, d, true);
	}

	// ---------------------------------------------------------------- standing in front of it

	private static BlockPos near(War war, ServerPlayerEntity p) {
		Site s = war.map.near(p.getX(), p.getZ(), 0);
		if (s == null || s.size() != Size.BIG) return null;
		for (TownPlan.Lot l : TownPlan.of(s).all(TownPlan.Kind.ARMORY)) {
			BlockPos d = door(war, s, l);
			if (d.isWithinDistance(p.getBlockPos(), 4.5) && war.world.getBlockState(d).isOf(Blocks.IRON_DOOR)) return d;
		}
		return null;
	}

	private static void page(ServerPlayerEntity p, War war) {
		BlockPos d = near(war, p);
		if (d == null) return;
		List<String[]> o = new ArrayList<>();
		if (p.getInventory().contains(Armories::isKey)) o.add(new String[]{"Use the key", "dn act armory key"});
		o.add(new String[]{"Ask them to open it", "dn act armory ask"});
		o.add(new String[]{"Pick the lock (crouch and keep still)", "dn act armory pick"});
		if (p.getInventory().contains(s -> s.isOf(ModItems.CHARGE))) o.add(new String[]{"Put a charge on it", "dn act armory blow"});
		o.add(new String[]{"Walk on", ""});
		Missions.page(p, "Armory", "An iron door with one lock. Behind it is what this city keeps for a bad day.", o);
	}

	public static void act(ServerPlayerEntity p, String what) {
		War war = War.get();
		BlockPos d = war == null || !DnConfig.get().missions.lockedArmories ? null : near(war, p);
		if (d == null) return;
		Site s = war.map.near(p.getX(), p.getZ(), 0);
		WarSave.Person me = war.person(p);
		var f = war.owner(s);
		switch (what.trim()) {
			case "key" -> {
				for (int i = 0; i < p.getInventory().size(); i++) {
					ItemStack x = p.getInventory().getStack(i);
					if (!isKey(x)) continue;
					x.decrementUnlessCreative(1, p);
					unlock(war, d);
					say(p, "It turns, and breaks off. The door stays open for a minute and a half.");
					return;
				}
			}
			case "ask" -> {
				int st = me.standing.getOrDefault(f.id, 0);
				String key = "asked " + s.id() + " " + p.getUuidAsString();
				if (st < (f.id.equals(me.faction) ? 25 : 45)) say(p, "\"For our own people, and for people we owe something. You are neither.\" (Do more for " + War.title(f) + ".)");
				else if (war.day() - war.save.armories.getOrDefault(key, -99L) < 3) say(p, "\"You were in there the day before yesterday. Three days.\"");
				else {
					war.save.armories.put(key, war.day());
					unlock(war, d);
					say(p, "\"Take what you need. We count it afterwards.\"");
				}
			}
			case "pick" -> {
				PICK.put(p.getUuid(), new Pick(d));
				say(p, "Crouch in front of it and do not move. If anybody hears it, they will not ask what you are doing.");
			}
			case "blow" -> {
				if (!Life.pay(p, ModItems.CHARGE, 1)) return;
				say(p, "Five seconds.");
				for (int i = 0; i < 5; i++) Roads.later(i * 20, () -> war.world.playSound(null, d, net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), net.minecraft.sound.SoundCategory.BLOCKS, 1.5F, 1.6F));
				Roads.later(100, () -> {
					Blast.at(war.world, null, Vec3d.ofCenter(d), 1.6F, false, false);
					for (int k = 1; k >= 0; k--) if (war.world.getBlockState(d.up(k)).isOf(Blocks.IRON_DOOR)) war.world.setBlockState(d.up(k), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
					war.save.armories.put("blown " + d.asLong(), war.day());
					caught(war, p, "Everybody heard that.");
				});
			}
			default -> { }
		}
	}

	private static void pick(War war, ServerPlayerEntity p, Pick k) {
		if (!p.isAlive() || !k.door.isWithinDistance(p.getBlockPos(), 4) || !war.world.getBlockState(k.door).isOf(Blocks.IRON_DOOR)) {
			PICK.remove(p.getUuid());
			return;
		}
		if (!p.isSneaking()) return;
		k.done += (Squads.is(p, Job.ENGINEER) ? 2 : 1) / Skill.MECHANICS.less(p, 0.05);
		p.sendMessage(Text.literal("The lock: " + "|".repeat(Math.min(20, (int) (k.done / 2)))).formatted(Formatting.YELLOW), true);
		war.world.playSound(null, k.door, net.minecraft.sound.SoundEvents.BLOCK_CHAIN_STEP, net.minecraft.sound.SoundCategory.BLOCKS, 0.5F, 1.5F);
		if (k.done % 6 < 1.5 && p.getRandom().nextInt(100) < 13 * Skill.STEALTH.less(p, 0.06)) caught(war, p, "Somebody has heard you at the lock.");
		if (k.done < 40) return;
		PICK.remove(p.getUuid());
		Skill.MECHANICS.learn(p, 25);
		unlock(war, k.door);
		say(p, "It gives. The door stays open for a minute and a half.");
	}

	private static void caught(War war, ServerPlayerEntity p, String how) {
		Site s = war.map.near(p.getX(), p.getZ(), 0);
		if (s == null || war.angryTo(war.owner(s), p)) return;
		p.sendMessage(Text.literal(how).formatted(Formatting.RED), false);
		Net.sound(p, "minecraft:block.bell.use", p.getEyePos(), 1.4F, 1.2F);
		war.standing(p, war.owner(s), -12);
		war.outrage(p, war.owner(s), 420);
	}
}
