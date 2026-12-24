package com.doctornowhere.campaign;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Paint;
import com.doctornowhere.war.TownBuilder;
import com.doctornowhere.war.TownPlan;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.ScaffoldingBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.AbstractDecorationEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Turns what a town has built in the records into walls and roofs, block by block while somebody is near. It only ever
 * builds on wild ground: one block that somebody could have put there, or one that a player has touched, and that square
 * is left alone for good.
 */
public final class Growth {
	private static final int P = TownPlan.PITCH, HALF = TownPlan.HALF_LOT;

	/** One building going up. */
	private static final class Site {
		final WarMap.Site town;
		final Plot plot;
		final Paint paint;
		final List<Map.Entry<BlockPos, BlockState>> steps;
		int next;
		SoldierEntity[] hands = new SoldierEntity[0];

		Site(WarMap.Site town, Plot plot, Paint paint) {
			this.town = town;
			this.plot = plot;
			this.paint = paint;
			steps = paint.steps();
		}
	}

	private final Campaign c;
	private final ServerWorld w;
	private final Map<Integer, Site> going = new HashMap<>();
	/** Towns that found nowhere to put anything, until this tick. */
	private final Map<Integer, Long> full = new HashMap<>();
	/** Stretches of street that somebody still has to lay. */
	private final java.util.ArrayDeque<BlockPos> paving = new java.util.ArrayDeque<>();

	Growth(Campaign c) {
		this.c = c;
		w = c.world;
	}

