package com.doctornowhere.war;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.campaign.Growth;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.mission.Estates;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Guard;
import com.doctornowhere.util.Mc;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;

/**
 * The big ones: two floors, twenty rooms, a steel door on a hillside. Built before the war by people who thought that they
 * would be the only ones left. Somebody lives in every one of them. There is never the same reason why nobody came out.
 */
public final class Deep {
	/** One in a square of this many blocks, at most. */
	public static final int GRID = 1900;
	private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE, PITCH = 10, ROOMS = 5, LONG = ROOMS * PITCH + 3;

	public enum Room { GUARD, DORM, MESS, WASH, CLINIC, RADIO, POWER, STORES, CHAPEL, OFFICE, VAULT, COMMAND, LAB, CELLS, FLOODED, ARCHIVE, HALL, MORGUE, SCHOOL, NOTHING }

	/** Who is down there now. */
	public enum Who { NOBODY, SQUATTERS, CULT, SOMETHING }

	/** What is written down about one. */
	public static final class Data {
		public int cx, cz, x, y, z;
		public int built;
		public boolean ready, power, closed;
		public String who = "";
		public long came = -100;
		public TreeSet<Integer> seen = new TreeSet<>(), told = new TreeSet<>();
		public boolean hangar;
	}

	private static final String[][] STORIES = {
			{"The door was welded shut. From the inside.", "Forty beds. Thirty-nine names on the wall.", "Somebody has laid the table for the whole shift, every day, until there was nothing left to put on it.", "The last page says: he knocks like one of us now.", "They stopped counting at day 311. The handwriting changes at 212."},
			{"Drawings of children on concrete. A sun in every one of them.", "The teacher has written the same sentence for eleven pages: we do not talk to the pipes.", "Small shoes, in a row, by size.", "Whoever drew this has never seen the sun. It has too many arms.", "One chair stands in front of the pipe."},
			{"The pressure door has been pushed. Not pulled.", "Specimen drawers, open, from the inside.", "It ate the labels, the notes say. Only the labels.", "They gave it a number, then a name, and then the keys.", "The last recording is somebody saying please in nine languages."},
			{"A choir book on every bed.", "They cut the generator themselves. In the dark it stops, somebody has carved. In the dark it stops.", "Every clock has been set to the same minute.", "The candles are new.", "There is a door on the plan that is not in the wall."}};

	private static final Map<Integer, Integer> INSIDE = new HashMap<>();
	private static final Map<Long, List<SoldierEntity>> PEOPLE = new HashMap<>();

	private Deep() {}

	public static void clear() {
		PEOPLE.values().forEach(l -> l.forEach(net.minecraft.entity.Entity::discard));
		PEOPLE.clear();
		INSIDE.clear();
	}

	private static long key(int cx, int cz) {
		return (long) cx << 32 | cz & 0xFFFFFFFFL;
	}

	/** The one in this square of the map, or null. Worked out from the seed and the shape of the land, once. */
	public static Data in(War war, int cx, int cz) {
		Data d = war.save.deep.get(cx + " " + cz);
		if (d != null) return d.closed ? null : d;
		d = new Data();
		d.cx = cx;
		d.cz = cz;
		d.closed = true;
		Random r = new Random(WarMap.mix(war.map.seed + 733, cx, cz));
		if (r.nextInt(4) > 0) for (int i = 0; i < 24; i++) {
			int x = cx * GRID + 150 + r.nextInt(GRID - 300), z = cz * GRID + 150 + r.nextInt(GRID - 300);
			if (war.map.near(x, z, 240) != null || war.map.near(x + LONG, z, 240) != null || WarMap.wild(x, z)) continue;
			int g = war.map.surface(war.world, x, z), low = 999;
			if (g < 68) continue;
			for (int u = 0; u <= LONG; u += 13) for (int v = -14; v <= 14; v += 14) low = Math.min(low, war.map.surface(war.world, x + u, z + v));
			if (low < 66 || g - low > 9) continue;
			boolean rail = false;
			if (com.doctornowhere.rail.Rails.on()) for (var l : com.doctornowhere.rail.Line.links(war.map)) rail |= l.off(x + 25, z) < 260;
			if (rail) continue;
			d.x = x;
			d.y = low - 18;
			d.z = z;
			d.closed = false;
			d.who = Who.values()[r.nextInt(10) < 1 ? 0 : 1 + r.nextInt(3)].name();
			d.hangar = r.nextInt(100) < 11 * DnConfig.get().war.hangars;
			break;
		}
		war.save.deep.put(cx + " " + cz, d);
		return d.closed ? null : d;
	}

	/** The nearest one within so many squares, or the nearest one with something under nets beside it. */
	public static Data nearest(War war, double x, double z, int squares, boolean hangar) {
		Data best = null;
		int cx = Math.floorDiv((int) x, GRID), cz = Math.floorDiv((int) z, GRID);
		for (int i = -squares; i <= squares; i++) for (int j = -squares; j <= squares; j++) {
			Data d = in(war, cx + i, cz + j);
			if (hangar && (d == null || !d.hangar)) continue;
			if (d != null && (best == null || Math.hypot(d.x - x, d.z - z) < Math.hypot(best.x - x, best.z - z))) best = d;
		}
		return best;
	}

	/** Which room is number i: five on each side of the corridor, on two floors. */
	public static Room[] plan(Data d, long seed) {
		Random r = new Random(WarMap.mix(seed + 734, d.cx, d.cz));
		List<Room> up = new ArrayList<>(List.of(Room.DORM, Room.DORM, Room.MESS, Room.WASH, Room.CLINIC, Room.RADIO, Room.POWER, Room.STORES, Room.OFFICE)), down = new ArrayList<>(List.of(Room.VAULT, Room.COMMAND, Room.LAB, Room.CELLS, Room.FLOODED, Room.ARCHIVE, Room.HALL, Room.MORGUE, Room.STORES, r.nextBoolean() ? Room.SCHOOL : Room.CHAPEL));
		java.util.Collections.shuffle(up, r);
		java.util.Collections.shuffle(down, r);
		up.addFirst(Room.GUARD);
		up.addAll(down);
		return up.toArray(new Room[0]);
	}

