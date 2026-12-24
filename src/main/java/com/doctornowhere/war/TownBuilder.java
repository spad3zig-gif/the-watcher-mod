package com.doctornowhere.war;

import com.doctornowhere.war.Faction.Style;
import com.doctornowhere.war.TownPlan.Kind;
import com.doctornowhere.war.TownPlan.Lot;
import com.doctornowhere.war.WarMap.Site;
import com.doctornowhere.war.WarMap.Size;
import net.minecraft.block.*;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

import java.util.Random;

/**
 * Draws towns: level ground, streets, walls and gates, then every building with its furniture. One faction's town never
 * looks like another's: the blocks, the roofs, the props and one landmark all belong to it alone.
 */
public final class TownBuilder {
	private final Paint p;
	private final Site site;
	private final Style s;
	private final Faction f;
	private final int y; // the floor people stand on

	private TownBuilder(Paint p, Site site, int y) {
		this.p = p;
		this.site = site;
		this.f = site.home();
		this.s = f.style;
		this.y = y;
	}

	private TownBuilder(Paint p, Site site, Faction f, int y) {
		this.p = p;
		this.site = site;
		this.f = f;
		this.s = f.style;
		this.y = y;
	}

	/** One building on its own bit of wild ground, made level first, with a stretch of street beside it. */
	public static void plot(Paint p, Site site, Faction f, int y, Lot l) {
		TownBuilder b = new TownBuilder(p, site, f, y);
		int cx = l.cx(), cz = l.cz();
		for (int x = cx - 7; x <= cx + 7; x++) for (int z = cz - 7; z <= cz + 7; z++) {
			boolean edge = Math.abs(x - cx) == 7 || Math.abs(z - cz) == 7;
			p.clear(x, y, z);
			p.set(x, y - 1, z, edge ? b.s.path() : b.s.ground());
			p.set(x, y - 2, z, b.s.ground() instanceof FallingBlock || b.s.path() instanceof FallingBlock ? Blocks.STONE : Blocks.DIRT);
			p.fill(x, y - 3, z, Blocks.STONE.getDefaultState());
		}
		for (int x = cx - 8; x <= cx + 9; x++) for (int z = cz - 8; z <= cz + 9; z++) { // the street follows the land
			if (x <= cx + 7 && z <= cz + 7 && x >= cx - 7 && z >= cz - 7 || x < cx - 7 || z < cz - 7) continue;
			int g = p.top(x, z);
			BlockState on = p.w.getBlockState(new net.minecraft.util.math.BlockPos(x, g - 1, z));
			if (Math.abs(g - y) <= 3 && on.isIn(net.minecraft.registry.tag.BlockTags.DIRT) && Math.floorMod(WarMap.mix(site.seed(), x, z), 5) > 0) p.set(x, g - 1, z, Blocks.DIRT_PATH);
		}
		b.lot(l);
	}

	/** The wall and nothing else. */
	static void walls(Paint p, Site site, int y, int x0, int z0, int x1, int z1) {
		if (site.size() != Size.VILLAGE) new TownBuilder(p, site, y).wall(x0, z0, x1, z1);
	}

	/** Everything of this town that shows in the window. */
	public static void draw(Paint p, Site site, int y, int x0, int z0, int x1, int z1) {
		TownBuilder b = new TownBuilder(p, site, y);
		b.ground(x0, z0, x1, z1);
		for (Lot l : TownPlan.of(site).lots) {
			if (!p.touches(l.cx() - 8, l.cz() - 8, l.cx() + 8, l.cz() + 8)) continue;
			b.lot(l);
		}
		if (site.size() != Size.VILLAGE) b.wall(x0, z0, x1, z1);
		b.streetLights();
		b.gateSigns();
	}

	// ---------------------------------------------------------------- ground

	private boolean street(int x, int z) {
		int i = Math.floorMod(x - site.x(), TownPlan.PITCH), j = Math.floorMod(z - site.z(), TownPlan.PITCH);
		return i >= 7 && i <= 9 || j >= 7 && j <= 9;
	}

