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
		check(c, HorrorEvents.CHAINS.size() == Creature.values().length, "one story per creature");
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

	private static boolean open(int x, int z, boolean gore) {
		for (int y = 1; y <= 2; y++) {
			if (!DreamLayout.at(x, DreamLayout.FLOOR + y, z, gore).getCollisionShape(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty()) return false;
		}
		return true;
	}

	@GameTest
	public void everyoneHasAVoice(TestContext c) {
		for (Creature k : Creature.values()) {
			for (String line : new String[]{"idle1", "idle2", "idle3", "idle4", "hunt1", "hunt2", "who", "why", "where", "leave", "hello", "other"}) {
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
}
