package com.gmodguns.entity;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public class GrabbedBlockEntity extends Entity {
	private static final TrackedData<BlockState> BLOCK_STATE =
			DataTracker.registerData(GrabbedBlockEntity.class, TrackedDataHandlerRegistry.BLOCK_STATE);
	private static final TrackedData<Float> BLOCK_YAW =
			DataTracker.registerData(GrabbedBlockEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> BLOCK_PITCH =
			DataTracker.registerData(GrabbedBlockEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Boolean> FROZEN =
			DataTracker.registerData(GrabbedBlockEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> LAUNCHED =
			DataTracker.registerData(GrabbedBlockEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	@Nullable
	private NbtCompound blockEntityNbt;
	@Nullable
	private UUID throwerUuid;
	private boolean held = false;
	private int launchedTicks = 0;
	private int orphanTicks = 0;

	public float prevBlockYaw = 0.0f;
	public float prevBlockPitch = 0.0f;

	private int lerpSteps = 0;
	private double lerpX;
	private double lerpY;
	private double lerpZ;

	public GrabbedBlockEntity(EntityType<? extends GrabbedBlockEntity> type, World world) {
		super(type, world);
		this.intersectionChecked = true;
		this.setNoGravity(true);
	}

	public static GrabbedBlockEntity create(World world, BlockPos originPos, BlockState state, @Nullable NbtCompound blockEntityNbt) {
		GrabbedBlockEntity entity = new GrabbedBlockEntity(ModEntities.GRABBED_BLOCK, world);
		BlockState cleanState = state;
		if (cleanState.contains(Properties.WATERLOGGED) && cleanState.get(Properties.WATERLOGGED)) {
			cleanState = cleanState.with(Properties.WATERLOGGED, false);
		}
		entity.setBlockState(cleanState);
		entity.blockEntityNbt = blockEntityNbt != null ? blockEntityNbt.copy() : null;
		entity.setPosition(originPos.getX() + 0.5, originPos.getY(), originPos.getZ() + 0.5);
		entity.setVelocity(Vec3d.ZERO);
		entity.setNoGravity(true);
		entity.setHeld(true);
		return entity;
	}

	@Override
	protected void initDataTracker() {
		this.dataTracker.startTracking(BLOCK_STATE, Blocks.STONE.getDefaultState());
		this.dataTracker.startTracking(BLOCK_YAW, 0.0f);
		this.dataTracker.startTracking(BLOCK_PITCH, 0.0f);
		this.dataTracker.startTracking(FROZEN, false);
		this.dataTracker.startTracking(LAUNCHED, false);
	}

	public BlockState getBlockState() {
		return this.dataTracker.get(BLOCK_STATE);
	}

	public void setBlockState(BlockState state) {
		this.dataTracker.set(BLOCK_STATE, state != null ? state : Blocks.STONE.getDefaultState());
	}

	public float getBlockYaw() {
		return this.dataTracker.get(BLOCK_YAW);
	}

	public void setBlockYaw(float yaw) {
		this.dataTracker.set(BLOCK_YAW, MathHelper.wrapDegrees(yaw));
	}

	public float getBlockPitch() {
		return this.dataTracker.get(BLOCK_PITCH);
	}

	public void setBlockPitch(float pitch) {
		this.dataTracker.set(BLOCK_PITCH, MathHelper.clamp(pitch, -90.0f, 90.0f));
	}

	public boolean isFrozen() {
		return this.dataTracker.get(FROZEN);
	}

	public void setFrozen(boolean frozen) {
		this.dataTracker.set(FROZEN, frozen);
		if (frozen) {
			this.setLaunched(false);
			this.setHeld(false);
			this.setNoGravity(true);
			this.setVelocity(Vec3d.ZERO);
			this.velocityModified = true;
		}
	}

	public boolean isLaunched() {
		return this.dataTracker.get(LAUNCHED);
	}

	public void setLaunched(boolean launched) {
		this.dataTracker.set(LAUNCHED, launched);
	}

	public boolean isHeld() {
		return held;
	}

	public void setHeld(boolean held) {
		this.held = held;
		if (held) {
			this.orphanTicks = 0;
			this.launchedTicks = 0;
			this.setLaunched(false);
			this.setFrozen(false);
			this.setNoGravity(true);
		}
	}

	public void launch(UUID throwerUuid, Vec3d velocity) {
		this.held = false;
		this.throwerUuid = throwerUuid;
		this.launchedTicks = 0;
		this.setFrozen(false);
		this.setLaunched(true);
		this.setNoGravity(false);
		this.setVelocity(velocity);
		this.velocityModified = true;
	}

	@Override
	public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch, int interpolationSteps, boolean interpolate) {
		this.lerpX = x;
		this.lerpY = y;
		this.lerpZ = z;
		this.lerpSteps = Math.max(1, Math.min(interpolationSteps, 3));
	}

	@Override
	public void tick() {
		this.prevBlockYaw = this.getBlockYaw();
		this.prevBlockPitch = this.getBlockPitch();
		super.tick();

		if (this.getWorld().isClient) {
			if (this.lerpSteps > 0) {
				double nx = this.getX() + (this.lerpX - this.getX()) / this.lerpSteps;
				double ny = this.getY() + (this.lerpY - this.getY()) / this.lerpSteps;
				double nz = this.getZ() + (this.lerpZ - this.getZ()) / this.lerpSteps;
				this.lerpSteps--;
				this.setPosition(nx, ny, nz);
			}
			return;
		}

		if (this.isFrozen()) {
			this.setNoGravity(true);
			this.setVelocity(Vec3d.ZERO);
			this.fallDistance = 0.0f;
			return;
		}

		if (this.held) {
			this.setNoGravity(true);
			this.fallDistance = 0.0f;
			this.move(MovementType.SELF, this.getVelocity());
			this.setVelocity(this.getVelocity().multiply(0.85));
			return;
		}

		if (this.isLaunched()) {
			tickLaunched();
			return;
		}

		// Gently released or orphaned block: fall naturally under gravity and snap to grid on landing
		this.orphanTicks++;
		if (this.orphanTicks >= 1) {
			launch(this.throwerUuid, this.getVelocity());
		}
	}

	private void tickLaunched() {
		this.launchedTicks++;
		Vec3d vel = this.getVelocity();
		double speed = vel.length();

		// Apply gravity and subtle air drag
		if (!this.hasNoGravity()) {
			vel = vel.add(0.0, -0.045, 0.0);
		}
		vel = vel.multiply(0.99);

		// Check entity collisions along motion sweep before moving (only if moving fast enough to hurt)
		if (speed > 0.45 && this.getWorld() instanceof ServerWorld serverWorld) {
			Box sweepBox = this.getBoundingBox().stretch(vel).expand(0.25);
			List<LivingEntity> victims = serverWorld.getEntitiesByClass(
					LivingEntity.class,
					sweepBox,
					e -> e.isAlive() && !e.isSpectator() && !(this.launchedTicks <= 4 && e.getUuid().equals(this.throwerUuid))
			);

			if (!victims.isEmpty()) {
				Entity thrower = this.throwerUuid != null ? serverWorld.getEntity(this.throwerUuid) : null;
				DamageSource source = serverWorld.getDamageSources().thrown(this, thrower);
				float damage = (float) MathHelper.clamp(speed * 9.0, 2.0, 48.0);
				Vec3d knock = vel.normalize().multiply(MathHelper.clamp(speed * 0.7, 0.5, 3.4));

				for (LivingEntity victim : victims) {
					victim.damage(source, damage);
					victim.addVelocity(knock.x, Math.max(0.25, knock.y * 0.5 + 0.25), knock.z);
					victim.velocityModified = true;
				}

				spawnImpactEffects(serverWorld, true);
				serverWorld.playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS, 0.9f, 0.85f);

				// Place block at impact point after slamming an entity
				placeOnGridOrDrop(true);
				return;
			}
		}

		this.setVelocity(vel);
		this.move(MovementType.SELF, vel);

		if (this.horizontalCollision || this.verticalCollision || this.isOnGround() || this.launchedTicks > 240) {
			boolean hardImpact = speed > 0.55;
			placeOnGridOrDrop(hardImpact);
		}
	}

	public void placeOnGridOrDrop(boolean launchedImpact) {
		if (this.isRemoved() || !(this.getWorld() instanceof ServerWorld serverWorld)) {
			return;
		}

		BlockState state = this.getBlockState();
		BlockPos targetPos = findNearestFreePos(serverWorld, this.getPos());

		if (targetPos != null) {
			boolean placed = serverWorld.setBlockState(targetPos, state, Block.NOTIFY_ALL);
			if (placed) {
				if (this.blockEntityNbt != null) {
					BlockEntity be = serverWorld.getBlockEntity(targetPos);
					if (be != null) {
						NbtCompound nbt = this.blockEntityNbt.copy();
						nbt.putInt("x", targetPos.getX());
						nbt.putInt("y", targetPos.getY());
						nbt.putInt("z", targetPos.getZ());
						be.readNbt(nbt);
						be.markDirty();
					}
				}
				BlockSoundGroup sounds = state.getSoundGroup();
				serverWorld.playSound(
						null,
						targetPos,
						sounds.getPlaceSound(),
						SoundCategory.BLOCKS,
						launchedImpact ? 1.0f : 0.75f,
						launchedImpact ? 0.85f : 1.0f
				);
				if (launchedImpact) {
					spawnImpactEffects(serverWorld, true);
				}
				this.discard();
				return;
			}
		}

		// Fallback: drop as item stack so the block is never lost
		ItemStack drop = new ItemStack(state.getBlock().asItem());
		if (!drop.isEmpty()) {
			ItemEntity itemEntity = new ItemEntity(serverWorld, this.getX(), this.getY() + 0.5, this.getZ(), drop);
			itemEntity.setToDefaultPickupDelay();
			serverWorld.spawnEntity(itemEntity);
		}
		spawnImpactEffects(serverWorld, launchedImpact);
		this.discard();
	}

	@Nullable
	private BlockPos findNearestFreePos(ServerWorld world, Vec3d pos) {
		BlockPos center = BlockPos.ofFloored(pos.x, pos.y + 0.5, pos.z);
		if (canPlaceAt(world, center, true)) {
			return center;
		}

		List<BlockPos> candidates = new ArrayList<>();
		for (int dx = -2; dx <= 2; dx++) {
			for (int dy = -2; dy <= 2; dy++) {
				for (int dz = -2; dz <= 2; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					candidates.add(center.add(dx, dy, dz));
				}
			}
		}
		candidates.sort(Comparator.comparingDouble(p -> p.getSquaredDistance(pos.x, pos.y + 0.5, pos.z)));

		for (BlockPos candidate : candidates) {
			if (canPlaceAt(world, candidate, true)) {
				return candidate;
			}
		}
		for (BlockPos candidate : candidates) {
			if (canPlaceAt(world, candidate, false)) {
				return candidate;
			}
		}
		return null;
	}

	private boolean canPlaceAt(ServerWorld world, BlockPos pos, boolean avoidPlayers) {
		if (!world.isInBuildLimit(pos)) {
			return false;
		}
		if (!world.getBlockState(pos).isReplaceable()) {
			return false;
		}
		if (avoidPlayers) {
			Box blockBox = new Box(pos);
			List<PlayerEntity> players = world.getEntitiesByClass(PlayerEntity.class, blockBox, p -> !p.isSpectator());
			return players.isEmpty();
		}
		return true;
	}

	private void spawnImpactEffects(ServerWorld world, boolean strong) {
		BlockStateParticleEffect particle = new BlockStateParticleEffect(ParticleTypes.BLOCK, this.getBlockState());
		world.spawnParticles(
				particle,
				this.getX(),
				this.getY() + 0.5,
				this.getZ(),
				strong ? 22 : 8,
				0.35, 0.35, 0.35,
				strong ? 0.15 : 0.05
		);
	}

	@Override
	public boolean canHit() {
		return !this.isRemoved();
	}

	@Override
	public boolean isCollidable() {
		return this.isFrozen();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean damage(DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readCustomDataFromNbt(NbtCompound nbt) {
		if (nbt.contains("BlockState", NbtElement.COMPOUND_TYPE)) {
			BlockState state = NbtHelper.toBlockState(
					this.getWorld().createCommandRegistryWrapper(RegistryKeys.BLOCK),
					nbt.getCompound("BlockState")
			);
			this.setBlockState(state);
		}
		if (nbt.contains("BlockEntityData", NbtElement.COMPOUND_TYPE)) {
			this.blockEntityNbt = nbt.getCompound("BlockEntityData").copy();
		} else {
			this.blockEntityNbt = null;
		}
		this.setBlockYaw(nbt.getFloat("BlockYaw"));
		this.setBlockPitch(nbt.getFloat("BlockPitch"));
		this.setFrozen(nbt.getBoolean("Frozen"));
		this.setLaunched(nbt.getBoolean("Launched"));
		if (nbt.containsUuid("Thrower")) {
			this.throwerUuid = nbt.getUuid("Thrower");
		}
	}

	@Override
	protected void writeCustomDataToNbt(NbtCompound nbt) {
		nbt.put("BlockState", NbtHelper.fromBlockState(this.getBlockState()));
		if (this.blockEntityNbt != null) {
			nbt.put("BlockEntityData", this.blockEntityNbt.copy());
		}
		nbt.putFloat("BlockYaw", this.getBlockYaw());
		nbt.putFloat("BlockPitch", this.getBlockPitch());
		nbt.putBoolean("Frozen", this.isFrozen());
		nbt.putBoolean("Launched", this.isLaunched());
		if (this.throwerUuid != null) {
			nbt.putUuid("Thrower", this.throwerUuid);
		}
	}
}
