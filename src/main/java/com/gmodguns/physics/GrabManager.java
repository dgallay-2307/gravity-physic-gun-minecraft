package com.gmodguns.physics;

import com.gmodguns.entity.GrabbedBlockEntity;
import com.gmodguns.entity.PortalEntity;
import com.gmodguns.entity.PortalProjectileEntity;
import com.gmodguns.item.GravityGunItem;
import com.gmodguns.item.PhysicsGunItem;
import com.gmodguns.network.ModNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.AreaEffectCloudEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MarkerEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.boss.dragon.EnderDragonPart;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Clearable;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class GrabManager {
	public static final double GRAVITY_GRAB_RANGE = 30.0;
	public static final double GRAVITY_PUNT_RANGE = 22.5;
	public static final double GRAVITY_LAUNCH_SPEED = 4.2;
	public static final double GRAVITY_PUNT_SPEED = 3.5;

	public static final double PHYSICS_GRAB_RANGE = 60.0;
	public static final double PHYSICS_MIN_DIST = 1.8;
	public static final double PHYSICS_MAX_DIST = 75.0;

	private static final double MAX_FLICK_THROW_SPEED = 6.5;
	private static final double FLICK_INERTIA_MULTIPLIER = 2.15;

	private static final DustParticleEffect ORANGE_ENERGY =
			new DustParticleEffect(new Vector3f(1.0f, 0.52f, 0.08f), 0.9f);

	private static final Map<UUID, HeldTarget> ACTIVE_GRABS = new ConcurrentHashMap<>();
	private static final List<LaunchedEntity> LAUNCHED_ENTITIES = new ArrayList<>();

	private GrabManager() {
	}

	public static final class HeldTarget {
		public final UUID playerUuid;
		public final RegistryKey<World> worldKey;
		public final UUID entityUuid;
		public final int entityId;
		public final GunType gunType;
		public double holdDistance;
		public final boolean wasNoGravity;
		public float targetYaw;
		public float targetPitch;
		public boolean rotationActive;
		@Nullable
		public Vec3d lastDesiredCenter;
		private final Vec3d[] recentVelocities = new Vec3d[]{Vec3d.ZERO, Vec3d.ZERO, Vec3d.ZERO};
		private int velocityIndex = 0;

		public HeldTarget(UUID playerUuid, RegistryKey<World> worldKey, Entity entity, GunType gunType,
						  double holdDistance, boolean originalNoGravity) {
			this.playerUuid = playerUuid;
			this.worldKey = worldKey;
			this.entityUuid = entity.getUuid();
			this.entityId = entity.getId();
			this.gunType = gunType;
			this.holdDistance = holdDistance;
			this.wasNoGravity = originalNoGravity;
			if (entity instanceof GrabbedBlockEntity blockEnt) {
				this.targetYaw = blockEnt.getBlockYaw();
				this.targetPitch = blockEnt.getBlockPitch();
			} else {
				this.targetYaw = entity.getYaw();
				this.targetPitch = entity.getPitch();
			}
			this.rotationActive = false;
			this.lastDesiredCenter = null;
		}

		public void recordMotionSample(Vec3d sample) {
			this.recentVelocities[this.velocityIndex] = sample;
			this.velocityIndex = (this.velocityIndex + 1) % this.recentVelocities.length;
		}

		public Vec3d computeReleaseVelocity() {
			Vec3d peak = Vec3d.ZERO;
			double peakSq = 0.0;
			Vec3d sum = Vec3d.ZERO;
			for (Vec3d v : this.recentVelocities) {
				sum = sum.add(v);
				double lenSq = v.lengthSquared();
				if (lenSq > peakSq) {
					peakSq = lenSq;
					peak = v;
				}
			}
			Vec3d avg = sum.multiply(1.0 / this.recentVelocities.length);
			// Blend peak recent flick with short average so whipping the mouse right before release feels snappy
			Vec3d blended = peak.multiply(0.7).add(avg.multiply(0.3));
			double speed = blended.length();
			if (speed < 0.08) {
				return Vec3d.ZERO;
			}
			Vec3d thrown = blended.multiply(FLICK_INERTIA_MULTIPLIER);
			double thrownSpeed = thrown.length();
			if (thrownSpeed > MAX_FLICK_THROW_SPEED) {
				thrown = thrown.normalize().multiply(MAX_FLICK_THROW_SPEED);
			}
			return thrown;
		}
	}

	private static final class LaunchedEntity {
		final UUID entityUuid;
		final UUID throwerUuid;
		final RegistryKey<World> worldKey;
		int ticksRemaining;
		Vec3d lastVelocity;

		LaunchedEntity(UUID entityUuid, UUID throwerUuid, RegistryKey<World> worldKey, int ticksRemaining, Vec3d initialVelocity) {
			this.entityUuid = entityUuid;
			this.throwerUuid = throwerUuid;
			this.worldKey = worldKey;
			this.ticksRemaining = ticksRemaining;
			this.lastVelocity = initialVelocity;
		}
	}

	public static boolean isHolding(UUID playerUuid) {
		return ACTIVE_GRABS.containsKey(playerUuid);
	}

	public static boolean isEntityHeldByAnyone(UUID entityUuid) {
		for (HeldTarget target : ACTIVE_GRABS.values()) {
			if (target.entityUuid.equals(entityUuid)) {
				return true;
			}
		}
		return false;
	}

	public static void handleGrabStart(ServerPlayerEntity player, GunType gunType) {
		if (player.isSpectator() || !player.isAlive()) {
			return;
		}
		if (!isHoldingGunItem(player, gunType)) {
			return;
		}
		if (ACTIVE_GRABS.containsKey(player.getUuid())) {
			releaseGrab(player, true);
			return;
		}

		ServerWorld world = player.getServerWorld();
		double range = (gunType == GunType.GRAVITY) ? GRAVITY_GRAB_RANGE : PHYSICS_GRAB_RANGE;
		Entity target = raycastAndAcquireTarget(player, world, range);

		if (target == null) {
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.4f, 1.55f);
			return;
		}

		// If the entity was previously frozen by the Physics Gun, unfreeze it and preserve its true original gravity
		boolean originalNoGravity;
		if (FreezeManager.isFrozen(world, target)) {
			originalNoGravity = FreezeManager.unfreezeForGrab(world, target);
		} else {
			originalNoGravity = target.hasNoGravity();
		}

		double defaultDistance;
		if (gunType == GunType.GRAVITY) {
			float sizeOffset = Math.max(target.getWidth(), target.getHeight()) * 0.7f;
			defaultDistance = MathHelper.clamp(3.0 + sizeOffset, 2.8, 5.5);
		} else {
			defaultDistance = MathHelper.clamp(
					player.getEyePos().distanceTo(target.getBoundingBox().getCenter()),
					PHYSICS_MIN_DIST,
					PHYSICS_GRAB_RANGE
			);
		}

		HeldTarget held = new HeldTarget(player.getUuid(), world.getRegistryKey(), target, gunType, defaultDistance, originalNoGravity);

		if (target instanceof GrabbedBlockEntity blockEnt) {
			blockEnt.setHeld(true);
		} else {
			target.setNoGravity(true);
			target.fallDistance = 0.0f;
		}

		ACTIVE_GRABS.put(player.getUuid(), held);

		Vec3d center = target.getBoundingBox().getCenter();
		if (gunType == GunType.GRAVITY) {
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 0.45f, 1.65f);
			world.playSound(null, target.getX(), target.getY(), target.getZ(),
					SoundEvents.BLOCK_PISTON_EXTEND, SoundCategory.PLAYERS, 0.4f, 1.4f);
			world.spawnParticles(ORANGE_ENERGY, center.x, center.y, center.z, 12, 0.35, 0.35, 0.35, 0.02);
		} else {
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 0.45f, 1.9f);
			world.playSound(null, target.getX(), target.getY(), target.getZ(),
					SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.85f, 1.35f);
			world.spawnParticles(FreezeManager.CYAN_STASIS, center.x, center.y, center.z, 14, 0.38, 0.38, 0.38, 0.02);
			world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 8, 0.3, 0.3, 0.3, 0.04);
		}

		ModNetworking.broadcastHoldState(world, player.getUuid(), true, target.getId(), gunType);
	}

	public static void releaseGrab(ServerPlayerEntity player, boolean playSound) {
		HeldTarget held = ACTIVE_GRABS.remove(player.getUuid());
		if (held == null) {
			return;
		}

		ServerWorld world = player.getServer() != null ? player.getServer().getWorld(held.worldKey) : null;
		if (world != null) {
			Entity entity = world.getEntity(held.entityUuid);
			Vec3d throwVel = held.computeReleaseVelocity();
			double throwSpeed = throwVel.length();

			if (entity != null && !entity.isRemoved()) {
				if (entity instanceof GrabbedBlockEntity blockEnt) {
					// Blocks now fall with gravity and inherit mouse-flick inertia, snapping to grid on landing
					blockEnt.launch(player.getUuid(), throwVel);
				} else {
					entity.setNoGravity(held.wasNoGravity);
					entity.setVelocity(throwVel);
					entity.velocityModified = true;
					entity.fallDistance = 0.0f;
					if (throwSpeed > 0.55) {
						LAUNCHED_ENTITIES.add(new LaunchedEntity(
								entity.getUuid(),
								player.getUuid(),
								world.getRegistryKey(),
								65,
								throwVel
						));
					}
				}
			}
			if (playSound) {
				if (throwSpeed > 0.85) {
					float pitch = (float) MathHelper.clamp(0.85 + throwSpeed * 0.2, 0.85, 1.55);
					world.playSound(null, player.getX(), player.getY(), player.getZ(),
							SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.55f, pitch);
				} else {
					world.playSound(null, player.getX(), player.getY(), player.getZ(),
							SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS,
							0.35f, held.gunType == GunType.PHYSICS ? 1.7f : 1.45f);
				}
			}
			ModNetworking.broadcastHoldState(world, player.getUuid(), false, -1, held.gunType);
		}
	}

	public static void handleGravityLaunch(ServerPlayerEntity player) {
		if (player.isSpectator() || !player.isAlive()) {
			return;
		}
		if (!isHoldingGunItem(player, GunType.GRAVITY)) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		HeldTarget held = ACTIVE_GRABS.remove(player.getUuid());
		Vec3d look = player.getRotationVec(1.0f).normalize();

		if (held != null && held.gunType == GunType.GRAVITY) {
			ServerWorld targetWorld = player.getServer() != null ? player.getServer().getWorld(held.worldKey) : world;
			Entity entity = targetWorld != null ? targetWorld.getEntity(held.entityUuid) : null;
			ModNetworking.broadcastHoldState(world, player.getUuid(), false, -1, GunType.GRAVITY);

			if (entity != null && !entity.isRemoved()) {
				Vec3d launchVel = look.multiply(GRAVITY_LAUNCH_SPEED);
				if (entity instanceof GrabbedBlockEntity blockEnt) {
					blockEnt.launch(player.getUuid(), launchVel);
				} else {
					entity.setNoGravity(held.wasNoGravity);
					entity.setVelocity(launchVel);
					entity.velocityModified = true;
					entity.fallDistance = 0.0f;
					LAUNCHED_ENTITIES.add(new LaunchedEntity(
							entity.getUuid(),
							player.getUuid(),
							targetWorld.getRegistryKey(),
							65,
							launchVel
					));
				}
				playLaunchEffects(world, player, entity.getBoundingBox().getCenter());
			}
			return;
		}

		// Classic Half-Life 2 Gravity Gun punt when not holding anything
		Entity puntTarget = raycastAndAcquireTarget(player, world, GRAVITY_PUNT_RANGE);
		if (puntTarget == null) {
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.3f, 1.35f);
			return;
		}

		if (FreezeManager.isFrozen(world, puntTarget)) {
			boolean origNoGravity = FreezeManager.unfreezeForGrab(world, puntTarget);
			puntTarget.setNoGravity(origNoGravity);
		}

		Vec3d puntVel = look.multiply(GRAVITY_PUNT_SPEED).add(0.0, 0.28, 0.0);
		if (puntTarget instanceof GrabbedBlockEntity blockEnt) {
			blockEnt.launch(player.getUuid(), puntVel);
		} else {
			puntTarget.setVelocity(puntVel);
			puntTarget.velocityModified = true;
			puntTarget.fallDistance = 0.0f;
			LAUNCHED_ENTITIES.add(new LaunchedEntity(
					puntTarget.getUuid(),
					player.getUuid(),
					world.getRegistryKey(),
					55,
					puntVel
			));
		}
		playLaunchEffects(world, player, puntTarget.getBoundingBox().getCenter());
	}

	public static void handlePhysicsScroll(ServerPlayerEntity player, double scrollDelta) {
		if (player.isSpectator() || !player.isAlive() || !isHoldingGunItem(player, GunType.PHYSICS)) {
			return;
		}
		HeldTarget held = ACTIVE_GRABS.get(player.getUuid());
		if (held == null || held.gunType != GunType.PHYSICS) {
			return;
		}

		double clampedDelta = MathHelper.clamp(scrollDelta, -3.0, 3.0);
		double step = Math.max(1.2, held.holdDistance * 0.12);
		double newDistance = MathHelper.clamp(held.holdDistance + clampedDelta * step, PHYSICS_MIN_DIST, PHYSICS_MAX_DIST);
		if (Math.abs(newDistance - held.holdDistance) > 0.01) {
			held.holdDistance = newDistance;
			player.getServerWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_AMETHYST_BLOCK_STEP, SoundCategory.PLAYERS,
					0.18f, clampedDelta > 0 ? 1.85f : 1.45f);
		}
	}

	public static void handlePhysicsRotate(ServerPlayerEntity player, float deltaYaw, float deltaPitch) {
		if (player.isSpectator() || !player.isAlive() || !isHoldingGunItem(player, GunType.PHYSICS)) {
			return;
		}
		HeldTarget held = ACTIVE_GRABS.get(player.getUuid());
		if (held == null || held.gunType != GunType.PHYSICS) {
			return;
		}

		float clampedYaw = MathHelper.clamp(deltaYaw, -45.0f, 45.0f);
		float clampedPitch = MathHelper.clamp(deltaPitch, -45.0f, 45.0f);
		held.targetYaw = MathHelper.wrapDegrees(held.targetYaw + clampedYaw);
		held.targetPitch = MathHelper.clamp(held.targetPitch + clampedPitch, -90.0f, 90.0f);
		held.rotationActive = true;

		ServerWorld world = player.getServer() != null ? player.getServer().getWorld(held.worldKey) : null;
		if (world != null) {
			Entity entity = world.getEntity(held.entityUuid);
			if (entity != null && !entity.isRemoved()) {
				applyRotation(entity, held.targetYaw, held.targetPitch);
			}
		}
	}

	public static void handlePhysicsFreeze(ServerPlayerEntity player) {
		if (player.isSpectator() || !player.isAlive() || !isHoldingGunItem(player, GunType.PHYSICS)) {
			return;
		}
		HeldTarget held = ACTIVE_GRABS.remove(player.getUuid());
		if (held == null || held.gunType != GunType.PHYSICS) {
			return;
		}

		ServerWorld world = player.getServer() != null ? player.getServer().getWorld(held.worldKey) : player.getServerWorld();
		ModNetworking.broadcastHoldState(world, player.getUuid(), false, -1, GunType.PHYSICS);

		Entity entity = world.getEntity(held.entityUuid);
		if (entity != null && !entity.isRemoved()) {
			if (held.rotationActive) {
				applyRotation(entity, held.targetYaw, held.targetPitch);
			}
			FreezeManager.freezeEntity(world, entity, held.wasNoGravity);
		}
	}

	public static void handlePhysicsUnfreezeRay(ServerPlayerEntity player) {
		if (player.isSpectator() || !player.isAlive() || !isHoldingGunItem(player, GunType.PHYSICS)) {
			return;
		}
		if (ACTIVE_GRABS.containsKey(player.getUuid())) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		Entity target = raycastEntityOnly(player, world, PHYSICS_GRAB_RANGE);
		if (target != null && FreezeManager.isFrozen(world, target)) {
			FreezeManager.unfreezeCompletely(world, target);
		} else {
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.3f, 1.65f);
		}
	}

	private static void applyRotation(Entity entity, float yaw, float pitch) {
		if (entity instanceof GrabbedBlockEntity blockEnt) {
			blockEnt.setBlockYaw(yaw);
			blockEnt.setBlockPitch(pitch);
		} else {
			entity.setYaw(yaw);
			entity.setPitch(pitch);
			if (entity instanceof LivingEntity living) {
				living.setHeadYaw(yaw);
				living.setBodyYaw(yaw);
			}
		}
	}

	private static void playLaunchEffects(ServerWorld world, ServerPlayerEntity player, Vec3d origin) {
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.65f, 0.6f);
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, SoundCategory.PLAYERS, 0.7f, 1.25f);
		world.spawnParticles(ORANGE_ENERGY, origin.x, origin.y, origin.z, 20, 0.45, 0.45, 0.45, 0.08);
		world.spawnParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 8, 0.25, 0.25, 0.25, 0.06);
	}

	@Nullable
	private static Entity raycastEntityOnly(ServerPlayerEntity player, ServerWorld world, double range) {
		Vec3d eyePos = player.getEyePos();
		Vec3d look = player.getRotationVec(1.0f);
		Vec3d endPos = eyePos.add(look.multiply(range));

		BlockHitResult blockHit = world.raycast(new RaycastContext(
				eyePos,
				endPos,
				RaycastContext.ShapeType.OUTLINE,
				RaycastContext.FluidHandling.NONE,
				player
		));

		double maxEntityDistSq = range * range;
		Vec3d entityEndPos = endPos;
		if (blockHit.getType() == HitResult.Type.BLOCK) {
			double blockDistSq = eyePos.squaredDistanceTo(blockHit.getPos());
			if (blockDistSq < maxEntityDistSq) {
				maxEntityDistSq = blockDistSq;
				entityEndPos = blockHit.getPos();
			}
		}

		Box searchBox = player.getBoundingBox().stretch(look.multiply(range)).expand(1.25);
		Entity bestEntity = null;
		double bestDistSq = maxEntityDistSq;

		for (Entity candidate : world.getOtherEntities(player, searchBox, e -> canGrabEntity(player, e))) {
			double expand = (candidate instanceof ItemEntity) ? 0.4 : 0.28;
			Box candidateBox = candidate.getBoundingBox().expand(expand);
			if (candidateBox.contains(eyePos)) {
				return candidate;
			}
			Optional<Vec3d> hit = candidateBox.raycast(eyePos, entityEndPos);
			if (hit.isPresent()) {
				double distSq = eyePos.squaredDistanceTo(hit.get());
				if (distSq < bestDistSq) {
					bestDistSq = distSq;
					bestEntity = candidate;
				}
			}
		}
		return bestEntity;
	}

	@Nullable
	private static Entity raycastAndAcquireTarget(ServerPlayerEntity player, ServerWorld world, double range) {
		Vec3d eyePos = player.getEyePos();
		Vec3d look = player.getRotationVec(1.0f);
		Vec3d endPos = eyePos.add(look.multiply(range));

		BlockHitResult blockHit = world.raycast(new RaycastContext(
				eyePos,
				endPos,
				RaycastContext.ShapeType.OUTLINE,
				RaycastContext.FluidHandling.NONE,
				player
		));

		double maxEntityDistSq = range * range;
		Vec3d entityEndPos = endPos;
		if (blockHit.getType() == HitResult.Type.BLOCK) {
			double blockDistSq = eyePos.squaredDistanceTo(blockHit.getPos());
			if (blockDistSq < maxEntityDistSq) {
				maxEntityDistSq = blockDistSq;
				entityEndPos = blockHit.getPos();
			}
		}

		Box searchBox = player.getBoundingBox().stretch(look.multiply(range)).expand(1.25);
		Entity bestEntity = null;
		double bestDistSq = maxEntityDistSq;

		for (Entity candidate : world.getOtherEntities(player, searchBox, e -> canGrabEntity(player, e))) {
			double expand = (candidate instanceof ItemEntity) ? 0.4 : 0.25;
			Box candidateBox = candidate.getBoundingBox().expand(expand);
			if (candidateBox.contains(eyePos)) {
				bestEntity = candidate;
				break;
			}
			Optional<Vec3d> hit = candidateBox.raycast(eyePos, entityEndPos);
			if (hit.isPresent()) {
				double distSq = eyePos.squaredDistanceTo(hit.get());
				if (distSq < bestDistSq) {
					bestDistSq = distSq;
					bestEntity = candidate;
				}
			}
		}

		if (bestEntity != null) {
			return bestEntity;
		}

		if (blockHit.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = blockHit.getBlockPos();
			BlockState state = world.getBlockState(pos);
			if (BlockGrabRules.canGrab(world, pos, state)) {
				return detachBlockAsEntity(world, pos, state);
			}
		}

		return null;
	}

	private static boolean canGrabEntity(ServerPlayerEntity player, Entity candidate) {
		if (candidate == player || !candidate.isAlive() || candidate.isSpectator()) {
			return false;
		}
		if (candidate instanceof PlayerEntity || candidate instanceof PortalEntity || candidate instanceof PortalProjectileEntity) {
			return false;
		}
		if (candidate instanceof EnderDragonEntity || candidate instanceof EnderDragonPart) {
			return false;
		}
		if (candidate instanceof AreaEffectCloudEntity || candidate instanceof MarkerEntity) {
			return false;
		}
		if (isEntityHeldByAnyone(candidate.getUuid())) {
			return false;
		}
		return true;
	}

	private static GrabbedBlockEntity detachBlockAsEntity(ServerWorld world, BlockPos pos, BlockState state) {
		NbtCompound beNbt = null;
		BlockEntity blockEntity = world.getBlockEntity(pos);
		if (blockEntity != null) {
			beNbt = blockEntity.createNbt();
			if (blockEntity instanceof Clearable clearable) {
				clearable.clear();
			}
		}

		world.removeBlock(pos, false);
		GrabbedBlockEntity entity = GrabbedBlockEntity.create(world, pos, state, beNbt);
		world.spawnEntity(entity);
		return entity;
	}

	public static void tickServer(MinecraftServer server) {
		tickActiveGrabs(server);
		tickLaunchedEntities(server);
		for (ServerWorld world : server.getWorlds()) {
			FreezeManager.tickWorld(world);
		}
	}

	private static void tickActiveGrabs(MinecraftServer server) {
		if (ACTIVE_GRABS.isEmpty()) {
			return;
		}

		Iterator<Map.Entry<UUID, HeldTarget>> it = ACTIVE_GRABS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, HeldTarget> entry = it.next();
			HeldTarget held = entry.getValue();
			ServerPlayerEntity player = server.getPlayerManager().getPlayer(held.playerUuid);
			ServerWorld targetWorld = server.getWorld(held.worldKey);

			if (player == null || !player.isAlive() || player.isSpectator()
					|| targetWorld == null || player.getServerWorld() != targetWorld
					|| !isHoldingGunItem(player, held.gunType)) {
				it.remove();
				cleanupDroppedTarget(targetWorld, held);
				continue;
			}

			Entity entity = targetWorld.getEntity(held.entityUuid);
			if (entity == null || !entity.isAlive() || entity.isRemoved()) {
				it.remove();
				ModNetworking.broadcastHoldState(targetWorld, held.playerUuid, false, -1, held.gunType);
				continue;
			}

			Vec3d eyePos = player.getEyePos();
			Vec3d look = player.getRotationVec(1.0f);
			Vec3d desiredCenter = eyePos.add(look.multiply(held.holdDistance));

			// Prevent shoving the held object deep into solid walls
			BlockHitResult wallCheck = targetWorld.raycast(new RaycastContext(
					eyePos,
					desiredCenter,
					RaycastContext.ShapeType.COLLIDER,
					RaycastContext.FluidHandling.NONE,
					player
			));
			if (wallCheck.getType() == HitResult.Type.BLOCK) {
				double dist = eyePos.distanceTo(wallCheck.getPos());
				double safeDist = Math.max(1.3, dist - Math.max(0.55, entity.getWidth() * 0.55));
				desiredCenter = eyePos.add(look.multiply(safeDist));
			}

			Vec3d currentCenter = entity.getBoundingBox().getCenter();
			Vec3d diff = desiredCenter.subtract(currentCenter);

			double maxSeparation = (held.gunType == GunType.PHYSICS) ? 95.0 : 45.0;
			if (diff.lengthSquared() > maxSeparation * maxSeparation) {
				it.remove();
				cleanupDroppedTarget(targetWorld, held);
				continue;
			}

			double gain = (held.gunType == GunType.PHYSICS) ? 0.62 : 0.55;
			double maxSpeed = (held.gunType == GunType.PHYSICS) ? 5.2 : 3.8;
			Vec3d velocity = diff.multiply(gain);
			if (velocity.lengthSquared() > maxSpeed * maxSpeed) {
				velocity = velocity.normalize().multiply(maxSpeed);
			}

			// Record throw inertia from both target swing delta and entity tracking velocity
			if (held.lastDesiredCenter != null) {
				Vec3d swingDelta = desiredCenter.subtract(held.lastDesiredCenter);
				if (swingDelta.lengthSquared() > 49.0) {
					swingDelta = swingDelta.normalize().multiply(7.0);
				}
				Vec3d sample = swingDelta.multiply(0.7).add(velocity.multiply(0.3));
				held.recordMotionSample(sample);
			}
			held.lastDesiredCenter = desiredCenter;

			entity.setNoGravity(true);
			entity.fallDistance = 0.0f;
			entity.setVelocity(velocity);
			entity.velocityModified = true;

			if (held.rotationActive) {
				applyRotation(entity, held.targetYaw, held.targetPitch);
			}

			if (entity instanceof MobEntity mob) {
				mob.getNavigation().stop();
			} else if (entity instanceof ItemEntity itemEntity) {
				itemEntity.setPickupDelay(10);
			}

			if (held.gunType == GunType.GRAVITY && server.getTicks() % 3 == 0) {
				targetWorld.spawnParticles(ORANGE_ENERGY, currentCenter.x, currentCenter.y, currentCenter.z, 2, 0.25, 0.25, 0.25, 0.01);
			} else if (held.gunType == GunType.PHYSICS && server.getTicks() % 2 == 0) {
				targetWorld.spawnParticles(FreezeManager.CYAN_STASIS, currentCenter.x, currentCenter.y, currentCenter.z, 2, 0.3, 0.3, 0.3, 0.01);
				if (server.getTicks() % 6 == 0) {
					targetWorld.spawnParticles(ParticleTypes.ELECTRIC_SPARK, currentCenter.x, currentCenter.y, currentCenter.z, 1, 0.25, 0.25, 0.25, 0.02);
				}
			}
		}
	}

	private static void cleanupDroppedTarget(@Nullable ServerWorld world, HeldTarget held) {
		if (world == null) {
			return;
		}
		Entity entity = world.getEntity(held.entityUuid);
		if (entity != null && !entity.isRemoved()) {
			Vec3d throwVel = held.computeReleaseVelocity();
			if (entity instanceof GrabbedBlockEntity blockEnt) {
				blockEnt.launch(held.playerUuid, throwVel);
			} else {
				entity.setNoGravity(held.wasNoGravity);
				entity.setVelocity(throwVel);
				entity.velocityModified = true;
				entity.fallDistance = 0.0f;
			}
		}
		ModNetworking.broadcastHoldState(world, held.playerUuid, false, -1, held.gunType);
	}

	private static void tickLaunchedEntities(MinecraftServer server) {
		if (LAUNCHED_ENTITIES.isEmpty()) {
			return;
		}

		Iterator<LaunchedEntity> it = LAUNCHED_ENTITIES.iterator();
		while (it.hasNext()) {
			LaunchedEntity tracked = it.next();
			tracked.ticksRemaining--;
			ServerWorld world = server.getWorld(tracked.worldKey);
			if (world == null || tracked.ticksRemaining <= 0) {
				it.remove();
				continue;
			}

			Entity projectile = world.getEntity(tracked.entityUuid);
			if (projectile == null || !projectile.isAlive() || projectile.isRemoved()) {
				it.remove();
				continue;
			}

			Vec3d currentVel = projectile.getVelocity();
			double prevSpeed = tracked.lastVelocity.length();
			double currSpeed = currentVel.length();
			Entity thrower = world.getEntity(tracked.throwerUuid);

			if (currSpeed > 0.5) {
				Box hitBox = projectile.getBoundingBox().stretch(currentVel).expand(0.35);
				List<LivingEntity> hitLiving = world.getEntitiesByClass(
						LivingEntity.class,
						hitBox,
						e -> e != projectile && e.isAlive() && !e.isSpectator()
								&& !(tracked.ticksRemaining > 60 && e.getUuid().equals(tracked.throwerUuid))
				);

				if (!hitLiving.isEmpty()) {
					float impactDamage = (float) MathHelper.clamp(currSpeed * 8.0, 2.0, 44.0);
					DamageSource source = world.getDamageSources().thrown(projectile, thrower);
					Vec3d knock = currentVel.normalize().multiply(MathHelper.clamp(currSpeed * 0.65, 0.5, 3.2));
					for (LivingEntity victim : hitLiving) {
						victim.damage(source, impactDamage);
						victim.addVelocity(knock.x, Math.max(0.25, knock.y * 0.5 + 0.25), knock.z);
						victim.velocityModified = true;
					}
					if (projectile instanceof LivingEntity livingProj) {
						livingProj.damage(source, impactDamage * 0.5f);
					}
					world.playSound(null, projectile.getX(), projectile.getY(), projectile.getZ(),
							SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS, 0.9f, 0.8f);
					it.remove();
					continue;
				}
			}

			if (projectile instanceof LivingEntity livingProj
					&& (projectile.horizontalCollision || projectile.verticalCollision)
					&& prevSpeed > 0.75) {
				float slamDamage = (float) MathHelper.clamp((prevSpeed - 0.4) * 9.0, 2.0, 22.0);
				DamageSource source = world.getDamageSources().thrown(projectile, thrower);
				livingProj.damage(source, slamDamage);
				world.playSound(null, projectile.getX(), projectile.getY(), projectile.getZ(),
						SoundEvents.ENTITY_PLAYER_BIG_FALL, SoundCategory.PLAYERS, 0.9f, 0.9f);
				it.remove();
				continue;
			}

			if (projectile.isOnGround() && currSpeed < 0.2) {
				it.remove();
				continue;
			}

			tracked.lastVelocity = currentVel;
		}
	}

	public static void handlePlayerDisconnect(ServerPlayerEntity player) {
		releaseGrab(player, false);
	}

	public static void syncAllHoldsToPlayer(ServerPlayerEntity joiningPlayer) {
		ServerWorld world = joiningPlayer.getServerWorld();
		for (HeldTarget held : ACTIVE_GRABS.values()) {
			if (held.worldKey.equals(world.getRegistryKey())) {
				ModNetworking.sendHoldStateToPlayer(joiningPlayer, held.playerUuid, true, held.entityId, held.gunType);
			}
		}
	}

	public static void clearAll() {
		ACTIVE_GRABS.clear();
		LAUNCHED_ENTITIES.clear();
	}

	private static boolean isHoldingGunItem(ServerPlayerEntity player, GunType gunType) {
		ItemStack main = player.getMainHandStack();
		if (gunType == GunType.GRAVITY) {
			return main.getItem() instanceof GravityGunItem;
		}
		return main.getItem() instanceof PhysicsGunItem;
	}
}