	// ---------------------------------------------------------------- building

	private static final class Builder {
		final ServerWorld w;
		final Data d;
		final Random r;

		Builder(War war, Data d, int part) {
			w = war.world;
			this.d = d;
			r = new Random(WarMap.mix(war.map.seed + 740 + part, d.x, d.z));
		}

		BlockPos at(int u, int h, int v) {
			return new BlockPos(d.x + u, d.y + h, d.z + v);
		}

		void set(int u, int h, int v, BlockState s) {
			w.setBlockState(at(u, h, v), s, FLAGS);
		}

		void set(int u, int h, int v, Block b) {
			set(u, h, v, b.getDefaultState());
		}

		BlockState wall(int u, int h, int v) {
			int k = Math.floorMod(WarMap.mix(9, (d.x + u) * 31 + h, d.z + v), 23);
			return (k < 3 ? Blocks.STONE_BRICKS : k < 5 ? Blocks.CRACKED_STONE_BRICKS : k < 7 ? Blocks.LIGHT_GRAY_CONCRETE : k == 7 ? Blocks.MOSSY_STONE_BRICKS : Blocks.GRAY_CONCRETE).getDefaultState();
		}

		/** Hollow, with walls round it. */
		void box(int u0, int h0, int v0, int u1, int h1, int v1, Block floor) {
			for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) for (int h = h0; h <= h1; h++) {
				boolean shell = u == u0 || u == u1 || v == v0 || v == v1 || h == h0 || h == h1;
				set(u, h, v, h == h0 ? floor.getDefaultState() : shell ? wall(u, h, v) : Blocks.AIR.getDefaultState());
			}
		}

		void door(int u, int h, int v, Direction f, Block b, boolean open) {
			BlockState s = b.getDefaultState().with(Properties.HORIZONTAL_FACING, f).with(Properties.OPEN, open);
			set(u, h, v, s);
			set(u, h + 1, v, s.with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
		}

		void fill(int u, int h, int v, Loot.Kind kind, int most) {
			set(u, h, v, Blocks.BARREL);
			if (!(w.getBlockEntity(at(u, h, v)) instanceof LootableContainerBlockEntity c)) return;
			List<ItemStack> in = Loot.town(kind, r);
			for (int i = 0; i < Math.min(most, in.size()); i++) c.setStack((i * 7 + 3) % 27, in.get(i));
		}

		void bed(int u, int h, int v, Direction f, Block b) {
			set(u, h, v, b.getDefaultState().with(Properties.HORIZONTAL_FACING, f).with(Properties.BED_PART, BedPart.FOOT));
			set(u + f.getOffsetX(), h, v + f.getOffsetZ(), b.getDefaultState().with(Properties.HORIZONTAL_FACING, f).with(Properties.BED_PART, BedPart.HEAD));
		}
	}

	/** How many steps it takes. */
	private static final int STEPS = 27;

	private static boolean loaded(War war, Data d) {
		for (int u = -22; u <= LONG + 10; u += 8) for (int v = -16; v <= 16; v += 8) if (!war.world.isChunkLoaded((d.x + u) >> 4, (d.z + v) >> 4)) return false;
		return true;
	}

	/** Whether somebody has already dug here. */
	private static boolean taken(War war, Data d) {
		int odd = 0;
		for (int u = -10; u <= LONG; u += 7) for (int v = -12; v <= 12; v += 6) {
			if (Estates.at(d.x + u, d.z + v) != null) return true;
			if (war.world.getChunk((d.x + u) >> 4, (d.z + v) >> 4).getInhabitedTime() < 20 * 60 * 25) continue;
			for (int h = -8; h < 30; h += 3) {
				BlockState s = war.world.getBlockState(new BlockPos(d.x + u, d.y + h, d.z + v));
				if (!Growth.natural(s) && !s.isOf(Blocks.DEEPSLATE) && s.getFluidState().isEmpty()) odd++;
			}
		}
		return odd > 3;
	}

	/** One part of it. */
	static void build(War war, Data d, int step) {
		Builder b = new Builder(war, d, step);
		if (step < 2) { // the corridors
			int h = step == 0 ? 0 : -9;
			b.box(-3, h - 1, -2, LONG, h + 4, 2, Blocks.SMOOTH_STONE);
			for (int u = 0; u < LONG; u++) {
				b.set(u, h - 1, 0, u % 2 == 0 ? Blocks.YELLOW_TERRACOTTA : Blocks.SMOOTH_STONE);
				if (u % 5 == 2) b.set(u, h + 4, 0, Blocks.REDSTONE_LAMP);
				if (u % 9 == 4) for (int v : new int[]{-1, 1}) b.set(u, h + 3, v, Blocks.IRON_CHAIN.getDefaultState().with(Properties.AXIS, Direction.Axis.X));
				b.set(u, h + 3, -1, Blocks.IRON_CHAIN.getDefaultState().with(Properties.AXIS, Direction.Axis.X));
			}
			return;
		}
		if (step < 22) {
			room(war, b, step - 2, plan(d, war.map.seed)[step - 2]);
			return;
		}
		switch (step) {
			case 22 -> { // from one floor to the next, at the far end
				int u0 = LONG + 1;
				b.box(u0 - 1, -10, -3, u0 + 8, 4, 3, Blocks.SMOOTH_STONE);
				for (int h : new int[]{0, -9}) for (int k = 0; k < 3; k++) for (int v = -1; v <= 1; v++) b.set(u0 - 1, h + k, v, Blocks.AIR);
				for (int u = u0; u <= u0 + 7; u++) for (int v = -2; v <= 2; v++) if (u >= u0 + 6 || v <= -1 && u <= u0 + 1) b.set(u, -1, v, Blocks.SMOOTH_STONE);
				for (int v = -2; v <= 2; v++) b.set(u0, -1, v, Blocks.SMOOTH_STONE);
				for (int v = 1; v <= 2; v++) b.set(u0 + 6, -1, v, Blocks.AIR);
				for (int i = 0; i < 9; i++) { // there and back
					boolean first = i < 5;
					int u = first ? u0 + 1 + i : u0 + 5 - (i - 5), v0 = first ? 1 : -2;
					for (int v = v0; v <= v0 + 1; v++) {
						for (int k = 0; k < 4; k++) if (-1 - i + k < 4) b.set(u, -i + k, v, Blocks.AIR);
						b.set(u, -1 - i, v, Blocks.STONE_BRICK_STAIRS.getDefaultState().with(StairsBlock.FACING, first ? Direction.WEST : Direction.EAST));
						for (int k = -2 - i; k > -10; k--) b.set(u, k, v, b.wall(u, k, v));
					}
					if (i < 5) for (int k = -9; k <= 0; k++) b.set(u, k, 0, b.wall(u, k, 0));
					if (i == 4) for (int v = -2; v <= 2; v++) for (int q = u + 1; q <= u + 2; q++) {
						b.set(q, -6, v, Blocks.SMOOTH_STONE);
						for (int k = -5; k < -1; k++) b.set(q, k, v, Blocks.AIR);
					}
				}
			}
			case 23 -> entrance(war, b);
			case 24 -> { // vault doors, and what is painted next to them
				for (int h : new int[]{0, -9}) {
					b.set(0, h + 2, -2, Blocks.REDSTONE_LAMP);
					b.set(LONG - 1, h + 2, 2, Blocks.REDSTONE_LAMP);
				}
			}
			case 25 -> {
				if (d.hangar) hangar(war, b);
			}
			default -> {
				d.ready = true;
				lamps(war, d, false);
			}
		}
	}

