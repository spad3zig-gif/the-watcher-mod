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
		com.doctornowhere.war.Ballistics.register();
		com.doctornowhere.world.gen.ModFeatures.register();
		com.doctornowhere.event.Finishers.register();
		com.doctornowhere.world.Factions.register();
		com.doctornowhere.survival.Survival.register(); // before the dream: whoever is carried off has not died
		com.doctornowhere.dream.DreamWorld.register();
		com.doctornowhere.dream.Friend.register();
		net.minecraft.registry.Registry.register(net.minecraft.registry.Registries.CHUNK_GENERATOR, id("cult"), com.doctornowhere.dream.CultChunkGenerator.CODEC);
		com.doctornowhere.campaign.Growth.register();
		com.doctornowhere.prison.Captivity.register();
		com.doctornowhere.mission.Estates.register();
		com.doctornowhere.mission.Armories.register();
		CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> {
			DnCommand.register(dispatcher);
			com.doctornowhere.campaign.CampaignCommand.register(dispatcher);
			com.doctornowhere.campaign.ArmyCommand.register(dispatcher);
		});
		ServerLifecycleEvents.SERVER_STARTED.register(HorrorDirector::start);
		ServerLifecycleEvents.SERVER_STARTED.register(com.doctornowhere.war.War::start);
		ServerLifecycleEvents.AFTER_SAVE.register((server, flush, force) -> {
			if (com.doctornowhere.war.War.get() != null) com.doctornowhere.war.War.get().write();
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			com.doctornowhere.war.War.stop();
			com.doctornowhere.war.Roads.clear();
			com.doctornowhere.war.Convoys.clear();
			com.doctornowhere.war.Legends.clear();
			com.doctornowhere.war.NestRaid.clear();
			com.doctornowhere.war.Horde.clear();
			com.doctornowhere.war.Tracks.clear();
			com.doctornowhere.war.Ruins.clear();
			com.doctornowhere.war.Nests.clear();
			com.doctornowhere.war.Wilds.clear();
			com.doctornowhere.survival.Survival.clear();
			com.doctornowhere.survival.Life.clear();
			com.doctornowhere.survival.Deeds.clear();
			com.doctornowhere.story.Story.clear();
			com.doctornowhere.item.Loading.clear();
			com.doctornowhere.war.Fires.clear();
			com.doctornowhere.survival.Cult.clear();
			com.doctornowhere.survival.Opening.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			com.doctornowhere.util.Guard.run("the war", () -> com.doctornowhere.war.War.tick(server));
			com.doctornowhere.util.Guard.run("loading", () -> com.doctornowhere.item.Loading.tick(server));
			com.doctornowhere.util.Guard.run("the roads", () -> com.doctornowhere.war.Roads.tick(server));
			com.doctornowhere.util.Guard.run("survival", () -> com.doctornowhere.survival.Survival.tick(server));
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
			com.doctornowhere.util.Guard.run("the opening", () -> com.doctornowhere.survival.Opening.joined(handler.player));
			com.doctornowhere.util.Guard.run("the cult", () -> com.doctornowhere.survival.Cult.joined(handler.player));
		}));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (com.doctornowhere.war.War.get() != null) com.doctornowhere.war.War.get().land.forget(handler.player.getUuid());
			com.doctornowhere.war.Tracks.forget(handler.player.getUuid());
			com.doctornowhere.survival.Opening.left(handler.player);
			com.doctornowhere.survival.Survival.forget(handler.player);
		});
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> player instanceof net.minecraft.server.network.ServerPlayerEntity p && com.doctornowhere.item.KnifeItem.take(p, entity) ? net.minecraft.util.ActionResult.SUCCESS : net.minecraft.util.ActionResult.PASS);
		net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.STOP_SLEEPING.register((entity, pos) -> {
			if (entity instanceof net.minecraft.server.network.ServerPlayerEntity p) com.doctornowhere.war.Roads.later(5, () -> com.doctornowhere.survival.Life.woke(p));
		});
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof net.minecraft.server.network.ServerPlayerEntity p && source.isIn(net.minecraft.registry.tag.DamageTypeTags.IS_FALL)) com.doctornowhere.survival.Injuries.fell(p, taken);
		});
		ServerLifecycleEvents.AFTER_SAVE.register((server, flush, force) -> HorrorDirector.get().save());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> HorrorDirector.get().shutdown());
		ServerTickEvents.END_SERVER_TICK.register(server -> com.doctornowhere.util.Guard.run("horror director", () -> HorrorDirector.get().tick(server)));
		net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
			if (entity instanceof net.minecraft.server.network.ServerPlayerEntity p) {
				HorrorDirector.get().onSleep(p);
				com.doctornowhere.war.Roads.later(60, () -> {
					if (p.isSleeping()) com.doctornowhere.survival.Life.slept(p);
				});
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			com.doctornowhere.util.Guard.run("leaving soldiers behind", () -> com.doctornowhere.campaign.Campaign.left(handler.player));
			HorrorDirector.get().onDisconnect(handler.player);
		});
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> HorrorDirector.get().heard(sender, message.getSignedContent()));
		LOGGER.info("The Watcher is awake. {} events, {} creatures.", com.doctornowhere.event.HorrorEvents.ALL.size(), com.doctornowhere.entity.Creature.values().length);
	}
}
