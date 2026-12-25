package com.doctornowhere.client;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.render.CreatureRenderer;
import com.doctornowhere.client.screen.DnConfigScreen;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.network.Net;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.doctornowhere.block.ModBlocks;
import net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap;
import net.minecraft.client.render.BlockRenderLayer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;
import org.lwjgl.glfw.GLFW;


public final class DoctorNowhereClient implements ClientModInitializer {
	private static KeyBinding configKey;
	/** Opens the injury screen; the screen itself needs it to close again. */
	public static KeyBinding bodyKey, warKey, loadKey;
	private static KeyBinding stopKey;

	@Override
	public void onInitializeClient() {
		net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry.getInstance().register(com.doctornowhere.war.Ballistics.TRACER, sprites -> (type, world, x, y, z, vx, vy, vz, random) -> new com.doctornowhere.client.render.TracerParticle(world, x, y, z, vx, vy, vz, sprites.getSprite(random)));
		net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(com.doctornowhere.DoctorNowhereMod.MOD_ID).ifPresent(m -> net.fabricmc.fabric.api.resource.ResourceManagerHelper.registerBuiltinResourcePack(com.doctornowhere.DoctorNowhereMod.id("bleak"), m, net.minecraft.text.Text.literal("The Watcher: bleak world"), net.fabricmc.fabric.api.resource.ResourcePackActivationType.DEFAULT_ENABLED));
		for (com.doctornowhere.entity.GiantEntity.Kind k : com.doctornowhere.entity.GiantEntity.Kind.values()) EntityRendererRegistry.register(ModEntities.giant(k), ctx -> new com.doctornowhere.client.render.GiantRenderer(ctx, k));
		for (Creature c : Creature.values()) EntityRendererRegistry.register(ModEntities.type(c), ctx -> new CreatureRenderer(ctx, c));
		EntityRendererRegistry.register(ModEntities.SURVIVOR, ctx -> new com.doctornowhere.client.render.PersonRenderer<>(ctx, "survivor"));
		EntityRendererRegistry.register(ModEntities.GUARD, ctx -> new com.doctornowhere.client.render.PersonRenderer<>(ctx, "survivor_guard"));
		EntityRendererRegistry.register(ModEntities.COLLECTOR, ctx -> new com.doctornowhere.client.render.PersonRenderer<>(ctx, "collector"));
		EntityRendererRegistry.register(ModEntities.FORSAKEN, com.doctornowhere.client.render.ForsakenRenderer::new);

		EntityRendererRegistry.register(ModEntities.SOLDIER, com.doctornowhere.client.render.SoldierRenderer::new);
		EntityRendererRegistry.register(ModEntities.CORPSE, com.doctornowhere.client.render.RemainsRenderer.Corpse::new);
		EntityRendererRegistry.register(ModEntities.GIB, com.doctornowhere.client.render.RemainsRenderer.Gib::new);
		EntityRendererRegistry.register(ModEntities.VEHICLE, com.doctornowhere.client.render.MachineRenderer.Vehicle::new);
		EntityRendererRegistry.register(ModEntities.SHELL, com.doctornowhere.client.render.MachineRenderer.Shell::new);

		BlockRenderLayerMap.putBlocks(BlockRenderLayer.CUTOUT, ModBlocks.TUNNEL_HATCH, ModBlocks.TOWN_BOARD, ModBlocks.GUN_NEST, ModBlocks.CULT_DOOR, ModBlocks.PAYPHONE, ModBlocks.BARBED_WIRE, ModBlocks.LANDMINE, ModBlocks.BEAR_TRAP, ModBlocks.GENERATOR, ModBlocks.FLOODLIGHT, ModBlocks.ALARM_BELL, ModBlocks.BOARDS, ModBlocks.SANDBAGS, ModBlocks.NEST_FLESH, ModBlocks.NEST_HEART);
		BlockRenderLayerMap.putBlocks(BlockRenderLayer.CUTOUT, ModBlocks.BLOOD, ModBlocks.BLOOD_WALL, ModBlocks.REMAINS, ModBlocks.HANGING, ModBlocks.PRINT, ModBlocks.RIFT);
		for (Identifier part : new Identifier[]{net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.HOTBAR, net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.CROSSHAIR, net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.HEALTH_BAR, net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.ARMOR_BAR, net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.FOOD_BAR, net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.INFO_BAR, net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.EXPERIENCE_LEVEL, net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.HELD_ITEM_TOOLTIP})
			HudElementRegistry.replaceElement(part, old -> (context, counter) -> {
				if (!ScreenEffects.held()) old.render(context, counter);
			});
		HudElementRegistry.addLast(DoctorNowhereMod.id("overlay"), (context, counter) -> com.doctornowhere.util.Guard.run("the overlay", () -> ScreenEffects.render(context)));
		ClientPlayNetworking.registerGlobalReceiver(Net.EffectPayload.ID, (payload, context) -> context.client().execute(() -> ScreenEffects.start(payload.effect(), payload.ticks())));
		net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.BEFORE_ENTITIES.register(com.doctornowhere.client.world.Marks::draw);
		net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.BEFORE_ENTITIES.register(com.doctornowhere.client.world.Holes::draw);
		net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.BEFORE_ENTITIES.register(com.doctornowhere.client.world.Smokes::draw);
		net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.BEFORE_ENTITIES.register(com.doctornowhere.client.world.Dolls::draw);
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents.ENTITY_UNLOAD.register((e, w) -> {
			if (e instanceof com.doctornowhere.entity.SoldierEntity s) com.doctornowhere.client.world.Dolls.gone(s);
		});
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			com.doctornowhere.client.world.Echo.tick(mc);
			com.doctornowhere.client.world.Marks.tick(mc);
			com.doctornowhere.client.world.Holes.tick(mc);
			com.doctornowhere.client.world.Smokes.tick(mc);
			com.doctornowhere.util.Guard.run("a falling body", () -> com.doctornowhere.client.world.Dolls.tick(mc));
			com.doctornowhere.client.world.Trains.tick(mc);
			pilot(mc);
			com.doctornowhere.client.world.Tape.tick(mc);
		});
		ClientPlayNetworking.registerGlobalReceiver(Net.SoundPayload.ID, (payload, context) -> context.client().execute(() -> play(payload)));
		ClientPlayNetworking.registerGlobalReceiver(Net.DataPayload.ID, (payload, context) -> context.client().execute(() -> com.doctornowhere.util.Guard.run("a message from the war", () -> com.doctornowhere.client.world.ClientWar.data(payload.kind(), payload.json()))));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			ScreenEffects.reset();
			com.doctornowhere.client.world.ClientWar.reset();
			Desktop.clear();
		}));

		bodyKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.doctor_nowhere.injuries", GLFW.GLFW_KEY_N, KeyBinding.Category.MISC));
		loadKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.doctor_nowhere.reload", GLFW.GLFW_KEY_R, KeyBinding.Category.MISC));
		warKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.doctor_nowhere.war_room", GLFW.GLFW_KEY_K, KeyBinding.Category.MISC));
		configKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.doctor_nowhere.config", GLFW.GLFW_KEY_J, KeyBinding.Category.MISC));
		stopKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.doctor_nowhere.stop_outside", GLFW.GLFW_KEY_END, KeyBinding.Category.MISC));
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> Desktop.clear());
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (!client.isPaused()) {
				ScreenEffects.tick();
				com.doctornowhere.client.world.ClientWar.tick(client);
			}
			if (client.player != null && client.player.age > 30 && client.currentScreen == null && !DnConfig.get().graphics.chosen) client.setScreen(new com.doctornowhere.client.screen.PresetScreen());
			Desktop.tick(client);
			while (stopKey.wasPressed()) {
				Desktop.stopForGood();
				if (client.player != null) client.player.sendMessage(net.minecraft.text.Text.literal("The Watcher will stay inside the game. You can turn this back on in its settings."), true);
			}
			while (bodyKey.wasPressed()) if (client.currentScreen == null && client.player != null && !ScreenEffects.held()) com.doctornowhere.client.world.ClientWar.act("check");
			com.doctornowhere.util.Guard.run("a gun in the hand", com.doctornowhere.client.gun.GunView::tick);
			while (loadKey.wasPressed()) if (client.currentScreen == null && com.doctornowhere.client.gun.GunView.holds(client.player) && !com.doctornowhere.client.gun.GunView.loading()) com.doctornowhere.client.world.ClientWar.act("reload");
			while (warKey.wasPressed()) if (client.currentScreen == null && client.player != null && !ScreenEffects.held()) com.doctornowhere.client.world.ClientWar.act("warroom");
			while (configKey.wasPressed()) if (client.currentScreen == null) client.setScreen(new DnConfigScreen(null));
		});
	}

	private static boolean flying;
	private static net.minecraft.client.option.Perspective before;

	/** Nobody can steer one of these through a wall of instruments: the camera goes behind it, and comes back afterwards. */
	private static void pilot(MinecraftClient mc) {
		boolean now = mc.player != null && mc.player.getVehicle() instanceof com.doctornowhere.entity.VehicleEntity v && (v.kind() == com.doctornowhere.entity.VehicleEntity.Kind.HELICOPTER || v.kind() == com.doctornowhere.entity.VehicleEntity.Kind.PATROL);
		if (now == flying) return;
		flying = now;
		if (now) {
			before = mc.options.getPerspective();
			mc.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
		} else if (before != null) mc.options.setPerspective(before);
	}

	public static void play(Net.SoundPayload s) {
		Identifier id = s.sound().indexOf(':') >= 0 ? Identifier.tryParse(s.sound()) : DoctorNowhereMod.id(s.sound());
		if (id == null) return;
		if (s.sound().indexOf(':') < 0 && com.doctornowhere.client.world.Echo.heard(s.sound(), s.x(), s.y(), s.z(), s.volume(), s.pitch())) return;
		float volume = s.volume() * (DnConfig.get().accessibility.reduceDisturbingAudio ? 0.35F : 1F);
		MinecraftClient.getInstance().getSoundManager().play(new PositionedSoundInstance(SoundEvent.of(id), SoundCategory.HOSTILE, volume, s.pitch(), Random.create(), s.x(), s.y(), s.z()));
	}
}