	public static void register() {
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (player instanceof ServerPlayerEntity p && p.getStackInHand(hand).getItem() instanceof BlockItem) touched(p, hit.getBlockPos().offset(hit.getSide()));
			return ActionResult.PASS;
		});
		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
			if (player instanceof ServerPlayerEntity p) touched(p, pos);
		});
	}

	private static int key(int i, int j) {
		return (i + 32) * 64 + j + 32;
	}

	/** A player has changed something here. From now on it is theirs. */
	private static void touched(ServerPlayerEntity p, BlockPos at) {
		Campaign c = Campaign.get();
		if (c == null || p.getEntityWorld() != c.world) return;
		WarMap.Site s = c.war.map.near(at.getX(), at.getZ(), 90);
		if (s == null) return;
		int i = Math.floorDiv(at.getX() - s.x() + P / 2, P), j = Math.floorDiv(at.getZ() - s.z() + P / 2, P);
		City k = c.city(s.id());
		if (k == null || Math.hypot(i * P, j * P) < s.size().radius - 8 || !k.touched.add(key(i, j))) return;
		for (Plot q : k.plots) if (q.i == i && q.j == j && q.state == Plot.BUILDING) { // they put their tools down
			q.state = Plot.LEFT;
			Site b = c.growth.going.get(s.id());
			if (b != null && b.plot == q) {
				b.paint.settle();
				c.growth.done(b);
				c.growth.going.remove(s.id());
			}
		}
	}

	int most(WarMap.Site s) {
		return (int) Math.round(switch (s.size()) {
			case VILLAGE -> 8;
			case CITY -> 20;
			case BIG -> 30;
		} * c.settings().buildingDensity);
	}

	/** The town has finished something in the records. */
	void owe(City k, City.District d) {
		if (k.owed.size() >= 40) k.owed.remove(0);
		k.owed.add(d.ordinal());
	}

	// ---------------------------------------------------------------- once a second, and every tick

	void second() {
		if (!c.settings().cityBuildings || !DnConfig.get().structures.towns) return;
		List<WarMap.Site> near = new ArrayList<>();
		for (ServerPlayerEntity p : w.getPlayers()) {
			WarMap.Site s = c.war.map.near(p.getX(), p.getZ(), 120);
			if (s != null && !near.contains(s)) near.add(s);
		}
		for (Site b : List.copyOf(going.values())) if (!near.contains(b.town) || c.war.battles.containsKey(b.town.id())) { // it goes on when somebody comes back
			b.paint.settle();
			done(b);
			going.remove(b.town.id());
		}
		for (WarMap.Site s : near) if (paving.isEmpty() && !c.war.battles.containsKey(s.id())) for (Plot q : c.city(s.id()).plots) if (q.state == Plot.STANDING && !q.paved && loaded(s, q)) { // from before there were streets
			street(s, q, false);
			break;
		}
		for (WarMap.Site s : near) if (!going.containsKey(s.id()) && !c.war.battles.containsKey(s.id()) && !c.war.town(s).overrun && !c.besieged(s.id())) start(s);
	}

	private void start(WarMap.Site s) {
		City k = c.city(s.id());
		for (Plot q : k.plots) if (q.state == Plot.BUILDING && loaded(s, q)) { // somebody was called away from this one
			begin(s, q);
			return;
		}
		if (k.owed.isEmpty() || k.plots.size() >= most(s) || full.getOrDefault(s.id(), 0L) > w.getTime()) return;
		Plot q = place(s, k, City.District.values()[Math.floorMod(k.owed.get(0), City.District.values().length)]);
		if (q == null) return;
		k.owed.remove(0);
		k.plots.add(q);
		begin(s, q);
		if (k.owed.size() >= 2 && alone(s, q)) finish(s); // that one was built while nobody was here
	}

	/** The rest of the building at once. */
	private void finish(WarMap.Site s) {
		Site b = going.remove(s.id());
		if (b == null) return;
		while (b.next < b.steps.size()) put(b, b.steps.get(b.next++), true);
		stand(b);
	}

	private boolean alone(WarMap.Site s, Plot q) {
		for (ServerPlayerEntity p : w.getPlayers()) if (Math.hypot(p.getX() - s.x() - q.i * P, p.getZ() - s.z() - q.j * P) < 56) return false;
		return true;
	}

	void tick(long ticks) {
		if (ticks % 6 == 0 && !paving.isEmpty()) lay(paving.poll(), false);
		if (going.isEmpty() || ticks % 4 != 0) return;
		for (Site b : List.copyOf(going.values())) {
			int n = Math.max(1, (int) Math.ceil(b.steps.size() * c.settings().buildingSpeed / 900));
			for (int i = 0; i < n && b.next < b.steps.size(); i++) put(b, b.steps.get(b.next++), i > 0);
			if (b.next >= b.steps.size()) {
				going.remove(b.town.id());
				stand(b);
			}
		}
	}

	// ---------------------------------------------------------------- where

	private boolean loaded(WarMap.Site s, Plot q) {
		int x = s.x() + q.i * P, z = s.z() + q.j * P;
		for (int a = -9; a <= 10; a += 19) for (int b = -9; b <= 10; b += 19) if (!w.isChunkLoaded(x + a >> 4, z + b >> 4)) return false;
		return true;
	}

	/** The nearest square of wild, dry and level ground on the side of town nobody attacks from. */
	private Plot place(WarMap.Site s, City k, City.District d) {
		Random r = new Random(WarMap.mix(s.seed(), k.plots.size(), 77));
		double tx = 0, tz = 0;
		Faction own = c.war.owner(s);
		for (WarMap.Site n : c.war.map.neighbors(s)) if (!Campaign.peace(own, c.war.owner(n))) {
			double f = Math.max(1, n.distance(s.x(), s.z()));
			tx += (n.x() - s.x()) / f;
			tz += (n.z() - s.z()) / f;
		}
		int in = s.size().radius + 13, out = s.size().radius + 58, side = out / P + 1;
		List<int[]> cells = new ArrayList<>();
		boolean waiting = false;
		for (int i = -side; i <= side; i++) for (int j = -side; j <= side; j++) {
			double f = Math.hypot(i * P, j * P);
			if (f < in || f > out || k.touched.contains(key(i, j))) continue;
			int a = i, b = j;
			if (k.plots.stream().anyMatch(q -> q.i == a && q.j == b)) continue;
			double toward = (i * tx + j * tz) / Math.max(0.01, Math.hypot(i, j) * Math.max(0.01, Math.hypot(tx, tz)));
			double next = 99; // a street, and not a house here and a house there
			for (Plot q : k.plots) next = Math.min(next, Math.hypot(q.i - i, q.j - j));
			cells.add(new int[]{i, j, (int) (f * 2 + toward * 70 + (k.plots.isEmpty() ? 0 : Math.min(6, next) * 14) + r.nextInt(12))});
		}
		java.util.Arrays.fill(why, 0);
		cells.sort(Comparator.comparingInt(a -> a[2]));
		int looked = 0;
		for (int[] a : cells) {
			Plot q = new Plot();
			q.i = a[0];
			q.j = a[1];
			if (!loaded(s, q)) {
				waiting = true;
				why[0]++;
				continue;
			}
			if (looked++ > 70) break;
			if (!wild(s, q)) continue;
			q.side = own.ordinal();
			q.seed = r.nextLong();
			boolean village = s.size() == WarMap.Size.VILLAGE;
			TownPlan.Kind kind = switch (d) {
				case HOMES -> village || r.nextInt(3) > 0 ? TownPlan.Kind.HOUSE : TownPlan.Kind.TALL;
				case MARKET -> TownPlan.Kind.MARKET;
				case WORKSHOPS -> TownPlan.Kind.WORKSHOP;
				case FARMS -> TownPlan.Kind.GARDEN;
				case BARRACKS -> TownPlan.Kind.BARRACKS;
				case OFFICES -> TownPlan.Kind.CLINIC;
				case SUBURBS -> TownPlan.Kind.HOUSE;
			};
			q.kind = kind.ordinal();
			q.floors = kind == TownPlan.Kind.TALL ? 3 : kind == TownPlan.Kind.BARRACKS || kind == TownPlan.Kind.HOUSE && !village && r.nextBoolean() ? 2 : 1;
			return q;
		}
		full.put(s.id(), w.getTime() + (waiting ? 200 : 20 * 60 * 10));
		return null;
	}

	/** Bare squares close to the walls that could be sold, nearest first. */
	public List<int[]> land(WarMap.Site s, int look) {
		City k = c.city(s.id());
		List<int[]> cells = new ArrayList<>(), out = new ArrayList<>();
		if (k == null) return out;
		int in = s.size().radius + 13, far = s.size().radius + 58, side = far / P + 1;
		for (int i = -side; i <= side; i++) for (int j = -side; j <= side; j++) {
			double f = Math.hypot(i * P, j * P);
			int a = i, b = j;
			if (f >= in && f <= far && !k.touched.contains(key(i, j)) && k.plots.stream().noneMatch(q -> q.i == a && q.j == b)) cells.add(new int[]{i, j, (int) (f * 4) + Math.floorMod(WarMap.mix(s.seed(), i, j), 40)});
		}
		cells.sort(Comparator.comparingInt(a -> a[2]));
		int looked = 0;
		for (int[] a : cells) {
			Plot q = new Plot();
			q.i = a[0];
			q.j = a[1];
			if (!loaded(s, q)) continue;
			if (looked++ > look || out.size() >= 5) break;
			if (wild(s, q)) out.add(a);
		}
		return out;
	}

	/** The town never builds here again. */
	public void theirs(WarMap.Site s, int i, int j) {
		City k = c.city(s.id());
		if (k != null) k.touched.add(key(i, j));
	}

	/** Why the last search found nothing, for the log. */
	public final int[] why = new int[4];

	/** Nothing but land here. Sets the level it can be built on. */
	private boolean wild(WarMap.Site s, Plot q) {
		int cx = s.x() + q.i * P, cz = s.z() + q.j * P;
		for (var d : HorrorDirector.get().everybody()) for (var h : d.homes) if (h.dimension.equals(w.getRegistryKey().getValue().toString()) && Math.hypot(h.x - cx, h.z - cz) < 34) return false;
		int[] all = new int[289];
		int n = 0, lo = 999, hi = -999;
		BlockPos.Mutable m = new BlockPos.Mutable();
		for (int x = cx - 8; x <= cx + 8; x++) for (int z = cz - 8; z <= cz + 8; z++) {
			int y = w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z), top = y;
			for (; y > top - 34; y--) { // down through trees and flowers
				BlockState b = w.getBlockState(m.set(x, y - 1, z));
				if (!b.getFluidState().isEmpty() || b.hasBlockEntity() || !natural(b)) {
					why[b.getFluidState().isEmpty() ? 2 : 1]++;
					return false;
				}
				if (b.isOpaqueFullCube() && !b.isIn(BlockTags.LOGS) && !b.isIn(BlockTags.LEAVES)) break;
			}
			all[n++] = y;
			lo = Math.min(lo, y);
			hi = Math.max(hi, y);
			for (int k = 2; k < 5; k++) if (!natural(w.getBlockState(m.set(x, y - k, z)))) return false; // a cellar somebody has dug
		}
		if (hi - lo > 6) {
			why[3]++;
			return false;
		}
		java.util.Arrays.sort(all);
		q.y = all[144];
		Box box = new Box(cx - 9, lo - 6, cz - 9, cx + 10, hi + 16, cz + 10);
		for (Entity e : w.getOtherEntities(null, box)) if (e instanceof ServerPlayerEntity || e instanceof AbstractDecorationEntity || e instanceof ArmorStandEntity || e instanceof TameableEntity t && t.isTamed() || e instanceof com.doctornowhere.entity.VehicleEntity) return false;
		return true;
	}

	/** What the land grows and is made of. Anything else was put there by somebody. */
	public static boolean natural(BlockState b) {
		if (b.isAir()) return true;
		if (b.isIn(BlockTags.LEAVES)) return !b.contains(LeavesBlock.PERSISTENT) || !b.get(LeavesBlock.PERSISTENT);
		return b.isIn(BlockTags.DIRT) || b.isIn(BlockTags.BASE_STONE_OVERWORLD) || b.isIn(BlockTags.SAND) || b.isIn(BlockTags.LOGS) || b.isIn(BlockTags.FLOWERS) || b.isIn(BlockTags.SAPLINGS) || b.isIn(BlockTags.TERRACOTTA) || b.isIn(BlockTags.SNOW)
				|| b.isIn(BlockTags.COAL_ORES) || b.isIn(BlockTags.IRON_ORES) || b.isIn(BlockTags.COPPER_ORES) || b.isIn(BlockTags.GOLD_ORES) || b.isOf(Blocks.GRAVEL) || b.isOf(Blocks.CLAY) || b.isOf(Blocks.SANDSTONE) || b.isOf(Blocks.RED_SANDSTONE) || b.isOf(Blocks.CALCITE)
				|| b.isOf(Blocks.SHORT_GRASS) || b.isOf(Blocks.TALL_GRASS) || b.isOf(Blocks.FERN) || b.isOf(Blocks.LARGE_FERN) || b.isOf(Blocks.DEAD_BUSH) || b.isOf(Blocks.BUSH) || b.isOf(Blocks.FIREFLY_BUSH) || b.isOf(Blocks.LEAF_LITTER) || b.isOf(Blocks.SHORT_DRY_GRASS) || b.isOf(Blocks.TALL_DRY_GRASS)
				|| b.isOf(Blocks.CACTUS) || b.isOf(Blocks.VINE) || b.isOf(Blocks.BROWN_MUSHROOM) || b.isOf(Blocks.RED_MUSHROOM) || b.isOf(Blocks.SWEET_BERRY_BUSH) || b.isOf(Blocks.PINK_PETALS) || b.isOf(Blocks.WILDFLOWERS) || b.isOf(Blocks.MOSS_CARPET) || b.isOf(Blocks.PUMPKIN) || b.isOf(Blocks.MELON) || b.isOf(Blocks.BEE_NEST);
	}

	// ---------------------------------------------------------------- building

	private static TownPlan.Lot lot(WarMap.Site s, Plot q) {
		int cx = s.x() + q.i * P, cz = s.z() + q.j * P;
		Random r = new Random(q.seed);
		boolean full = !q.kind().building() || q.kind() == TownPlan.Kind.TALL || q.kind() == TownPlan.Kind.BARRACKS;
		int a = full ? 0 : r.nextInt(3), b = full ? 0 : r.nextInt(3), d = full ? 0 : r.nextInt(3), e = full ? 0 : r.nextInt(3);
		Direction face = Math.abs(q.i) > Math.abs(q.j) ? q.i > 0 ? Direction.WEST : Direction.EAST : q.j > 0 ? Direction.NORTH : Direction.SOUTH;
		return new TownPlan.Lot(-1, cx, cz, cx - HALF + a, cz - HALF + b, cx + HALF - d, cz + HALF - e, q.kind(), face, q.floors, q.seed);
	}

	private Paint paint(WarMap.Site s, Plot q, boolean mend) {
		int cx = s.x() + q.i * P, cz = s.z() + q.j * P;
		Paint p = new Paint(w, cx - 8, cz - 8, cx + 9, cz + 9, true);
		if (!mend) p.remember();
		TownBuilder.plot(p, s, Faction.at(q.side), q.y, lot(s, q));
		return p;
	}

	private void begin(WarMap.Site s, Plot q) {
		Paint p = paint(s, q, false);
		Site b = new Site(s, q, p);
		going.put(s.id(), b);
		int cx = s.x() + q.i * P, cz = s.z() + q.j * P;
		for (int a : new int[]{-HALF - 1, HALF + 1}) for (int d : new int[]{-HALF - 1, HALF + 1}) for (int k = 0; k < q.floors * 4 && q.kind().building(); k++) {
			BlockPos at = new BlockPos(cx + a, q.y + k, cz + d);
			if (w.getBlockState(at).isReplaceable() && w.getBlockState(at).getFluidState().isEmpty()) w.setBlockState(at, Blocks.SCAFFOLDING.getDefaultState().with(ScaffoldingBlock.DISTANCE, 0), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
		}
		b.hands = c.war.hands(s, new net.minecraft.util.math.Vec3d(cx + 0.5, q.y, cz + HALF + 2.5), 2);
	}

	private void put(Site b, Map.Entry<BlockPos, BlockState> e, boolean quiet) {
		BlockPos at = e.getKey();
		BlockState is = w.getBlockState(at), want = e.getValue();
		if (is == want) return;
		w.setBlockState(at, want, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
		if (quiet) return;
		BlockState heard = want.isAir() ? is : want;
		w.playSound(null, at, want.isAir() ? heard.getSoundGroup().getBreakSound() : heard.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 0.7F, 0.8F + w.getRandom().nextFloat() * 0.2F);
		if (w.getRandom().nextInt(3) == 0) w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, heard), at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, 5, 0.3, 0.2, 0.3, 0.02);
		for (SoldierEntity s : b.hands) if (s.isAlive()) {
			s.getLookControl().lookAt(at.toCenterPos());
			if (w.getRandom().nextInt(2) == 0) s.swingHand(Hand.MAIN_HAND);
			if (w.getRandom().nextInt(40) == 0) s.post = new net.minecraft.util.math.Vec3d(b.town.x() + b.plot.i * P + (w.getRandom().nextBoolean() ? -8 : 9) + 0.5, b.plot.y, b.town.z() + b.plot.j * P + w.getRandom().nextInt(13) - 5.5);
		}
	}

	private void stand(Site b) {
		b.plot.state = Plot.STANDING;
		street(b.town, b.plot, false);
		b.paint.settle();
		done(b);
		City k = c.city(b.town.id());
		c.record("building", b.town.name() + " has a new " + word(b.plot.kind()) + ".");
		if (k.plots.size() == 1 || k.plots.size() % 5 == 0) for (ServerPlayerEntity p : w.getPlayers()) if (b.town.distance(p.getX(), p.getZ()) < b.town.size().radius + 90) p.sendMessage(net.minecraft.text.Text.literal(b.town.name() + " is growing: a new " + word(b.plot.kind()) + ", and " + (int) k.people + " people now.").formatted(net.minecraft.util.Formatting.GRAY), false);
	}

	static String word(TownPlan.Kind k) {
		return switch (k) {
			case TALL -> "block of flats";
			case GARDEN -> "field";
			case CLINIC -> "clinic";
			default -> k.name().toLowerCase(java.util.Locale.ROOT);
		};
	}

	/** Scaffolding down, and everybody back to what they were doing. */
	private void done(Site b) {
		int cx = b.town.x() + b.plot.i * P, cz = b.town.z() + b.plot.j * P;
		for (int a : new int[]{-HALF - 1, HALF + 1}) for (int d : new int[]{-HALF - 1, HALF + 1}) for (int k = 19; k >= 0; k--) {
			BlockPos at = new BlockPos(cx + a, b.plot.y + k, cz + d);
			if (w.isChunkLoaded(at.getX() >> 4, at.getZ() >> 4) && w.getBlockState(at).isOf(Blocks.SCAFFOLDING)) w.setBlockState(at, Blocks.AIR.getDefaultState());
		}
		for (SoldierEntity s : b.hands) if (s.isAlive()) s.post = c.war.home(b.town);
	}

	// ---------------------------------------------------------------- streets, and who lives there

	/** From the new building to the nearest gate, along the same lines as the streets inside. */
	private void street(WarMap.Site s, Plot q, boolean now) {
		q.paved = true;
		int cx = s.x() + q.i * P + 8, cz = s.z() + q.j * P + 8, r = s.size().radius + (s.size() == WarMap.Size.VILLAGE ? -4 : 1);
		List<BlockPos> best = null;
		for (int way = 0; way < 2; way++) { // to a gate in the north or south, or to one in the east or west
			List<BlockPos> l = new ArrayList<>();
			boolean first = Math.abs(q.i) > Math.abs(q.j) == (way == 0);
			int gx = first ? s.x() + (cx < s.x() ? -r : r) : s.x() + 8, gz = first ? s.z() + 8 : s.z() + (cz < s.z() ? -r : r);
			if (first) {
				for (int z = cz; z != gz; z += Integer.signum(gz - z)) l.add(new BlockPos(cx, 0, z));
				for (int x = cx; x != gx; x += Integer.signum(gx - x)) l.add(new BlockPos(x, 0, gz));
			} else {
				for (int x = cx; x != gx; x += Integer.signum(gx - x)) l.add(new BlockPos(x, 0, cz));
				for (int z = cz; z != gz; z += Integer.signum(gz - z)) l.add(new BlockPos(gx, 0, z));
			}
			if (l.stream().anyMatch(b -> s.distance(b.getX(), b.getZ()) < r - 1)) continue; // not through the wall
			if (best == null || l.size() < best.size()) best = l;
		}
		if (best == null) return;
		for (BlockPos b : best) {
			if (now) lay(b, true);
			else if (paving.size() < 4000) paving.add(b);
		}
	}

	/** One step of it, two blocks wide. Only over what grew there. */
	private void lay(BlockPos b, boolean quiet) {
		if (!w.isChunkLoaded(b.getX() >> 4, b.getZ() >> 4) || !w.isChunkLoaded(b.getX() + 1 >> 4, b.getZ() + 1 >> 4)) return;
		WarMap.Site s = c.war.map.near(b.getX(), b.getZ(), 90);
		if (s == null) return;
		City k = c.city(s.id());
		for (int n = 0; n < 4; n++) {
			int x = b.getX() + n % 2, z = b.getZ() + n / 2, y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (k.touched.contains(key(Math.floorDiv(x - s.x() + P / 2, P), Math.floorDiv(z - s.z() + P / 2, P)))) continue;
			BlockPos on = new BlockPos(x, y - 1, z), over = on.up();
			BlockState is = w.getBlockState(on), above = w.getBlockState(over);
			long h = WarMap.mix(s.seed() + 9, x, z);
			if (!is.getFluidState().isEmpty()) { // a few planks over a stream
				if (is.isOf(Blocks.WATER)) w.setBlockState(on, Blocks.SPRUCE_PLANKS.getDefaultState());
				continue;
			}
			if (Math.floorMod(h, 8) == 0 || !natural(is) || !natural(above) || !above.isReplaceable() || is.isIn(BlockTags.LOGS)) continue;
			if (!above.isAir()) w.setBlockState(over, Blocks.AIR.getDefaultState());
			w.setBlockState(on, (is.isIn(BlockTags.SAND) || is.isIn(BlockTags.BASE_STONE_OVERWORLD) ? Blocks.GRAVEL : Blocks.DIRT_PATH).getDefaultState());
			if (is.isIn(BlockTags.SAND) && w.getBlockState(on.down()).isAir()) w.setBlockState(on, Blocks.SANDSTONE.getDefaultState());
			if (!quiet && n == 0) w.playSound(null, on, net.minecraft.sound.SoundEvents.ITEM_SHOVEL_FLATTEN, SoundCategory.BLOCKS, 0.6F, 0.9F);
		}
		if (Math.floorMod(b.getX() + b.getZ(), 13) != 0) return; // a lamp now and then
		int x = b.getX() + 3, z = b.getZ() + 3, y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
		BlockPos at = new BlockPos(x, y, z);
		if (!w.isChunkLoaded(x >> 4, z >> 4) || !w.getBlockState(at.down()).isIn(BlockTags.DIRT) || w.getBlockState(at.down()).isOf(Blocks.DIRT_PATH) || !w.getBlockState(at).isReplaceable() || !w.getBlockState(at.up()).isAir() || !w.getBlockState(at.up(2)).isAir() || s.distance(x, z) < s.size().radius + 5) return;
		if (k.touched.contains(key(Math.floorDiv(x - s.x() + P / 2, P), Math.floorDiv(z - s.z() + P / 2, P)))) return;
		w.setBlockState(at, Blocks.SPRUCE_FENCE.getDefaultState());
		w.setBlockState(at.up(), Blocks.SPRUCE_FENCE.getDefaultState());
		w.setBlockState(at.up(2), Blocks.LANTERN.getDefaultState());
	}

	/** Rooms out here that somebody could live or work in. */
	public List<net.minecraft.util.math.Vec3d> rooms(WarMap.Site s, TownPlan.Kind... kinds) {
		List<net.minecraft.util.math.Vec3d> out = new ArrayList<>();
		List<TownPlan.Kind> want = List.of(kinds);
		for (Plot q : c.city(s.id()).plots) if (q.state == Plot.STANDING && want.contains(q.kind())) out.add(new net.minecraft.util.math.Vec3d(s.x() + q.i * P + 0.5, q.y, s.z() + q.j * P - 0.5));
		return out;
	}

	/** After a battle: what is missing from the newer buildings, and nothing that anybody has touched. */
	public void mend(WarMap.Site s) {
		City k = c.city(s.id());
		int n = 0;
		for (Plot q : k.plots) if (q.state == Plot.STANDING && !k.touched.contains(key(q.i, q.j))) com.doctornowhere.war.Roads.later(30 + 6 * n++, () -> {
			if (loaded(s, q) && !c.war.battles.containsKey(s.id())) paint(s, q, true).finish();
		});
	}

	/** For admins and tests: so many of them right now. @return how many there was room for */
	public int now(WarMap.Site s, int n) {
		City k = c.city(s.id());
		full.remove(s.id());
		int built = 0;
		City.District[] turn = {City.District.HOMES, City.District.WORKSHOPS, City.District.HOMES, City.District.FARMS, City.District.BARRACKS, City.District.HOMES, City.District.MARKET, City.District.SUBURBS, City.District.OFFICES};
		for (int i = 0; i < n; i++) {
			Plot q = place(s, k, turn[(k.plots.size()) % turn.length]);
			if (q == null) break;
			k.plots.add(q);
			Site was = going.remove(s.id());
			begin(s, q);
			finish(s);
			if (was != null) going.put(s.id(), was);
			while (!paving.isEmpty()) lay(paving.poll(), true);
			built++;
		}
		full.remove(s.id());
		return built;
	}

	void stop() {
		while (!paving.isEmpty()) lay(paving.poll(), true);
		for (Site b : going.values()) {
			b.paint.settle();
			done(b);
		}
		going.clear();
	}

	/** What is being built, for /campaign city. */
	String about(WarMap.Site s) {
		City k = c.city(s.id());
		long standing = k.plots.stream().filter(q -> q.state == Plot.STANDING).count();
		Site b = going.get(s.id());
		return standing + " new buildings outside the old town" + (b == null ? "" : ", and a " + word(b.plot.kind()) + " going up (" + b.next * 100 / Math.max(1, b.steps.size()) + "%)");
	}
}
