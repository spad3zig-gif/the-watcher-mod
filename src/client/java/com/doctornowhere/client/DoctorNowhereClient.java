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
	private static KeyBinding stopKey;

	@Override
	public void onInitializeClient() {
		for (Creature c : Creature.values()) EntityRendererRegistry.register(ModEntities.type(c), ctx -> new CreatureRenderer(ctx, c));
		EntityRendererRegistry.register(ModEntities.SURVIVOR, ctx -> new com.doctornowhere.client.render.PersonRenderer<>(ctx, "survivor"));
		EntityRendererRegistry.register(ModEntities.GUARD, ctx -> new com.doctornowhere.client.render.PersonRenderer<>(ctx, "survivor_guard"));
		EntityRendererRegistry.register(ModEntities.COLLECTOR, ctx -> new com.doctornowhere.client.render.PersonRenderer<>(ctx, "collector"));
		EntityRendererRegistry.register(ModEntities.FORSAKEN, com.doctornowhere.client.render.ForsakenRenderer::new);

		BlockRenderLayerMap.putBlocks(BlockRenderLayer.CUTOUT, ModBlocks.BLOOD, ModBlocks.BLOOD_WALL, ModBlocks.REMAINS, ModBlocks.HANGING, ModBlocks.PRINT, ModBlocks.RIFT);
		HudElementRegistry.addLast(DoctorNowhereMod.id("overlay"), (context, counter) -> ScreenEffects.render(context));
		ClientPlayNetworking.registerGlobalReceiver(Net.EffectPayload.ID, (payload, context) -> context.client().execute(() -> ScreenEffects.start(payload.effect(), payload.ticks())));
		ClientPlayNetworking.registerGlobalReceiver(Net.SoundPayload.ID, (payload, context) -> context.client().execute(() -> play(payload)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			ScreenEffects.reset();
			Desktop.clear();
		}));

		configKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.doctor_nowhere.config", GLFW.GLFW_KEY_J, KeyBinding.Category.MISC));
		stopKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.doctor_nowhere.stop_outside", GLFW.GLFW_KEY_END, KeyBinding.Category.MISC));
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> Desktop.clear());
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (!client.isPaused()) ScreenEffects.tick();
			Desktop.tick(client);
			while (stopKey.wasPressed()) {
				Desktop.stopForGood();
				if (client.player != null) client.player.sendMessage(net.minecraft.text.Text.literal("The Watcher will stay inside the game. You can turn this back on in its settings."), true);
			}
			while (configKey.wasPressed()) if (client.currentScreen == null) client.setScreen(new DnConfigScreen(null));
		});
	}

	private static void play(Net.SoundPayload s) {
		Identifier id = s.sound().indexOf(':') >= 0 ? Identifier.tryParse(s.sound()) : DoctorNowhereMod.id(s.sound());
		if (id == null) return;
		float volume = s.volume() * (DnConfig.get().accessibility.reduceDisturbingAudio ? 0.35F : 1F);
		MinecraftClient.getInstance().getSoundManager().play(new PositionedSoundInstance(SoundEvent.of(id), SoundCategory.HOSTILE, volume, s.pitch(), Random.create(), s.x(), s.y(), s.z()));
	}
}
