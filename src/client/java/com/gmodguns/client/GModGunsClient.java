package com.gmodguns.client;

import com.gmodguns.GModGunsMod;
import com.gmodguns.client.input.GunInputHandler;
import com.gmodguns.client.input.ModKeyBindings;
import com.gmodguns.client.network.ModClientNetworking;
import com.gmodguns.client.render.GrabbedBlockEntityRenderer;
import com.gmodguns.client.render.PhysicsBeamRenderer;
import com.gmodguns.client.render.PortalEntityRenderer;
import com.gmodguns.client.render.PortalProjectileEntityRenderer;
import com.gmodguns.entity.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public class GModGunsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ModKeyBindings.register();
		EntityRendererRegistry.register(ModEntities.GRABBED_BLOCK, GrabbedBlockEntityRenderer::new);
		EntityRendererRegistry.register(ModEntities.PORTAL, PortalEntityRenderer::new);
		EntityRendererRegistry.register(ModEntities.PORTAL_PROJECTILE, PortalProjectileEntityRenderer::new);
		ModClientNetworking.registerClientReceivers();
		ClientTickEvents.END_CLIENT_TICK.register(GunInputHandler::tick);
		WorldRenderEvents.AFTER_ENTITIES.register(PhysicsBeamRenderer::render);

		GModGunsMod.LOGGER.info("GMod Gravity, Physics & Portal Guns client initialized.");
	}
}