	private void ground(int x0, int z0, int x1, int z1) {
		int r = site.size().radius, blend = 16;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			double d = site.distance(x + 0.5, z + 0.5);
			if (d > r + blend) continue;
			long h = WarMap.mix(site.seed(), x, z);
			int g = p.ground(x, z), want = y;
			if (d > r + 5) {
				double t = (d - r - 5) / (blend - 5);
				t = t * t * (3 - 2 * t);
				want = (int) Math.round(y + (g - y) * t);
			}
			BlockState top;
			if (d <= r) top = (street(x, z) ? (Math.floorMod(h, 9) == 0 ? s.ground() : s.path()) : Math.floorMod(h, 11) == 0 ? s.path() : s.ground()).getDefaultState();
			else if (d <= r + 5 && site.size() != Size.VILLAGE) top = (Math.floorMod(h, 4) == 0 ? Blocks.GRAVEL : Blocks.COBBLESTONE).getDefaultState();
			else {
				if (want == g && d > r + 5) continue;
				top = p.get(x, g - 1, z);
				if (!top.isOpaqueFullCube() || !top.getFluidState().isEmpty()) top = Blocks.GRASS_BLOCK.getDefaultState();
			}
			if (top.getBlock() instanceof FallingBlock) p.set(x, want - 2, z, Blocks.STONE);
			p.clear(x, want, z);
			p.set(x, want - 1, z, top);
			p.set(x, want - 2, z, top.getBlock() instanceof FallingBlock ? Blocks.STONE : Blocks.DIRT);
			p.fill(x, want - 3, z, Blocks.STONE.getDefaultState());
		}
	}

	private void wall(int x0, int z0, int x1, int z1) {
		int r = site.size().radius, tall = site.size() == Size.BIG ? 9 : 6;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			double d = site.distance(x + 0.5, z + 0.5);
			if (d > r || d <= r - 3) continue;
			int dx = x - site.x(), dz = z - site.z();
			boolean gate = Math.abs(dx - 8) <= 2 || Math.abs(dz - 8) <= 2;
			boolean post = !gate && (Math.abs(dx - 8) == 3 || Math.abs(dz - 8) == 3);
			long h = WarMap.mix(site.seed() + 5, x, z);
			if (gate) {
				for (int k = 5; k <= tall; k++) p.set(x, y + k, z, k == 5 ? s.trim() : s.wall());
				continue;
			}
			int height = post ? tall + 3 : tall;
			boolean outer = d > r - 1.2;
			for (int k = 0; k < height; k++) {
				if (d <= r - 2 && k < tall - 1 && !post) continue; // the walkway is held up by the wall behind it
				p.set(x, y + k, z, post || k == 0 ? s.trim() : Math.floorMod(h + k * 7, 6) == 0 ? s.wall2() : s.wall());
			}
			if (outer && !post && Math.floorMod(dx + dz, 3) != 0) p.set(x, y + tall, z, s.wall2());
			if (post) p.light(x, y + height, z, s.light(), false);
		}
		// ways up to the walkway, beside each gate
		int in = r - 3;
		int[][] gates = {{12, -in}, {12, in}, {-in, 12}, {in, 12}};
		for (int[] g : gates) {
			double k = Math.hypot(g[0], g[1]) / (in - 1.0);
			int gx = site.x() + (int) Math.round(g[0] / k), gz = site.z() + (int) Math.round(g[1] / k);
			for (int i = 0; i < tall; i++) {
				p.set(gx, y + i, gz, Blocks.SCAFFOLDING.getDefaultState().with(ScaffoldingBlock.DISTANCE, 0));
			}
		}
	}

	private void streetLights() {
		int n = site.size().radius / 16;
		boolean many = f == Faction.LANTERN_GUARD;
		for (int i = -n; i <= n; i++) for (int j = -n; j <= n; j++) {
			int x = site.x() + i * 16 + 7, z = site.z() + j * 16 + 7;
			if (site.distance(x, z) > site.size().radius - 6 || !many && Math.floorMod(i + j, 2) != 0) continue;
			lamp(x, z);
			if (many) lamp(x + 8 - 16, z);
		}
	}

	private void lamp(int x, int z) {
		if (f == Faction.FORSAKEN || f == Faction.HEARTHLESS) {
			p.set(x, y, z, s.fence());
			p.set(x, y + 1, z, s.fence());
			p.set(x, y + 2, z, f == Faction.FORSAKEN ? Blocks.SKELETON_SKULL : Blocks.JACK_O_LANTERN);
			return;
		}
		for (int k = 0; k < 4; k++) p.set(x, y + k, z, s.fence());
		p.light(x, y + 4, z, s.light() == Blocks.CAMPFIRE ? Blocks.LANTERN : s.light(), false);
	}

	private void gateSigns() {
		int r = site.size().radius + 2;
		int[][] at = {{4, -r}, {12, r}, {-r, 12}, {r, 4}};
		for (int[] a : at) {
			p.sign(site.x() + a[0], y, site.z() + a[1], a[1] < -9 ? 8 : a[1] > 13 ? 0 : a[0] < 0 ? 4 : 12, f.title, site.name(), "", f.hostileToStrangers() ? "KEEP OUT" : f == Faction.LANTERN_GUARD ? "Closed after dark" : "Leave it as it was");
		}
	}

	// ---------------------------------------------------------------- lots

	private void lot(Lot l) {
		Random r = new Random(l.seed());
		switch (l.kind()) {
			case PLAZA -> plaza(l, r);
			case MARKET -> market(l, r);
			case YARD -> yard(l, r);
			case GARDEN -> garden(l, r);
			case GRAVES -> graves(l, r);
			case TOWER -> tower(l, r);
			case LANDMARK -> new Landmarks(p, site, y).draw(l, r);
			default -> building(l, r);
		}
	}

	private void building(Lot l, Random r) {
		int x0 = l.x0(), z0 = l.z0(), x1 = l.x1(), z1 = l.z1(), floors = l.floors();
		boolean ruined = f == Faction.HEARTHLESS;
		int h = 4;
		for (int fl = 0; fl < floors; fl++) {
			int b = y + fl * h;
			for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
				boolean ex = x == x0 || x == x1, ez = z == z0 || z == z1, edge = ex || ez, corner = ex && ez;
				int roll = r.nextInt(100), roll2 = r.nextInt(100);
				boolean shaft = fl > 0 && x == x1 - 1 && z == z1 - 1;
				if (!shaft) p.set(x, b - 1, z, edge && fl > 0 ? s.trim() : s.floor());
				if (!edge) continue;
				int along = ex ? z - z0 : x - x0, len = ex ? z1 - z0 : x1 - x0;
				for (int k = 0; k < 3; k++) {
					Block w = corner ? s.trim() : k == 0 && roll < 40 ? s.wall2() : s.wall();
					boolean window = !corner && k >= 1 && along % 3 != 0 && along != 0 && along != len && (l.kind() != Kind.ARMORY) && (k == 1 || l.kind() != Kind.BARRACKS);
					if (ruined && (roll2 < 14 || window && roll2 < 55)) {
						if (k > 0) continue;
						w = Blocks.BASALT;
						window = false;
					}
					if (window) p.pane(x, b + k, z, s.window(), !ex);
					else p.set(x, b + k, z, w);
				}
			}
		}
		// the way up
		for (int k = 0; k < (floors - 1) * h + 1 && floors > 1; k++) p.ladder(x1 - 1, y + k, z1 - 1, Direction.WEST);
		// the way in
		int dx = l.doorX(), dz = l.doorZ();
		p.set(dx, y + 2, dz, s.trim());
		if (s.door() == Blocks.IRON_DOOR) {
			p.set(dx, y, dz, Blocks.AIR);
			p.set(dx, y + 1, dz, Blocks.AIR);
			if (l.kind() == Kind.HOUSE) p.door(dx, y, dz, Blocks.SPRUCE_DOOR, l.face().getOpposite());
		} else if (ruined && r.nextInt(3) == 0) {
			p.set(dx, y, dz, Blocks.AIR);
			p.set(dx, y + 1, dz, Blocks.AIR);
		} else p.door(dx, y, dz, s.door(), l.face().getOpposite());
		// a name over the door, and a light
		int ox = dx + l.face().getOffsetX(), oz = dz + l.face().getOffsetZ();
		String name = switch (l.kind()) {
			case HALL -> "Government";
			case TRADER -> "Trader";
			case CLINIC -> "Doctor";
			case BARRACKS -> "Barracks";
			case ARMORY -> "Armory";
			case INN -> "Inn";
			case RADIO -> "Radio";
			case WORKSHOP -> "Workshop";
			case TUNNEL -> "Closed";
			default -> null;
		};
		if (name != null) p.wallSign(ox, y + 2, oz, l.face(), "", name, l.kind() == Kind.HALL ? site.name() : "");
		roof(x0, y + floors * h - 1, z0, x1, z1, r, l.kind());
		for (int fl = 0; fl < floors; fl++) furnish(l, fl, y + fl * h, new Random(l.seed() + 77 + fl));
		if (l.kind() == Kind.RADIO) mast((x0 + x1) / 2, y + floors * h, (z0 + z1) / 2, site.size() == Size.BIG ? 16 : 11);
		if (l.kind() == Kind.HALL) hallFront(l);
		if (l.kind() == Kind.HALL && site.size() == Size.BIG) vault(l, r);
		if (l.kind() == Kind.TUNNEL) tunnelMouth(l);
		if (l.kind() == shelter(site)) cellar(l, new Random(l.seed() + 5));
	}

	/** Which building has the cellar everybody runs to. */
	public static Kind shelter(Site s) {
		return s.size() == Size.VILLAGE ? Kind.TRADER : Kind.INN;
	}

	/** One long room under the floor: benches, water, a few beds, and marks on the wall for the nights spent in it. */
	private void cellar(Lot l, Random r) {
		int x0 = l.x0(), x1 = l.x1(), z0 = l.z0(), z1 = l.z1(), b = y - 5;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int h = b - 1; h <= y - 2; h++) {
			boolean shell = x == x0 || x == x1 || z == z0 || z == z1 || h == b - 1 || h == y - 2;
			p.set(x, h, z, shell ? r.nextInt(5) == 0 ? Blocks.CRACKED_STONE_BRICKS : r.nextInt(6) == 0 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS : Blocks.AIR);
		}
		int hx = x0 + 1, hz = z1 - 1;
		for (int k = 0; k < 2; k++) p.set(hx, y + k, hz, Blocks.AIR);
		p.set(hx, y - 1, hz, Blocks.SPRUCE_TRAPDOOR.getDefaultState().with(net.minecraft.state.property.Properties.BLOCK_HALF, net.minecraft.block.enums.BlockHalf.TOP).with(net.minecraft.state.property.Properties.HORIZONTAL_FACING, Direction.EAST));
		for (int h = b; h <= y - 2; h++) p.ladder(hx, h, hz, Direction.EAST);
		for (int x = x0 + 3; x < x1 - 1; x++) {
			p.stairs(x, b, z0 + 1, s.stairs(), Direction.NORTH);
			if (x % 4 == 0) p.light(x, y - 3, (z0 + z1) / 2, Blocks.LANTERN, true);
			if (x % 5 == 0) for (int h = b; h < y - 2; h++) p.set(x, h, (z0 + z1) / 2 + 1, s.fence());
		}
		p.set(x1 - 1, b, z0 + 1, Blocks.WATER_CAULDRON.getDefaultState().with(net.minecraft.state.property.Properties.LEVEL_3, 3));
		p.set(x1 - 1, b, z0 + 2, Blocks.BARREL);
		p.set(x1 - 1, b + 1, z0 + 2, Blocks.BREWING_STAND);
		p.bed(x1 - 1, b, z1 - 2, Blocks.WHITE_BED, Direction.NORTH);
		p.bed(x1 - 3, b, z1 - 2, Blocks.GRAY_BED, Direction.NORTH);
		p.wallSign(x0 + 1, b + 1, z0 + 2, Direction.EAST, "", new String[]{"Night 41", "Do not open", "Count the children", "It knocks twice"}[r.nextInt(4)], "");
		p.chest(x0 + 1, b, (z0 + z1) / 2, Direction.EAST, Loot.town(Loot.Kind.HOUSE, r), r);
	}

	private void hallFront(Lot l) {
		// flags on the roof corners and columns by the door
		int t = y + l.floors() * 4;
		for (int x : new int[]{l.x0(), l.x1()}) for (int z : new int[]{l.z0(), l.z1()}) {
			for (int k = 0; k < 5; k++) p.set(x, t + k, z, s.fence());
			for (int a = 1; a <= 3; a++) for (int b = 0; b < 2; b++) p.set(x + (x == l.x0() ? -a : a), t + 4 - b, z, s.cloth());
		}
		Direction side = l.face().rotateYClockwise();
		for (int i : new int[]{-2, 2}) {
			int cx = l.doorX() + side.getOffsetX() * i + l.face().getOffsetX(), cz = l.doorZ() + side.getOffsetZ() * i + l.face().getOffsetZ();
			for (int k = 0; k < 3; k++) p.set(cx, y + k, cz, s.trim());
			p.light(cx, y + 3, cz, s.light(), false);
		}
	}

	private void mast(int x, int b, int z, int tall) {
		for (int k = 0; k < tall; k++) {
			p.set(x, b + k, z, k % 4 == 3 ? Blocks.IRON_BLOCK : Blocks.IRON_BARS);
			if (k < tall / 2) {
				p.set(x + 1, b + k, z, Blocks.IRON_BARS);
				p.set(x, b + k, z + 1, Blocks.IRON_BARS);
			}
		}
		p.set(x, b + tall, z, Blocks.REDSTONE_BLOCK);
		p.set(x, b + tall + 1, z, Blocks.LIGHTNING_ROD);
	}

	// ---------------------------------------------------------------- roofs

	/** @param b the level the walls end at */
	void roof(int x0, int b, int z0, int x1, int z1, Random r, Kind k) {
		int w = x1 - x0, d = z1 - z0;
		Faction.Roof kind = s.roof();
		if ((k == Kind.TALL || k == Kind.RADIO || k == Kind.HALL) && (kind == Faction.Roof.GABLE || kind == Faction.Roof.LEAF || kind == Faction.Roof.TENT)) kind = Faction.Roof.CRENEL;
		switch (kind) {
			case FLAT, CRENEL, GLASS -> {
				for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
					boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
					if (kind == Faction.Roof.GLASS && !edge && (x - x0) % 4 != 0 && (z - z0) % 4 != 0) p.set(x, b, z, Blocks.LIGHT_BLUE_STAINED_GLASS);
					else if (!(k != null && x == x1 - 1 && z == z1 - 1 && r.nextInt(99) < 0)) p.set(x, b, z, edge ? s.trim() : s.wall());
					if (edge && (kind != Faction.Roof.CRENEL || (x + z) % 2 == 0)) {
						if (kind == Faction.Roof.CRENEL) p.set(x, b + 1, z, s.wall2());
						else p.slab(x, b + 1, z, s.slab(), false);
					}
				}
				int ax = x0 + 2 + r.nextInt(Math.max(1, w - 4)), az = z0 + 2 + r.nextInt(Math.max(1, d - 4));
				if (kind == Faction.Roof.FLAT) {
					p.box(ax, b + 1, az, ax + 1, b + 1, az + 1, Blocks.IRON_BLOCK);
					p.set(ax, b + 2, az, Blocks.IRON_TRAPDOOR);
				}
			}
			case GABLE, BROKEN, LEAF -> {
				int half = d / 2;
				for (int i = 0; i <= half; i++) for (int x = x0 - 1; x <= x1 + 1; x++) {
					int roll = r.nextInt(100);
					boolean end = x == x0 || x == x1;
					if (end) {
						p.set(x, b + i, z0 + i, s.wall2());
						p.set(x, b + i, z1 - i, s.wall2());
						for (int z = z0 + i; z <= z1 - i; z++) p.set(x, b + i, z, s.wall2());
					}
					if (kind == Faction.Roof.BROKEN && roll < 45) continue;
					p.stairs(x, b + i, z0 - 1 + i, s.stairs(), Direction.SOUTH);
					p.stairs(x, b + i, z1 + 1 - i, s.stairs(), Direction.NORTH);
					if (kind == Faction.Roof.LEAF && roll < 60) {
						p.leaves(x, b + i + 1, z0 - 1 + i, Blocks.SPRUCE_LEAVES);
						p.leaves(x, b + i + 1, z1 + 1 - i, Blocks.SPRUCE_LEAVES);
					}
				}
				for (int x = x0 - 1; x <= x1 + 1; x++) if (kind != Faction.Roof.BROKEN || r.nextInt(3) > 0) {
					p.set(x, b + half + 1, (z0 + z1) / 2, s.trim());
					if (d % 2 == 1) p.set(x, b + half + 1, (z0 + z1) / 2 + 1, s.trim());
				}
				for (int x = x0 + 1; x < x1; x++) for (int z = z0 + 1; z < z1; z++) if (kind != Faction.Roof.BROKEN || r.nextInt(4) > 0) p.set(x, b, z, s.floor());
			}
			case TENT -> {
				int half = w / 2;
				for (int i = 0; i <= half; i++) for (int z = z0; z <= z1; z++) {
					Block c = (z - z0) / 2 % 2 == 0 ? s.cloth() : Blocks.WHITE_WOOL;
					p.set(x0 + i, b + i / 2, z, c);
					p.set(x1 - i, b + i / 2, z, c);
					if (z == z0 || z == z1) for (int k2 = 0; k2 < i / 2; k2++) {
						p.set(x0 + i, b + k2, z, s.cloth());
						p.set(x1 - i, b + k2, z, s.cloth());
					}
				}
			}
			case PYRAMID -> {
				int half = Math.min(w, d) / 2;
				for (int i = 0; i <= half; i++) for (int x = x0 + i; x <= x1 - i; x++) for (int z = z0 + i; z <= z1 - i; z++) {
					if (x == x0 + i) p.stairs(x, b + i, z, s.stairs(), Direction.EAST);
					else if (x == x1 - i) p.stairs(x, b + i, z, s.stairs(), Direction.WEST);
					else if (z == z0 + i) p.stairs(x, b + i, z, s.stairs(), Direction.SOUTH);
					else if (z == z1 - i) p.stairs(x, b + i, z, s.stairs(), Direction.NORTH);
				}
				p.light((x0 + x1) / 2, b + half + 1, (z0 + z1) / 2, Blocks.LANTERN, false);
			}
			case DOME -> {
				double cx = (x0 + x1) / 2.0, cz = (z0 + z1) / 2.0, rad = Math.min(w, d) / 2.0;
				for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
					p.set(x, b, z, x == x0 || x == x1 || z == z0 || z == z1 ? s.trim() : s.wall2());
					for (int k2 = 1; k2 <= rad + 1; k2++) {
						double q = Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz) + (k2 - 0.5) * (k2 - 0.5) * 1.5);
						if (q <= rad && q > rad - 1.3) p.set(x, b + k2, z, (x + z + k2) % 5 == 0 ? s.cloth() : s.wall());
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- furniture

	private boolean nearDoor(Lot l, int x, int z) {
		return Math.abs(x - l.doorX()) + Math.abs(z - l.doorZ()) <= 2;
	}

	private void furnish(Lot l, int floor, int b, Random r) {
		int x0 = l.x0() + 1, z0 = l.z0() + 1, x1 = l.x1() - 1, z1 = l.z1() - 1, cx = (l.x0() + l.x1()) / 2, cz = (l.z0() + l.z1()) / 2;
		// lights under the ceiling, unless they live by fire
		for (int[] a : new int[][]{{x0 + 2, z0 + 2}, {x1 - 2, z1 - 3}, {cx, cz}}) {
			if (f == Faction.HEARTHLESS) continue;
			if (s.light() == Blocks.SEA_LANTERN || s.light() == Blocks.REDSTONE_LAMP) p.set(a[0], b + 3, a[1], s.light() == Blocks.REDSTONE_LAMP ? Blocks.OCHRE_FROGLIGHT : Blocks.SEA_LANTERN);
			else p.light(a[0], b + 2, a[1], s.light(), true);
		}
		switch (l.kind()) {
			case HALL -> hall(l, floor, b, cx, cz, r);
			case TRADER -> {
				for (int x = x0 + 1; x <= x1 - 2; x++) p.slab(x, b, cz, s.slab(), true);
				for (int x = x0; x <= x1; x += 2) shelf(x, b, back(l, z0, z1), r);
				line(l, b, r, Blocks.BARREL, Blocks.CRAFTING_TABLE, Blocks.BARREL, Blocks.CHISELED_BOOKSHELF, Blocks.COMPOSTER, Blocks.DECORATED_POT);
				p.chest(x0, b, z0, Direction.SOUTH, Loot.town(Loot.Kind.SHOP, r), r);
			}
			case CLINIC -> {
				for (int z = z0; z <= z1 - 3; z += 3) {
					p.bed(x0, b, z, Blocks.WHITE_BED, Direction.SOUTH);
					p.set(x0 + 1, b, z, f == Faction.VESPER_INSTITUTE ? Blocks.IRON_BARS : Blocks.WHITE_WOOL);
				}
				line(l, b, r, Blocks.BREWING_STAND, Blocks.CAULDRON, Blocks.BARREL, Blocks.SMOOTH_QUARTZ, Blocks.IRON_BLOCK);
				p.chest(x1, b, z0, Direction.WEST, Loot.town(Loot.Kind.CLINIC, r), r);
				for (int i = 0; i < 5; i++) p.set(x0 + 2 + r.nextInt(Math.max(1, x1 - x0 - 3)), b, z0 + 1 + r.nextInt(Math.max(1, z1 - z0 - 2)), i < 3 ? Blocks.RED_CARPET : Blocks.AIR);
			}
			case BARRACKS -> {
				for (int z = z0; z <= z1 - 2; z += 3) for (int x : new int[]{x0, x1 - (floor > 0 ? 2 : 1)}) {
					if (nearDoor(l, x, z) || nearDoor(l, x, z + 1)) continue;
					p.bed(x, b, z, f == Faction.COLLECTORS ? Blocks.BLACK_BED : f == Faction.HOLLOW_CROWN ? Blocks.RED_BED : Blocks.GREEN_BED, Direction.SOUTH);
					p.set(x + (x == x0 ? 1 : -1), b, z + 1, Blocks.BARREL);
				}
				if (floor == 0) {
					p.box(cx - 1, b, cz - 1, cx + 1, b, cz, s.trim());
					p.set(cx, b + 1, cz, Blocks.CARTOGRAPHY_TABLE);
					p.chest(x0, b, z1, Direction.EAST, Loot.town(Loot.Kind.BARRACKS, r), r);
				}
			}
			case ARMORY -> {
				for (int z = z0; z <= z1; z += 2) p.box(x0, b, z, x0, b + 1, z, Blocks.IRON_BLOCK);
				for (int x = x0 + 2; x <= x1 - 2; x += 2) p.set(x, b, back(l, z0, z1), r.nextBoolean() ? Blocks.ANVIL : Blocks.SMITHING_TABLE);
				p.chest(cx, b, cz, Direction.SOUTH, Loot.town(Loot.Kind.ARMORY, r), r);
				p.chest(cx + 2, b, cz, Direction.SOUTH, Loot.town(Loot.Kind.ARMORY, r), r);
				for (int z = z0; z <= z1; z++) if (z != l.doorZ()) p.set(cx - 2, b + 2, z, Blocks.IRON_CHAIN);
				p.set(x1, b, z0, Blocks.GRINDSTONE.getDefaultState());
			}
			case INN -> {
				if (floor == 0) {
					for (int x = x0 + 1; x <= x1 - 2; x += 3) {
						p.set(x, b, cz, s.fence());
						p.set(x, b + 1, cz, Blocks.BROWN_CARPET);
						p.stairs(x, b, cz - 1, s.stairs(), Direction.SOUTH);
						p.stairs(x, b, cz + 1, s.stairs(), Direction.NORTH);
					}
					line(l, b, r, Blocks.BARREL, Blocks.SMOKER, Blocks.BARREL, Blocks.FURNACE, Blocks.CAKE);
				} else for (int x = x0; x <= x1 - 2; x += 3) {
					p.bed(x, b, z0, Blocks.BROWN_BED, Direction.SOUTH);
					p.box(x + 1, b, z0, x + 1, b + 1, z0 + 2, s.wall2());
				}
			}
			case RADIO -> {
				for (int x = x0; x <= x1; x++) {
					int z = back(l, z0, z1);
					p.set(x, b, z, x % 2 == 0 ? Blocks.OBSERVER : Blocks.IRON_BLOCK);
					p.set(x, b + 1, z, x % 3 == 0 ? Blocks.NOTE_BLOCK : Blocks.OBSERVER);
				}
				p.set(cx, b, cz, s.fence());
				p.set(cx, b + 1, cz, Blocks.JUKEBOX);
				p.stairs(cx, b, cz + 1, s.stairs(), Direction.NORTH);
				line(l, b, r, Blocks.LECTERN, Blocks.BARREL, Blocks.CARTOGRAPHY_TABLE);
			}
			case WORKSHOP -> workshop(l, b, r);
			case TUNNEL -> line(l, b, r, Blocks.BARREL, Blocks.COBWEB, Blocks.IRON_BARS);
			default -> home(l, floor, b, r);
		}
		if (f == Faction.GLASS_EYE) for (int i = 0; i < 3; i++) p.set(x0, b + 2, z0 + r.nextInt(z1 - z0 + 1), Blocks.OBSERVER);
	}

	/** The wall furthest from the door, as a z. */
	private static int back(Lot l, int z0, int z1) {
		return l.face() == Direction.NORTH ? z1 - 1 : z0;
	}

	private void shelf(int x, int b, int z, Random r) {
		p.set(x, b, z, Blocks.BARREL);
		p.set(x, b + 1, z, r.nextBoolean() ? Blocks.BARREL : Blocks.CHISELED_BOOKSHELF);
	}

	/** Things standing along the walls. */
	private void line(Lot l, int b, Random r, Block... things) {
		int x0 = l.x0() + 1, z0 = l.z0() + 1, x1 = l.x1() - 1, z1 = l.z1() - 1;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			if (x != x0 && x != x1 && z != z0 && z != z1) continue;
			int roll = r.nextInt(100);
			Block t = things[r.nextInt(things.length)];
			if (roll < 38 && !nearDoor(l, x, z) && !(x >= x1 - 1 && z >= z1 - 1) && !(x == x0 && z == z0)) p.facing(x, b, z, t, l.face());
		}
	}

	private void home(Lot l, int floor, int b, Random r) {
		int x0 = l.x0() + 1, z0 = l.z0() + 1, x1 = l.x1() - 1, z1 = l.z1() - 1, cx = (l.x0() + l.x1()) / 2, cz = (l.z0() + l.z1()) / 2;
		line(l, b, r, Blocks.BARREL, Blocks.BOOKSHELF, Blocks.FURNACE, Blocks.CRAFTING_TABLE, Blocks.CAULDRON, Blocks.LOOM, Blocks.DECORATED_POT, prop(r));
		p.bed(x0, b, z0, new Block[]{Blocks.WHITE_BED, Blocks.BROWN_BED, Blocks.GRAY_BED, Blocks.LIGHT_BLUE_BED}[r.nextInt(4)], Direction.EAST);
		if (r.nextBoolean()) p.bed(x0, b, z0 + 2, Blocks.LIGHT_GRAY_BED, Direction.EAST);
		// somewhere to eat
		p.set(cx, b, cz, s.fence());
		p.set(cx, b + 1, cz, Blocks.WHITE_CARPET);
		p.stairs(cx - 1, b, cz, s.stairs(), Direction.EAST);
		p.stairs(cx + 1, b, cz, s.stairs(), Direction.WEST);
		p.set(x1 - 2, b, z0, r.nextBoolean() ? Blocks.POTTED_FERN : Blocks.CANDLE);
		if (floor == 0 && r.nextInt(3) == 0) p.chest(x1, b, z0, Direction.WEST, Loot.town(Loot.Kind.HOUSE, r), r);
		if (f == Faction.HEARTHLESS) {
			for (int i = 0; i < 6; i++) p.set(x0 + r.nextInt(x1 - x0 + 1), b, z0 + r.nextInt(z1 - z0 + 1), i % 3 == 0 ? Blocks.BONE_BLOCK : i % 3 == 1 ? com.doctornowhere.block.ModBlocks.remains(r.nextInt(3)).getBlock() : Blocks.COBWEB);
			p.set(cx, b, cz + 2, Blocks.CAMPFIRE);
			p.set(cx, b + 1, cz + 2, Blocks.CAULDRON);
		}
	}

	/** One thing in every home that only this faction would own. */
	private Block prop(Random r) {
		return switch (f) {
			case COLLECTORS -> Blocks.IRON_BARS;
			case FORSAKEN -> r.nextBoolean() ? Blocks.SKELETON_SKULL : Blocks.CANDLE;
			case FREE_CAMPS -> Blocks.HAY_BLOCK;
			case NINTH_DIVISION -> Blocks.TARGET;
			case LANTERN_GUARD -> Blocks.SHROOMLIGHT;
			case SALT_REPUBLIC -> Blocks.CALCITE;
			case HOLLOW_CROWN -> Blocks.CHISELED_BOOKSHELF;
			case VESPER_INSTITUTE -> Blocks.BREWING_STAND;
			case IRONMOUTH_UNION -> Blocks.BLAST_FURNACE;
			case DROWNED_FLEET -> Blocks.TUBE_CORAL_BLOCK;
			case PALE_ROAD -> Blocks.CARTOGRAPHY_TABLE;
			case HEARTHLESS -> Blocks.BONE_BLOCK;
			case BLACK_ORCHARD -> r.nextBoolean() ? Blocks.BEEHIVE : Blocks.PUMPKIN;
			case ALDER_RANGERS -> Blocks.FLETCHING_TABLE;
			case GLASS_EYE -> Blocks.OBSERVER;
			default -> Blocks.HAY_BLOCK;
		};
	}

	private void workshop(Lot l, int b, Random r) {
		switch (f) {
			case IRONMOUTH_UNION, HOLLOW_CROWN, NINTH_DIVISION, COLLECTORS -> line(l, b, r, Blocks.BLAST_FURNACE, Blocks.ANVIL, Blocks.SMITHING_TABLE, Blocks.GRINDSTONE, Blocks.CAULDRON, Blocks.COAL_BLOCK);
			case BLACK_ORCHARD, FREE_CAMPS, PALE_ROAD -> line(l, b, r, Blocks.COMPOSTER, Blocks.HAY_BLOCK, Blocks.BARREL, Blocks.SMOKER, Blocks.PUMPKIN, Blocks.BEEHIVE);
			case VESPER_INSTITUTE, GLASS_EYE -> line(l, b, r, Blocks.BREWING_STAND, Blocks.LECTERN, Blocks.OBSERVER, Blocks.IRON_BLOCK, Blocks.CHISELED_BOOKSHELF);
			case ALDER_RANGERS, HEARTHLESS, FORSAKEN -> line(l, b, r, Blocks.FLETCHING_TABLE, Blocks.CAULDRON, Blocks.BONE_BLOCK, Blocks.SMOKER, Blocks.BARREL);
			default -> line(l, b, r, Blocks.LOOM, Blocks.CARTOGRAPHY_TABLE, Blocks.STONECUTTER, Blocks.BARREL, Blocks.CRAFTING_TABLE);
		}
		int cx = (l.x0() + l.x1()) / 2, cz = (l.z0() + l.z1()) / 2;
		p.box(cx - 1, b, cz, cx + 1, b, cz, s.trim());
		p.chest(l.x1() - 1, b, l.z0() + 1, Direction.WEST, Loot.town(Loot.Kind.WORKSHOP, r), r);
	}

	private void hall(Lot l, int floor, int b, int cx, int cz, Random r) {
		int x0 = l.x0() + 1, z0 = l.z0() + 1, x1 = l.x1() - 1, z1 = l.z1() - 1;
		if (floor == 0) {
			for (int z = z0 + 2; z <= z1; z++) p.set(cx, b, z, cloth(true));
			for (int x : new int[]{cx - 3, cx + 3}) for (int z : new int[]{cz - 3, cz, cz + 3}) for (int k = 0; k < 3; k++) p.set(x, b + k, z, s.trim());
			// the official's desk
			for (int x = cx - 2; x <= cx + 2; x++) p.slab(x, b, z0 + 2, s.slab(), true);
			p.set(cx - 2, b + 1, z0 + 2, Blocks.LECTERN);
			p.set(cx + 2, b + 1, z0 + 2, Blocks.CANDLE);
			for (int x = cx - 1; x <= cx + 1; x++) for (int k = 0; k < 3; k++) p.set(x, b + k, z0 - 1, s.cloth());
			for (int x : new int[]{x0, x1}) for (int z = z0; z <= z1 - 3; z += 2) shelf(x, b, z, r);
		} else {
			line(l, b, r, Blocks.BOOKSHELF, Blocks.CHISELED_BOOKSHELF, Blocks.CARTOGRAPHY_TABLE, Blocks.LECTERN, Blocks.BARREL, prop(r));
			p.box(cx - 2, b, cz - 1, cx + 2, b, cz + 1, s.floor());
			p.set(cx, b + 1, cz, Blocks.CARTOGRAPHY_TABLE);
			if (floor == l.floors() - 1) p.chest(x0, b, z0, Direction.SOUTH, Loot.town(Loot.Kind.OFFICE, r), r);
		}
	}

	private Block cloth(boolean carpet) {
		if (!carpet) return s.cloth();
		return switch (f) {
			case COLLECTORS, HOLLOW_CROWN -> Blocks.RED_CARPET;
			case FORSAKEN -> Blocks.BLACK_CARPET;
			case FREE_CAMPS, NINTH_DIVISION, ALDER_RANGERS -> Blocks.GREEN_CARPET;
			case LANTERN_GUARD -> Blocks.YELLOW_CARPET;
			case SALT_REPUBLIC -> Blocks.CYAN_CARPET;
			case VESPER_INSTITUTE -> Blocks.LIGHT_BLUE_CARPET;
			case IRONMOUTH_UNION -> Blocks.ORANGE_CARPET;
			case DROWNED_FLEET -> Blocks.BLUE_CARPET;
			case PALE_ROAD, HEARTHLESS -> Blocks.BROWN_CARPET;
			case BLACK_ORCHARD -> Blocks.LIME_CARPET;
			case GLASS_EYE -> Blocks.GRAY_CARPET;
			default -> Blocks.GREEN_CARPET;
		};
	}

	/** Under a big city's government: a locked room with the best there is. */
	private void vault(Lot l, Random r) {
		int cx = l.cx(), cz = l.cz(), b = y - 8;
		p.box(cx - 6, b - 1, cz - 6, cx + 6, b + 4, cz + 6, Blocks.POLISHED_DEEPSLATE);
		p.box(cx - 5, b, cz - 5, cx + 5, b + 3, cz + 5, Blocks.AIR);
		for (int i = -4; i <= 4; i += 2) {
			p.box(cx + i, b, cz - 5, cx + i, b + 1, cz - 5, Blocks.IRON_BLOCK);
			p.set(cx + i, b + 3, cz, Blocks.OCHRE_FROGLIGHT);
		}
		p.box(cx - 5, b, cz - 2, cx + 5, b + 3, cz - 2, Blocks.IRON_BARS);
		p.set(cx, b, cz - 2, Blocks.AIR);
		p.set(cx, b + 1, cz - 2, Blocks.AIR);
		p.chest(cx - 3, b, cz - 4, Direction.SOUTH, Loot.town(Loot.Kind.VAULT, r), r);
		p.chest(cx + 3, b, cz - 4, Direction.SOUTH, Loot.town(Loot.Kind.VAULT, r), r);
		// down from behind the desk
		for (int k = b; k < y; k++) {
			p.set(l.x0() + 1, k, l.z0(), Blocks.POLISHED_DEEPSLATE);
			p.ladder(l.x0() + 1, k, l.z0() + 1, Direction.SOUTH);
		}
		p.set(l.x0() + 1, y - 1, l.z0() + 1, Blocks.SPRUCE_TRAPDOOR);
	}

	private void tunnelMouth(Lot l) {
		int x = l.cx(), z = l.cz();
		p.box(x - 2, y - 1, z - 2, x + 2, y - 1, z + 2, Blocks.POLISHED_DEEPSLATE);
		p.box(x - 1, y - 1, z - 1, x + 1, y - 1, z + 1, Blocks.IRON_BARS);
		p.set(x, y - 1, z, com.doctornowhere.block.ModBlocks.TUNNEL_HATCH);
	}

	// ---------------------------------------------------------------- open lots

	private void plaza(Lot l, Random r) {
		int x = l.cx(), z = l.cz();
		for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) if (i * i + j * j <= 18) p.set(x + i, y - 1, z + j, (i + j) % 2 == 0 ? s.trim() : s.path());
		// the well
		for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
			boolean mid = i == 0 && j == 0;
			for (int k = -4; k < 0; k++) p.set(x + i, y + k, z + j, mid && k > -4 ? Blocks.WATER : s.wall2());
			if (!mid) p.set(x + i, y, z + j, s.wall2());
		}
		for (int i : new int[]{-1, 1}) for (int k = 1; k <= 2; k++) p.set(x + i, y + k, z, s.fence());
		for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) p.slab(x + i, y + 3, z + j, s.slab(), false);
		// the notice board
		for (int i = 3; i <= 5; i++) for (int k = 1; k <= 2; k++) p.set(x + i, y + k, z - 4, s.wall2());
		p.set(x + 3, y, z - 4, s.fence());
		p.set(x + 5, y, z - 4, s.fence());
		p.set(x + 4, y, z - 4, com.doctornowhere.block.ModBlocks.TOWN_BOARD);
		for (int[] b : new int[][]{{-5, 0, 0}, {0, 5, 1}, {0, -5, 2}}) p.stairs(x + b[0], y, z + b[1], s.stairs(), b[2] == 0 ? Direction.WEST : b[2] == 1 ? Direction.SOUTH : Direction.NORTH);
	}

	private void market(Lot l, Random r) {
		for (int i = 0; i < 4; i++) {
			int x = l.cx() + (i % 2 == 0 ? -4 : 2), z = l.cz() + (i < 2 ? -4 : 2);
			Block c = i % 2 == 0 ? s.cloth() : Blocks.WHITE_WOOL;
			for (int a = 0; a <= 3; a += 3) for (int b = 0; b <= 2; b += 2) for (int k = 0; k < 3; k++) p.set(x + a, y + k, z + b, s.fence());
			for (int a = 0; a <= 3; a++) for (int b = 0; b <= 2; b++) p.set(x + a, y + 3, z + b, (a + b) % 2 == 0 ? c : Blocks.WHITE_WOOL);
			for (int a = 1; a <= 2; a++) p.set(x + a, y, z, new Block[]{Blocks.BARREL, Blocks.HAY_BLOCK, Blocks.MELON, Blocks.PUMPKIN, Blocks.COAL_BLOCK, Blocks.DECORATED_POT}[r.nextInt(6)]);
			p.light(x + 1, y + 2, z + 1, Blocks.LANTERN, true);
		}
	}

	/** Where the vehicles stand. */
	private void yard(Lot l, Random r) {
		for (int x = l.x0(); x <= l.x1(); x++) for (int z = l.z0(); z <= l.z1(); z++) {
			p.set(x, y - 1, z, (x + z) % 7 == 0 ? Blocks.YELLOW_CONCRETE : Blocks.GRAY_CONCRETE);
			boolean edge = x == l.x0() || x == l.x1() || z == l.z0() || z == l.z1();
			if (edge && !(Math.abs(x - l.cx()) <= 3 || Math.abs(z - l.cz()) <= 3)) {
				p.set(x, y, z, s.fence());
				p.set(x, y + 1, z, Blocks.IRON_BARS);
			}
		}
		for (int i = 0; i < 6; i++) p.set(l.x0() + 1 + r.nextInt(3), y + (i > 3 ? 1 : 0), l.z0() + 1 + r.nextInt(3), Blocks.BARREL);
		p.chest(l.x1() - 1, y, l.z1() - 1, Direction.WEST, Loot.town(Loot.Kind.WORKSHOP, r), r);
	}

	private void garden(Lot l, Random r) {
		for (int x = l.x0(); x <= l.x1(); x++) for (int z = l.z0(); z <= l.z1(); z++) {
			boolean edge = x == l.x0() || x == l.x1() || z == l.z0() || z == l.z1();
			if (edge) {
				if (x != l.cx() && z != l.cz()) p.set(x, y, z, s.fence());
				continue;
			}
			if ((x - l.x0()) % 5 == 3) {
				p.water(x, y - 1, z);
				continue;
			}
			p.set(x, y - 1, z, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
			int age = 3 + r.nextInt(5);
			p.set(x, y, z, (z - l.z0()) % 6 < 3 ? Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, age) : Blocks.POTATOES.getDefaultState().with(CropBlock.AGE, age));
		}
	}

	private void graves(Lot l, Random r) {
		for (int x = l.x0() + 1; x < l.x1(); x += 3) for (int z = l.z0() + 1; z < l.z1() - 1; z += 4) {
			int k = r.nextInt(5);
			p.set(x, y - 1, z, Blocks.COARSE_DIRT);
			p.set(x, y - 1, z + 1, k == 0 ? Blocks.AIR : Blocks.COARSE_DIRT);
			if (k == 0) p.set(x, y - 2, z + 1, Blocks.AIR); // this one is empty
			p.set(x, y, z, k == 1 ? Blocks.MOSSY_COBBLESTONE_WALL : Blocks.STONE_BRICK_WALL);
			if (k == 2) p.set(x, y, z + 1, Blocks.CANDLE.getDefaultState().with(Properties.LIT, true));
			if (k == 3) p.set(x, y, z + 1, Blocks.WITHER_ROSE);
		}
	}

	private void tower(Lot l, Random r) {
		int x = l.cx(), z = l.cz(), t = site.size() == Size.VILLAGE ? 9 : 13;
		for (int k = 0; k < t; k++) {
			for (int i : new int[]{-2, 2}) for (int j : new int[]{-2, 2}) p.set(x + i, y + k, z + j, s.trim());
			if (k % 4 == 3) for (int i = -1; i <= 1; i++) {
				p.set(x + i, y + k, z - 2, s.fence());
				p.set(x + i, y + k, z + 2, s.fence());
				p.set(x - 2, y + k, z + i, s.fence());
				p.set(x + 2, y + k, z + i, s.fence());
			}
			p.set(x, y + k, z + 1, s.wall());
			p.ladder(x, y + k, z, Direction.NORTH);
		}
		for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
			if (i != 0 || j != 0) p.set(x + i, y + t, z + j, s.floor());
			else p.ladder(x, y + t, z, Direction.NORTH);
			boolean edge = Math.abs(i) == 3 || Math.abs(j) == 3;
			if (edge) p.set(x + i, y + t + 1, z + j, s.fence());
			p.set(x + i, y + t + 4, z + j, s.cloth());
			if (Math.abs(i) == 3 && Math.abs(j) == 3) for (int k = 2; k <= 3; k++) p.set(x + i, y + t + k, z + j, s.fence());
		}
		p.set(x, y + t + 1, z + 1, Blocks.AIR);
		p.light(x + 2, y + t + 3, z + 2, Blocks.LANTERN, true);
		p.set(x - 2, y + t + 1, z - 2, Blocks.BELL);
		if (site.size() != Size.VILLAGE) p.set(x + 2, y + t + 1, z - 2, com.doctornowhere.block.ModBlocks.GUN_NEST);
	}
}
