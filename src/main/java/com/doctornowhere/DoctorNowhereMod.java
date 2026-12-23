package com.doctornowhere;

import com.doctornowhere.command.DnCommand;
import com.doctornowhere.config.DnConfig;
import com.doctornowhere.entity.ModEntities;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.network.Net;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DoctorNowhereMod implements ModInitializer {
	public static final String MOD_ID = "doctor_nowhere";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.of(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		DnConfig.load();
		Net.registerPayloads();
		com.doctornowhere.block.ModBlocks.register();
		com.doctornowhere.item.ModItems.register();
		ModEntities.register();
		com.doctornowhere.world.gen.ModFeatures.register();
		com.doctornowhere.event.Finishers.register();
		com.doctornowhere.world.Factions.register();
		com.doctornowhere.dream.DreamWorld.register();
		CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> DnCommand.register(dispatcher));
		ServerLifecycleEvents.SERVER_STARTED.register(HorrorDirector::start);
		ServerLifecycleEvents.AFTER_SAVE.register((server, flush, force) -> HorrorDirector.get().save());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> HorrorDirector.get().shutdown());
		ServerTickEvents.END_SERVER_TICK.register(server -> com.doctornowhere.util.Guard.run("horror director", () -> HorrorDirector.get().tick(server)));
		net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
			if (entity instanceof net.minecraft.server.network.ServerPlayerEntity p) HorrorDirector.get().onSleep(p);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HorrorDirector.get().onDisconnect(handler.player));
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> HorrorDirector.get().heard(sender, message.getSignedContent()));
		LOGGER.info("The Watcher is awake. {} events, {} creatures.", com.doctornowhere.event.HorrorEvents.ALL.size(), com.doctornowhere.entity.Creature.values().length);
	}
}
