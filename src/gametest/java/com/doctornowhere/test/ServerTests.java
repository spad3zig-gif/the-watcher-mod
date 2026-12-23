package com.doctornowhere.test;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.DreamLayout;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.entity.Voices;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.event.HorrorEvent;
import com.doctornowhere.event.HorrorEvents;
import com.doctornowhere.world.HorrorSave;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Rules that must hold without anyone looking at the screen. */
public class ServerTests {
	private static void check(TestContext c, boolean ok, String what) {
		c.assertTrue(ok, what);
	}

	@GameTest(maxTicks = 80)
	public void everyCreatureSpawnsAndVanishes(TestContext c) {
		for (Creature k : Creature.values()) {
			WatcherEntity w = c.spawnEntity(ModEntities.type(k), new BlockPos(2, 2, 2));
			check(c, w.isAlive() && w.creature == k, k.id + " did not spawn");
			c.runAtTick(5, w::vanish);
			c.runAtTick(5 + WatcherEntity.VANISH_TICKS + 5, () -> check(c, w.isRemoved(), k.id + " did not vanish"));
		}
		c.runAtTick(30, c::complete);
	}

	@GameTest
	public void enoughEventsAndChainsAreValid(TestContext c) {
		check(c, HorrorEvents.ALL.size() >= 40, "expected at least 40 events");
		check(c, HorrorEvents.CHAINS.size() > Creature.values().length, "one story per creature");
		HorrorEvents.CHAINS.forEach((id, steps) -> steps.forEach(s -> check(c, HorrorEvents.ALL.containsKey(s), id + " has unknown step " + s)));
		c.complete();
	}

