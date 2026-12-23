package com.doctornowhere.war;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.Voices;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Survival;
import com.doctornowhere.util.Mc;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Small places out in the wild where something happened to somebody. One radio, one note, and nobody to ask. */
public final class Ruins {
	public static final int CELL = 420;

	public enum Kind {
		PICNIC("picnic", "The picnic", "Under a plate", "Noon. The sirens started, so we waited for them to finish before cutting the cake.\n\nThird day. They have not finished.\n\nGranddad says nobody leaves the blanket. He is right. It walks all round the edge and it never steps on the blanket."),
		SHACK("shack", "Station nine", "Operator's log", "02:10 Called for anybody. Heard myself answer.\n02:40 Asked it to stop. It asked me to stop.\n03:15 It read out the weather for tomorrow, and then what I have written here, a little before I wrote it.\n03:16 It says do not open the door. I had not heard the door."),
		BUS("bus", "Bus seven", "Driver's sheet", "Boarded: 22.\nStop at the bridge: 22.\nStop at the mill: 22.\nStop at the school: 23 got off.\n\nI counted them twice. They all said good morning. The last one said it in my voice."),
		LAMPS("lamps", "The ring of lamps", "Pinned to the chair", "Sit in the middle and face out. While all the lamps burn you can see it standing behind them. If one goes out, look at that one and nowhere else until I am back with matches.\n\nI will not be long. - D."),
		HOSPITAL("hospital", "The aid tent", "Night nurse", "Bed 1, broken arm. Mended by morning.\nBed 2, fever. Gone by morning.\nBed 3, was empty. Not empty by morning.\n\nNone of them will tell me their names. All of them know mine."),
		HOUSE("house", "The Henderson house", "On the ceiling, by the table", "Dear neighbors, thank you for the pie. We are quite all right up here. You get used to it. The only trouble is that at night we can hear you all walking about on our ceiling."),
		PARACHUTE("parachute", "The jumper", "Jumpmaster's card", "Nine men. Nine chutes packed, I packed them.\nCounted ten open.\n\nThe tenth one was not falling. It came down slower than the rest of us, and it was looking for a place to stand."),
		GRAVES("graves", "The seven", "Digger's book", "Six from the farm, so six holes. Did the work, put the stones up, went to wash.\n\nCame back and there were seven. The new one is the best dug of the lot. Nice square corners. It is empty and it is cold and it is just my size, and I am not staying to find out."),
		CHECKPOINT("checkpoint", "Checkpoint four", "Gate book", "21:00 Forty people through from the east. No papers. Polite.\n21:30 Radioed east to say they had arrived.\n21:32 East says nobody has left. East says it is all there still, all forty, standing in the square.\n21:33 Closed the gate. They are being polite about that too."),
		PLAYGROUND("playground", "The playground", "In crayon", "Rules for the new friend:\n1. You can not see him when you look.\n2. He is always It.\n3. If the swing goes by itself say HELLO.\n4. If it stops say SORRY.\n5. go home before the bell. there is no bell");

		public final String id, title, noteTitle, note;

		Kind(String id, String title, String noteTitle, String note) {
			this.id = id;
			this.title = title;
			this.noteTitle = noteTitle;
			this.note = note;
		}
	}

	public record Ruin(int x, int z, Kind kind) {
		public String key() {
			return "ruin " + x + " " + z;
		}
	}

	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private Ruins() {}

	public static void clear() {
		NEXT.clear();
	}

	private static final Map<Long, java.util.Optional<Ruin>> KNOWN = new java.util.concurrent.ConcurrentHashMap<>();

	/** The one in this square of the world, if there is one. Worked out once, from the seed, and only ever on flat, dry ground. */
	public static Ruin in(ServerWorld w, WarMap map, int cx, int cz) {
		return KNOWN.computeIfAbsent(WarMap.mix(map.seed, cx, cz), k -> java.util.Optional.ofNullable(place(w, map, cx, cz))).orElse(null);
	}

