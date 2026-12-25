package com.watcherrelations;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RelationsMod implements ModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("watcher_relations");

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTING.register(Relations::load);
		ServerTickEvents.END_SERVER_TICK.register(s -> Relations.write());
		ServerTickEvents.END_SERVER_TICK.register(s -> Rebellion.tick());
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			Reasons.tick(s);
			if (s.getTicks() % 20 == 0) Relations.second(s);
			if (s.getTicks() % 100 == 0) Pacts.keep();
		});
		Rebellion.register();
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> Relations.write());
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
			Relations.clear();
			Reasons.clear();
			Rebellion.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> {
			RelationsCommand.register(dispatcher);
			RebellionCommand.register(dispatcher);
		});
	}
}
