package com.gmodguns.entity;

import com.gmodguns.GModGunsMod;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

public final class ModEntities {
	public static final EntityType<GrabbedBlockEntity> GRABBED_BLOCK = Registry.register(
			Registries.ENTITY_TYPE,
			GModGunsMod.id("grabbed_block"),
			FabricEntityTypeBuilder.<GrabbedBlockEntity>create(SpawnGroup.MISC, GrabbedBlockEntity::new)
					.dimensions(EntityDimensions.fixed(0.98f, 0.98f))
					.trackRangeBlocks(128)
					.trackedUpdateRate(1)
					.forceTrackedVelocityUpdates(true)
					.build()
	);

	public static final EntityType<PortalEntity> PORTAL = Registry.register(
			Registries.ENTITY_TYPE,
			GModGunsMod.id("portal"),
			FabricEntityTypeBuilder.<PortalEntity>create(SpawnGroup.MISC, PortalEntity::new)
					.dimensions(EntityDimensions.fixed(1.1f, 1.1f))
					.trackRangeBlocks(128)
					.trackedUpdateRate(10)
					.build()
	);

	public static final EntityType<PortalProjectileEntity> PORTAL_PROJECTILE = Registry.register(
			Registries.ENTITY_TYPE,
			GModGunsMod.id("portal_projectile"),
			FabricEntityTypeBuilder.<PortalProjectileEntity>create(SpawnGroup.MISC, PortalProjectileEntity::new)
					.dimensions(EntityDimensions.fixed(0.32f, 0.32f))
					.trackRangeBlocks(128)
					.trackedUpdateRate(1)
					.forceTrackedVelocityUpdates(true)
					.build()
	);

	private ModEntities() {
	}

	public static void register() {
		GModGunsMod.LOGGER.debug("Registered entities for {}", GModGunsMod.MOD_ID);
	}
}
