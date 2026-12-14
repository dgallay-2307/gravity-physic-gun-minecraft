package com.gmodguns;

import com.gmodguns.entity.ModEntities;
import com.gmodguns.network.ModNetworking;
import com.gmodguns.physics.GrabManager;
import com.gmodguns.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GModGunsMod implements ModInitializer {
	public static final String MOD_ID = "gmodguns";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return new Identifier(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		ModItems.register();
		ModEntities.register();
		ModNetworking.registerServerReceivers();

		ServerTickEvents.END_SERVER_TICK.register(GrabManager::tickServer);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				server.execute(() -> GrabManager.handlePlayerDisconnect(handler.player)));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
				server.execute(() -> GrabManager.syncAllHoldsToPlayer(handler.player)));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> GrabManager.clearAll());

		LOGGER.info("GMod Gravity & Physics Guns initialized.");
	}
}
