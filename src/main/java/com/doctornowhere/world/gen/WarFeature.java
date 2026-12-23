package com.doctornowhere.world.gen;

import com.doctornowhere.block.ModBlocks;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Loot;
import com.doctornowhere.war.Paint;
import com.doctornowhere.war.TownBuilder;
import com.doctornowhere.war.TownPlan;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarMap.Road;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PoweredRailBlock;
import net.minecraft.block.RailBlock;
import net.minecraft.block.enums.RailShape;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;

import java.util.Random;

/** Everything the war has built: roads, towns, and the tunnels under them. Each chunk draws its own part. */
public class WarFeature extends Feature<DefaultFeatureConfig> {
	/** The floor of the tunnels. */
	public static final int DEEP = 12;

	public WarFeature() {
		super(DefaultFeatureConfig.CODEC);
	}

	@Override
	public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
		if (!DnConfig.get().structures.towns) return false;
		ServerWorld sw = ctx.getWorld().toServerWorld();
		int x0 = ctx.getOrigin().getX() & ~15, z0 = ctx.getOrigin().getZ() & ~15;
		return draw(new Paint(ctx.getWorld(), x0, z0, x0 + 15, z0 + 15), sw, x0, z0, x0 + 15, z0 + 15);
	}

	public static boolean draw(Paint p, ServerWorld sw, int x0, int z0, int x1, int z1) {
		if (WarMap.wild(x0, z0) && WarMap.wild(x1, z1)) return false;
		WarMap map = WarMap.of(sw.getSeed());
		tunnels(p, map, x0, z0, x1, z1);
		for (Road r : map.roads) if (near(r, x0, z0, x1, z1)) road(p, map, sw, r, x0, z0, x1, z1);
		Site s = map.near((x0 + x1) / 2.0, (z0 + z1) / 2.0, 36);
		if (s != null) {
			int y = map.height(sw, s);
			TownBuilder.draw(p, s, y, x0, z0, x1, z1);
			for (TownPlan.Lot l : TownPlan.of(s).all(TownPlan.Kind.TUNNEL)) shaft(p, l.cx(), y, l.cz());
		}
		wreck(p, map, x0, z0);
		bunker(p, map, x0, z0, x1, z1);
		if (s == null) woods(p, map, x0, z0);
		return true;
	}

	private static boolean near(Road r, int x0, int z0, int x1, int z1) {
		double pad = Math.abs(r.bend()) * 1.3 + 12;
		return Math.max(r.a().x(), r.b().x()) + pad >= x0 && Math.min(r.a().x(), r.b().x()) - pad <= x1 && Math.max(r.a().z(), r.b().z()) + pad >= z0 && Math.min(r.a().z(), r.b().z()) - pad <= z1;
	}

	private static void road(Paint p, WarMap map, ServerWorld sw, Road r, int x0, int z0, int x1, int z1) {
		int steps = (int) (r.length() / 1.4);
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps;
			double[] q = r.at(t);
			if (q[0] < x0 - 5 || q[0] > x1 + 5 || q[1] < z0 - 5 || q[1] > z1 + 5) continue;
			double da = r.a().distance(q[0], q[1]) - r.a().size().radius, db = r.b().distance(q[0], q[1]) - r.b().size().radius;
			if (Math.min(da, db) < 0) continue;
			int cx = (int) Math.floor(q[0]), cz = (int) Math.floor(q[1]);
			for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
				if (dx * dx + dz * dz > 6) continue;
				int x = cx + dx, z = cz + dz;
				if (x < x0 || x > x1 || z < z0 || z > z1) continue;
				int g = p.ground(x, z);
				BlockState under = p.get(x, g - 1, z);
				long h = WarMap.mix(map.seed + 3, x, z);
				boolean wet = !under.getFluidState().isEmpty() || under.isOf(Blocks.ICE);
				if (wet) { // a bridge
					p.set(x, g, z, Math.floorMod(h, 40) == 0 ? Blocks.AIR : Blocks.SPRUCE_PLANKS);
					if (dx * dx + dz * dz > 4 && Math.floorMod(x + z, 3) == 0) p.set(x, g + 1, z, Blocks.SPRUCE_FENCE);
					if (dx == 0 && dz == 0 && i % 9 == 0) for (int y = g - 1; y > g - 14; y--) p.set(x, y, z, Blocks.SPRUCE_LOG);
					continue;
				}
				p.clear(x, g, z);
				int k = Math.floorMod(h, 12);
				p.set(x, g - 1, z, k < 6 ? Blocks.DIRT_PATH : k < 8 ? Blocks.GRAVEL : k < 9 ? Blocks.COBBLESTONE : k < 10 ? Blocks.COARSE_DIRT : Blocks.PACKED_MUD);
				if (k >= 6 && k < 8) p.set(x, g - 2, z, Blocks.STONE);
			}
			roadside(p, map, r, i, steps, q);
		}
		// where it meets each town, a post that says where it goes
		for (boolean end : new boolean[]{false, true}) {
			Site here = end ? r.b() : r.a(), there = end ? r.a() : r.b();
			for (int i = 0; i <= steps; i++) {
				double[] q = r.at(end ? 1 - i / (double) steps : i / (double) steps);
				if (here.distance(q[0], q[1]) < here.size().radius + 14) continue;
				int x = (int) Math.floor(q[0]) + 4, z = (int) Math.floor(q[1]) + 1;
				if (!p.in(x, z)) break;
				int g = p.ground(x, z);
				long h = WarMap.mix(map.seed + 11, r.a().id(), r.b().id() * 2 + (end ? 1 : 0));
				boolean turned = here.home() == Faction.FORSAKEN || Math.floorMod(h, 14) == 0; // the cult turns them round
				double a = Math.atan2(there.z() - z, there.x() - x);
				p.set(x, g, z, Blocks.SPRUCE_FENCE);
				p.sign(x, g + 1, z, (int) Math.round(a / Math.PI * 8) + 4, turned ? here.name() : there.name(), (int) there.distance(x, z) + " blocks", there.home().title, turned ? "this way" : arrow(a));
				break;
			}
		}
	}

	private static String arrow(double a) {
		String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
		return n[Math.floorMod((int) Math.round(a / Math.PI * 4), 8)];
	}

	/** A trap, now and then, where the trees are thick. Set by the Rangers, and by other things. */
	private static void woods(Paint p, WarMap map, int x0, int z0) {
		long h = WarMap.mix(map.seed + 57, x0, z0);
		if (Math.floorMod(h, 9) != 0) return;
		int x = x0 + (int) Math.floorMod(h >>> 9, 14) + 1, z = z0 + (int) Math.floorMod(h >>> 17, 14) + 1, g = p.ground(x, z);
		if (!p.get(x, g - 1, z).isOf(Blocks.GRASS_BLOCK) && !p.get(x, g - 1, z).isOf(Blocks.PODZOL)) return;
		boolean trees = false;
		for (int a = -6; a <= 6 && !trees; a += 2) for (int b = -6; b <= 6 && !trees; b += 2) if (p.in(x + a, z + b)) for (int y = 1; y < 5; y++) if (p.get(x + a, g + y, z + b).isIn(net.minecraft.registry.tag.BlockTags.LOGS)) trees = true;
		if (trees && (p.get(x, g, z).isAir() || p.get(x, g, z).isReplaceable())) p.set(x, g, z, ModBlocks.BEAR_TRAP);
	}

	/** Two rooms under a hatch: beds, a generator that has run dry, a stove, and one way out. */
	private static void bunker(Paint p, WarMap map, int x0, int z0, int x1, int z1) {
		int c = com.doctornowhere.war.Wilds.BUNKERS;
		BlockPos b = com.doctornowhere.war.Wilds.bunkerIn(map, Math.floorDiv(x0, c), Math.floorDiv(z0, c));
		if (b == null || b.getX() + 9 < x0 || b.getX() - 9 > x1 || b.getZ() + 9 < z0 || b.getZ() - 9 > z1) return;
		int bx = b.getX(), bz = b.getZ(), g = map.surface(p.w.toServerWorld(), bx - 6, bz - 5), y = g - 11;
		if (g < 66) return; // it would be full of water
		Random r = new Random(WarMap.mix(map.seed + 92, bx, bz));
		for (int x = bx - 8; x <= bx + 8; x++) for (int z = bz - 7; z <= bz + 7; z++) for (int h = -1; h <= 4; h++) {
			boolean shell = x == bx - 8 || x == bx + 8 || z == bz - 7 || z == bz + 7 || h == -1 || h == 4 || x == bx - 1 && !(z == bz && h < 2);
			p.set(x, y + h, z, shell ? h == -1 ? Blocks.POLISHED_ANDESITE : Math.floorMod(WarMap.mix(7, x * 31 + h, z), 6) == 0 ? Blocks.STONE_BRICKS : Blocks.GRAY_CONCRETE : Blocks.AIR);
		}
		// the shaft, with a hatch on top and a low wall round it
		for (int h = y; h <= g; h++) for (int a = -1; a <= 1; a++) for (int d = -1; d <= 1; d++) {
			boolean mid = a == 0 && d == 0;
			if (h >= y + 4 || mid) p.set(bx - 6 + a, h, bz - 5 + d, mid ? Blocks.AIR : h == g ? Blocks.STONE_BRICKS : Blocks.GRAY_CONCRETE);
		}
		for (int h = y; h <= g; h++) p.ladder(bx - 6, h, bz - 5, Direction.SOUTH);
		p.set(bx - 6, g + 1, bz - 5, Blocks.IRON_TRAPDOOR.getDefaultState());
		p.set(bx - 5, g + 1, bz - 6, Blocks.LEVER.getDefaultState().with(net.minecraft.state.property.Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.FLOOR));
		p.set(bx - 7, g + 1, bz - 6, Blocks.SPRUCE_FENCE);
		p.set(bx - 7, g + 2, bz - 6, Blocks.SPRUCE_FENCE);
		p.door(bx - 1, y, bz, Blocks.IRON_DOOR, Direction.EAST);
		p.set(bx - 2, y + 1, bz + 1, Blocks.LEVER.getDefaultState().with(net.minecraft.state.property.Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.WALL).with(net.minecraft.state.property.Properties.HORIZONTAL_FACING, Direction.WEST));
		p.set(bx, y + 1, bz + 1, Blocks.LEVER.getDefaultState().with(net.minecraft.state.property.Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.WALL).with(net.minecraft.state.property.Properties.HORIZONTAL_FACING, Direction.EAST));
		p.bed(bx + 6, y, bz - 5, Blocks.BROWN_BED, Direction.NORTH);
		p.bed(bx + 4, y, bz - 5, Blocks.GRAY_BED, Direction.NORTH);
		p.set(bx + 7, y, bz + 5, ModBlocks.GENERATOR.getDefaultState());
		p.set(bx + 7, y, bz + 3, ModBlocks.FLOODLIGHT.getDefaultState());
		p.set(bx - 3, y, bz + 6, ModBlocks.FLOODLIGHT.getDefaultState());
		p.chest(bx + 1, y, bz + 6, Direction.NORTH, Loot.town(Loot.Kind.BUNKER, r), r);
		p.set(bx + 3, y, bz + 6, Blocks.SMOKER);
		p.set(bx + 4, y, bz + 6, Blocks.CRAFTING_TABLE);
		p.set(bx + 5, y, bz + 6, Blocks.BARREL);
		p.set(bx - 7, y, bz + 5, Blocks.WATER_CAULDRON.getDefaultState().with(net.minecraft.state.property.Properties.LEVEL_3, 3));
		p.set(bx - 4, y, bz + 6, Blocks.BARREL);
		p.set(bx - 5, y, bz + 6, Blocks.BARREL);
		p.set(bx - 5, y + 1, bz + 6, Blocks.BARREL);
		p.light(bx + 3, y + 3, bz, Blocks.LANTERN, true);
		p.set(bx - 4, y, bz - 2, ModBlocks.blood(r.nextInt(4)));
		p.set(bx + 2, y, bz - 3, ModBlocks.blood(r.nextInt(4)));
		p.wallSign(bx + 7, y + 2, bz - 1, Direction.WEST, "Day " + (40 + r.nextInt(300)), "It learned", "the knock", "");
	}

	/** Lamps nobody lights, wrecks, telephones, checkpoints. */
	private static void roadside(Paint p, WarMap map, Road r, int i, int steps, double[] q) {
		if (i % 23 != 0) return;
		int x = (int) Math.floor(q[0]) + 4, z = (int) Math.floor(q[1]) - 3;
		if (!p.in(x, z)) return;
		int g = p.ground(x, z);
		if (!p.get(x, g - 1, z).getFluidState().isEmpty()) return;
		Random rnd = new Random(WarMap.mix(map.seed + 21, r.a().id() * 400 + r.b().id(), i));
		int k = rnd.nextInt(30);
		if (k < 3 || i == steps / 2 / 23 * 23 && (r.a().id() + r.b().id()) % 3 == 0) {
			p.set(x, g, z, Blocks.STONE_BRICK_WALL);
			p.set(x, g + 1, z, ModBlocks.PAYPHONE.getDefaultState());
			p.slab(x, g + 2, z, Blocks.SMOOTH_STONE_SLAB, false);
		} else if (k < 9) {
			for (int h = 0; h < 4; h++) p.set(x, g + h, z, Blocks.SPRUCE_FENCE);
			p.light(x, g + 4, z, rnd.nextInt(3) == 0 ? Blocks.LANTERN : Blocks.SPRUCE_FENCE, false);
		} else if (k < 13) car(p, x + 1, g, z, rnd);
		else if (k == 13) {
			for (int a = 0; a < 3; a++) p.set(x, g, z + a, Blocks.COARSE_DIRT);
			p.sign(x, g + 1, z, 8, "", new String[]{"We tried", "Do not stop", "Ours", "Forgive us"}[rnd.nextInt(4)]);
		} else if (k == 14 && r.a().home() != r.b().home()) { // a border
			for (int a = -1; a <= 1; a++) for (int b = 0; b < 2; b++) p.set(x + 1, g + b, z + a, b == 0 ? Blocks.SANDSTONE : Blocks.SMOOTH_SANDSTONE);
			p.set(x, g, z + 1, ModBlocks.BARBED_WIRE);
			p.set(x, g, z - 1, ModBlocks.BARBED_WIRE);
		}
	}

	private static void car(Paint p, int x, int g, int z, Random r) {
		Block body = new Block[]{Blocks.CYAN_TERRACOTTA, Blocks.RED_TERRACOTTA, Blocks.GRAY_CONCRETE, Blocks.BROWN_TERRACOTTA}[r.nextInt(4)];
		for (int b = 0; b < 5; b++) for (int a = 0; a < 3; a++) {
			boolean wheel = (b == 1 || b == 3) && a != 1;
			p.set(x + a, g, z + b, wheel ? Blocks.COAL_BLOCK : body);
			if (b > 0 && b < 4) p.set(x + a, g + 1, z + b, a == 1 ? Blocks.AIR : b == 2 ? body : Blocks.GRAY_STAINED_GLASS_PANE);
			if (b > 1 && b < 4 && r.nextInt(5) > 0) p.slab(x + a, g + 2, z + b, Blocks.SMOOTH_STONE_SLAB, false);
		}
		if (r.nextInt(3) == 0) p.chest(x + 1, g + 1, z + 4, Direction.SOUTH, Loot.town(Loot.Kind.WRECK, r), r);
		if (r.nextInt(3) == 0) p.set(x - 1, g, z + 2, ModBlocks.blood(r.nextInt(4)));
	}

	/** The convoy the game begins in: beside the road, a little way out of the first village. */
	public static BlockPos convoy(WarMap map) {
		Site s = null;
		for (Site o : map.sites) if (o.size() == Size.VILLAGE && !o.home().hostileToStrangers() && (s == null || Math.hypot(o.x(), o.z()) < Math.hypot(s.x(), s.z()))) s = o;
		if (s == null) s = map.sites.get(0);
		for (Road r : map.roads) {
			if (r.a() != s && r.b() != s) continue;
			for (int i = 0; i <= 100; i++) {
				double[] q = r.at(r.a() == s ? i / 100.0 : 1 - i / 100.0);
				if (s.distance(q[0], q[1]) > s.size().radius + 62) return new BlockPos((int) q[0], 0, (int) q[1]);
			}
		}
		return new BlockPos(s.x() + s.size().radius + 62, 0, s.z());
	}

	private static void wreck(Paint p, WarMap map, int x0, int z0) {
		BlockPos c = convoy(map);
		if (Math.abs(c.getX() - x0 - 8) > 40 || Math.abs(c.getZ() - z0 - 8) > 40) return;
		// they stopped where the trees are thin
		for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
			double d = Math.hypot(x - c.getX(), z - c.getZ());
			if (!p.in(x, z) || d > 19 + 3 * Math.sin(x * 0.7) + 3 * Math.cos(z * 0.9)) continue;
			int g = p.ground(x, z);
			for (int h = Math.max(-60, g - 1); h < g + 34; h++) {
				BlockState q = p.get(x, h, z);
				if (q.isIn(net.minecraft.registry.tag.BlockTags.LOGS) || q.isIn(net.minecraft.registry.tag.BlockTags.LEAVES) || h > g + 1 && q.isOf(Blocks.SNOW)) p.set(x, h, z, Blocks.AIR);
			}
		}
		Random r = new Random(map.seed + 99);
		for (int i = 0; i < 3; i++) {
			int x = c.getX() + (i - 1) * 9 + r.nextInt(3), z = c.getZ() + (i == 1 ? 3 : -4 + r.nextInt(3));
			int g = p.in(x, z) ? p.ground(x, z) : p.w.isChunkLoaded(x >> 4, z >> 4) ? p.ground(x, z) : Integer.MIN_VALUE;
			if (g == Integer.MIN_VALUE) {
				for (int k = 0; k < 8; k++) r.nextInt();
				continue;
			}
			truck(p, x, g, z, i == 1, r);
		}
	}

	/** An army truck; the middle one lies on its side, and that is where you wake up. */
	private static void truck(Paint p, int x, int g, int z, boolean over, Random r) {
		for (int a = -4; a <= 4; a++) for (int b = -2; b <= 2; b++) for (int h = 0; h < 4; h++) {
			boolean shell = Math.abs(b) == 2 || h == 0 || h == 3 || a == -4;
			boolean cab = a > 1;
			if (over && (h == 3 && !cab && r.nextInt(3) > 0 || a == -4 && Math.abs(b) < 2 && h > 0)) {
				p.set(x + a, g + h, z + b, Blocks.AIR);
				continue;
			}
			if (!shell) p.set(x + a, g + h, z + b, Blocks.AIR);
			else if (cab) p.set(x + a, g + h, z + b, h == 2 && Math.abs(b) == 2 ? Blocks.GRAY_STAINED_GLASS : Blocks.GREEN_TERRACOTTA);
			else p.set(x + a, g + h, z + b, h == 0 ? Blocks.SPRUCE_PLANKS : r.nextInt(6) == 0 ? Blocks.AIR : Blocks.GREEN_WOOL);
		}
		for (int a : new int[]{-3, 3}) for (int b : new int[]{-3, 3}) p.set(x + a, over ? g + (b > 0 ? 3 : 0) : g, z + b, Blocks.COAL_BLOCK);
		p.set(x + 5, g, z, Blocks.CAMPFIRE);
	}

	// ---------------------------------------------------------------- under the ground

	private static void shaft(Paint p, int x, int y, int z) {
		for (int h = y - 1; h > DEEP; h--) {
			for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) p.set(x + a, h, z + b, a == 0 && b == 0 ? Blocks.AIR : h % 12 == 0 ? Blocks.CHISELED_DEEPSLATE : Blocks.DEEPSLATE_BRICKS);
			p.ladder(x, h, z, Direction.SOUTH);
		}
		// the platform
		p.box(x - 6, DEEP - 1, z - 6, x + 6, DEEP + 5, z + 6, Blocks.DEEPSLATE_BRICKS);
		p.box(x - 5, DEEP, z - 5, x + 5, DEEP + 4, z + 5, Blocks.AIR);
		for (int h = DEEP; h < DEEP + 6; h++) {
			p.set(x, h, z - 1, Blocks.DEEPSLATE_BRICKS);
			p.ladder(x, h, z, Direction.SOUTH);
		}
		for (int a : new int[]{-4, 4}) for (int b : new int[]{-4, 4}) {
			p.set(x + a, DEEP, z + b, Blocks.POLISHED_DEEPSLATE);
			p.light(x + a, DEEP + 1, z + b, a == b ? Blocks.LANTERN : Blocks.SOUL_LANTERN, false);
		}
		p.set(x + 3, DEEP, z, ModBlocks.TUNNEL_HATCH);
		// the way through to the line, which runs under the middle of town
	}

	private static Site[] big(WarMap map) {
		return map.sites.stream().filter(s -> s.size() == Size.BIG).toArray(Site[]::new);
	}

	/** From a big city along x, then along z, to the next one. */
	private static void tunnels(Paint p, WarMap map, int x0, int z0, int x1, int z1) {
		Site[] all = big(map);
		for (Site a : all) {
			// out from the station to the line
			for (TownPlan.Lot l : TownPlan.of(a).all(TownPlan.Kind.TUNNEL)) {
				bore(p, map, Math.min(l.cx(), a.x()), Math.max(l.cx(), a.x()), l.cz(), l.cz(), true, x0, z0, x1, z1, false);
				bore(p, map, a.x(), a.x(), Math.min(l.cz(), a.z()), Math.max(l.cz(), a.z()), false, x0, z0, x1, z1, false);
			}
			for (Site b : all) {
				int di = b.id() / WarMap.SIDE - a.id() / WarMap.SIDE, dj = b.id() % WarMap.SIDE - a.id() % WarMap.SIDE;
				if (!(di == 4 && dj == 0 || di == 0 && dj == 4)) continue;
				bore(p, map, Math.min(a.x(), b.x()), Math.max(a.x(), b.x()), a.z(), a.z(), true, x0, z0, x1, z1, true);
				bore(p, map, b.x(), b.x(), Math.min(a.z(), b.z()), Math.max(a.z(), b.z()), false, x0, z0, x1, z1, true);
			}
		}
	}

	private static void bore(Paint p, WarMap map, int ax, int bx, int az, int bz, boolean alongX, int x0, int z0, int x1, int z1, boolean rails) {
		if (bx + 4 < x0 || ax - 4 > x1 || bz + 4 < z0 || az - 4 > z1) return;
		for (int x = Math.max(x0, ax - 3); x <= Math.min(x1, bx + 3); x++) for (int z = Math.max(z0, az - 3); z <= Math.min(z1, bz + 3); z++) {
			int off = alongX ? z - az : x - ax, along = alongX ? x : z;
			if (Math.abs(off) > 3) continue;
			long h = WarMap.mix(map.seed + 31, x, z), sec = WarMap.mix(map.seed + 32, along >> 5, alongX ? az : ax);
			boolean flooded = Math.floorMod(sec, 9) == 0 && !WarMap.wild(x, z);
			for (int y = DEEP - 1; y <= DEEP + 5; y++) {
				boolean shell = Math.abs(off) == 3 || y == DEEP - 1 || y == DEEP + 5;
				BlockState was = p.get(x, y, z);
				if (shell) {
					if (was.isOf(Blocks.AIR) && (was.isOf(Blocks.CAVE_AIR) || y > DEEP - 1 && Math.abs(off) == 3 && isBored(p, x, z))) continue;
					p.set(x, y, z, Math.floorMod(h + y, 7) == 0 ? Blocks.CRACKED_DEEPSLATE_BRICKS : along % 16 == 0 ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_BRICKS);
				} else p.set(x, y, z, flooded && y == DEEP && off != 0 ? Blocks.WATER : Blocks.CAVE_AIR);
			}
			if (off == 0 && rails && !flooded) {
				boolean power = along % 7 == 0;
				RailShape shape = alongX ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
				if (power) {
					p.set(x, DEEP - 1, z, Blocks.REDSTONE_BLOCK);
					p.set(x, DEEP, z, Blocks.POWERED_RAIL.getDefaultState().with(PoweredRailBlock.SHAPE, shape).with(PoweredRailBlock.POWERED, true));
				} else p.set(x, DEEP, z, Blocks.RAIL.getDefaultState().with(RailBlock.SHAPE, shape));
			}
			if (Math.abs(off) == 2 && along % 16 == 3) p.set(x, DEEP + 3, z, Math.floorMod(sec, 4) == 0 ? Blocks.SHROOMLIGHT : Blocks.SMOOTH_STONE);
			if (Math.abs(off) == 2 && Math.floorMod(h, 90) == 0) p.set(x, DEEP, z, ModBlocks.remains((int) Math.floorMod(h >> 9, 3)));
			if (off == 2 && Math.floorMod(h, 700) == 0) p.chest(x, DEEP, z, alongX ? Direction.NORTH : Direction.WEST, Loot.town(Loot.Kind.TUNNEL, new Random(h)), new Random(h));
		}
	}

	private static boolean isBored(Paint p, int x, int z) {
		return p.get(x, DEEP + 1, z).isOf(Blocks.CAVE_AIR);
	}
}
