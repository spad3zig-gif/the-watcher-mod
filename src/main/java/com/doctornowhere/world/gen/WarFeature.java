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

import java.util.ArrayList;
import java.util.List;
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
		lines(p, map, x0, z0, x1, z1);
		wreck(p, map, sw, x0, z0);
		shrine(p, map, x0, z0);
		bunker(p, map, x0, z0, x1, z1);
		if (DnConfig.get().structures.abandonedVillages) com.doctornowhere.war.Ruins.draw(p, map, x0, z0, x1, z1);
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
	/** Where two sides have been looking at each other across the same road for years: trenches, wire, mines, and what is left between them. */
	private static void lines(Paint p, WarMap map, int x0, int z0, int x1, int z1) {
		for (Road r : map.roads) {
			if (!front(map, r)) continue;
			double[] m = r.at(0.5), n = r.at(0.51);
			if (Math.abs(m[0] - x0 - 8) > 60 || Math.abs(m[1] - z0 - 8) > 60) continue;
			double len = Math.max(0.01, Math.hypot(n[0] - m[0], n[1] - m[1])), fx = (n[0] - m[0]) / len, fz = (n[1] - m[1]) / len;
			for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
				double dx = x + 0.5 - m[0], dz = z + 0.5 - m[1], along = dx * fx + dz * fz, across = -dx * fz + dz * fx;
				double rough = 3 * Math.sin(across * 0.21) + 2 * Math.cos(across * 0.09 + 1);
				if (Math.abs(across) > 38 || Math.abs(along) > 26 + rough * 0.5) continue;
				int g = p.ground(x, z);
				long h = WarMap.mix(map.seed + 71, x, z);
				BlockState under = p.get(x, g - 1, z);
				if (!under.getFluidState().isEmpty() || p.get(x, g - 2, z).isAir()) continue;
				for (int k = g + 24; k >= g - 1; k--) {
					BlockState q = p.get(x, k, z);
					if (q.isIn(net.minecraft.registry.tag.BlockTags.LEAVES) || k > g + 4 && q.isIn(net.minecraft.registry.tag.BlockTags.LOGS)) p.set(x, k, z, Blocks.AIR);
				}
				while (p.get(x, g - 1, z).isIn(net.minecraft.registry.tag.BlockTags.LOGS) && g > -50) g--;
				boolean road = Math.abs(across) < 3.4;
				double mud = Math.sin(x * 0.23 + 2 * Math.cos(z * 0.13)) + Math.sin(z * 0.29 + 2 * Math.sin(x * 0.11)) + (Math.floorMod(h, 100) - 50) / 90.0;
				if (!road) p.set(x, g - 1, z, mud > 0.55 ? Blocks.MUD : mud > -0.7 ? Blocks.COARSE_DIRT : mud > -1.3 ? Blocks.PACKED_MUD : Blocks.GRAVEL);
				if (!road && !p.get(x, g, z).isIn(net.minecraft.registry.tag.BlockTags.LOGS)) p.set(x, g, z, Blocks.AIR);
				double line = Math.abs(along) - 17 - rough * 0.6;
				if (road) {
					if (Math.abs(line) < 0.8 && Math.abs(across) > 1.4) p.set(x, g, z, ModBlocks.SANDBAGS);
					continue;
				}
				if (Math.abs(line) <= 1.2) { // the trench itself, with boards along the bottom and a step every so often
					boolean end = Math.abs(across) < 5 || Math.abs(across) > 36.6;
					int deep = end ? 1 : 3;
					for (int k = 1; k <= deep; k++) p.set(x, g - k, z, Blocks.AIR);
					p.set(x, g - deep - 1, z, Math.floorMod(h >> 5, 3) == 0 ? Blocks.MUD : Blocks.SPRUCE_PLANKS);
					if (!end && Math.floorMod((int) Math.floor(across), 11) == 0) {
						p.set(x, g - deep, z, Blocks.SPRUCE_PLANKS);
						if (Math.floorMod((int) Math.floor(across), 22) == 0) p.set(x, g - deep + 1, z, Blocks.SPRUCE_SLAB);
					} else if (Math.floorMod(h >> 9, 34) == 0) p.set(x, g - deep, z, ModBlocks.remains((int) Math.floorMod(h >> 14, 3)));
					else if (Math.floorMod(h >> 9, 41) == 1) p.set(x, g - deep, z, Blocks.LANTERN);
					else if (Math.floorMod(h >> 9, 90) == 2) p.chest(x, g - deep, z, Direction.NORTH, Loot.town(Loot.Kind.WRECK, new Random(h)), new Random(h));
				} else if (line < 0 && line >= -2.3) p.set(x, g, z, Math.floorMod(h >> 7, 9) == 0 ? Blocks.AIR : ModBlocks.SANDBAGS); // facing the others
				else if (Math.abs(Math.abs(along) - 9 - rough * 0.4) < 1.1 && Math.floorMod(h >> 6, 5) > 0) p.set(x, g, z, ModBlocks.BARBED_WIRE);
				else if (Math.abs(along) < 13) {
					int k = (int) Math.floorMod(h >> 11, 260);
					if (k < 5) p.set(x, g, z, ModBlocks.LANDMINE);
					else if (k < 10) p.set(x, g, z, ModBlocks.remains(k % 3));
					else if (k < 15) p.set(x, g, z, ModBlocks.blood(k % 4));
					else if (k < 17) for (int y = 0; y < 3 + k % 3; y++) p.set(x, g + y, z, Blocks.STRIPPED_SPRUCE_LOG); // it was a wood once
				}
			}
			Random q = new Random(WarMap.mix(map.seed + 72, r.a().id(), r.b().id()));
			for (int i = 0; i < 13; i++) { // where the shells came down
				double al = q.nextInt(23) - 11, ac = (q.nextInt(32) + 5) * (q.nextBoolean() ? 1 : -1);
				int cx = (int) (m[0] + fx * al - fz * ac), cz = (int) (m[1] + fz * al + fx * ac), size = 2 + q.nextInt(3);
				for (int a = -size; a <= size; a++) for (int b = -size; b <= size; b++) {
					int x = cx + a, z = cz + b, d = (int) Math.round((size + 0.5 - Math.hypot(a, b)) * 0.8);
					if (d <= 0 || !p.in(x, z)) continue;
					int g = p.ground(x, z);
					if (!p.get(x, g - 1, z).getFluidState().isEmpty()) continue;
					for (int k = 0; k <= d; k++) p.set(x, g - k, z, Blocks.AIR);
					p.set(x, g - d - 1, z, d >= size - 1 && i % 3 == 0 ? Blocks.WATER : Blocks.MUD);
				}
			}
			for (int side : new int[]{-1, 1}) for (int ac : new int[]{-20, 20}) { // a gun on each side, pointing at the other
				int x = (int) Math.floor(m[0] + fx * side * 14.5 - fz * ac), z = (int) Math.floor(m[1] + fz * side * 14.5 + fx * ac);
				if (p.in(x, z)) p.set(x, p.ground(x, z), z, ModBlocks.GUN_NEST);
			}
		}
	}

	/** Whether a road crosses a line two sides are holding. */
	public static boolean front(WarMap map, Road r) {
		return r.length() > 330 && com.doctornowhere.war.War.rivals(r.a().home(), r.b().home()) && !WarMap.wild((int) r.at(0.5)[0], (int) r.at(0.5)[1]) && Math.floorMod(WarMap.mix(map.seed + 70, r.a().id(), r.b().id()), 3) != 0;
	}

	/** Out in the trees, with nobody near it. The candles are always fresh. */
	private static void shrine(Paint p, WarMap map, int x0, int z0) {
		BlockPos c = com.doctornowhere.survival.Deeds.shrineIn(map, x0 >> 4, z0 >> 4);
		if (c == null) return;
		int x = c.getX(), z = c.getZ(), g = p.ground(x, z);
		if (!p.get(x, g - 1, z).getFluidState().isEmpty()) return;
		Random r = new Random(WarMap.mix(map.seed + 59, x, z));
		for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) {
			double d = Math.hypot(a, b);
			if (d > 6.4 || !p.in(x + a, z + b)) continue;
			int y = p.ground(x + a, z + b);
			for (int k = y + 20; k >= y - 2; k--) {
				BlockState q = p.get(x + a, k, z + b);
				if (q.isIn(net.minecraft.registry.tag.BlockTags.LOGS) || q.isIn(net.minecraft.registry.tag.BlockTags.LEAVES)) p.set(x + a, k, z + b, Blocks.AIR);
			}
			for (int k = Math.min(y, g); k < g; k++) p.set(x + a, k, z + b, Blocks.DIRT);
			for (int k = g; k < y + 1; k++) p.set(x + a, k, z + b, Blocks.AIR);
			p.set(x + a, g - 1, z + b, d < 2.2 ? Blocks.BLACKSTONE : r.nextInt(3) == 0 ? Blocks.SOUL_SOIL : r.nextBoolean() ? Blocks.PODZOL : Blocks.COARSE_DIRT);
			if (d > 5.2 && r.nextInt(3) == 0) p.set(x + a, g, z + b, Blocks.BLACK_CANDLE.getDefaultState().with(net.minecraft.state.property.Properties.CANDLES, 1 + r.nextInt(4)).with(net.minecraft.state.property.Properties.LIT, true));
			else if (d > 2.4 && r.nextInt(16) == 0) p.set(x + a, g, z + b, ModBlocks.blood(r.nextInt(4)));
		}
		int kind = r.nextInt(5), tall = new int[]{8, 3, 5, 6, 4}[kind];
		for (int k = 0; k < tall; k++) p.set(x, g + k, z, k == tall - 1 ? Blocks.CARVED_PUMPKIN : kind == 1 ? ModBlocks.FLESH : kind == 3 ? Blocks.BONE_BLOCK : Blocks.STRIPPED_DARK_OAK_WOOD);
		if (kind == 3) for (int k = 1; k < tall - 1; k += 2) for (int j : new int[]{-1, 1}) { // a ribcage somebody has stood on end
			p.set(x + j, g + k, z, Blocks.BONE_BLOCK);
			p.set(x + 2 * j, g + k, z + 1, Blocks.BONE_BLOCK);
			p.set(x + 2 * j, g + k - 1, z + 2, Blocks.BONE_BLOCK);
		} else for (int k = 0, a = 1 + r.nextInt(2); k < 3 + kind; k++) { // too many arms, none of them level
			int j = k % 2 == 0 ? 1 : -1, b = g + 1 + (k * 2 + a) % Math.max(2, tall - 1);
			for (int i = 1; i <= 1 + (k + a) % 3; i++) p.set(x + (k < 4 ? i * j : 0), b + (i > 1 ? 1 : 0), z + (k < 4 ? 0 : i * j), Blocks.DARK_OAK_FENCE);
		}
		p.set(x, g, z + 2, Blocks.SKELETON_SKULL);
		p.set(x + 1, g, z + 2, ModBlocks.remains(r.nextInt(3)));
		p.chest(x - 2, g, z + 1, Direction.SOUTH, Loot.town(Loot.Kind.WRECK, r), r);
	}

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
	public static BlockPos convoy(WarMap map, ServerWorld sw) {
		double[] c = column(map, sw).get(3);
		return new BlockPos((int) Math.floor(c[0]), 0, (int) Math.floor(c[1]));
	}

	/** Nine trucks, nose to tail: x, z, which way each points, and how far over it lies. The tenth is where the road was blocked. */
	public static List<double[]> column(WarMap map, ServerWorld sw) {
		if (map.column != null) return map.column;
		Site s = null;
		for (Site o : map.sites) if (o.size() == Size.VILLAGE && !o.home().hostileToStrangers() && (s == null || Math.hypot(o.x(), o.z()) < Math.hypot(s.x(), s.z()))) s = o;
		if (s == null) s = map.sites.get(0);
		List<double[]> any = null;
		for (Road q : map.roads) {
			if (q.a() != s && q.b() != s) continue;
			for (double far = s.size().radius + 78; far < Math.min(q.length() * 0.7, 420); far += 14) {
				double t = -1;
				for (int i = 0; i <= 300 && t < 0; i++) {
					double[] c = q.at(q.a() == s ? i / 300.0 : 1 - i / 300.0);
					if (s.distance(c[0], c[1]) > far) t = i / 300.0;
				}
				if (t < 0) break;
				List<double[]> l = along(map, s, q, t);
				if (any == null) any = l;
				if (dry(map, sw, l)) return map.column = l;
			}
		}
		// no road out of there keeps its feet dry: across the fields, then
		for (int i = 0; i < 24; i++) {
			double a = Math.PI * 2 * i / 24;
			List<double[]> l = new ArrayList<>();
			Random r = new Random(map.seed + 99);
			for (int k = 0; k < 10; k++) {
				double d = s.size().radius + 78 - (k - 3) * 7.5 - (k == 9 ? 11 : 0);
				l.add(truck(s.x() + Math.cos(a) * d, s.z() + Math.sin(a) * d, Math.toDegrees(a) + 90, k, r));
			}
			if (any == null) any = l;
			if (dry(map, sw, l)) return map.column = l;
		}
		return map.column = any;
	}

	private static boolean dry(WarMap map, ServerWorld sw, List<double[]> l) {
		int low = 999, high = -999;
		for (double[] c : l) {
			int y = map.surface(sw, (int) Math.floor(c[0]), (int) Math.floor(c[1]));
			low = Math.min(low, y);
			high = Math.max(high, y);
		}
		return low >= 64 && high - low < 26;
	}

	private static List<double[]> along(WarMap map, Site s, Road road, double t) {
		List<double[]> out = new ArrayList<>();
		Random r = new Random(map.seed + 99);
		for (int i = 0; i < 10; i++) { // they were on their way in
			double at = t - ((i - 3) * 7.5 + (i == 9 ? 11 : 0)) / road.length(), on = at - 1.5 / road.length();
			double[] c = road.at(road.a() == s ? at : 1 - at), d = road.at(road.a() == s ? on : 1 - on);
			out.add(truck(c[0], c[1], Math.toDegrees(Math.atan2(-(d[0] - c[0]), d[1] - c[1])), i, r));
		}
		return out;
	}

	private static double[] truck(double x, double z, double yaw, int i, Random r) {
		double off = i == 3 ? 3.2 : i == 9 ? 0 : r.nextInt(5) * 0.5 - 1, a = Math.toRadians(yaw);
		return new double[]{x + Math.cos(a) * off, z + Math.sin(a) * off, yaw + (i == 9 ? 0 : i == 3 ? 24 : r.nextInt(25) - 12), i == 3 ? 86 : i == 6 ? -88 : r.nextInt(11) - 5};
	}

	private static void wreck(Paint p, WarMap map, ServerWorld sw, int x0, int z0) {
		BlockPos c = convoy(map, sw);
		if (Math.abs(c.getX() - x0 - 8) > 80 || Math.abs(c.getZ() - z0 - 8) > 80) return;
		List<double[]> all = column(map, sw);
		// they stopped where the trees are thin
		for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
			if (!p.in(x, z)) continue;
			double d = 99;
			for (double[] q : all) d = Math.min(d, Math.hypot(x - q[0], z - q[1]));
			boolean edge = d > 11 + 2 * Math.sin(x * 0.7) + 2 * Math.cos(z * 0.9);
			if (d > 17) continue;
			int g = p.ground(x, z);
			for (int h = Math.max(-60, g - 1); h < g + 34; h++) {
				BlockState q = p.get(x, h, z);
				if (!edge && q.isIn(net.minecraft.registry.tag.BlockTags.LOGS) || q.isIn(net.minecraft.registry.tag.BlockTags.LEAVES) && (!edge || q.contains(net.minecraft.state.property.Properties.DISTANCE_1_7) && q.get(net.minecraft.state.property.Properties.DISTANCE_1_7) > 2) || h > g + 1 && q.isOf(Blocks.SNOW)) p.set(x, h, z, Blocks.AIR);
			}
			if (edge) continue;
			if (p.get(x, g - 1, z).getFluidState().isEmpty() && d < 3.4 && Math.floorMod(WarMap.mix(map.seed + 7, x, z), 5) < 3) p.set(x, g - 1, z, Math.floorMod(WarMap.mix(map.seed + 8, x, z), 3) == 0 ? Blocks.GRAVEL : Blocks.COARSE_DIRT); // burnt
		}
		for (int i = 0; i < 9; i++) { // what fell off the back
			Random r = new Random(map.seed + 990 + i);
			double[] q = all.get(i);
			double a = Math.toRadians(q[2]);
			int bx = (int) Math.floor(q[0] + Math.sin(a) * 3.6), bz = (int) Math.floor(q[1] - Math.cos(a) * 3.6), fx = (int) Math.floor(q[0] - Math.sin(a) * 3.4 + 1), fz = (int) Math.floor(q[1] + Math.cos(a) * 3.4);
			if (p.in(bx, bz) && (i < 5 || r.nextBoolean())) p.chest(bx, p.ground(bx, bz), bz, Direction.NORTH, Loot.town(Loot.Kind.WRECK, r), r);
			if (p.in(bx + 1, bz)) p.set(bx + 1, p.ground(bx + 1, bz), bz, i % 3 == 0 ? Blocks.HAY_BLOCK : Blocks.BARREL);
			if (i % 2 == 0 && p.in(fx, fz)) p.set(fx, p.ground(fx, fz), fz, Blocks.CAMPFIRE);
			for (int k = 0; k < 4; k++) {
				int x = (int) q[0] + r.nextInt(9) - 4, z = (int) q[1] + r.nextInt(9) - 4;
				if (p.in(x, z) && p.get(x, p.ground(x, z), z).isReplaceable()) p.set(x, p.ground(x, z), z, k == 0 ? Blocks.GREEN_CARPET.getDefaultState() : ModBlocks.blood(r.nextInt(4)));
			}
		}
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
