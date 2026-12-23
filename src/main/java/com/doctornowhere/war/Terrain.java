package com.doctornowhere.war;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.network.Net;
import com.doctornowhere.war.WarMap.Site;
import com.google.gson.JsonObject;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.zip.Deflater;

/**
 * The lie of the land, for the map: how high it is every ten blocks and what grows on it. Read from the world generator on a
 * quiet thread of its own, only for land somebody has seen, so the chunks themselves are never touched.
 */
public final class Terrain {
	/** The war is SIDE by SIDE tiles of TILE blocks; each holds N by N kinds of ground and half as many heights each way, because heights take long to work out. */
	public static final int TILE = 640, SIDE = WarMap.HALF * 2 / TILE, N = 64, STEP = TILE / N;
	/** One square of ground walked over, for remembering where somebody has been. */
	public static final int WALK = 128, WALKS = WarMap.HALF * 2 / WALK;
	public static final int SEEN = 620, HEARD = 270;
	private final ServerWorld world;
	private final AtomicReferenceArray<String> tiles = new AtomicReferenceArray<>(SIDE * SIDE);
	private final Set<Integer> asked = ConcurrentHashMap.newKeySet();
	private final Map<UUID, BitSet> sent = new HashMap<>();
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "The Watcher, drawing the map");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});
	private volatile boolean closed;
	private volatile long spent, made;

	private final Path file;

	Terrain(ServerWorld world, Path file) {
		this.world = world;
		this.file = file;
		if (Files.exists(file)) try (var lines = Files.lines(file)) { // what was drawn last time
			lines.forEach(l -> {
				int c = l.indexOf(' ');
				if (c < 1 || !l.endsWith("!")) return; // half a line, from a crash
				int t = Integer.parseInt(l.substring(0, c));
				if (t < 0 || t >= SIDE * SIDE) return;
				tiles.set(t, l.substring(c + 1, l.length() - 1));
				asked.add(t);
			});
		} catch (IOException | RuntimeException e) {
			DoctorNowhereMod.LOGGER.warn("The old map could not be read and is being drawn again", e);
		}
	}

	void close() {
		closed = true;
		worker.shutdownNow();
	}

	public void forget(UUID p) {
		sent.remove(p);
	}

	/** Once a second for each player: remember the ground under them, have what they know drawn, and hand over what is done. */
	void second(ServerPlayerEntity p, WarSave.Person w, WarMap map) {
		if (w.walked == null || w.walked.length != WALKS * WALKS / 64) w.walked = new long[WALKS * WALKS / 64];
		int cx = Math.floorDiv((int) p.getX() + WarMap.HALF, WALK), cz = Math.floorDiv((int) p.getZ() + WarMap.HALF, WALK);
		for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
			int x = cx + i, z = cz + j;
			if (x >= 0 && z >= 0 && x < WALKS && z < WALKS) w.walked[(z * WALKS + x) >> 6] |= 1L << (z * WALKS + x & 63);
		}
		BitSet have = sent.computeIfAbsent(p.getUuid(), k -> new BitSet());
		if (p.age % 100 >= 20 && have.cardinality() > 0 && p.age > 400) return;
		int n = 0;
		List<Integer> next = new ArrayList<>();
		for (int t = 0; t < SIDE * SIDE; t++) {
			if (have.get(t) || !known(w, map, t)) continue;
			String d = tiles.get(t);
			if (d == null) {
				if (asked.add(t)) next.add(t);
				continue;
			}
			if (n++ >= 12) break;
			have.set(t);
			JsonObject o = new JsonObject();
			o.addProperty("t", t);
			o.addProperty("d", d);
			Net.data(p, "land", o.toString());
		}
		next.sort(java.util.Comparator.comparingDouble(t -> Math.hypot(t % SIDE * TILE - WarMap.HALF + TILE / 2.0 - p.getX(), t / SIDE * TILE - WarMap.HALF + TILE / 2.0 - p.getZ())));
		for (int t : next) worker.execute(() -> draw(t)); // what is close comes first
	}

	private static boolean known(WarSave.Person w, WarMap map, int t) {
		double x0 = t % SIDE * TILE - WarMap.HALF, z0 = t / SIDE * TILE - WarMap.HALF;
		int a = TILE / WALK, wx = t % SIDE * a, wz = t / SIDE * a;
		for (int i = 0; i < a; i++) for (int j = 0; j < a; j++) if ((w.walked[((wz + j) * WALKS + wx + i) >> 6] >> ((wz + j) * WALKS + wx + i & 63) & 1) != 0) return true;
		for (int k = 0; k < 2; k++) for (int id : k == 0 ? w.seen : w.heard) {
			Site s = map.byId(id);
			if (s == null) continue;
			double dx = Math.max(0, Math.max(x0 - s.x(), s.x() - x0 - TILE)), dz = Math.max(0, Math.max(z0 - s.z(), s.z() - z0 - TILE)), r = k == 0 ? SEEN : HEARD;
			if (dx * dx + dz * dz < r * r) return true;
		}
		return false;
	}

	private void draw(int t) {
		if (closed) return;
		try {
			long start = System.nanoTime();
			var cm = world.getChunkManager();
			var gen = cm.getChunkGenerator();
			var noise = cm.getNoiseConfig();
			var sampler = noise.getMultiNoiseSampler();
			int x0 = t % SIDE * TILE - WarMap.HALF, z0 = t / SIDE * TILE - WarMap.HALF;
			int half = N / 2, wide = STEP * 2;
			byte[] out = new byte[N * N + half * half];
			int[] high = new int[half * half];
			int low = gen.getSeaLevel() - 33;
			for (int j = 0; j < half; j++) for (int i = 0; i < half; i++) {
				if (closed) return;
				int h = gen.getHeight(x0 + i * wide + STEP, z0 + j * wide + STEP, Heightmap.Type.OCEAN_FLOOR_WG, world, noise);
				high[j * half + i] = h;
				out[j * half + i] = (byte) (Math.max(0, Math.min(255, h - low)) - (i == 0 ? 0 : Math.max(0, Math.min(255, high[j * half + i - 1] - low)))); // steps pack better than heights
			}
			for (int j = 0; j < N; j++) for (int i = 0; i < N; i++) {
				int h = Math.max(low + 33, high[j / 2 * half + i / 2]);
				out[half * half + j * N + i] = kind(gen.getBiomeSource().getBiome((x0 + i * STEP + STEP / 2) >> 2, h >> 2, (z0 + j * STEP + STEP / 2) >> 2, sampler));
			}
			Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
			d.setInput(out);
			d.finish();
			ByteArrayOutputStream all = new ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			while (!d.finished()) all.write(buf, 0, d.deflate(buf));
			d.end();
			String done = Base64.getEncoder().encodeToString(all.toByteArray());
			tiles.set(t, done);
			Files.writeString(file, t + " " + done + "!\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			spent += System.nanoTime() - start;
			made++;
			Thread.sleep(15); // never in anybody's way
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (IOException e) {
			DoctorNowhereMod.LOGGER.warn("The map could not be kept for next time", e);
		} catch (RuntimeException e) {
			if (!closed) DoctorNowhereMod.LOGGER.warn("Part of the map could not be drawn", e);
		}
	}

	/** For the tests: how many pieces are done and how long one takes, in milliseconds. */
	public double[] progress() {
		return new double[]{made, made == 0 ? 0 : spent / 1e6 / made};
	}

	/** What the ground looks like from above. The order is known to the map on the other side. */
	private static byte kind(RegistryEntry<Biome> b) {
		String n = b.getKey().map(k -> k.getValue().getPath()).orElse("");
		boolean cold = n.contains("snow") || n.contains("tundra") || n.contains("glaci") || n.contains("frozen") || n.contains("ice") || n.contains("cold") && n.contains("taiga");
		if (n.contains("ocean") || n.contains("river") || n.contains("lake")) return (byte) (cold ? 19 : 18);
		if (n.contains("beach") || n.contains("shore")) return (byte) (n.contains("stony") ? 12 : cold ? 6 : 17);
		if (n.contains("peaks") || n.contains("slopes")) return (byte) (n.contains("stony") ? 12 : 13);
		if (n.contains("grove") && !n.contains("mangrove")) return (byte) (n.contains("cherry") ? 16 : 5);
		if (n.contains("taiga") || n.contains("pine") || n.contains("spruce") || n.contains("redwood") || n.contains("conifer")) return (byte) (cold ? 5 : 4);
		if (cold) return 6;
		if (n.contains("dark_forest")) return 2;
		if (n.contains("pale")) return 20;
		if (n.contains("birch") || n.contains("flower")) return 3;
		if (n.contains("jungle") || n.contains("rainforest") || n.contains("tropic")) return 7;
		if (n.contains("swamp") || n.contains("marsh") || n.contains("bog") || n.contains("wetland") || n.contains("bayou")) return 8;
		if (n.contains("desert") || n.contains("dune")) return 9;
		if (n.contains("savanna") || n.contains("steppe") || n.contains("shrubland")) return 10;
		if (n.contains("badlands") || n.contains("canyon") || n.contains("mesa")) return 11;
		if (n.contains("windswept") || n.contains("stony") || n.contains("cliff") || n.contains("volcan") || n.contains("rock")) return 12;
		if (n.contains("meadow")) return 14;
		if (n.contains("mushroom")) return 15;
		if (n.contains("cherry")) return 16;
		if (n.contains("forest") || n.contains("wood")) return 1;
		return 0;
	}
}