	/** One of the twenty. */
	private static void room(War war, Builder b, int i, Room kind) {
		int h = i < 10 ? 0 : -9, k = i % 10, side = k < 5 ? -1 : 1, u0 = 1 + k % 5 * PITCH, v0 = side < 0 ? -12 : 2;
		// ten by ten outside, three and a half high
		b.box(u0, h - 1, v0, u0 + PITCH, h + 4, v0 + 10, kind == Room.LAB || kind == Room.CLINIC || kind == Room.MORGUE ? Blocks.WHITE_CONCRETE : kind == Room.OFFICE || kind == Room.COMMAND || kind == Room.ARCHIVE ? Blocks.SPRUCE_PLANKS : Blocks.SMOOTH_STONE);
		int dv = side < 0 ? -2 : 2, du = u0 + 5, back = side < 0 ? v0 + 1 : v0 + 9;
		boolean vault = kind == Room.VAULT;
		b.door(du, h, dv, side < 0 ? Direction.NORTH : Direction.SOUTH, vault || kind == Room.CELLS ? Blocks.IRON_DOOR : Blocks.SPRUCE_DOOR, !vault && b.r.nextInt(3) == 0);
		if (kind == Room.CELLS) b.set(du + 1, h + 1, dv - side, Blocks.LEVER.getDefaultState().with(Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.WALL).with(Properties.HORIZONTAL_FACING, side < 0 ? Direction.SOUTH : Direction.NORTH));
		b.set(du, h + 4, v0 + 5, Blocks.REDSTONE_LAMP);
		int m = v0 + 5;
		// how far from the back wall: 0 is against it
		java.util.function.IntUnaryOperator q = x -> back + (side < 0 ? x : -x);
		switch (kind) {
			case GUARD -> {
				for (int u = u0 + 2; u <= u0 + 8; u += 2) b.set(u, h, q.applyAsInt(0), ModBlocks.SANDBAGS);
				b.set(u0 + 5, h, q.applyAsInt(4), ModBlocks.SANDBAGS);
				b.set(u0 + 4, h, q.applyAsInt(4), ModBlocks.SANDBAGS);
				b.set(u0 + 6, h, q.applyAsInt(4), ModBlocks.SANDBAGS);
				b.fill(u0 + 1, h, q.applyAsInt(0), Loot.Kind.BARRACKS, 3);
				b.set(u0 + 9, h, q.applyAsInt(0), ModBlocks.OLD_RADIO);
			}
			case DORM -> {
				for (int u = u0 + 1; u <= u0 + 9; u += 2) if (u != u0 + 5) for (int l = 0; l < 2; l++) {
					if (l == 0) b.bed(u, h, q.applyAsInt(1), side < 0 ? Direction.NORTH : Direction.SOUTH, b.r.nextBoolean() ? Blocks.GRAY_BED : Blocks.BROWN_BED);
					else for (int x = 0; x < 2; x++) b.set(u, h + 1, q.applyAsInt(x), Blocks.SPRUCE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
				}
				b.fill(u0 + 5, h, q.applyAsInt(0), Loot.Kind.HOUSE, 3);
				b.set(u0 + 1, h, q.applyAsInt(5), Blocks.BARREL);
				if (b.r.nextInt(2) == 0) b.set(u0 + 7, h, m, ModBlocks.blood(b.r.nextInt(4)));
			}
			case MESS -> {
				for (int u : new int[]{u0 + 3, u0 + 7}) for (int x = 1; x < 6; x++) {
					b.set(u, h, q.applyAsInt(x), Blocks.SPRUCE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
					b.set(u - 1, h, q.applyAsInt(x), Blocks.SPRUCE_STAIRS.getDefaultState().with(StairsBlock.FACING, Direction.WEST));
					b.set(u + 1, h, q.applyAsInt(x), Blocks.SPRUCE_STAIRS.getDefaultState().with(StairsBlock.FACING, Direction.EAST));
				}
				b.set(u0 + 1, h, q.applyAsInt(8), Blocks.SMOKER);
				b.set(u0 + 9, h, q.applyAsInt(8), Blocks.CAULDRON);
				b.fill(u0 + 9, h, q.applyAsInt(0), Loot.Kind.SHOP, 3);
			}
			case WASH -> {
				for (int u = u0 + 1; u <= u0 + 9; u += 2) {
					b.set(u, h, q.applyAsInt(0), Blocks.WATER_CAULDRON.getDefaultState().with(Properties.LEVEL_3, 1 + b.r.nextInt(3)));
					b.set(u, h + 2, q.applyAsInt(0), Blocks.LIGHT_GRAY_STAINED_GLASS_PANE);
				}
				b.set(u0 + 3, h, m, ModBlocks.blood(1));
			}
			case CLINIC, MORGUE -> {
				for (int u : new int[]{u0 + 2, u0 + 5, u0 + 8}) b.bed(u, h, q.applyAsInt(1), side < 0 ? Direction.NORTH : Direction.SOUTH, Blocks.WHITE_BED);
				b.fill(u0 + 1, h, q.applyAsInt(6), Loot.Kind.CLINIC, kind == Room.CLINIC ? 6 : 1);
				b.set(u0 + 9, h, q.applyAsInt(6), Blocks.IRON_BLOCK);
				if (kind == Room.MORGUE) for (int u = u0 + 1; u <= u0 + 9; u++) for (int l = 0; l < 3; l++) b.set(u, h + l, q.applyAsInt(-1), l == 1 && u % 2 == 0 ? Blocks.IRON_TRAPDOOR.getDefaultState().with(Properties.HORIZONTAL_FACING, side < 0 ? Direction.SOUTH : Direction.NORTH).with(Properties.OPEN, true) : Blocks.POLISHED_DEEPSLATE.getDefaultState());
			}
			case RADIO -> {
				for (int u = u0 + 2; u <= u0 + 8; u++) b.set(u, h, q.applyAsInt(0), u % 2 == 0 ? Blocks.SMOOTH_STONE : Blocks.IRON_BLOCK);
				b.set(u0 + 5, h + 1, q.applyAsInt(0), ModBlocks.OLD_RADIO);
				b.set(u0 + 3, h + 1, q.applyAsInt(0), ModBlocks.PAYPHONE);
				b.set(u0 + 5, h, q.applyAsInt(1), Blocks.SPRUCE_STAIRS.getDefaultState().with(StairsBlock.FACING, side < 0 ? Direction.SOUTH : Direction.NORTH));
				b.fill(u0 + 9, h, q.applyAsInt(3), Loot.Kind.OFFICE, 3);
			}
			case POWER -> {
				b.set(u0 + 5, h, m, ModBlocks.GENERATOR);
				b.set(u0 + 7, h, m, Blocks.IRON_BLOCK);
				for (int x = 0; x < 4; x++) b.set(u0 + 2 + x * 2, h, q.applyAsInt(0), Blocks.BARREL);
				b.set(u0 + 8, h, q.applyAsInt(1), Blocks.CAULDRON);
				if (w(b, u0 + 2, h, q.applyAsInt(0)) instanceof LootableContainerBlockEntity c) c.setStack(4, new ItemStack(ModItems.FUEL, 1 + b.r.nextInt(2)));
			}
			case STORES -> {
				for (int u = u0 + 1; u <= u0 + 9; u += 2) for (int x : new int[]{0, 3}) {
					if (b.r.nextInt(3) > 0) b.set(u, h, q.applyAsInt(x), b.r.nextBoolean() ? Blocks.SPRUCE_PLANKS : Blocks.HAY_BLOCK);
					if (b.r.nextInt(3) == 0) b.set(u, h + 1, q.applyAsInt(x), Blocks.SPRUCE_PLANKS);
				}
				for (int u : new int[]{u0 + 2, u0 + 6, u0 + 8}) b.fill(u, h, q.applyAsInt(1), i < 10 ? Loot.Kind.WORKSHOP : Loot.Kind.BUNKER, 5);
			}
			case CHAPEL -> {
				for (int x = 2; x < 7; x += 2) for (int u = u0 + 2; u <= u0 + 8; u++) if (u != u0 + 5) b.set(u, h, q.applyAsInt(x), Blocks.SPRUCE_STAIRS.getDefaultState().with(StairsBlock.FACING, side < 0 ? Direction.SOUTH : Direction.NORTH));
				for (int l = 0; l < 3; l++) b.set(u0 + 5, h + l, q.applyAsInt(0), Blocks.SPRUCE_LOG);
				b.set(u0 + 4, h + 1, q.applyAsInt(0), Blocks.SPRUCE_LOG.getDefaultState().with(Properties.AXIS, Direction.Axis.X));
				b.set(u0 + 6, h + 1, q.applyAsInt(0), Blocks.SPRUCE_LOG.getDefaultState().with(Properties.AXIS, Direction.Axis.X));
				for (int u : new int[]{u0 + 3, u0 + 7}) b.set(u, h, q.applyAsInt(0), Blocks.CANDLE.getDefaultState().with(Properties.CANDLES, 3).with(Properties.LIT, true));
			}
			case OFFICE, ARCHIVE -> {
				for (int u = u0 + 1; u <= u0 + 9; u += kind == Room.OFFICE ? 4 : 2) for (int l = 0; l < 3; l++) for (int x : kind == Room.OFFICE ? new int[]{0} : new int[]{0, 3, 6}) b.set(u, h + l, q.applyAsInt(x), b.r.nextInt(5) == 0 ? Blocks.SPRUCE_PLANKS : Blocks.BOOKSHELF);
				b.set(u0 + 4, h, m, Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
				b.set(u0 + 6, h, m, Blocks.LECTERN);
				b.fill(u0 + 8, h, q.applyAsInt(1), Loot.Kind.OFFICE, 5);
			}
			case VAULT -> {
				for (int u = u0 + 1; u <= u0 + 9; u += 2) b.set(u, h, q.applyAsInt(4), Blocks.IRON_BARS);
				b.fill(u0 + 2, h, q.applyAsInt(0), Loot.Kind.ARMORY, 9);
				b.fill(u0 + 5, h, q.applyAsInt(0), Loot.Kind.VAULT, 9);
				b.fill(u0 + 8, h, q.applyAsInt(0), Loot.Kind.ARMORY, 9);
				if (w(b, u0 + 5, h, q.applyAsInt(0)) instanceof LootableContainerBlockEntity c) {
					c.setStack(13, new ItemStack(ModItems.COMPOSITE_CORE, 1 + b.r.nextInt(2)));
					c.setStack(14, new ItemStack(Items.EMERALD, 24 + b.r.nextInt(33)));
				}
			}
			case COMMAND -> {
				for (int u = u0 + 3; u <= u0 + 7; u++) for (int x = 3; x < 6; x++) b.set(u, h, q.applyAsInt(x), (u + x) % 3 == 0 ? Blocks.GREEN_CARPET.getDefaultState() : Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
				for (int u = u0 + 2; u <= u0 + 8; u++) for (int l = 1; l < 3; l++) b.set(u, h + l, q.applyAsInt(-1), (u + l) % 4 == 0 ? Blocks.CYAN_TERRACOTTA : Blocks.GREEN_TERRACOTTA);
				b.set(u0 + 5, h, q.applyAsInt(0), Blocks.IRON_BLOCK);
				b.set(u0 + 5, h + 1, q.applyAsInt(0), Blocks.LEVER.getDefaultState().with(Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.FLOOR));
				b.fill(u0 + 9, h, q.applyAsInt(1), Loot.Kind.OFFICE, 4);
				if (w(b, u0 + 9, h, q.applyAsInt(1)) instanceof LootableContainerBlockEntity c) c.setStack(20, Loot.plans());
			}
			case LAB -> {
				for (int u = u0 + 1; u <= u0 + 9; u += 2) {
					b.set(u, h, q.applyAsInt(0), Blocks.POLISHED_ANDESITE);
					for (int l = 1; l < 3; l++) b.set(u, h + l, q.applyAsInt(0), Blocks.LIGHT_BLUE_STAINED_GLASS);
				}
				for (int x = 0; x < 9; x++) if (b.r.nextInt(3) == 0) b.set(u0 + 1 + b.r.nextInt(9), h - 1, q.applyAsInt(1 + b.r.nextInt(7)), ModBlocks.NEST_FLESH);
				b.set(u0 + 5, h, m, Blocks.BREWING_STAND);
				b.fill(u0 + 9, h, q.applyAsInt(4), Loot.Kind.CLINIC, 6);
			}
			case CELLS -> {
				for (int u = u0 + 1; u <= u0 + 9; u++) for (int l = 0; l < 4; l++) {
					if (u % 3 == (u0 + 1) % 3 && u > u0 + 1) for (int x = 0; x < 4; x++) b.set(u, h + l, q.applyAsInt(x), b.wall(u, h + l, x));
					b.set(u, h + l, q.applyAsInt(4), Blocks.IRON_BARS);
				}
				for (int u : new int[]{u0 + 2, u0 + 5, u0 + 8}) for (int l = 0; l < 2; l++) if (b.r.nextInt(3) > 0) b.set(u, h + l, q.applyAsInt(4), Blocks.AIR);
				b.set(u0 + 2, h, q.applyAsInt(1), ModBlocks.remains(b.r.nextInt(4)));
				b.set(u0 + 6, h, q.applyAsInt(1), Blocks.GRAY_CARPET);
			}
			case FLOODED -> {
				for (int u = u0 + 1; u <= u0 + 9; u++) for (int v = v0 + 1; v <= v0 + 9; v++) {
					b.set(u, h - 1, v, Blocks.WATER);
					b.set(u, h - 2, v, Blocks.MUD);
					if (b.r.nextInt(6) == 0) b.set(u, h, v, Blocks.LILY_PAD);
				}
				b.set(du, h - 1, dv + side, Blocks.SMOOTH_STONE);
				b.fill(u0 + 5, h - 1, q.applyAsInt(1), Loot.Kind.BUNKER, 6);
			}
			case HALL -> {
				for (int u : new int[]{u0 + 3, u0 + 7}) for (int x : new int[]{2, 6}) for (int l = 0; l < 4; l++) b.set(u, h + l, q.applyAsInt(x), Blocks.POLISHED_DEEPSLATE);
				b.set(u0 + 5, h, q.applyAsInt(1), ModBlocks.remains(2));
				b.set(u0 + 4, h, q.applyAsInt(3), ModBlocks.blood(0));
			}
			case SCHOOL -> {
				for (int x = 3; x < 8; x += 2) for (int u = u0 + 2; u <= u0 + 8; u += 2) b.set(u, h, q.applyAsInt(x), Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, side < 0 ? Direction.SOUTH : Direction.NORTH));
				for (int u = u0 + 3; u <= u0 + 7; u++) for (int l = 1; l < 3; l++) b.set(u, h + l, q.applyAsInt(-1), Blocks.GREEN_CONCRETE);
				b.set(u0 + 9, h, q.applyAsInt(1), Blocks.LECTERN);
				for (int u = u0 + 1; u <= u0 + 9; u += 2) if (b.r.nextBoolean()) b.set(u, h, q.applyAsInt(0), b.r.nextBoolean() ? Blocks.YELLOW_CARPET : Blocks.RED_CARPET);
			}
			default -> { }
		}
	}

	private static net.minecraft.block.entity.BlockEntity w(Builder b, int u, int h, int v) {
		return b.w.getBlockEntity(b.at(u, h, v));
	}

	/** A concrete box on the hill, a steel door, and stairs. */
	private static void entrance(War war, Builder b) {
		Data d = b.d;
		int g = b.w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, d.x - 16, d.z) - d.y, tall = Math.max(8, g);
		// up from the corridor, away from it
		int u = -3;
		b.box(-9, -1, -3, -3, 4, 3, Blocks.SMOOTH_STONE);
		for (int k = 0; k < 3; k++) for (int v = -1; v <= 1; v++) b.set(-3, k, v, Blocks.AIR);
		// a square stairwell
		b.box(-15, -1, -4, -8, tall + 5, 4, Blocks.SMOOTH_STONE);
		for (int k = 0; k < 3; k++) for (int v = -1; v <= 1; v++) b.set(-9, k, v, Blocks.AIR);
		for (int k = 0; k < 3; k++) for (int v = -1; v <= 1; v++) b.set(-8, k, v, Blocks.AIR);
		int[][] ring = {{-9, 3}, {-10, 3}, {-11, 3}, {-12, 3}, {-13, 3}, {-14, 3}, {-14, 2}, {-14, 1}, {-14, 0}, {-14, -1}, {-14, -2}, {-14, -3}, {-13, -3}, {-12, -3}, {-11, -3}, {-10, -3}, {-9, -3}, {-9, -2}, {-9, -1}, {-9, 0}, {-9, 1}, {-9, 2}};
		int i = 0;
		for (int h = 0; h < tall; h++, i++) {
			int[] p = ring[i % ring.length], n = ring[(i + 1) % ring.length];
			Direction f = Direction.getFacing(n[0] - p[0], 0, n[1] - p[1]);
			b.set(p[0], h, p[1], Blocks.STONE_BRICK_STAIRS.getDefaultState().with(StairsBlock.FACING, f));
			if (h > 0) b.set(p[0], h - 1, p[1], Blocks.STONE_BRICKS);
			if (h % 6 == 3 && h + 2 < tall - 1) b.set(-13, h + 2, 0, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, false));
			for (int a = -13; a <= -10; a++) for (int v = -2; v <= 2; v++) if (!(h % 6 == 5 && a == -13 && v == 0)) b.set(a, h, v, b.wall(a, h, v));
		}
		// the last step, and the room on top of it
		for (int a = -14; a <= -9; a++) for (int v = -3; v <= 3; v++) {
			boolean way = false;
			for (int k = 1; k < 6; k++) way |= ring[Math.floorMod(i - k, ring.length)][0] == a && ring[Math.floorMod(i - k, ring.length)][1] == v;
			if (!way) b.set(a, tall - 1, v, Blocks.SMOOTH_STONE);
		}
		// out: whichever side has air
		int[] best = null;
		int least = 999;
		for (int[] q : new int[][]{{-15, 0, -1, 0}, {-12, -4, 0, -1}, {-12, 4, 0, 1}}) {
			int in = 0;
			for (int k = 1; k < 7; k++) for (int l = 0; l < 3; l++) if (b.w.getBlockState(b.at(q[0] + q[2] * k, tall + l, q[1] + q[3] * k)).isOpaqueFullCube()) in++;
			for (int k = 1; k < 5; k++) if (!b.w.getBlockState(b.at(q[0] + q[2] * k, tall - 2, q[1] + q[3] * k)).isOpaqueFullCube()) in++;
			if (in < least) {
				least = in;
				best = q;
			}
		}
		for (int[] q : new int[][]{best}) {
			Direction f = Direction.getFacing(q[2], 0, q[3]);
			b.door(q[0], tall, q[1], f.getOpposite(), Blocks.IRON_DOOR, false);
			for (int s : new int[]{-1, 1}) b.w.setBlockState(b.at(q[0] + q[2] * s, tall + 1, q[1] + q[3] * s).offset(f.rotateYClockwise()), Blocks.LEVER.getDefaultState().with(Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.WALL).with(Properties.HORIZONTAL_FACING, s > 0 ? f : f.getOpposite()), FLAGS);
			for (int k = 1; k < 9; k++) for (int s = -1; s <= 1; s++) { // dug out, down to the door
				BlockPos p = b.at(q[0] + q[2] * k + q[3] * s, tall, q[1] + q[3] * k + q[2] * s);
				for (int l = 0; l < 6; l++) if (Growth.natural(b.w.getBlockState(p.up(l)))) b.w.setBlockState(p.up(l), Blocks.AIR.getDefaultState(), FLAGS);
				if (k < 5) for (int l = 1; l < 6 && (l == 1 || Growth.natural(b.w.getBlockState(p.down(l))) && !b.w.getBlockState(p.down(l)).isOpaqueFullCube()); l++) b.w.setBlockState(p.down(l), (l == 1 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).getDefaultState(), FLAGS);
			}
		}
		b.set(-12, tall + 6, 0, Blocks.IRON_CHAIN);
		b.set(-12, tall + 7, 0, Blocks.IRON_CHAIN);
		b.set(-12, tall + 4, 2, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
	}

	/** One bunker in nine has one of these beside it, and there are not many bunkers. */
	private static void hangar(War war, Builder b) {
		Data d = b.d;
		int g = b.w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, d.x + 20, d.z + 26) - d.y;
		for (int u = 10; u <= 30; u++) for (int v = 18; v <= 36; v++) {
			boolean side = u == 10 || u == 30 || v == 36;
			for (int h = 0; h < 14; h++) b.set(u, g + h, v, Blocks.AIR);
			for (int h = -1; h > -8; h--) if (h == -1 || !b.w.getBlockState(b.at(u, g + h, v)).isOpaqueFullCube()) b.set(u, g + h, v, h == -1 ? Blocks.SMOOTH_STONE : Blocks.DIRT);
			int roof = 8 - Math.abs(u - 20) / 3;
			if (side) for (int h = 0; h < roof; h++) b.set(u, g + h, v, (u + v) % 5 == 0 ? Blocks.IRON_BLOCK : Blocks.GRAY_CONCRETE);
			b.set(u, g + roof, v, (u * 3 + v * 5) % 7 < 3 ? Blocks.MOSS_BLOCK : (u + v) % 3 == 0 ? Blocks.GREEN_CONCRETE : Blocks.GREEN_WOOL);
		}
		for (int u = 9; u <= 31; u++) for (int v = 0; v < 18; v++) { // the way out, and nothing growing on it
			int rise = Math.max(0, (6 - v) / 2);
			for (int h = 22; h >= rise; h--) {
				BlockState s = b.w.getBlockState(b.at(u, g + h, v));
				if (!s.isAir() && (Growth.natural(s) || s.isIn(net.minecraft.registry.tag.BlockTags.LOGS) || s.isIn(net.minecraft.registry.tag.BlockTags.LEAVES))) b.set(u, g + h, v, Blocks.AIR);
			}
			if (v > 5) for (int h = -1; h > -7; h--) {
				BlockState s = b.w.getBlockState(b.at(u, g + h, v));
				if (h == -1 || !s.isOpaqueFullCube()) b.set(u, g + h, v, h < -1 ? Blocks.DIRT : (u * 5 + v * 3) % 7 < 3 ? Blocks.GRAVEL : Blocks.COARSE_DIRT);
			}
		}
		b.fill(12, g, 34, Loot.Kind.WORKSHOP, 6);
		b.fill(28, g, 34, Loot.Kind.WORKSHOP, 6);
		b.set(28, g, 32, ModBlocks.GENERATOR);
		VehicleEntity v = VehicleEntity.spawn(b.w, Vec3d.ofBottomCenter(b.at(20, g, 27)).add(0, 0.1, 0), VehicleEntity.Kind.HELICOPTER, Faction.FREE_CAMPS, 180);
		if (v != null) v.grounded(0.2F);
	}

	// ---------------------------------------------------------------- the lights, and whoever turns them off

	private static void lamps(War war, Data d, boolean on) {
		d.power = on;
		for (int h : new int[]{4, -5, 2, -7}) for (int u = -2; u <= LONG; u++) for (int v = -12; v <= 12; v++) {
			BlockPos p = new BlockPos(d.x + u, d.y + h, d.z + v);
			BlockState s = war.world.getBlockState(p);
			if (s.isOf(Blocks.REDSTONE_LAMP)) war.world.setBlockState(p, s.with(Properties.LIT, on && Math.floorMod(p.getX() * 7 + p.getZ() * 3, 5) > 0), FLAGS);
		}
	}

	/** Which room this is, or -1 for a corridor, or -2 for somewhere else. */
	static int room(Data d, double x, double y, double z) {
		double u = x - d.x, h = y - d.y, v = z - d.z;
		if (u < -2 || u > LONG || h < -10.5 || h > 5) return -2;
		int floor = h > -4 ? 0 : 1;
		if (Math.abs(v - 0.5) < 2.4) return -1;
		if (Math.abs(v) > 12.5 || u < 1) return -2;
		return floor * 10 + (v < 0 ? 0 : 5) + Math.min(4, (int) ((u - 1) / PITCH));
	}

	/** Only the ones that have been worked out already. */
	private static Data known(War war, double x, double z) {
		Data best = null;
		for (Data d : war.save.deep.values()) if (!d.closed && Math.abs(d.x - x) < 400 && Math.abs(d.z - z) < 400 && (best == null || Math.hypot(d.x - x, d.z - z) < Math.hypot(best.x - x, best.z - z))) best = d;
		return best;
	}

	static void second(War war) {
		if (!DnConfig.get().war.deepBunkers) return;
		int asked = 0;
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			for (int k = 0; k < 9 && asked == 0; k++) { // one square a second, so that nobody notices the sums
				int cx = Math.floorDiv(p.getBlockX() + (k % 3 - 1) * 400, GRID), cz = Math.floorDiv(p.getBlockZ() + (k / 3 - 1) * 400, GRID);
				if (war.save.deep.containsKey(cx + " " + cz)) continue;
				in(war, cx, cz);
				asked++;
			}
			Data d = known(war, p.getX(), p.getZ());
			if (d == null) continue;
			double far = Math.hypot(p.getX() - d.x - 20, p.getZ() - d.z);
			if (!d.ready && far < 130 && loaded(war, d)) {
				if (d.built == 0 && taken(war, d)) {
					d.closed = true;
					continue;
				}
				for (int i = 0; i < 2 && !d.ready; i++) Guard.run("a bunker", () -> build(war, d, d.built++));
				if (d.built > STEPS) d.ready = true;
				continue;
			}
			if (!d.ready || far > 90) continue;
			boolean fuel = false;
			for (int i = 0; i < 10; i++) if (plan(d, war.map.seed)[i] == Room.POWER) {
				BlockPos g = new BlockPos(d.x + 1 + i % 5 * PITCH + 5, d.y, d.z + (i < 5 ? -12 : 2) + 5);
				BlockState s = war.world.getBlockState(g);
				fuel = s.isOf(ModBlocks.GENERATOR) && s.get(com.doctornowhere.block.WarBlocks.Generator.FUEL) > 0;
			}
			if (fuel != d.power) {
				lamps(war, d, fuel);
				if (fuel) {
					p.sendMessage(Text.literal("One lamp after the other. Somewhere below something stops moving.").formatted(Formatting.GRAY), false);
					Net.sound(p, "engine_generator", p.getEyePos(), 1F, 0.8F);
				} else Net.sound(p, "creak", p.getEyePos(), 1F, 0.6F);
			}
			vault(war, d);
			int room = room(d, p.getX(), p.getY(), p.getZ());
			Integer was = INSIDE.put(p.getId(), room);
			if (room == -2 || was != null && was == room) continue;
			if (d.came + 3 <= war.day()) {
				d.came = war.day();
				move(war, d, p);
			}
			if (room < 0 || !d.seen.add(room)) continue;
			Room k = plan(d, war.map.seed)[room];
			if (k == Room.VAULT) com.doctornowhere.story.Story.did(p, "vault");
			String[] story = STORIES[Math.floorMod(d.cx * 31 + d.cz * 17, STORIES.length)];
			int n = switch (k) {
				case GUARD -> 0;
				case DORM, SCHOOL -> 1;
				case MESS, LAB -> 2;
				case OFFICE, ARCHIVE -> 3;
				case COMMAND, CHAPEL -> 4;
				default -> -1;
			};
			if (n >= 0 && d.told.add(n)) p.sendMessage(Text.literal(story[n]).formatted(Formatting.GRAY, Formatting.ITALIC), false);
			else if (k == Room.VAULT) p.sendMessage(Text.literal("Whoever closed this did not mean to come back for it.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
			if (k == Room.COMMAND) {
				Data h = nearest(war, d.x, d.z, 3, true);
				if (h != null) p.sendMessage(Text.literal("There is a cross on the big map, in red pencil, and one word: \"bird\". x " + (h.x + 20) + ", z " + (h.z + 26) + ".").formatted(Formatting.GOLD), false);
			}
			if (k == Room.HALL && d.who.equals(Who.SOMETHING.name())) wake(war, d, p);
			if (d.seen.size() == 20) {
				com.doctornowhere.survival.Life.reward(p, 30);
				p.sendMessage(Text.literal("You have been in every room. There were people once who would have paid for a plan of this. 30 emeralds, in a tin, behind the last door.").formatted(Formatting.GOLD), false);
			}
		}
		PEOPLE.values().removeIf(l -> {
			l.removeIf(s -> !s.isAlive() || s.isRemoved());
			if (l.isEmpty()) return true;
			for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(l.getFirst()) < 110 * 110) return false;
			l.forEach(net.minecraft.entity.Entity::discard);
			return true;
		});
	}

	private static int find(War war, Data d, Room k) {
		Room[] all = plan(d, war.map.seed);
		for (int i = 0; i < all.length; i++) if (all[i] == k) return i;
		return 0;
	}

	/** The switch is in the command room, and it wants electricity. */
	private static void vault(War war, Data d) {
		int c = find(war, d, Room.COMMAND), v = find(war, d, Room.VAULT);
		BlockPos lever = new BlockPos(d.x + 1 + c % 5 * PITCH + 5, d.y + (c < 10 ? 0 : -9) + 1, d.z + (c % 10 < 5 ? -11 : 11)), door = new BlockPos(d.x + 1 + v % 5 * PITCH + 5, d.y + (v < 10 ? 0 : -9), d.z + (v % 10 < 5 ? -2 : 2));
		BlockState l = war.world.getBlockState(lever), b = war.world.getBlockState(door);
		if (!l.isOf(Blocks.LEVER) || !b.isOf(Blocks.IRON_DOOR)) return;
		boolean open = l.get(Properties.POWERED) && d.power;
		if (l.get(Properties.POWERED) && !d.power) for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(Vec3d.ofCenter(lever)) < 16) p.sendMessage(Text.literal("Nothing. There is no electricity."), true);
		if (b.get(Properties.OPEN) == open) return;
		war.world.setBlockState(door, b.with(Properties.OPEN, open), FLAGS);
		BlockState t = war.world.getBlockState(door.up());
		if (t.isOf(Blocks.IRON_DOOR)) war.world.setBlockState(door.up(), t.with(Properties.OPEN, open), FLAGS);
		for (ServerPlayerEntity p : war.world.getPlayers()) if (p.squaredDistanceTo(Vec3d.ofCenter(door)) < 70 * 70) {
			Net.sound(p, "creak", Vec3d.ofCenter(door), 4F, 0.5F);
			if (open) p.sendMessage(Text.literal("Somewhere on this floor, something very heavy turns.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
		}
	}

	/** What people say about them, where they say anything. */
	public static boolean rumor(ServerPlayerEntity p, War war) {
		if (!DnConfig.get().war.deepBunkers) return false;
		Data d = nearest(war, p.getX(), p.getZ(), 1, false);
		if (d == null || !war.person(p).deep.add(d.cx + " " + d.cz)) return false;
		p.sendMessage(Text.literal("\"There is a steel door on a hill. My brother went in to see what they had left.\" He draws it on your hand: x " + (d.x - 12) + ", z " + d.z + ".").formatted(Formatting.GRAY), false);
		return true;
	}

	private static Vec3d middle(Data d, int i) {
		return new Vec3d(d.x + 1 + i % 5 * PITCH + 5.5, d.y + (i < 10 ? 0 : -9), d.z + (i % 10 < 5 ? -12 : 2) + 6.5);
	}

	/** Everybody goes to where they live. */
	private static void move(War war, Data d, ServerPlayerEntity p) {
		Who who = Who.valueOf(d.who);
		Random r = new Random();
		long key = key(d.cx, d.cz);
		if (who == Who.SQUATTERS || who == Who.CULT) {
			Faction f = who == Who.CULT ? Faction.FORSAKEN : Faction.HEARTHLESS;
			List<SoldierEntity> in = new ArrayList<>();
			for (int i = 0; i < 9; i++) {
				var at = Mc.standNear(war.world, middle(d, i < 5 ? 1 + r.nextInt(9) : 10 + r.nextInt(10)), 2F);
				SoldierEntity s = at.isEmpty() ? null : SoldierEntity.spawn(war.world, at.get(), f, i == 0 ? SoldierEntity.Role.OFFICER : i % 4 == 1 ? SoldierEntity.Role.GUNNER : SoldierEntity.Role.REGULAR, -3);
				if (s == null) continue;
				if (who == Who.SQUATTERS) s.foe = q -> true;
				s.station(at.get(), 0.8);
				in.add(s);
			}
			if (!in.isEmpty()) PEOPLE.put(key, in);
			p.sendMessage(Text.literal(who == Who.CULT ? "Somebody is singing, further down." : "There is a light at the end of the corridor, and it goes out.").formatted(Formatting.GRAY), false);
		} else if (who == Who.SOMETHING) {
			for (int i = 0; i < 2; i++) {
				var at = Mc.standNear(war.world, middle(d, 10 + r.nextInt(10)), 2.4F);
				if (at.isPresent()) HorrorDirector.get().spawn(p, new Creature[]{Creature.THE_TENANT, Creature.THE_STITCHER, Creature.THE_QUIET, Creature.THE_USHER}[r.nextInt(4)], at.get(), WatcherEntity.Mode.STALK, 20 * 400, true);
			}
			p.sendMessage(Text.literal("Down here every step comes back a little late.").formatted(Formatting.GRAY), false);
		}
	}

	private static void wake(War war, Data d, ServerPlayerEntity p) {
		var at = Mc.standNear(war.world, Mc.pos(p).add(0, 0, 6), 2.4F);
		if (at.isPresent()) HorrorDirector.get().spawn(p, war.world.getRandom().nextBoolean() ? Creature.THE_MAW : Creature.THE_STITCHER, at.get(), WatcherEntity.Mode.HUNT, 20 * 120, true);
		Net.sound(p, "dread", p.getEyePos(), 1F, 0.7F);
	}

	/** For the test, and for whoever wants to see one now. */
	public static void finish(War war, Data d) {
		while (!d.ready) {
			build(war, d, d.built++);
			if (d.built > STEPS) d.ready = true;
		}
	}

	public static BlockPos entry(War war, Data d) {
		int x = d.x - 20, z = d.z;
		return new BlockPos(x, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	public static Vec3d inside(Data d, int room) {
		return room < 0 ? new Vec3d(d.x + 4.5, d.y + (room == -1 ? 0 : -9), d.z + 0.5) : middle(d, room);
	}
}
