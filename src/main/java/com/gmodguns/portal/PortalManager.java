package com.gmodguns.portal;

import com.gmodguns.entity.GrabbedBlockEntity;
import com.gmodguns.entity.PortalEntity;
import com.gmodguns.entity.PortalProjectileEntity;
import com.gmodguns.item.PortalGunItem;
import com.gmodguns.network.ModNetworking;
import com.gmodguns.physics.FreezeManager;
import com.gmodguns.physics.GrabManager;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PortalManager {
	private static final double PROJECTILE_SPEED = 4.8;
	private static final double MAX_EXIT_SPEED = 4.8;
	private static final double MIN_WALL_EXIT_SPEED = 0.55;
	private static final double MIN_FLOOR_EXIT_SPEED = 0.72;
	private static final int SAME_EXIT_COOLDOWN_TICKS = 8;
	private static final int ANY_PORTAL_MIN_COOLDOWN_TICKS = 1;

	private static final Set<Block> NON_PORTALABLE_BLOCKS = Set.of(
			Blocks.BEDROCK,
			Blocks.BARRIER,
			Blocks.COMMAND_BLOCK,
			Blocks.CHAIN_COMMAND_BLOCK,
			Blocks.REPEATING_COMMAND_BLOCK,
			Blocks.STRUCTURE_BLOCK,
			Blocks.STRUCTURE_VOID,
			Blocks.JIGSAW,
			Blocks.END_PORTAL,
			Blocks.END_PORTAL_FRAME,
			Blocks.END_GATEWAY,
			Blocks.NETHER_PORTAL
	);

	private static final class PortalPair {
		@Nullable UUID blueUuid;
		@Nullable RegistryKey<World> blueWorld;
		@Nullable UUID orangeUuid;
		@Nullable RegistryKey<World> orangeWorld;
	}

	private static final class PortalLock {
		final UUID exitPortalUuid;
		int samePortalTicks;
		int anyPortalTicks;

		PortalLock(UUID exitPortalUuid, int samePortalTicks, int anyPortalTicks) {
			this.exitPortalUuid = exitPortalUuid;
			this.samePortalTicks = samePortalTicks;
			this.anyPortalTicks = anyPortalTicks;
		}
	}

	private static final class PlayerMotionHistory {
		Vec3d lastPos;
		final Vec3d[] recentVels = new Vec3d[]{Vec3d.ZERO, Vec3d.ZERO, Vec3d.ZERO, Vec3d.ZERO};
		int index = 0;
		double carriedLoopSpeed = 0.0;
		int loopGraceTicks = 0;

		PlayerMotionHistory(Vec3d pos) {
			this.lastPos = pos;
		}

		void record(Vec3d vel) {
			this.recentVels[this.index] = vel;
			this.index = (this.index + 1) % this.recentVels.length;
		}

		Vec3d getPeakRecentVelocity() {
			Vec3d best = Vec3d.ZERO;
			double bestSq = 0.0;
			for (Vec3d v : this.recentVels) {
				double sq = v.lengthSquared();
				if (sq > bestSq) {
					bestSq = sq;
					best = v;
				}
			}
			return best;
		}
	}

	private static final Map<UUID, PortalPair> PLAYER_PORTALS = new ConcurrentHashMap<>();
	private static final Map<UUID, PortalLock> TELEPORT_LOCKS = new ConcurrentHashMap<>();
	private static final Map<UUID, PlayerMotionHistory> PLAYER_MOTION = new ConcurrentHashMap<>();

	private PortalManager() {
	}

	public static void tickServer(MinecraftServer server) {
		Iterator<Map.Entry<UUID, PortalLock>> it = TELEPORT_LOCKS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, PortalLock> entry = it.next();
			PortalLock lock = entry.getValue();
			lock.samePortalTicks--;
			if (lock.anyPortalTicks > 0) {
				lock.anyPortalTicks--;
			}
			if (lock.samePortalTicks <= 0 && lock.anyPortalTicks <= 0) {
				it.remove();
			}
		}

		// Track server-side per-tick player displacement in a 4-tick rolling peak buffer
		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			UUID uuid = player.getUuid();
			Vec3d current = player.getPos();
			PlayerMotionHistory hist = PLAYER_MOTION.get(uuid);
			if (hist == null) {
				PLAYER_MOTION.put(uuid, new PlayerMotionHistory(current));
				continue;
			}

			Vec3d delta = current.subtract(hist.lastPos);
			hist.lastPos = current;
			if (delta.lengthSquared() < 144.0) {
				hist.record(delta);
			}
			if (hist.loopGraceTicks > 0) {
				hist.loopGraceTicks--;
				if (player.isOnGround() && hist.loopGraceTicks < 18) {
					hist.carriedLoopSpeed = 0.0;
					hist.loopGraceTicks = 0;
				}
			} else {
				hist.carriedLoopSpeed = 0.0;
			}
		}
	}

	public static void handleFirePortal(ServerPlayerEntity player, PortalColor color) {
		if (player.isSpectator() || !player.isAlive()) {
			return;
		}
		if (!(player.getMainHandStack().getItem() instanceof PortalGunItem)) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		Vec3d eyePos = player.getEyePos();
		Vec3d look = player.getRotationVec(1.0f).normalize();

		// Aim precisely at the crosshair target point from the gun barrel offset
		BlockHitResult aimHit = world.raycast(new RaycastContext(
				eyePos,
				eyePos.add(look.multiply(96.0)),
				RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.ANY,
				player
		));
		Vec3d aimTarget = (aimHit.getType() == HitResult.Type.BLOCK) ? aimHit.getPos() : eyePos.add(look.multiply(96.0));

		Vec3d right = look.crossProduct(new Vec3d(0.0, 1.0, 0.0));
		if (right.lengthSquared() < 1.0E-4) {
			right = new Vec3d(1.0, 0.0, 0.0);
		} else {
			right = right.normalize();
		}

		Vec3d spawnPos = eyePos.add(look.multiply(0.65)).add(right.multiply(0.18)).add(0.0, -0.12, 0.0);
		Vec3d shotDir = aimTarget.subtract(spawnPos);
		if (shotDir.lengthSquared() < 0.25) {
			// Very close to wall: spawn right at eyePos so raycast hits cleanly
			spawnPos = eyePos;
			shotDir = look;
		} else {
			shotDir = shotDir.normalize();
		}

		Direction shooterOrientation = player.getHorizontalFacing().getOpposite();
		PortalProjectileEntity projectile = PortalProjectileEntity.create(
				world,
				player.getUuid(),
				color,
				spawnPos,
				shotDir.multiply(PROJECTILE_SPEED),
				shooterOrientation
		);
		world.spawnEntity(projectile);

		boolean isOrange = (color == PortalColor.ORANGE);
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.55f, isOrange ? 1.15f : 1.55f);
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.7f, isOrange ? 0.95f : 1.45f);
	}

	public static boolean tryPlacePortal(ServerWorld world, UUID ownerUuid, PortalColor color,
										 BlockPos hitBlockPos, Vec3d hitPos, Direction face,
										 Direction shooterOrientation) {
		if (!isPortalableBlock(world, hitBlockPos, face)) {
			return false;
		}

		Vec3d portalCenter = computePortalPlacement(world, hitBlockPos, hitPos, face);
		if (portalCenter == null) {
			return false;
		}

		MinecraftServer server = world.getServer();
		PortalPair pair = PLAYER_PORTALS.computeIfAbsent(ownerUuid, k -> new PortalPair());

		// Prevent placing directly on top of the player's opposite-color portal
		PortalEntity partner = getPortal(server, pair, color.opposite());
		if (partner != null && partner.getWorld() == world && partner.getPos().squaredDistanceTo(portalCenter) < 1.35) {
			return false;
		}

		// Replace any previous portal of the same color owned by this player
		PortalEntity oldSame = getPortal(server, pair, color);
		if (oldSame != null && oldSame.getWorld() instanceof ServerWorld oldWorld) {
			oldSame.collapse(oldWorld);
		}

		PortalEntity newPortal = PortalEntity.create(
				world,
				portalCenter,
				face,
				shooterOrientation,
				color,
				ownerUuid
		);
		world.spawnEntity(newPortal);

		if (color == PortalColor.ORANGE) {
			pair.orangeUuid = newPortal.getUuid();
			pair.orangeWorld = world.getRegistryKey();
		} else {
			pair.blueUuid = newPortal.getUuid();
			pair.blueWorld = world.getRegistryKey();
		}

		partner = getPortal(server, pair, color.opposite());
		boolean linked = (partner != null && !partner.isRemoved());
		newPortal.setLinked(linked);
		if (partner != null) {
			partner.setLinked(true);
		}

		world.spawnParticles(color.getDustParticle(), portalCenter.x, portalCenter.y, portalCenter.z, 22, 0.45, 0.55, 0.45, 0.04);
		world.playSound(null, portalCenter.x, portalCenter.y, portalCenter.z,
				SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 0.65f, color == PortalColor.ORANGE ? 1.3f : 1.7f);
		return true;
	}

	private static boolean isPortalableBlock(ServerWorld world, BlockPos pos, Direction face) {
		BlockState state = world.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty()) {
			return false;
		}
		if (NON_PORTALABLE_BLOCKS.contains(state.getBlock())) {
			return false;
		}
		if (state.getHardness(world, pos) < 0.0f) {
			return false;
		}
		return state.isSideSolidFullSquare(world, pos, face);
	}

	@Nullable
	private static Vec3d computePortalPlacement(ServerWorld world, BlockPos hitBlock, Vec3d hitPos, Direction face) {
		BlockPos frontPos = hitBlock.offset(face);
		if (!isClearForPortal(world, frontPos)) {
			return null;
		}

		// Plaqué à exactement 0.02 bloc de la face du bloc
		double eps = 0.02;
		if (face == Direction.UP) {
			return new Vec3d(hitBlock.getX() + 0.5, hitBlock.getY() + 1.0 + eps, hitBlock.getZ() + 0.5);
		}
		if (face == Direction.DOWN) {
			return new Vec3d(hitBlock.getX() + 0.5, hitBlock.getY() - eps, hitBlock.getZ() + 0.5);
		}

		// Wall portal: require 2 blocks high of clear front space AND solid backing surface
		boolean upperOk = isClearForPortal(world, frontPos.up()) && isPortalableBlock(world, hitBlock.up(), face);
		boolean lowerOk = isClearForPortal(world, frontPos.down()) && isPortalableBlock(world, hitBlock.down(), face);

		double centerY;
		if (upperOk && (!lowerOk || (hitPos.y - hitBlock.getY()) >= 0.45)) {
			centerY = hitBlock.getY() + 1.0;
		} else if (lowerOk) {
			centerY = hitBlock.getY();
		} else {
			return null;
		}

		double cx = hitBlock.getX() + 0.5;
		double cz = hitBlock.getZ() + 0.5;
		return switch (face) {
			case NORTH -> new Vec3d(cx, centerY, hitBlock.getZ() - eps);
			case SOUTH -> new Vec3d(cx, centerY, hitBlock.getZ() + 1.0 + eps);
			case WEST -> new Vec3d(hitBlock.getX() - eps, centerY, cz);
			case EAST -> new Vec3d(hitBlock.getX() + 1.0 + eps, centerY, cz);
			default -> null;
		};
	}

	private static boolean isClearForPortal(ServerWorld world, BlockPos pos) {
		BlockState s = world.getBlockState(pos);
		return s.isAir() || (s.isReplaceable() && s.getFluidState().isEmpty()) || s.getCollisionShape(world, pos).isEmpty();
	}

	public static void handleClearPortals(ServerPlayerEntity player) {
		PortalPair pair = PLAYER_PORTALS.remove(player.getUuid());
		if (pair == null) {
			player.getServerWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.35f, 1.5f);
			return;
		}

		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		boolean closedAny = false;
		if (pair.blueUuid != null && pair.blueWorld != null) {
			ServerWorld w = server.getWorld(pair.blueWorld);
			if (w != null && w.getEntity(pair.blueUuid) instanceof PortalEntity p) {
				p.collapse(w);
				closedAny = true;
			}
		}
		if (pair.orangeUuid != null && pair.orangeWorld != null) {
			ServerWorld w = server.getWorld(pair.orangeWorld);
			if (w != null && w.getEntity(pair.orangeUuid) instanceof PortalEntity p) {
				p.collapse(w);
				closedAny = true;
			}
		}
		if (closedAny) {
			player.getServerWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 0.55f, 1.4f);
		}
	}

	public static void ensureRegistered(ServerWorld world, PortalEntity portal) {
		UUID owner = portal.getOwnerUuid();
		if (owner == null) {
			return;
		}
		PortalPair pair = PLAYER_PORTALS.computeIfAbsent(owner, k -> new PortalPair());
		if (portal.getColor() == PortalColor.ORANGE) {
			if (pair.orangeUuid == null) {
				pair.orangeUuid = portal.getUuid();
				pair.orangeWorld = world.getRegistryKey();
			}
		} else {
			if (pair.blueUuid == null) {
				pair.blueUuid = portal.getUuid();
				pair.blueWorld = world.getRegistryKey();
			}
		}
		PortalEntity partner = getPortal(world.getServer(), pair, portal.getColor().opposite());
		boolean shouldLink = (partner != null && !partner.isRemoved());
		if (portal.isLinked() != shouldLink) {
			portal.setLinked(shouldLink);
		}
		if (partner != null && !partner.isLinked()) {
			partner.setLinked(true);
		}
	}

	public static void onPortalRemoved(ServerWorld world, PortalEntity portal) {
		UUID owner = portal.getOwnerUuid();
		if (owner == null) {
			return;
		}
		PortalPair pair = PLAYER_PORTALS.get(owner);
		if (pair == null) {
			return;
		}
		if (portal.getColor() == PortalColor.ORANGE && portal.getUuid().equals(pair.orangeUuid)) {
			pair.orangeUuid = null;
			pair.orangeWorld = null;
		} else if (portal.getColor() == PortalColor.BLUE && portal.getUuid().equals(pair.blueUuid)) {
			pair.blueUuid = null;
			pair.blueWorld = null;
		}
		PortalEntity partner = getPortal(world.getServer(), pair, portal.getColor().opposite());
		if (partner != null) {
			partner.setLinked(false);
		}
	}

	public static void tickPortalTeleport(ServerWorld world, PortalEntity entry) {
		UUID owner = entry.getOwnerUuid();
		if (owner == null) {
			return;
		}
		PortalPair pair = PLAYER_PORTALS.get(owner);
		if (pair == null) {
			entry.setLinked(false);
			return;
		}
		PortalEntity exit = getPortal(world.getServer(), pair, entry.getColor().opposite());
		if (exit == null || exit.isRemoved() || !(exit.getWorld() instanceof ServerWorld exitWorld)) {
			if (entry.isLinked()) {
				entry.setLinked(false);
			}
			return;
		}
		if (!entry.isLinked()) {
			entry.setLinked(true);
		}

		Box trigger = entry.getTriggerBox();
		// Swept check prevents fast entities (arrows, launched blocks, high-speed falling players) from tunneling through
		Box broadSearch = trigger.expand(5.5);
		List<Entity> candidates = world.getOtherEntities(entry, broadSearch, entity -> {
			if (!canTeleportEntity(entity)) {
				return false;
			}
			if (entity.getBoundingBox().intersects(trigger)) {
				return true;
			}
			Vec3d currCenter = entity.getBoundingBox().getCenter();
			Vec3d prevCenter;
			if (entity instanceof ServerPlayerEntity sp && PLAYER_MOTION.containsKey(sp.getUuid())) {
				prevCenter = PLAYER_MOTION.get(sp.getUuid()).lastPos.add(0.0, entity.getHeight() * 0.5, 0.0);
			} else {
				prevCenter = new Vec3d(entity.prevX, entity.prevY + entity.getHeight() * 0.5, entity.prevZ);
			}
			return trigger.expand(0.35).raycast(prevCenter, currCenter).isPresent();
		});
		if (candidates.isEmpty()) {
			return;
		}

		Direction entryFace = entry.getFacing();
		Direction exitFace = exit.getFacing();
		Vec3d nIn = Vec3d.of(entryFace.getVector());
		Vec3d nOut = Vec3d.of(exitFace.getVector());

		for (Entity entity : candidates) {
			PortalLock lock = TELEPORT_LOCKS.get(entity.getUuid());
			if (lock != null) {
				if (lock.anyPortalTicks > 0) {
					continue;
				}
				if (lock.samePortalTicks > 0 && lock.exitPortalUuid.equals(entry.getUuid())) {
					continue;
				}
			}
			if (FreezeManager.isFrozen(world, entity) || GrabManager.isEntityHeldByAnyone(entity.getUuid())) {
				continue;
			}

			Vec3d incomingVel = getTrueIncomingVelocity(entity);

			// Component projected along the entry portal's inward normal ("Speedy thing goes in, speedy thing comes out")
			double normalEntrySpeed = Math.max(0.0, -incomingVel.dotProduct(nIn));
			if (entryFace == Direction.UP && entity.fallDistance > 0.5f) {
				double fallSpeed = Math.sqrt(2.0 * 0.08 * entity.fallDistance);
				normalEntrySpeed = Math.max(normalEntrySpeed, fallSpeed);
			}

			double conservedSpeed = Math.max(normalEntrySpeed, incomingVel.length());

			// Accumulate true falling loop momentum for players chaining vertical passes (floor -> ceiling -> floor -> wall!)
			if (entity instanceof ServerPlayerEntity sp) {
				PlayerMotionHistory hist = PLAYER_MOTION.computeIfAbsent(sp.getUuid(), k -> new PlayerMotionHistory(sp.getPos()));
				if (hist.loopGraceTicks > 0 && hist.carriedLoopSpeed > 0.0) {
					double loopBoost = (entryFace == Direction.UP) ? 0.45 : 0.15;
					conservedSpeed = Math.max(conservedSpeed, hist.carriedLoopSpeed + loopBoost);
				}
			}

			double minExitSpeed = (exitFace == Direction.UP) ? MIN_FLOOR_EXIT_SPEED : MIN_WALL_EXIT_SPEED;
			double exitSpeed = MathHelper.clamp(conservedSpeed, minExitSpeed, MAX_EXIT_SPEED);

			Vec3d exitVel = nOut.multiply(exitSpeed);
			if (exitFace.getAxis().isHorizontal()) {
				// Strong ballistic launch arc on high-speed horizontal wall flings (counters vanilla 0.91 air drag)
				double lift = Math.min(0.95, 0.18 + exitSpeed * 0.16);
				exitVel = exitVel.add(0.0, lift, 0.0);
			}

			Vec3d exitPos = computeExitPosition(exit, exitFace, entity);
			float newYaw = computeExitYaw(entity.getYaw(), entryFace, exitFace, exit.getOrientation());
			float newPitch = computeExitPitch(entity.getPitch(), entryFace, exitFace);

			TELEPORT_LOCKS.put(entity.getUuid(), new PortalLock(exit.getUuid(), SAME_EXIT_COOLDOWN_TICKS, ANY_PORTAL_MIN_COOLDOWN_TICKS));
			entity.fallDistance = 0.0f;

			if (entity instanceof ServerPlayerEntity serverPlayer) {
				PlayerMotionHistory hist = PLAYER_MOTION.computeIfAbsent(serverPlayer.getUuid(), k -> new PlayerMotionHistory(exitPos));
				hist.lastPos = exitPos;
				hist.record(exitVel);
				// Keep loop momentum alive while airborne (allows ceiling->floor acceleration and mid-fall redirect to wall!)
				hist.carriedLoopSpeed = exitSpeed;
				hist.loopGraceTicks = 45;

				serverPlayer.teleport(exitWorld, exitPos.x, exitPos.y, exitPos.z, newYaw, newPitch);
				serverPlayer.setVelocity(exitVel);
				serverPlayer.velocityModified = true;
				ModNetworking.sendPortalVelocity(serverPlayer, exitVel);
			} else if (world == exitWorld) {
				entity.refreshPositionAndAngles(exitPos.x, exitPos.y, exitPos.z, newYaw, newPitch);
				if (entity instanceof LivingEntity living) {
					living.setHeadYaw(newYaw);
					living.setBodyYaw(newYaw);
				}
				entity.setVelocity(exitVel);
				entity.velocityModified = true;
				if (entity instanceof GrabbedBlockEntity blockEnt && !blockEnt.isLaunched()) {
					blockEnt.launch(owner, exitVel);
				}
			}

			DustParticleEffect entryP = entry.getColor().getDustParticle();
			DustParticleEffect exitP = exit.getColor().getDustParticle();
			world.spawnParticles(entryP, entry.getX(), entry.getY(), entry.getZ(), 14, 0.4, 0.5, 0.4, 0.05);
			exitWorld.spawnParticles(exitP, exit.getX(), exit.getY(), exit.getZ(), 16, 0.4, 0.5, 0.4, 0.06);
			exitWorld.playSound(null, exit.getX(), exit.getY(), exit.getZ(),
					SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.7f, 1.35f);
			if (exitSpeed > 2.2) {
				exitWorld.playSound(null, exit.getX(), exit.getY(), exit.getZ(),
						SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, SoundCategory.PLAYERS, 0.65f, 1.25f);
			}
		}
	}

	private static boolean canTeleportEntity(Entity entity) {
		if (entity instanceof PortalEntity || entity instanceof PortalProjectileEntity) {
			return false;
		}
		return entity.isAlive() && !entity.isSpectator();
	}

	private static Vec3d getTrueIncomingVelocity(Entity entity) {
		if (entity instanceof ServerPlayerEntity player) {
			PlayerMotionHistory hist = PLAYER_MOTION.get(player.getUuid());
			if (hist != null) {
				Vec3d peak = hist.getPeakRecentVelocity();
				Vec3d vanilla = player.getVelocity();
				return peak.lengthSquared() >= vanilla.lengthSquared() ? peak : vanilla;
			}
		}
		return entity.getVelocity();
	}

	private static Vec3d computeExitPosition(PortalEntity exit, Direction exitFace, Entity entity) {
		Vec3d center = exit.getPos();
		Vec3d nOut = Vec3d.of(exitFace.getVector());
		double pushOut = Math.max(0.55, entity.getWidth() * 0.65 + 0.35);

		if (exitFace == Direction.UP) {
			return new Vec3d(center.x, center.y + 0.24, center.z);
		}
		if (exitFace == Direction.DOWN) {
			return new Vec3d(center.x, center.y - entity.getHeight() - 0.32, center.z);
		}
		double exitY = (entity instanceof PlayerEntity || entity.getHeight() >= 1.5f)
				? center.y - 0.92
				: center.y - entity.getHeight() * 0.5;
		return new Vec3d(center.x + nOut.x * pushOut, exitY, center.z + nOut.z * pushOut);
	}

	private static float computeExitYaw(float currentYaw, Direction entryFace, Direction exitFace, Direction exitOrientation) {
		if (entryFace.getAxis().isHorizontal() && exitFace.getAxis().isHorizontal()) {
			float inYaw = entryFace.getOpposite().asRotation();
			float outYaw = exitFace.asRotation();
			return MathHelper.wrapDegrees(currentYaw + (outYaw - inYaw));
		}
		if (exitFace.getAxis().isHorizontal()) {
			return exitFace.asRotation();
		}
		if (entryFace.getAxis().isHorizontal() && exitFace.getAxis().isVertical()) {
			return exitOrientation.asRotation();
		}
		return currentYaw;
	}

	private static float computeExitPitch(float currentPitch, Direction entryFace, Direction exitFace) {
		if (entryFace.getAxis().isVertical() && exitFace.getAxis().isHorizontal()) {
			// Smoothly level extreme looking-down pitch when flung horizontally out of a wall portal
			return MathHelper.clamp(currentPitch, -45.0f, 35.0f);
		}
		return currentPitch;
	}

	@Nullable
	private static PortalEntity getPortal(@Nullable MinecraftServer server, PortalPair pair, PortalColor color) {
		if (server == null) return null;
		UUID uuid = (color == PortalColor.ORANGE) ? pair.orangeUuid : pair.blueUuid;
		RegistryKey<World> worldKey = (color == PortalColor.ORANGE) ? pair.orangeWorld : pair.blueWorld;
		if (uuid == null || worldKey == null) return null;
		ServerWorld w = server.getWorld(worldKey);
		if (w == null) return null;
		Entity e = w.getEntity(uuid);
		return (e instanceof PortalEntity portal && !portal.isRemoved()) ? portal : null;
	}

	public static boolean shouldPreventFallDamage(LivingEntity entity) {
		if (!(entity.getWorld() instanceof ServerWorld world)) {
			return false;
		}
		UUID uuid = entity.getUuid();
		if (TELEPORT_LOCKS.containsKey(uuid)) {
			return true;
		}
		if (entity instanceof ServerPlayerEntity) {
			PlayerMotionHistory hist = PLAYER_MOTION.get(uuid);
			if (hist != null && hist.loopGraceTicks > 0) {
				return true;
			}
		}
		// Prevent fall damage when grazing the solid block directly beneath/around an active linked portal
		List<PortalEntity> nearbyPortals = world.getEntitiesByClass(
				PortalEntity.class,
				entity.getBoundingBox().expand(1.5),
				PortalEntity::isLinked
		);
		return !nearbyPortals.isEmpty();
	}

	public static void handlePlayerDisconnect(ServerPlayerEntity player) {
		PLAYER_MOTION.remove(player.getUuid());
		TELEPORT_LOCKS.remove(player.getUuid());
	}

	public static void clearAll() {
		PLAYER_PORTALS.clear();
		TELEPORT_LOCKS.clear();
		PLAYER_MOTION.clear();
	}
}
