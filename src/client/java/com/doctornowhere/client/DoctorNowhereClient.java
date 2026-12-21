package com.doctornowhere.client;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.CreatureGeometry;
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
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;
import org.lwjgl.glfw.GLFW;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

public final class DoctorNowhereClient implements ClientModInitializer {
	public static final Map<Creature, EntityModelLayer> LAYERS = new EnumMap<>(Creature.class);
	private static KeyBinding configKey;

	@Override
	public void onInitializeClient() {
		creature(Creature.PALE_WITNESS, CreatureGeometry::pale_witness);
		creature(Creature.HOLLOW_SWARM, CreatureGeometry::hollow_swarm);
		creature(Creature.THE_REMNANT, CreatureGeometry::the_remnant);
		creature(Creature.SKYBOUND, CreatureGeometry::skybound);
		creature(Creature.DAYSTAR, CreatureGeometry::daystar);

		HudElementRegistry.addLast(DoctorNowhereMod.id("overlay"), (context, counter) -> ScreenEffects.render(context));
		ClientPlayNetworking.registerGlobalReceiver(Net.EffectPayload.ID, (payload, context) -> context.client().execute(() -> ScreenEffects.start(payload.effect(), payload.ticks())));
		ClientPlayNetworking.registerGlobalReceiver(Net.SoundPayload.ID, (payload, context) -> context.client().execute(() -> play(payload)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ScreenEffects.clear());

		configKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.doctor_nowhere.config", GLFW.GLFW_KEY_K, KeyBinding.Category.MISC));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (!client.isPaused()) ScreenEffects.tick();
			while (configKey.wasPressed()) if (client.currentScreen == null) client.setScreen(new DnConfigScreen(null));
		});
	}

	private static void creature(Creature c, Supplier<TexturedModelData> geometry) {
		EntityModelLayer layer = new EntityModelLayer(DoctorNowhereMod.id(c.id), "main");
		LAYERS.put(c, layer);
		EntityModelLayerRegistry.registerModelLayer(layer, geometry::get);
		EntityRendererRegistry.register(ModEntities.type(c), ctx -> new CreatureRenderer(ctx, c));
	}

	private static void play(Net.SoundPayload s) {
		Identifier id = s.sound().indexOf(':') >= 0 ? Identifier.tryParse(s.sound()) : DoctorNowhereMod.id(s.sound());
		if (id == null) return;
		float volume = s.volume() * (DnConfig.get().accessibility.reduceDisturbingAudio ? 0.35F : 1F);
		MinecraftClient.getInstance().getSoundManager().play(new PositionedSoundInstance(SoundEvent.of(id), SoundCategory.HOSTILE, volume, s.pitch(), Random.create(), s.x(), s.y(), s.z()));
	}
}
