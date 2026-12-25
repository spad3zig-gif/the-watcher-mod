package com.doctornowhere.client.world;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.screen.ChoiceScreen;
import com.doctornowhere.client.screen.LobbyScreen;
import com.doctornowhere.client.screen.NoteScreen;
import com.doctornowhere.client.screen.SceneScreen;
import com.doctornowhere.client.screen.TalkScreen;
import com.doctornowhere.client.screen.WalkieScreen;
import com.doctornowhere.client.screen.WarMapScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.war.Faction;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.particle.TintedParticleEffect;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** What this computer has been told about the war, your body and the sky. Only ever for showing. */
public final class ClientWar {
	/** What is being done for somebody just now, and with whom. */
	public static JsonObject mission;
	public static long missionAt;
	public static com.google.gson.JsonArray squad;
	/** What a scout has seen: where, and until when. */
	public static final java.util.Map<Integer, double[]> MARKED = new java.util.concurrent.ConcurrentHashMap<>();
	private static final Random RANDOM = new Random();
	private static final int[] COLORS = new int[Faction.EVERY.length];

	public static int sanity = 100, bullets, marks, battery;
	public static boolean bleeding, wound, leg, arm, ribs, concussion, camera, moon, town, captive;
	public static String sky = "clear", mood = "";
	/** Eases towards the weather, 0 to 1. */
	public static float ash, black, fog, snow, eye, smoke;

	/** How far you can see in this weather, in blocks. More than 300 means the weather does not matter. */
	public static float sight() {
		return Math.min(Math.min(sight(fog, 17), sight(ash, 21)), Math.min(Math.min(sight(snow, 40), sight(black, 46)), sight(smoke, 92)));
	}

	private static float sight(float k, float blocks) {
		return k < 0.01F ? 999 : blocks + (float) Math.pow(1 - k, 1.5) * 300;
	}
	private static int slow, looked;
	private static boolean raining;
	public static String big = "", small = "";
	public static int wordAge, wordLength, wordColor;
	public static String pointName;
	public static double pointX, pointZ;
	private static final List<double[]> FLASHES = new ArrayList<>();

	static {
		reset();
	}

	private ClientWar() {}

	private static JsonObject lobby;

	/** What to show once somebody has picked how the game should look. */
	public static net.minecraft.client.gui.screen.Screen afterChoice() {
		return lobby == null ? null : new LobbyScreen(lobby);
	}

	public static void reset() {
		ClientLand.clear();
		Marks.clear();
		Holes.clear();
		Smokes.clear();
		Dolls.clear();
		com.doctornowhere.client.render.Pace.reset();
		Echo.clear();
		lobby = null;
		for (Faction f : Faction.EVERY) COLORS[f.ordinal()] = f.color;
		sanity = 100;
		bullets = marks = battery = 0;
		bleeding = wound = leg = arm = ribs = concussion = camera = moon = town = captive = false;
		sky = "clear";
		mood = "";
		Music.stop();
		ash = black = fog = snow = eye = smoke = 0;
		slow = looked = 0;
		wordLength = 0;
		pointName = null;
		mission = null;
		squad = null;
		MARKED.clear();
		FLASHES.clear();
		SceneScreen.stop();
	}

	public static int color(Faction f) {
		return COLORS[f.ordinal()];
	}

	/** Everything a player decides goes back as a command they could have typed. */
	public static void act(String what) {
		command("dn act " + what);
	}

	public static void command(String c) {
		var p = MinecraftClient.getInstance().player;
		if (p != null) p.networkHandler.sendChatCommand(c.startsWith("/") ? c.substring(1) : c);
	}

