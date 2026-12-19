package com.gmodguns.entity;

import com.gmodguns.portal.PortalColor;
import com.gmodguns.portal.PortalManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public class PortalProjectileEntity extends Entity {
	private static final TrackedData<Byte> COLOR_ID =
			DataTracker.registerData(PortalProjectileEntity.class, TrackedDataHandlerRegistry.BYTE);

	private static final int MAX_LIFETIME_TICKS = 40;

	@Nullable
	private UUID ownerUuid;
	private Direction shooterOrientation = Direction.NORTH;

	public PortalProjectileEntity(EntityType<? extends PortalProjectileEntity> type, World world) {
		super(type, world);
		this.noClip = true;
		this.setNoGravity(true);
	}

	public static PortalProjectileEntity create(ServerWorld world, UUID ownerUuid, PortalColor color,
												Vec3d spawnPos, Vec3d velocity, Direction shooterOrientation) {
		PortalProjectileEntity proj = new PortalProjectileEntity(ModEntities.PORTAL_PROJECTILE, world);
		proj.ownerUuid = ownerUuid;
		proj.setColor(color);
		proj.shooterOrientation = shooterOrientation.getAxis().isHorizontal() ? shooterOrientation : Direction.NORTH;
		proj.setPosition(spawnPos.x, spawnPos.y, spawnPos.z);
		proj.setVelocity(velocity);
		proj.velocityModified = true;
		return proj;
	}

	@Override
	protected void initDataTracker() {
		this.dataTracker.startTracking(COLOR_ID, PortalColor.BLUE.getId());
	}

	public PortalColor getColor() {
		return PortalColor.fromId(this.dataTracker.get(COLOR_ID));
	}

	public void setColor(PortalColor color) {
		this.dataTracker.set(COLOR_ID, color.getId());
	}

	@Override
	public boolean shouldRender(double distance) {
		return distance < 128.0 * 128.0;
	}

	@Override
	public void tick() {
		super.tick();
		Vec3d currentPos = this.getPos();
		Vec3d vel = this.getVelocity();
		Vec3d nextPos = currentPos.add(vel);

		if (this.getWorld().isClient) {
			DustParticleEffect dust = this.getColor().getDustParticle();
			for (int i = 0; i < 4; i++) {
				double t = i / 4.0;
				Vec3d p = currentPos.lerp(nextPos, t);
				this.getWorld().addParticle(dust, p.x, p.y, p.z, 0.0, 0.0, 0.0);
			}
			this.setPosition(nextPos.x, nextPos.y, nextPos.z);
			return;
		}

		if (!(this.getWorld() instanceof ServerWorld serverWorld)) {
			this.discard();
			return;
		}

		if (this.age > MAX_LIFETIME_TICKS || this.ownerUuid == null) {
			this.discard();
			return;
		}

		// Raycast along this tick's full travel segment (includes fluids so hitting water/lava fizzles cleanly)
		BlockHitResult hit = serverWorld.raycast(new RaycastContext(
				currentPos,
				nextPos,
				RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.ANY,
				this
		));

		if (hit.getType() == HitResult.Type.BLOCK) {
			boolean placed = PortalManager.tryPlacePortal(
					serverWorld,
					this.ownerUuid,
					this.getColor(),
					hit.getBlockPos(),
					hit.getPos(),
					hit.getSide(),
					this.shooterOrientation
			);

			if (!placed) {
				Vec3d hp = hit.getPos();
				serverWorld.spawnParticles(this.getColor().getDustParticle(), hp.x, hp.y, hp.z, 12, 0.18, 0.18, 0.18, 0.04);
				serverWorld.spawnParticles(ParticleTypes.SMOKE, hp.x, hp.y, hp.z, 6, 0.12, 0.12, 0.12, 0.02);
				serverWorld.playSound(null, hp.x, hp.y, hp.z,
						SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.6f, 1.35f);
			}
			this.discard();
			return;
		}

		this.setPosition(nextPos.x, nextPos.y, nextPos.z);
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
	public boolean damage(DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readCustomDataFromNbt(NbtCompound nbt) {
		this.setColor(PortalColor.fromId(nbt.getByte("Color")));
		if (nbt.containsUuid("Owner")) {
			this.ownerUuid = nbt.getUuid("Owner");
		}
		this.shooterOrientation = Direction.byId(nbt.getInt("Orientation"));
	}

	@Override
	protected void writeCustomDataToNbt(NbtCompound nbt) {
		nbt.putByte("Color", this.getColor().getId());
		if (this.ownerUuid != null) {
			nbt.putUuid("Owner", this.ownerUuid);
		}
		nbt.putInt("Orientation", this.shooterOrientation.getId());
	}
}