	private static Ruin place(ServerWorld w, WarMap map, int cx, int cz) {
		long h = WarMap.mix(map.seed + 313, cx, cz);
		if (Math.floorMod(h, 10) == 0) return null;
		for (int go = 0; go < 9; go++) {
			long g = WarMap.mix(h, go, 77);
			int x = cx * CELL + 40 + (int) Math.floorMod(g >>> 9, CELL - 80), z = cz * CELL + 40 + (int) Math.floorMod(g >>> 27, CELL - 80);
			if (free(map, x, z) && flat(w, map, x, z)) return new Ruin(x, z, Kind.values()[(int) Math.floorMod(cx * 3L + cz * 7L + map.seed % 10, 10)]); // neighbors are never the same
		}
		return null;
	}

	private static boolean free(WarMap map, int x, int z) {
		if (WarMap.wild(x, z) || map.near(x, z, 70) != null) return false;
		for (WarMap.Road r : map.roads) {
			if (Math.min(r.a().distance(x, z), r.b().distance(x, z)) > r.length()) continue;
			for (int i = 0; i <= 40; i++) {
				double[] q = r.at(i / 40.0);
				if (Math.hypot(q[0] - x, q[1] - z) < 22) return false;
			}
		}
		return true;
	}

	private static boolean flat(ServerWorld w, WarMap map, int x, int z) {
		int sea = w.getSeaLevel(), c = map.surface(w, x, z);
		if (c < sea + 1) return false;
		for (int i = 0; i < 6; i++) {
			int y = map.surface(w, x + (int) Math.round(Math.cos(i * Math.PI / 3) * 9), z + (int) Math.round(Math.sin(i * Math.PI / 3) * 9));
			if (y < sea + 1 || Math.abs(y - c) > 2) return false;
		}
		return true;
	}

	public static Ruin near(ServerWorld w, WarMap map, double x, double z, double reach) {
		Ruin best = null;
		for (int i = (int) Math.floor((x - reach) / CELL); i <= (int) Math.floor((x + reach) / CELL); i++) for (int j = (int) Math.floor((z - reach) / CELL); j <= (int) Math.floor((z + reach) / CELL); j++) {
			Ruin r = in(w, map, i, j);
			if (r != null && Math.hypot(r.x - x, r.z - z) < reach && (best == null || Math.hypot(r.x - x, r.z - z) < Math.hypot(best.x - x, best.z - z))) best = r;
		}
		return best;
	}

	public static ItemStack note(Kind k) {
		ItemStack s = new ItemStack(ModItems.NOTE);
		Attach.put(s, "kind", "ruin");
		Attach.put(s, "n", k.ordinal());
		s.set(DataComponentTypes.CUSTOM_NAME, Text.literal(k.noteTitle).styled(x -> x.withItalic(false)));
		return s;
	}

	// ---------------------------------------------------------------- being there