	public static void sound(String id, float pitch, float volume) {
		if (DnConfig.get().accessibility.reduceDisturbingAudio) volume *= 0.35F;
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.ui(SoundEvent.of(id.indexOf(':') >= 0 ? net.minecraft.util.Identifier.of(id) : DoctorNowhereMod.id(id)), pitch, volume));
	}

	public static void data(String kind, String json) {
		MinecraftClient mc = MinecraftClient.getInstance();
		JsonObject o = JsonParser.parseString(json.isEmpty() ? "{}" : json).getAsJsonObject();
		switch (kind) {
			case "map", "dawn" -> {
				var sides = o.getAsJsonArray("sides");
				for (int i = 0; sides != null && i < Math.min(sides.size(), COLORS.length); i++) COLORS[i] = sides.get(i).getAsJsonObject().get("color").getAsInt();
				if (kind.equals("map") || mc.currentScreen == null) mc.setScreen(new WarMapScreen(o, kind.equals("dawn")));
			}
			case "tracks" -> Marks.add(o.getAsJsonArray("m"));
			case "blast" -> {
				Holes.blast(o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(), o.get("p").getAsFloat());
				Dolls.blast(o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(), o.get("p").getAsFloat());
			}
			case "land" -> ClientLand.tile(o);
			case "check" -> {
				if (mc.currentScreen instanceof com.doctornowhere.client.screen.InjuryScreen s) s.update(o);
				else if (o.get("open").getAsBoolean() && mc.currentScreen == null) mc.setScreen(new com.doctornowhere.client.screen.InjuryScreen(o));
			}
			case "warroom" -> {
				if (mc.currentScreen instanceof com.doctornowhere.client.screen.WarRoomScreen s) s.update(o);
				else if (o.get("open").getAsBoolean() && mc.currentScreen == null) mc.setScreen(new com.doctornowhere.client.screen.WarRoomScreen(o));
			}
			case "talk" -> mc.setScreen(new TalkScreen(o));
			case "cards" -> mc.setScreen(new com.doctornowhere.client.screen.CardsScreen(o));
			case "choice" -> mc.setScreen(new ChoiceScreen(o));
			case "loading" -> com.doctornowhere.client.gun.GunHold.loading(o.get("id").getAsInt(), o.get("t").getAsInt());
			case "note" -> mc.setScreen(new NoteScreen(o));
			case "epilogue" -> mc.setScreen(new com.doctornowhere.client.screen.EpilogueScreen(o));
			case "walkie" -> mc.setScreen(new WalkieScreen());
			case "lobby" -> {
				lobby = o;
				if (mc.currentScreen instanceof LobbyScreen l) l.update(o);
				else if (mc.currentScreen == null || mc.currentScreen.getClass().getName().contains("LevelLoading")) mc.setScreen(DnConfig.get().graphics.chosen ? new LobbyScreen(o) : new com.doctornowhere.client.screen.PresetScreen());
			}
			case "scene" -> {
				if (o.has("reel")) com.doctornowhere.client.screen.ReelScreen.play(o.get("reel").getAsString());
				else SceneScreen.play(o);
			}
			case "close" -> {
				lobby = null;
				if (mc.currentScreen instanceof LobbyScreen || mc.currentScreen instanceof ChoiceScreen || mc.currentScreen instanceof TalkScreen) mc.setScreen(null);
			}
			case "words" -> {
				big = o.get("big").getAsString();
				small = o.get("small").getAsString();
				wordLength = Math.max(20, o.get("ticks").getAsInt());
				wordAge = 0;
				wordColor = o.has("color") ? o.get("color").getAsInt() & 0xFFFFFF : 0xA89E90;
			}
			case "point" -> {
				pointName = o.has("name") ? o.get("name").getAsString() : null;
				if (pointName != null) {
					pointX = o.get("x").getAsDouble();
					pointZ = o.get("z").getAsDouble();
				}
			}
			case "mission" -> {
				mission = o.has("t") ? o : null;
				missionAt = System.currentTimeMillis();
			}
			case "squad" -> squad = o.getAsJsonArray("m");
			case "mark" -> MARKED.put(o.get("id").getAsInt(), new double[]{o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(), mc.player == null ? 0 : mc.player.age + 260});
			case "horizon" -> {
				if (mc.player != null) Smokes.over(mc.player.getX() + o.get("x").getAsDouble() * o.get("d").getAsDouble(), mc.player.getZ() + o.get("z").getAsDouble() * o.get("d").getAsDouble());
				for (int i = 0, n = o.get("n").getAsInt(), at = 0; i < n; i++) FLASHES.add(new double[]{at += 2 + RANDOM.nextInt(16), o.get("x").getAsDouble(), o.get("z").getAsDouble(), o.get("d").getAsDouble()});
			}
			case "body" -> {
				sanity = o.get("sanity").getAsInt();
				bleeding = o.get("bleeding").getAsBoolean();
				wound = o.get("wound").getAsBoolean();
				leg = o.get("leg").getAsBoolean();
				arm = o.get("arm").getAsBoolean();
				ribs = o.get("ribs").getAsBoolean();
				bullets = o.get("bullets").getAsInt();
				concussion = o.get("concussion").getAsBoolean();
				marks = o.get("marks").getAsInt();
				camera = o.get("cam").getAsBoolean();
				battery = o.get("battery").getAsInt();
				sky = o.get("sky").getAsString();
				mood = o.get("mood").getAsString();
				moon = o.get("moon").getAsBoolean();
				town = o.get("town").getAsBoolean();
				captive = o.get("captive").getAsBoolean();
			}
			default -> { }
		}
	}

	/** If it has been running badly for most of a minute, say what would help. Once. */
	private static void speed(MinecraftClient mc) {
		if (slow < 0 || mc.isPaused() || !mc.isWindowFocused() || mc.player.age % 20 != 0 || mc.player.age < 600 || mc.currentScreen != null) return;
		looked++;
		if (mc.getCurrentFps() < 26 && (com.doctornowhere.client.render.Pace.step() == com.doctornowhere.client.render.Pace.MOST || DnConfig.get().graphics.keepAbove.equals("off"))) slow++;
		if (looked < 50) return;
		boolean pack = com.doctornowhere.client.render.Lens.otherShaders();
		if (slow > 38 && (pack || !DnConfig.get().graphics.preset.equals("low"))) {
			mc.player.sendMessage(net.minecraft.text.Text.literal("This is running slowly. " + (pack ? "Turn the shader pack off first: Options, Video Settings, Shader Packs, or the Toggle Shaders key. The mod keeps its own lighter look."
					: "Press J, open Graphics and pick " + (DnConfig.get().graphics.preset.equals("ultra") ? "High" : DnConfig.get().graphics.preset.equals("high") ? "Medium" : "Low") + ".")).formatted(net.minecraft.util.Formatting.GOLD), false);
			slow = -1;
			return;
		}
		slow = looked = 0;
	}

	private static float ease(float v, boolean on) {
		return v + ((on ? 1 : 0) - v) * 0.02F;
	}

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) return;
		if (wordLength > 0 && ++wordAge > wordLength) wordLength = 0;
		boolean shown = DnConfig.get().graphics.weather, above = mc.world.getRegistryKey() == net.minecraft.world.World.OVERWORLD;
		ash = ease(ash, above && sky.equals("ash"));
		black = ease(black, above && sky.equals("black"));
		fog = ease(fog, above && sky.equals("fog"));
		snow = ease(snow, above && sky.equals("snow"));
		eye = ease(eye, above && moon);
		smoke = ease(smoke, above && mood.equals("battle"));
		speed(mc);
		if (black > 0.05F) { // it really rains, and it is not water
			raining = true;
			mc.world.setRainGradient(Math.min(1, black * 1.1F));
		} else if (raining) {
			raining = false;
			mc.world.setRainGradient(mc.world.getLevelProperties().isRaining() ? 1 : 0);
		}
		double amount = com.doctornowhere.client.render.Pace.bits();
		if (shown && above && ash + black + snow + smoke > 0.05F) fall(mc, amount);
		for (int i = FLASHES.size() - 1; i >= 0; i--) if (--FLASHES.get(i)[0] <= 0) flash(mc, FLASHES.remove(i));
		SceneScreen.advance();
		Music.tick(mc);
	}

	/** Ash, snow, and rain that is the wrong color, only where the sky can reach. */
	private static void fall(MinecraftClient mc, double amount) {
		Vec3d c = mc.gameRenderer.getCamera().getCameraPos();
		int n = (int) (amount * (ash * 22 + snow * 30 + black * 14 + smoke * 5));
		for (int i = 0; i < n; i++) {
			double x = c.x + (RANDOM.nextDouble() - 0.5) * 34, y = c.y + 4 + RANDOM.nextDouble() * 10, z = c.z + (RANDOM.nextDouble() - 0.5) * 34;
			if (mc.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z)) > y) continue;
			ParticleEffect p = snow > ash && snow > black ? ParticleTypes.SNOWFLAKE : black > ash ? new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.FALLING_DUST, net.minecraft.block.Blocks.COAL_BLOCK.getDefaultState()) : RANDOM.nextInt(5) == 0 ? ParticleTypes.ASH : ParticleTypes.WHITE_ASH;
			mc.world.addParticleClient(p, x, y, z, (RANDOM.nextDouble() - 0.4) * 0.05, -0.06, (RANDOM.nextDouble() - 0.5) * 0.05);
		}
	}

	/** Somewhere past the horizon, somebody else is having a battle. */
	private static void flash(MinecraftClient mc, double[] f) {
		if (DnConfig.get().accessibility.disableFlashing) return;
		Smokes.flash(f[1], f[2]);
		Vec3d c = mc.gameRenderer.getCamera().getCameraPos();
		double far = Math.min(f[3], mc.options.getClampedViewDistance() * 16 * 0.8), l = Math.max(1, Math.hypot(f[1], f[2]));
		double x = c.x + f[1] / l * far + (RANDOM.nextDouble() - 0.5) * far * 0.5, z = c.z + f[2] / l * far + (RANDOM.nextDouble() - 0.5) * far * 0.5;
		double y = Math.max(mc.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, (int) x, (int) z), 62) + 2 + RANDOM.nextDouble() * 9;
		mc.world.addParticleClient(TintedParticleEffect.create(ParticleTypes.FLASH, RANDOM.nextBoolean() ? 0xFFFFC070 : 0xFFFF8A40), true, true, x, y, z, 0, 0, 0);
	}
}
