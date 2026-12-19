package com.gmodguns.entity;

import com.gmodguns.portal.PortalColor;
import com.gmodguns.portal.PortalManager;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

public class PortalEntity extends Entity {
	private static final TrackedData<Byte> COLOR_ID =
			DataTracker.registerData(PortalEntity.class, TrackedDataHandlerRegistry.BYTE);
	private static final TrackedData<Integer> FACING_ID =
			DataTracker.registerData(PortalEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> ORIENTATION_ID =
			DataTracker.registerData(PortalEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Boolean> LINKED =
			DataTracker.registerData(PortalEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Optional<UUID>> OWNER_UUID =
			DataTracker.registerData(PortalEntity.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);

	public PortalEntity(EntityType<? extends PortalEntity> type, World world) {
		super(type, world);
		this.noClip = true;
		this.setNoGravity(true);
		this.setInvulnerable(true);
	}

	public static PortalEntity create(ServerWorld world, Vec3d centerPos, Direction facing,
									  Direction orientation, PortalColor color, UUID ownerUuid) {
		PortalEntity portal = new PortalEntity(ModEntities.PORTAL, world);
		portal.setPosition(centerPos.x, centerPos.y, centerPos.z);
		portal.setColor(color);
		portal.setFacing(facing);
		portal.setOrientation(orientation.getAxis().isHorizontal() ? orientation : Direction.NORTH);
		portal.setOwnerUuid(ownerUuid);
		portal.setLinked(false);
		return portal;
	}

	@Override
	protected void initDataTracker() {
		this.dataTracker.startTracking(COLOR_ID, PortalColor.BLUE.getId());
		this.dataTracker.startTracking(FACING_ID, Direction.NORTH.getId());
		this.dataTracker.startTracking(ORIENTATION_ID, Direction.NORTH.getId());
		this.dataTracker.startTracking(LINKED, false);
		this.dataTracker.startTracking(OWNER_UUID, Optional.empty());
	}

	public PortalColor getColor() {
		return PortalColor.fromId(this.dataTracker.get(COLOR_ID));
	}

	public void setColor(PortalColor color) {
		this.dataTracker.set(COLOR_ID, color.getId());
	}

	public Direction getFacing() {
		return Direction.byId(this.dataTracker.get(FACING_ID));
	}

	public void setFacing(Direction dir) {
		this.dataTracker.set(FACING_ID, dir.getId());
	}

	public Direction getOrientation() {
		Direction d = Direction.byId(this.dataTracker.get(ORIENTATION_ID));
		return d.getAxis().isHorizontal() ? d : Direction.NORTH;
	}

	public void setOrientation(Direction dir) {
		this.dataTracker.set(ORIENTATION_ID, dir.getAxis().isHorizontal() ? dir.getId() : Direction.NORTH.getId());
	}

	public boolean isLinked() {
		return this.dataTracker.get(LINKED);
	}

	public void setLinked(boolean linked) {
		this.dataTracker.set(LINKED, linked);
	}

	@Nullable
	public UUID getOwnerUuid() {
		return this.dataTracker.get(OWNER_UUID).orElse(null);
	}

	public void setOwnerUuid(@Nullable UUID uuid) {
		this.dataTracker.set(OWNER_UUID, Optional.ofNullable(uuid));
	}

	public Box getTriggerBox() {
		Direction facing = this.getFacing();
		double x = this.getX();
		double y = this.getY();
		double z = this.getZ();
		return switch (facing) {
			case NORTH, SOUTH -> new Box(x - 0.56, y - 0.96, z - 0.34, x + 0.56, y + 0.96, z + 0.34);
			case EAST, WEST -> new Box(x - 0.34, y - 0.96, z - 0.56, x + 0.34, y + 0.96, z + 0.56);
			case UP, DOWN -> new Box(x - 0.65, y - 0.40, z - 0.65, x + 0.65, y + 0.40, z + 0.65);
		};
	}

	@Override
	public Box getVisibilityBoundingBox() {
		return new Box(
				this.getX() - 1.25, this.getY() - 1.25, this.getZ() - 1.25,
				this.getX() + 1.25, this.getY() + 1.25, this.getZ() + 1.25
		);
	}

	@Override
	public boolean shouldRender(double distance) {
		return distance < 128.0 * 128.0;
	}

	@Override
	public void tick() {
		super.tick();
		this.setVelocity(Vec3d.ZERO);

		if (this.getWorld().isClient) {
			if (this.age % 3 == 0) {
				spawnClientRimParticle();
			}
			return;
		}

		if (!(this.getWorld() instanceof ServerWorld serverWorld)) {
			return;
		}

		PortalManager.ensureRegistered(serverWorld, this);

		if (this.age % 10 == 0 && !isSurfaceStillValid(serverWorld)) {
			collapse(serverWorld);
			return;
		}

		PortalManager.tickPortalTeleport(serverWorld, this);
	}

	private boolean isSurfaceStillValid(ServerWorld world) {
		Direction facing = this.getFacing();
		Vec3d behind = this.getPos().subtract(Vec3d.of(facing.getVector()).multiply(0.15));
		BlockPos supportPos = BlockPos.ofFloored(behind.x, behind.y, behind.z);
		BlockState state = world.getBlockState(supportPos);
		return state.isSideSolidFullSquare(world, supportPos, facing);
	}

	public void collapse(ServerWorld world) {
		if (this.isRemoved()) {
			return;
		}
		DustParticleEffect p = this.getColor().getDustParticle();
		world.spawnParticles(p, this.getX(), this.getY(), this.getZ(), 18, 0.45, 0.55, 0.45, 0.04);
		world.playSound(null, this.getX(), this.getY(), this.getZ(),
				SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 0.55f, 1.5f);
		PortalManager.onPortalRemoved(world, this);
		this.discard();
	}

	private void spawnClientRimParticle() {
		Direction facing = this.getFacing();
		double angle = this.random.nextDouble() * Math.PI * 2.0;
		double rx = Math.cos(angle);
		double ry = Math.sin(angle);
		double px = this.getX();
		double py = this.getY();
		double pz = this.getZ();

		switch (facing) {
			case NORTH, SOUTH -> {
				px += rx * 0.54;
				py += ry * 0.94;
			}
			case EAST, WEST -> {
				pz += rx * 0.54;
				py += ry * 0.94;
			}
			case UP, DOWN -> {
				px += rx * 0.64;
				pz += ry * 0.64;
			}
		}

		this.getWorld().addParticle(this.getColor().getDustParticle(), px, py, pz, 0.0, 0.015, 0.0);
	}

	@Override
	public boolean canHit() {
		return false;
	}

	@Override
	public boolean isCollidable() {
		return false;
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
	public boolean isFireImmune() {
		return true;
	}

	@Override
	protected void readCustomDataFromNbt(NbtCompound nbt) {
		this.setColor(PortalColor.fromId(nbt.getByte("Color")));
		this.setFacing(Direction.byId(nbt.getInt("Facing")));
		this.setOrientation(Direction.byId(nbt.getInt("Orientation")));
		this.setLinked(nbt.getBoolean("Linked"));
		if (nbt.containsUuid("OwnerUuid")) {
			this.setOwnerUuid(nbt.getUuid("OwnerUuid"));
		}
	}

	@Override
	protected void writeCustomDataToNbt(NbtCompound nbt) {
		nbt.putByte("Color", this.getColor().getId());
		nbt.putInt("Facing", this.getFacing().getId());
		nbt.putInt("Orientation", this.getOrientation().getId());
		nbt.putBoolean("Linked", this.isLinked());
		UUID owner = this.getOwnerUuid();
		if (owner != null) {
			nbt.putUuid("OwnerUuid", owner);
		}
	}
}
