package com.gmodguns.physics;

import com.gmodguns.entity.GrabbedBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FreezeManager {
	public static final DustParticleEffect CYAN_STASIS =
			new DustParticleEffect(new Vector3f(0.05f, 0.88f, 1.0f), 0.85f);

	private FreezeManager() {
	}

	public static FrozenEntitiesState getState(ServerWorld world) {
		return world.getPersistentStateManager().getOrCreate(
				FrozenEntitiesState::fromNbt,
				FrozenEntitiesState::new,
				FrozenEntitiesState.STATE_KEY
		);
	}

	public static boolean isFrozen(ServerWorld world, Entity entity) {
		if (entity instanceof GrabbedBlockEntity blockEnt && blockEnt.isFrozen()) {
			return true;
		}
		return getState(world).isFrozen(entity.getUuid());
	}

	public static void freezeEntity(ServerWorld world, Entity entity, boolean originalNoGravity) {
		boolean originalAiDisabled = false;
		if (entity instanceof MobEntity mob) {
			originalAiDisabled = mob.isAiDisabled();
			mob.setAiDisabled(true);
		}

		float yaw = (entity instanceof GrabbedBlockEntity blockEnt) ? blockEnt.getBlockYaw() : entity.getYaw();
		float pitch = (entity instanceof GrabbedBlockEntity blockEnt) ? blockEnt.getBlockPitch() : entity.getPitch();

		FrozenEntitiesState.FrozenRecord record = new FrozenEntitiesState.FrozenRecord(
				entity.getX(),
				entity.getY(),
				entity.getZ(),
				yaw,
				pitch,
				originalNoGravity,
				originalAiDisabled
		);

		getState(world).put(entity.getUuid(), record);

		if (entity instanceof GrabbedBlockEntity blockEnt) {
			blockEnt.setFrozen(true);
		} else {
			entity.setNoGravity(true);
			entity.setVelocity(Vec3d.ZERO);
			entity.velocityModified = true;
			entity.fallDistance = 0.0f;
		}

		Vec3d center = entity.getBoundingBox().getCenter();
		world.spawnParticles(CYAN_STASIS, center.x, center.y, center.z, 18, 0.45, 0.45, 0.45, 0.02);
		world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 12, 0.35, 0.35, 0.35, 0.04);
		world.playSound(null, center.x, center.y, center.z,
				SoundEvents.BLOCK_AMETHYST_BLOCK_PLACE, SoundCategory.PLAYERS, 0.8f, 1.55f);
		world.playSound(null, center.x, center.y, center.z,
				SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.45f, 1.85f);
	}

	/**
	 * Removes an entity from frozen state because a player is grabbing it again.
	 * Returns the entity's original pre-freeze noGravity flag.
	 */
	public static boolean unfreezeForGrab(ServerWorld world, Entity entity) {
		FrozenEntitiesState.FrozenRecord record = getState(world).remove(entity.getUuid());

		if (entity instanceof GrabbedBlockEntity blockEnt) {
			blockEnt.setFrozen(false);
		}
		if (record != null) {
			if (entity instanceof MobEntity mob) {
				mob.setAiDisabled(record.originalAiDisabled());
			}
			return record.originalNoGravity();
		}
		return entity.hasNoGravity();
	}

	/**
	 * Completely unfreezes an entity in-place so it resumes normal physics/gravity.
	 */
	public static boolean unfreezeCompletely(ServerWorld world, Entity entity) {
		boolean wasBlockFrozen = (entity instanceof GrabbedBlockEntity b && b.isFrozen());
		FrozenEntitiesState.FrozenRecord record = getState(world).remove(entity.getUuid());
		if (record == null && !wasBlockFrozen) {
			return false;
		}

		if (entity instanceof GrabbedBlockEntity blockEnt) {
			blockEnt.setFrozen(false);
			// Release with gravity enabled so floating blocks fall realistically and snap onto the grid on impact
			blockEnt.launch(null, Vec3d.ZERO);
		} else {
			boolean origNoGravity = record != null && record.originalNoGravity();
			entity.setNoGravity(origNoGravity);
			if (entity instanceof MobEntity mob && record != null) {
				mob.setAiDisabled(record.originalAiDisabled());
			}
			entity.fallDistance = 0.0f;
			entity.velocityModified = true;
		}

		Vec3d center = entity.getBoundingBox().getCenter();
		world.spawnParticles(CYAN_STASIS, center.x, center.y, center.z, 14, 0.35, 0.35, 0.35, 0.04);
		world.playSound(null, center.x, center.y, center.z,
				SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 0.5f, 1.65f);
		world.playSound(null, center.x, center.y, center.z,
				SoundEvents.BLOCK_AMETHYST_BLOCK_BREAK, SoundCategory.PLAYERS, 0.65f, 1.3f);
		return true;
	}

	public static void tickWorld(ServerWorld world) {
		FrozenEntitiesState state = getState(world);
		Map<UUID, FrozenEntitiesState.FrozenRecord> entries = state.getEntries();
		if (entries.isEmpty()) {
			return;
		}

		List<UUID> toRemove = null;
		boolean showShimmer = (world.getTime() % 16 == 0);

		for (Map.Entry<UUID, FrozenEntitiesState.FrozenRecord> entry : entries.entrySet()) {
			UUID uuid = entry.getKey();
			Entity entity = world.getEntity(uuid);
			if (entity == null) {
				// Entity is in an unloaded chunk; keep persisted until loaded again
				continue;
			}
			if (entity.isRemoved() || !entity.isAlive()) {
				if (toRemove == null) toRemove = new ArrayList<>();
				toRemove.add(uuid);
				continue;
			}

			FrozenEntitiesState.FrozenRecord r = entry.getValue();
			entity.setNoGravity(true);
			entity.setVelocity(Vec3d.ZERO);
			entity.fallDistance = 0.0f;

			if (entity.squaredDistanceTo(r.x(), r.y(), r.z()) > 1.0E-4) {
				entity.setPosition(r.x(), r.y(), r.z());
				entity.velocityModified = true;
			}

			if (entity instanceof GrabbedBlockEntity blockEnt) {
				if (!blockEnt.isFrozen()) {
					blockEnt.setFrozen(true);
				}
				blockEnt.setBlockYaw(r.yaw());
				blockEnt.setBlockPitch(r.pitch());
			} else {
				entity.setYaw(r.yaw());
				entity.setPitch(r.pitch());
				if (entity instanceof LivingEntity living) {
					living.setHeadYaw(r.yaw());
					living.setBodyYaw(r.yaw());
				}
				if (entity instanceof MobEntity mob && !mob.isAiDisabled()) {
					mob.setAiDisabled(true);
				}
			}

			if (showShimmer) {
				Vec3d center = entity.getBoundingBox().getCenter();
				world.spawnParticles(CYAN_STASIS, center.x, center.y, center.z, 1, 0.3, 0.3, 0.3, 0.0);
			}
		}

		if (toRemove != null) {
			for (UUID deadUuid : toRemove) {
				state.remove(deadUuid);
			}
		}
	}
}