	static void second(War war) {
		long now = war.world.getTime();
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			if (p.isSpectator() || !p.isAlive()) continue;
			Ruin r = near(war.world, war.map, p.getX(), p.getZ(), 26);
			if (r == null) continue;
			BlockPos radio = radio(war, r);
			if (radio != null && now >= NEXT.getOrDefault(p.getUuid(), 0L)) {
				Vec3d at = radio.toCenterPos();
				if (p.squaredDistanceTo(at) < 24 * 24) {
					int n = 1 + p.getRandom().nextInt(3);
					Voices.play(p, "ruin." + r.kind.id + n, at, 1.1F, p.squaredDistanceTo(at) < 13 * 13);
					NEXT.put(p.getUuid(), now + 20L * (16 + p.getRandom().nextInt(14)));
				}
			}
			if (Math.hypot(p.getX() - r.x, p.getZ() - r.z) > 11 || !war.save.found.add(r.key())) continue;
			WarSave.Person w = war.person(p);
			w.scenes.add(r.key());
			for (ServerPlayerEntity o : war.world.getPlayers()) if (o != p && o.squaredDistanceTo(p) < 40 * 40) war.person(o).scenes.add(r.key());
			com.doctornowhere.survival.Scenes.text(p, r.kind.title, "", 70);
			Survival.sanity(p, -4);
			after(war, p, r);
		}
	}

	/** Where its radio stands, if nobody has taken it or switched it off. */
	private static BlockPos radio(War war, Ruin r) {
		if (!war.world.isChunkLoaded(r.x >> 4, r.z >> 4)) return null;
		int y = war.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, r.x, r.z);
		for (BlockPos p : BlockPos.iterate(r.x - 8, y - 9, r.z - 8, r.x + 8, y + 4, r.z + 8)) {
			var s = war.world.getBlockState(p);
			if (s.isOf(ModBlocks.OLD_RADIO)) return s.get(Properties.LIT) ? p.toImmutable() : null;
		}
		return null;
	}

	/** The first time anybody walks in, it is not always as empty as it looks. */
	private static void after(War war, ServerPlayerEntity p, Ruin r) {
		int k = p.getRandom().nextInt(100);
		Vec3d c = new Vec3d(r.x + 0.5, p.getY(), r.z + 0.5);
		if (r.kind == Kind.PARACHUTE || r.kind == Kind.PLAYGROUND || k < 35) Tracks.trail(war.world, c.add(3, 0, 3), c.add(p.getRandom().nextBoolean() ? 30 : -30, 0, 26), r.kind == Kind.PARACHUTE ? Tracks.CLAW : Tracks.BOOT, false);
		if (r.kind == Kind.PICNIC) Tracks.circled(war.world, c, 5.5);
		if (k > 78 && !war.truce()) Roads.later(20 * (14 + p.getRandom().nextInt(20)), () -> {
			if (!p.isAlive() || p.getEntityWorld() != war.world || p.squaredDistanceTo(c.x, p.getY(), c.z) > 40 * 40) return;
			var spot = Mc.standNear(war.world, Mc.around(p, 150 + p.getRandom().nextInt(60), 18), 2F);
			if (spot.isPresent()) HorrorDirector.get().spawn(p, r.kind == Kind.HOUSE ? Creature.THE_TENANT : r.kind == Kind.PLAYGROUND ? Creature.THE_UNDERSTUDY : Creature.THE_REMNANT, spot.get(), WatcherEntity.Mode.WATCH, 20 * 60, false);
		});
	}

	// ---------------------------------------------------------------- building them

	/** Draws whatever part of a ruin falls in this piece of the world. */
	public static void draw(Paint p, WarMap map, int x0, int z0, int x1, int z1) {
		for (int i = Math.floorDiv(x0 - 10, CELL); i <= Math.floorDiv(x1 + 10, CELL); i++) for (int j = Math.floorDiv(z0 - 10, CELL); j <= Math.floorDiv(z1 + 10, CELL); j++) {
			Ruin r = in(p.w.toServerWorld(), map, i, j);
			if (r == null || r.x + 9 < x0 || r.x - 9 > x1 || r.z + 9 < z0 || r.z - 9 > z1) continue;
			int g = map.surface(p.w.toServerWorld(), r.x, r.z);
			build(p, r, g);
		}
	}

	private static void radio(Paint p, int x, int y, int z, Direction d) {
		p.set(x, y, z, ModBlocks.OLD_RADIO.getDefaultState().with(Properties.HORIZONTAL_FACING, d).with(Properties.LIT, true));
	}

	private static List<ItemStack> loot(Ruin r, Loot.Kind k, Random q) {
		List<ItemStack> l = new ArrayList<>(Loot.town(k, q));
		l.add(0, note(r.kind));
		return l;
	}

	/** A level place to stand it on: ground under, air above. */
	private static void level(Paint p, int x, int g, int z, int w, int d, int up, Block floor) {
		for (int a = -w; a <= w; a++) for (int b = -d; b <= d; b++) {
			p.fill(x + a, g - 2, z + b, Blocks.DIRT.getDefaultState());
			p.set(x + a, g - 1, z + b, floor);
			for (int k = 0; k < up; k++) p.set(x + a, g + k, z + b, Blocks.AIR);
		}
	}

	public static void build(Paint p, Ruin r, int g) {
		Random q = new Random(WarMap.mix(99, r.x, r.z));
		int x = r.x, z = r.z;
		switch (r.kind) {
			case PICNIC -> picnic(p, r, x, g, z, q);
			case SHACK -> shack(p, r, x, g, z, q);
			case BUS -> bus(p, r, x, g, z, q);
			case LAMPS -> lamps(p, r, x, g, z, q);
			case HOSPITAL -> hospital(p, r, x, g, z, q);
			case HOUSE -> house(p, r, x, g, z, q);
			case PARACHUTE -> parachute(p, r, x, g, z, q);
			case GRAVES -> graves(p, r, x, g, z, q);
			case CHECKPOINT -> checkpoint(p, r, x, g, z, q);
			case PLAYGROUND -> playground(p, r, x, g, z, q);
		}
	}

	/** A blanket, a cake with one slice gone, five plates, and flattened grass all the way round. */
	private static void picnic(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 6, 6, 5, Blocks.GRASS_BLOCK);
		for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
			double d = Math.hypot(a, b);
			if (d > 4.4 && d < 5.9) p.set(x + a, g - 1, z + b, q.nextInt(3) == 0 ? Blocks.COARSE_DIRT : Blocks.DIRT_PATH);
			if (Math.abs(a) <= 2 && Math.abs(b) <= 2) p.set(x + a, g, z + b, (a + b) % 2 == 0 ? Blocks.RED_CARPET : Blocks.WHITE_CARPET);
		}
		p.set(x, g, z, Blocks.CAKE.getDefaultState().with(Properties.BITES, 1));
		p.chest(x + 2, g, z - 2, Direction.SOUTH, loot(r, Loot.Kind.HOUSE, q), q);
		radio(p, x - 2, g, z - 2, Direction.SOUTH);
		for (int[] c : new int[][]{{-2, 1}, {2, 1}, {0, 2}, {0, -2}}) p.set(x + c[0], g, z + c[1], Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE);
		p.sign(x + 4, g, z + 4, 6, "", "stay on", "the blanket", "");
	}

	private static void shack(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 4, 4, 7, Blocks.COARSE_DIRT);
		for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
			boolean edge = Math.abs(a) == 3 || Math.abs(b) == 3;
			p.set(x + a, g - 1, z + b, Blocks.SPRUCE_PLANKS);
			if (edge) for (int k = 0; k < 3; k++) p.set(x + a, g + k, z + b, Math.abs(a) == 3 && Math.abs(b) == 3 ? Blocks.SPRUCE_LOG : k == 1 && a == 0 && b == -3 ? Blocks.GLASS : q.nextInt(8) == 0 ? Blocks.STRIPPED_SPRUCE_WOOD : Blocks.SPRUCE_PLANKS);
			p.slab(x + a, g + 3, z + b, Blocks.DARK_OAK_SLAB, false);
		}
		p.door(x, g, z + 3, Blocks.SPRUCE_DOOR, Direction.NORTH);
		for (int k = 0; k < 3; k++) for (int a = -1; a <= 1; a++) if (q.nextInt(3) > 0) p.facing(x + a, g + k, z + 2, ModBlocks.BOARDS, Direction.NORTH); // from the inside
		p.box(x - 2, g, z - 2, x + 1, g, z - 2, Blocks.BARREL);
		radio(p, x - 1, g + 1, z - 2, Direction.SOUTH);
		p.light(x + 1, g + 1, z - 2, Blocks.LANTERN, false);
		p.stairs(x - 1, g, z - 1, Blocks.SPRUCE_STAIRS, Direction.SOUTH);
		p.chest(x + 2, g, z, Direction.WEST, loot(r, Loot.Kind.OFFICE, q), q);
		for (int k = 4; k < 15; k++) p.set(x + 2, g + k, z - 2, Blocks.IRON_BARS);
		for (int k : new int[]{8, 11, 14}) for (int a = -1; a <= 1; a++) p.set(x + 2 + a, g + k, z - 2, Blocks.IRON_BARS);
		p.set(x + 2, g + 15, z - 2, Blocks.REDSTONE_TORCH);
	}

	private static void bus(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 4, 8, 6, Blocks.COARSE_DIRT);
		for (int b = -6; b <= 6; b++) for (int a = -2; a <= 2; a++) {
			boolean side = Math.abs(a) == 2, end = Math.abs(b) == 6;
			if (side && (b == -4 || b == 4)) p.set(x + a, g, z + b, Blocks.COAL_BLOCK);
			else p.set(x + a, g, z + b, Blocks.YELLOW_CONCRETE);
			if (side || end) {
				p.set(x + a, g + 1, z + b, Blocks.YELLOW_CONCRETE);
				p.set(x + a, g + 2, z + b, side && end ? Blocks.YELLOW_CONCRETE : q.nextInt(4) == 0 ? Blocks.AIR : Blocks.GLASS);
				p.set(x + a, g + 3, z + b, b % 3 == 0 ? Blocks.BLACK_CONCRETE : Blocks.YELLOW_CONCRETE);
			}
			p.set(x + a, g + 4, z + b, Blocks.YELLOW_CONCRETE);
		}
		for (int k = 1; k < 3; k++) p.set(x + 2, g + k, z + 5, Blocks.AIR); // the door is open
		for (int b = -5; b <= 3; b++) for (int a : new int[]{-1, 1}) p.stairs(x + a, g + 1, z + b, Blocks.DARK_OAK_STAIRS, Direction.NORTH);
		p.set(x - 1, g + 1, z + 5, Blocks.LEVER.getDefaultState().with(Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.FLOOR));
		radio(p, x + 1, g + 1, z + 4, Direction.NORTH);
		p.chest(x, g + 1, z - 5, Direction.SOUTH, loot(r, Loot.Kind.WRECK, q), q);
		p.set(x, g + 1, z, Blocks.BROWN_CARPET);
		p.sign(x + 4, g, z + 5, 4, "School bus 7", "22 seats", "", "23");
	}

	/** Lanterns on posts in a ring, one of them out, and a chair. */
	private static void lamps(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 3, 3, 5, Blocks.COARSE_DIRT);
		int out = q.nextInt(12);
		for (int i = 0; i < 12; i++) {
			double a = i * Math.PI / 6;
			int lx = x + (int) Math.round(Math.cos(a) * 8), lz = z + (int) Math.round(Math.sin(a) * 8);
			if (!p.in(lx, lz)) continue;
			int y = p.ground(lx, lz);
			if (y < g - 6 || y > g + 6) continue;
			for (int k = 0; k < 2; k++) p.set(lx, y + k, lz, Blocks.SPRUCE_FENCE);
			if (i != out) p.light(lx, y + 2, lz, Blocks.LANTERN, false);
		}
		p.stairs(x, g, z, Blocks.OAK_STAIRS, Direction.SOUTH);
		radio(p, x + 1, g, z, Direction.SOUTH);
		p.chest(x - 1, g, z, Direction.SOUTH, loot(r, Loot.Kind.HOUSE, q), q);
		for (int i = 0; i < 6; i++) p.set(x + q.nextInt(5) - 2, g, z + 2 + q.nextInt(2), Blocks.DEAD_BUSH);
	}

	private static void hospital(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 5, 6, 6, Blocks.DIRT_PATH);
		for (int b = -5; b <= 5; b++) for (int a = -4; a <= 4; a++) {
			int h = 4 - Math.abs(a) / 2;
			p.set(x + a, g + h, z + b, a == 0 && Math.abs(b) < 5 || a % 4 != 0 ? Blocks.WHITE_WOOL : Blocks.LIGHT_GRAY_WOOL);
			if (Math.abs(a) == 4) for (int k = 0; k < h; k++) if (q.nextInt(7) > 0) p.set(x + a, g + k, z + b, Blocks.WHITE_WOOL);
			if (b == -5) for (int k = 0; k < h; k++) p.set(x + a, g + k, z + b, Blocks.WHITE_WOOL);
		}
		for (int k = 2; k < 4; k++) p.set(x, g + k, z - 4, k == 3 ? Blocks.RED_WOOL : Blocks.RED_WOOL);
		for (int i = 0; i < 3; i++) for (int s : new int[]{-1, 1}) {
			p.bed(x + s * 3, g, z - 3 + i * 3, i == 2 && s == 1 ? Blocks.RED_BED : Blocks.WHITE_BED, s < 0 ? Direction.WEST : Direction.EAST);
			if (i < 2) p.set(x + s * 2, g, z - 2 + i * 3, Blocks.OAK_FENCE);
		}
		p.set(x + 2, g, z + 4, ModBlocks.blood(q.nextInt(4)));
		p.set(x - 1, g, z - 4, Blocks.CAULDRON);
		p.set(x + 1, g, z - 4, Blocks.BREWING_STAND);
		p.light(x, g + 3, z + 1, Blocks.LANTERN, true);
		p.set(x + 3, g, z + 4, Blocks.BARREL);
		radio(p, x + 3, g + 1, z + 4, Direction.WEST);
		p.chest(x - 3, g, z + 4, Direction.EAST, loot(r, Loot.Kind.CLINIC, q), q);
	}

	/** An ordinary room, built upside down. The rug is on the ceiling, and so is supper. */
	private static void house(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 5, 5, 8, Blocks.COARSE_DIRT);
		for (int a = -4; a <= 4; a++) for (int b = -4; b <= 4; b++) {
			boolean edge = Math.abs(a) == 4 || Math.abs(b) == 4;
			p.set(x + a, g - 1, z + b, Blocks.WHITE_CONCRETE); // what should have been overhead
			if (edge) for (int k = 0; k < 5; k++) p.set(x + a, g + k, z + b, Math.abs(a) == 4 && Math.abs(b) == 4 ? Blocks.OAK_LOG : k == 3 && (a % 3 == 0 && Math.abs(b) == 4 || b % 3 == 0 && Math.abs(a) == 4) ? Blocks.GLASS : Blocks.OAK_PLANKS);
			p.set(x + a, g + 5, z + b, Blocks.SPRUCE_PLANKS);
		}
		p.set(x, g, z + 4, Blocks.AIR);
		p.set(x, g + 1, z + 4, Blocks.AIR);
		p.set(x, g + 4, z, Blocks.OAK_FENCE); // the table
		p.set(x, g + 3, z, Blocks.OAK_PLANKS);
		p.set(x + 1, g + 3, z, Blocks.OAK_PLANKS);
		p.set(x + 1, g + 4, z, Blocks.OAK_FENCE);
		p.stairsTop(x - 1, g + 4, z, Blocks.OAK_STAIRS, Direction.EAST);
		p.stairsTop(x + 2, g + 4, z, Blocks.OAK_STAIRS, Direction.WEST);
		p.set(x - 3, g + 4, z - 3, Blocks.BOOKSHELF);
		p.set(x - 3, g + 3, z - 3, Blocks.BOOKSHELF);
		p.set(x + 3, g + 4, z - 3, Blocks.SMOKER);
		p.set(x + 3, g + 4, z - 2, Blocks.BARREL);
		p.light(x, g, z - 2, Blocks.LANTERN, false); // the lamp hangs up from the floor
		p.set(x - 2, g, z + 2, Blocks.SPRUCE_TRAPDOOR);
		p.chest(x + 3, g, z + 1, Direction.WEST, loot(r, Loot.Kind.HOUSE, q), q);
		radio(p, x - 3, g, z, Direction.EAST);
	}

	private static void parachute(Paint p, Ruin r, int x, int g, int z, Random q) {
		int y = g + 9;
		for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
			double d = Math.hypot(a, b);
			if (d > 5.2) continue;
			int h = (int) Math.round(3.4 - d * d / 9);
			p.set(x + a, y + h, z + b, (Math.floorDiv(a + 20, 3) + Math.floorDiv(b + 20, 3)) % 2 == 0 ? Blocks.WHITE_WOOL : Blocks.LIGHT_GRAY_WOOL);
			if (d > 4.4) p.set(x + a, y + h - 1, z + b, Blocks.WHITE_WOOL);
		}
		// a dead tree has hold of it
		for (int k = 0; k < 12; k++) p.set(x + 4, g + k, z + 1, Blocks.STRIPPED_OAK_LOG);
		for (int k = 1; k < 4; k++) p.set(x + 4 - k, g + 8, z + 1, Blocks.STRIPPED_OAK_LOG.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.X));
		for (int[] c : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) for (int k = 0; k < 4; k++) p.set(x + c[0] * (4 - k) / 4, y - k + 1, z + c[1] * (4 - k) / 4, Blocks.IRON_CHAIN);
		p.set(x, g + 5, z, Blocks.IRON_CHAIN);
		p.set(x, g + 4, z, Blocks.IRON_BARS); // the harness, still done up
		level(p, x, g, z, 1, 1, 3, Blocks.COARSE_DIRT);
		p.chest(x - 1, g, z, Direction.SOUTH, loot(r, Loot.Kind.CRASH, q), q);
		radio(p, x + 1, g, z + 1, Direction.SOUTH);
	}

	private static void graves(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 7, 4, 5, Blocks.GRASS_BLOCK);
		for (int i = 0; i < 7; i++) {
			int gx = x - 6 + i * 2;
			if (i < 6) for (int b = 0; b < 3; b++) p.set(gx, g - 1, z + b, Blocks.COARSE_DIRT);
			else for (int b = 0; b < 3; b++) for (int k = 1; k <= 3; k++) p.set(gx, g - k, z + b, k == 3 ? Blocks.POLISHED_DEEPSLATE : Blocks.AIR); // the neat one
			p.set(gx, g, z - 1, i == 6 ? Blocks.CHISELED_STONE_BRICKS : q.nextBoolean() ? Blocks.MOSSY_COBBLESTONE_WALL : Blocks.COBBLESTONE_WALL);
			if (i < 6 && q.nextInt(3) == 0) p.set(gx, g, z + 1, Blocks.POPPY);
		}
		p.set(x + 6, g - 1, z - 1, Blocks.STONE_BRICKS);
		for (int k = 1; k <= 2; k++) p.ladder(x + 6, g - k, z + 2, Direction.NORTH);
		p.light(x + 4, g, z - 3, Blocks.SOUL_LANTERN, false);
		p.chest(x - 3, g, z - 3, Direction.SOUTH, loot(r, Loot.Kind.WRECK, q), q);
		radio(p, x - 1, g, z - 3, Direction.SOUTH);
		p.sign(x + 5, g, z + 3, 8, "", "do not count", "them", "");
	}

	private static void checkpoint(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 7, 4, 6, Blocks.GRAVEL);
		for (int a = -7; a <= 7; a++) for (int b = -1; b <= 1; b++) p.set(x + a, g - 1, z + b, Blocks.DIRT_PATH);
		for (int s : new int[]{-1, 1}) for (int a = -1; a <= 1; a++) for (int k = 0; k < 2; k++) p.set(x + a, g + k, z + s * 3, ModBlocks.SANDBAGS);
		for (int b = -1; b <= 1; b++) p.set(x, g + 1, z + b, b == 0 ? Blocks.WHITE_CONCRETE : Blocks.RED_CONCRETE); // lowered
		// the booth
		for (int a = 3; a <= 6; a++) for (int b = 2; b <= 4; b++) {
			boolean edge = a == 3 || a == 6 || b == 2 || b == 4;
			if (edge && !(a == 4 && b == 2)) for (int k = 0; k < 3; k++) p.set(x + a, g + k, z + b, k == 1 ? Blocks.GLASS : Blocks.GRAY_CONCRETE);
			p.set(x + a, g + 3, z + b, Blocks.POLISHED_ANDESITE);
		}
		p.chest(x + 5, g, z + 3, Direction.WEST, loot(r, Loot.Kind.OFFICE, q), q);
		p.set(x + 7, g, z + 3, Blocks.BARREL);
		radio(p, x + 7, g + 1, z + 3, Direction.NORTH);
		p.set(x - 3, g, z - 3, ModBlocks.FLOODLIGHT.getDefaultState());
		for (int b : new int[]{-4, -3, 3, 4}) p.set(x - 1, g, z + b, ModBlocks.BARBED_WIRE);
		// shoes, two by two, all pointing the same way
		for (int i = 0; i < 9; i++) p.set(x - 7 + i % 5, g, z - 1 + i / 5 * 2, i % 2 == 0 ? Blocks.BROWN_CARPET : Blocks.BLACK_CARPET);
		p.sign(x - 2, g, z + 2, 12, "HALT", "One at a time", "", "No. One.");
	}

	private static void playground(Paint p, Ruin r, int x, int g, int z, Random q) {
		level(p, x, g, z, 7, 5, 7, Blocks.GRASS_BLOCK);
		for (int a : new int[]{-6, 0}) for (int k = 0; k < 5; k++) for (int s : new int[]{0}) p.set(x + a, g + k, z - 3, Blocks.OAK_LOG);
		for (int a = -5; a < 0; a++) p.set(x + a, g + 4, z - 3, Blocks.OAK_LOG.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.X));
		for (int a : new int[]{-4, -2}) {
			for (int k = 2; k < 4; k++) p.set(x + a, g + k, z - 3, Blocks.IRON_CHAIN);
			p.slab(x + a, g + 1, z - 3, Blocks.DARK_OAK_SLAB, a == -2);
		}
		for (int k = 0; k < 4; k++) { // the slide
			p.stairs(x + 6 - k, g + 3 - k + (k == 0 ? 0 : 0), z - 2, Blocks.QUARTZ_STAIRS, Direction.EAST);
			for (int h = 0; h < 3 - k; h++) p.set(x + 6 - k, g + h, z - 2, Blocks.OAK_FENCE);
		}
		for (int k = 0; k < 4; k++) {
			p.set(x + 7, g + k, z - 2, Blocks.OAK_PLANKS);
			p.ladder(x + 7, g + k, z - 1, Direction.SOUTH);
		}
		for (int a = -5; a <= -1; a++) for (int b = 1; b <= 4; b++) { // the sandpit, with something drawn in it
			boolean rim = a == -5 || a == -1 || b == 1 || b == 4;
			p.set(x + a, rim ? g : g - 1, z + b, rim ? Blocks.SPRUCE_SLAB : a == -3 || b == 2 ? Blocks.SOUL_SAND : Blocks.SAND);
		}
		p.set(x + 3, g, z + 2, Blocks.NOTE_BLOCK);
		p.chest(x + 5, g, z + 3, Direction.NORTH, loot(r, Loot.Kind.HOUSE, q), q);
		radio(p, x + 2, g, z + 4, Direction.NORTH);
		p.sign(x + 1, g, z + 1, 0, "Children must", "be collected", "by somebody", "");
	}
}