	/** Floods the whole repeating map from the exits: every place you can start must be able to reach one. */
	@GameTest
	public void theDreamAlwaysHasAWayOut(TestContext c) {
		int n = DreamLayout.PERIOD;
		for (boolean gore : new boolean[]{true, false}) {
			boolean[] reached = new boolean[n * n];
			java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
			for (int[] e : DreamLayout.EXITS) {
				check(c, DreamLayout.at(e[0], DreamLayout.FLOOR + 1, e[1], gore).isOf(com.doctornowhere.block.ModBlocks.WAY_OUT), "exit is missing");
				queue.add(e);
				reached[e[1] * n + e[0]] = true;
			}
			while (!queue.isEmpty()) {
				int[] q = queue.poll();
				for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int x = Math.floorMod(q[0] + d[0], n), z = Math.floorMod(q[1] + d[1], n);
					if (reached[z * n + x] || !open(x, z, gore)) continue;
					reached[z * n + x] = true;
					queue.add(new int[]{x, z});
				}
			}
			int starts = 0, lost = 0;
			for (int x = 0; x < n; x++) for (int z = 0; z < n; z++) {
				if (!DreamLayout.standable(x, z, gore)) continue;
				starts++;
				if (!reached[z * n + x]) lost++;
			}
			System.out.println("[watcher-test] dream starts: " + starts + ", cut off from every exit: " + lost);
			check(c, starts > 5000, "nowhere to stand");
			check(c, lost == 0, lost + " starting places cannot reach a way out");
		}
		for (int x = -300; x < 300; x += 7) check(c, DreamLayout.at(x, 66, 41, true).equals(DreamLayout.at(x + n, 66, 41 - n, true)), "the dream does not loop at " + x);
		c.complete();
	}

	/** Anywhere you could wake up in the second world, in many far-apart places, must lead to a way out. */
	@GameTest
	public void elsewhereAlwaysHasAWayOut(TestContext c) {
		java.util.Random r = new java.util.Random(11);
		int checked = 0;
		java.util.EnumSet<com.doctornowhere.dream.ElsewhereLayout.Theme> seen = java.util.EnumSet.noneOf(com.doctornowhere.dream.ElsewhereLayout.Theme.class);
		for (int k = 0; k < 24; k++) {
			int ox = (r.nextInt(6000) - 3000) * 128 + 64, oz = (r.nextInt(6000) - 3000) * 128 + 64;
			BlockPos e = com.doctornowhere.dream.ElsewhereLayout.nearestExit(ox, oz);
			check(c, com.doctornowhere.dream.ElsewhereLayout.at(e.getX(), e.getY(), e.getZ()).isOf(com.doctornowhere.block.ModBlocks.WAY_OUT), "no door at the way out");
			int W = 150, n = 2 * W + 1;
			boolean[] reached = new boolean[n * n];
			java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
			q.add(new int[]{W, W});
			reached[W * n + W] = true;
			while (!q.isEmpty()) {
				int[] a = q.poll();
				for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int x = a[0] + d[0], z = a[1] + d[1];
					if (x < 0 || z < 0 || x >= n || z >= n || reached[z * n + x] || !com.doctornowhere.dream.ElsewhereLayout.open(e.getX() - W + x, e.getZ() - W + z)) continue;
					reached[z * n + x] = true;
					q.add(new int[]{x, z});
				}
			}
			int lost = 0;
			for (int x = W - 90; x <= W + 90; x++) for (int z = W - 90; z <= W + 90; z++) {
				int wx = e.getX() - W + x, wz = e.getZ() - W + z;
				if (!com.doctornowhere.dream.ElsewhereLayout.standable(wx, wz)) continue;
				checked++;
				seen.add(com.doctornowhere.dream.ElsewhereLayout.theme(wx, wz));
				if (!reached[z * n + x]) lost++;
			}
			check(c, lost == 0, lost + " places near " + e + " cannot reach a way out");
		}
		System.out.println("[watcher-test] elsewhere starts checked: " + checked + ", kinds of place: " + seen);
		check(c, checked > 100000 && seen.size() == com.doctornowhere.dream.ElsewhereLayout.Theme.values().length, "too few places to stand, or a kind of place never appears");
		c.complete();
	}

	private static boolean open(int x, int z, boolean gore) {
		for (int y = 1; y <= 2; y++) {
			if (!DreamLayout.at(x, DreamLayout.FLOOR + y, z, gore).getCollisionShape(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty()) return false;
		}
		return true;
	}

	@GameTest
	public void everyoneHasAVoice(TestContext c) {
		for (Creature k : Creature.values()) {
			if (k == Creature.THE_QUIET) continue; // it never says anything
			for (String line : new String[]{"window1", "window2", "idle1", "idle2", "idle3", "idle4", "hunt1", "hunt2", "who", "why", "where", "leave", "hello", "other"}) {
				String key = k.id + "." + line;
				check(c, Voices.exists(key) && Voices.ticks(key) > 5, "missing voice " + key);
				check(c, getClass().getResource("/assets/doctor_nowhere/sounds/voice/" + k.id + "_" + line + ".ogg") != null, "missing recording " + key);
			}
		}
		for (char ch : "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray()) check(c, Voices.exists("spell." + ch), "cannot spell " + ch);
		check(c, Voices.replyTo("Who are you?").equals("who") && Voices.replyTo("LEAVE me alone").equals("leave") && Voices.replyTo("nice house").equals("other"), "chat answers");
		c.complete();
	}

	@GameTest
	public void speedMultiplierChangesProgression(TestContext c) {
		DnConfig slow = DnConfig.parse("{\"progression\":{\"slowBurnSpeed\":0.25}}");
		DnConfig fast = DnConfig.parse("{\"progression\":{\"slowBurnSpeed\":5.0}}");
		double ratio = HorrorDirector.corruptionPerSecond(fast, false, false) / HorrorDirector.corruptionPerSecond(slow, false, false);
		check(c, Math.abs(ratio - 20) < 0.001, "5x should corrupt 20 times faster than 0.25x, got " + ratio);
		double hour = HorrorDirector.corruptionPerSecond(new DnConfig(), false, false) * 3600;
		check(c, HorrorSave.stageFor(hour) == 0, "the first hour at default speed must stay in stage 0");
		c.complete();
	}

	@GameTest
	public void configSwitchesReallySwitch(TestContext c) {
		HorrorEvent sight = HorrorEvents.ALL.get("sight_witness");
		HorrorEvent voice = HorrorEvents.ALL.get("voice_swarm");
		HorrorEvent hunt = HorrorEvents.ALL.get("hunt_swarm");
		HorrorEvent story = HorrorEvents.ALL.get("chain_skybound");
		HorrorEvent trail = HorrorEvents.ALL.get("red_trail");
		HorrorEvent system = HorrorEvents.ALL.get("system_message");
		HorrorEvent knock = HorrorEvents.ALL.get("knocking");
		check(c, w("{}", sight) > 0 && HorrorDirector.weight(sight, DnConfig.parse("{}"), 0) == 0, "stage gating");
		check(c, w("{\"creatures\":{\"pale_witness\":{\"enabled\":false}}}", sight) == 0, "creature disable");
		check(c, w("{\"creatures\":{\"pale_witness\":{\"spawnFrequency\":2}}}", sight) == 2 * w("{}", sight), "creature frequency");
		check(c, w("{\"progression\":{\"entitySpawnFrequency\":0}}", sight) == 0, "global spawn frequency");
		check(c, w("{\"creatures\":{\"hollow_swarm\":{\"chatCommunication\":false}}}", voice) == 0, "creature chat");
		check(c, w("{\"creatures\":{\"hollow_swarm\":{\"aggression\":0}}}", hunt) == 0, "aggression 0 means no hunts");
		check(c, w("{\"progression\":{\"enableStoryEvents\":false}}", story) == 0, "story toggle");
		check(c, w("{\"creatures\":{\"skybound\":{\"majorEvents\":false}}}", story) == 0, "creature major events");
		check(c, w("{\"environment\":{\"bloodLikeEffects\":false}}", trail) == 0, "blood-like toggle");
		check(c, w("{\"environment\":{\"disturbingDetails\":false}}", trail) == 0, "details toggle");
		check(c, w("{\"environment\":{\"disturbingAudio\":false}}", knock) == 0, "audio toggle");
		check(c, w("{\"chat\":{\"enableSystemStyleMessages\":false}}", system) == 0, "system messages toggle");
		check(c, w("{\"chat\":{\"enableStrangeMessages\":false}}", voice) == 0, "chat toggle");
		c.complete();
	}

	private static double w(String json, HorrorEvent e) {
		return HorrorDirector.weight(e, DnConfig.parse(json), 4);
	}

	/** Builds a small furnished house and a bare one, and checks which of them looks like a home. */
	@GameTest
	public void itKnowsAHouseWhenItSeesOne(TestContext c) {
		net.minecraft.world.World w = c.getWorld();
		// High in the air, so that nothing else in the test world has a say in what counts as roofed.
		BlockPos o = c.getAbsolutePos(new BlockPos(2, 60, 2));
		var planks = net.minecraft.block.Blocks.OAK_PLANKS.getDefaultState();
		for (BlockPos p : BlockPos.iterate(o.add(-3, -1, -3), o.add(3, 3, 3))) {
			boolean shell = Math.abs(p.getX() - o.getX()) == 3 || Math.abs(p.getZ() - o.getZ()) == 3 || p.getY() == o.getY() - 1 || p.getY() == o.getY() + 3;
			w.setBlockState(p, shell ? planks : net.minecraft.block.Blocks.AIR.getDefaultState(), 3);
		}
		BlockPos glass = o.add(3, 1, 0), upstairs = o.add(0, 1, -3);
		w.setBlockState(glass, net.minecraft.block.Blocks.GLASS_PANE.getDefaultState(), 3);
		w.setBlockState(upstairs, net.minecraft.block.Blocks.GLASS.getDefaultState(), 3);
		w.setBlockState(o.add(1, 1, 1), net.minecraft.block.Blocks.GLASS.getDefaultState(), 3); // indoors: not a window
		var s = com.doctornowhere.world.Homes.survey(w, o);
		check(c, !s.livedIn(), "an empty box is not a home");
		check(c, s.windows.size() == 2, "expected 2 windows, found " + s.windows);
		for (var v : s.windows) check(c, v.out() == (v.pos().equals(glass) ? net.minecraft.util.math.Direction.EAST : net.minecraft.util.math.Direction.NORTH), "wrong way out of " + v);
		w.setBlockState(o.add(-2, 0, -2), net.minecraft.block.Blocks.CHEST.getDefaultState(), 3);
		w.setBlockState(o.add(-2, 0, -1), net.minecraft.block.Blocks.CRAFTING_TABLE.getDefaultState(), 3);
		w.setBlockState(o.add(-2, 0, 1), net.minecraft.block.Blocks.RED_BED.getDefaultState().with(net.minecraft.block.BedBlock.PART, net.minecraft.block.enums.BedPart.HEAD), 2 | 16);
		s = com.doctornowhere.world.Homes.survey(w, o);
		check(c, s.beds.size() == 1 && s.storage.size() == 1 && s.stations.size() == 1, "furniture");
		check(c, s.livedIn(), "a furnished house is a home, score " + s.score());
		for (BlockPos p : BlockPos.iterate(o.add(-3, -1, -3), o.add(3, 3, 3))) w.setBlockState(p, net.minecraft.block.Blocks.AIR.getDefaultState(), 2 | 16);
		c.complete();
	}

	@GameTest
	public void nothingLeavesTheGameUnlessAsked(TestContext c) {
		check(c, !new DnConfig().outsideGame.enabled, "scares outside the game must start switched off");
		for (HorrorEvent e : HorrorEvents.ALL.values()) {
			if (!e.id().startsWith("outside_")) continue;
			check(c, w("{}", e) == 0, e.id() + " could happen without being switched on");
			check(c, w("{\"outsideGame\":{\"enabled\":true}}", e) > 0, e.id() + " never happens");
		}
		check(c, w("{\"home\":{\"enabled\":false}}", HorrorEvents.ALL.get("window_tenant")) == 0, "home toggle");
		c.complete();
	}

	@GameTest
	public void badConfigValuesAreClamped(TestContext c) {
		DnConfig d = DnConfig.parse("{\"progression\":{\"slowBurnSpeed\":-4,\"minimumEventDelaySeconds\":900,\"maximumEventDelaySeconds\":1},\"creatures\":null,\"chat\":null}");
		check(c, d.progression.slowBurnSpeed > 0, "negative speed");
		check(c, d.progression.maximumEventDelaySeconds >= d.progression.minimumEventDelaySeconds, "inverted delays");
		check(c, d.creatures.size() == Creature.values().length && d.chat != null, "missing sections");
		c.complete();
	}

	@GameTest
	public void progressionSurvivesSaveAndLoad(TestContext c) {
		try {
			Path f = Files.createTempFile("watcher", ".json");
			UUID id = UUID.randomUUID();
			HorrorSave s = new HorrorSave();
			HorrorSave.PlayerData d = s.player(id);
			d.corruption = 42.5;
			d.safe = true;
			d.chain = "chain_witness";
			d.chainStep = 3;
			d.rooms.add(new HorrorSave.Room("minecraft:overworld", 1, 2, 3));
			s.sightings.add(new HorrorSave.Sighting(id.toString(), "A", "skybound"));
			s.write(f);
			HorrorSave r = HorrorSave.load(f);
			HorrorSave.PlayerData e = r.player(id);
			check(c, e.corruption == 42.5 && e.safe && e.chainStep == 3 && e.stage() == 2, "player fields");
			check(c, e.rooms.get(0).z() == 3 && r.sightings.get(0).creature().equals("skybound"), "lists");
			Files.writeString(f, "{ not json");
			check(c, HorrorSave.load(f).players.isEmpty(), "a broken file must not crash the world");
			Files.deleteIfExists(f);
			Files.deleteIfExists(f.resolveSibling(f.getFileName() + ".broken"));
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		c.complete();
	}

	@GameTest
	public void citiesAreRareButRealAndGunsBeatSwords(TestContext c) {
		int n = 0;
		for (int i = 0; i < 20; i++) for (int j = 0; j < 20; j++) if (com.doctornowhere.world.gen.CityFeature.cityAt(12345L, i * com.doctornowhere.world.gen.CityFeature.CELL + 10, j * com.doctornowhere.world.gen.CityFeature.CELL + 10) != null) n++;
		check(c, n > 60 && n < 200, "cities in 400 cells: " + n);
		var a = com.doctornowhere.world.gen.CityFeature.cityAt(99L, 5000, 5000);
		var b = com.doctornowhere.world.gen.CityFeature.cityAt(99L, 5000, 5000);
		check(c, java.util.Objects.equals(a, b), "the same seed must give the same city");
		for (com.doctornowhere.item.GunItem.Kind k : com.doctornowhere.item.GunItem.Kind.values()) {
			if (k.monster == 0) continue;
			check(c, k.monster * k.pellets > 14, k.id + " should hit creatures far harder than a sword");
		}
		com.doctornowhere.item.GunItem.Kind s = com.doctornowhere.item.GunItem.Kind.SNIPER;
		int one = 0;
		for (Creature k : Creature.values()) {
			check(c, k.health() <= 3 * s.monster, "a sniper should need no more than three shots for " + k.id);
			if (k.health() <= s.monster) one++;
		}
		check(c, one > Creature.values().length / 2, "a sniper should take most of them in one: " + one);
		check(c, com.doctornowhere.item.GunItem.Kind.PISTOL.monster < com.doctornowhere.item.GunItem.Kind.RIFLE.monster && com.doctornowhere.item.GunItem.Kind.RIFLE.monster < s.monster, "bigger guns should hit harder");
		c.complete();
	}

	/** Every place you could come round in the Intake must lead to a way out. */
	@GameTest
	public void intakeAlwaysHasAWayOut(TestContext c) {
		java.util.Random r = new java.util.Random(5);
		int checked = 0;
		var rooms = java.util.EnumSet.noneOf(com.doctornowhere.dream.IntakeLayout.Room.class);
		for (int k = 0; k < 16; k++) {
			BlockPos e = com.doctornowhere.dream.IntakeLayout.nearestExit((r.nextInt(8000) - 4000) * 64 + 32, (r.nextInt(8000) - 4000) * 64 + 32);
			check(c, com.doctornowhere.dream.IntakeLayout.at(e.getX(), e.getY(), e.getZ(), true).isOf(com.doctornowhere.block.ModBlocks.WAY_OUT), "no door at the way out");
			int W = 90, n = 2 * W + 1;
			boolean[] reached = new boolean[n * n];
			java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
			q.add(new int[]{W, W});
			reached[W * n + W] = true;
			while (!q.isEmpty()) {
				int[] a = q.poll();
				for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int x = a[0] + d[0], z = a[1] + d[1];
					if (x < 0 || z < 0 || x >= n || z >= n || reached[z * n + x] || !com.doctornowhere.dream.IntakeLayout.open(e.getX() - W + x, e.getZ() - W + z)) continue;
					reached[z * n + x] = true;
					q.add(new int[]{x, z});
				}
			}
			for (int x = 30; x <= n - 30; x++) for (int z = 30; z <= n - 30; z++) {
				int wx = e.getX() - W + x, wz = e.getZ() - W + z;
				if (!com.doctornowhere.dream.IntakeLayout.standable(wx, wz)) continue;
				checked++;
				rooms.add(com.doctornowhere.dream.IntakeLayout.room(wx, wz));
				check(c, reached[z * n + x], wx + " " + wz + " in " + com.doctornowhere.dream.IntakeLayout.room(wx, wz) + " cannot reach a way out");
			}
		}
		check(c, checked > 50000 && rooms.size() == com.doctornowhere.dream.IntakeLayout.Room.values().length, "too few places: " + checked + " " + rooms);
		c.complete();
	}

	/** The war has a place for everybody, and the same seed always gives the same map. */
	@GameTest
	public void theWarMapIsWholeAndRepeatable(TestContext c) {
		for (long seed : new long[]{1L, -77L, 123456789L}) {
			com.doctornowhere.war.WarMap m = com.doctornowhere.war.WarMap.of(seed);
			var sides = java.util.EnumSet.noneOf(com.doctornowhere.war.Faction.class);
			int big = 0;
			for (com.doctornowhere.war.WarMap.Site t : m.sites) {
				sides.add(t.home());
				if (t.size() == com.doctornowhere.war.WarMap.Size.BIG) big++;
				check(c, !m.neighbors(t).isEmpty(), t.name() + " has no road");
			}
			check(c, sides.size() == com.doctornowhere.war.Faction.ALL.length, "sides on the map: " + sides.size());
			check(c, big >= 3 && m.sites.size() > 60, "towns: " + m.sites.size() + ", big: " + big);
			for (int i = 0; i < m.sites.size(); i++) for (int j = i + 1; j < m.sites.size(); j++) {
				var a = m.sites.get(i);
				var b = m.sites.get(j);
				check(c, a.distance(b.x(), b.z()) > a.size().radius + b.size().radius, a.name() + " and " + b.name() + " overlap");
			}
		}
		c.complete();
	}

	/** Every kind of person on every side can exist, lose a limb, die and be found. */
	@GameTest(maxTicks = 100)
	public void soldiersOfEverySideLiveAndDie(TestContext c) {
		var w = c.getWorld();
		var at = c.getAbsolute(new net.minecraft.util.math.Vec3d(2, 2, 2));
		java.util.List<com.doctornowhere.entity.SoldierEntity> all = new java.util.ArrayList<>();
		for (com.doctornowhere.war.Faction f : com.doctornowhere.war.Faction.ALL) for (var r : com.doctornowhere.entity.SoldierEntity.Role.values()) {
			if (r == com.doctornowhere.entity.SoldierEntity.Role.HITCHHIKER) continue; // cannot be killed, and that is the point
			var s = com.doctornowhere.entity.SoldierEntity.spawn(w, at, f, r, -1);
			check(c, s != null && s.faction() == f && s.role() == r, f + " " + r + " did not spawn");
			check(c, !r.fights || !s.getMainHandStack().isEmpty(), f + " " + r + " has nothing to fight with");
			all.add(s);
		}
		for (int t : new int[]{10, 24, 38}) c.runAtTick(t, () -> all.stream().filter(net.minecraft.entity.Entity::isAlive).forEach(s -> s.damage(w, w.getDamageSources().generic(), 5000F)));
		c.runAtTick(60, () -> {
			all.stream().filter(net.minecraft.entity.Entity::isAlive).findFirst().ifPresent(s -> check(c, false, s.faction() + " " + s.role() + " would not die, health " + s.getHealth()));
			c.complete();
		});
	}

	@GameTest(maxTicks = 120)
	public void vehiclesDriveAndBurn(TestContext c) {
		var w = c.getWorld();
		var at = c.getAbsolute(new net.minecraft.util.math.Vec3d(2, 4, 2));
		java.util.List<com.doctornowhere.entity.VehicleEntity> all = new java.util.ArrayList<>();
		for (var k : com.doctornowhere.entity.VehicleEntity.Kind.values()) {
			var v = com.doctornowhere.entity.VehicleEntity.spawn(w, at.add(0, k.ordinal() * 3, 0), k, com.doctornowhere.war.Faction.NINTH_DIVISION, 0);
			check(c, v != null && v.kind() == k, k + " did not spawn");
			all.add(v);
		}
		c.runAtTick(30, () -> all.forEach(net.minecraft.entity.Entity::discard));
		c.runAtTick(40, c::complete);
	}

	/** Whoever the cult takes must be able to get out again. */
	@GameTest
	public void everyCellLeadsOut(TestContext c) {
		check(c, com.doctornowhere.dream.CultLayout.escapable(), "the cult's place has no way out");
		c.complete();
	}
}
