package com.gmodguns.client.render;

import com.gmodguns.client.state.ClientHoldState;
import com.gmodguns.physics.GunType;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PhysicsBeamRenderer {
	private static final int SEGMENTS = 24;

	private record MuzzleSnapshot(Vector3f muzzleView, Vector3f rearView, long timestampNanos) {
	}

	private static final Map<UUID, MuzzleSnapshot> THIRD_PERSON_MUZZLES = new ConcurrentHashMap<>();

	private PhysicsBeamRenderer() {
	}

	public static void recordThirdPersonMuzzleView(UUID playerUuid, Vector3f muzzleView, Vector3f rearView) {
		THIRD_PERSON_MUZZLES.put(playerUuid, new MuzzleSnapshot(muzzleView, rearView, System.nanoTime()));
	}

	public static void render(WorldRenderContext context) {
		Collection<ClientHoldState.HoldInfo> holds = ClientHoldState.getAllHolds();
		if (holds.isEmpty()) {
			return;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		ClientWorld world = context.world();
		if (world == null || client.player == null) {
			return;
		}

		boolean hasPhysicsBeam = false;
		for (ClientHoldState.HoldInfo hold : holds) {
			if (hold.gunType() == GunType.PHYSICS) {
				PlayerEntity holder = world.getPlayerByUuid(hold.holderUuid());
				Entity target = world.getEntityById(hold.entityId());
				if (holder != null && target != null && target.isAlive() && !target.isRemoved()) {
					hasPhysicsBeam = true;
					break;
				}
			}
		}
		if (!hasPhysicsBeam) {
			return;
		}

		Camera camera = context.camera();
		Vec3d camPos = camera.getPos();
		float tickDelta = context.tickDelta();
		float time = (world.getTime() + tickDelta) * 0.25f;

		MatrixStack matrices = context.matrixStack();
		// Invert the current view matrix (before translating by -camPos) to convert captured view-space
		// third-person gun muzzle points back into exact unrotated camera-relative world coordinates.
		Matrix4f invView = new Matrix4f(matrices.peek().getPositionMatrix()).invert();

		matrices.push();
		matrices.translate(-camPos.x, -camPos.y, -camPos.z);
		Matrix4f posMatrix = matrices.peek().getPositionMatrix();

		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);

		Tessellator tessellator = Tessellator.getInstance();
		BufferBuilder buffer = tessellator.getBuffer();
		buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

		for (ClientHoldState.HoldInfo hold : holds) {
			if (hold.gunType() != GunType.PHYSICS) {
				continue;
			}
			PlayerEntity holder = world.getPlayerByUuid(hold.holderUuid());
			Entity target = world.getEntityById(hold.entityId());
			if (holder == null || target == null || !target.isAlive() || target.isRemoved()) {
				continue;
			}

			Vec3d look = holder.getRotationVec(tickDelta).normalize();
			Vec3d startPos;
			Vec3d beamForward;

			boolean isFirstPersonSelf = (holder == client.player && client.options.getPerspective().isFirstPerson());
			if (isFirstPersonSelf) {
				startPos = computeFirstPersonMuzzlePos(camera, holder, look);
				beamForward = look;
			} else {
				MuzzleSnapshot snap = THIRD_PERSON_MUZZLES.get(holder.getUuid());
				if (snap != null && (System.nanoTime() - snap.timestampNanos()) < 100_000_000L) {
					Vector3f muzzleCamRel = invView.transformPosition(new Vector3f(snap.muzzleView()));
					Vector3f rearCamRel = invView.transformPosition(new Vector3f(snap.rearView()));
					startPos = camPos.add(muzzleCamRel.x, muzzleCamRel.y, muzzleCamRel.z);
					Vec3d dir = new Vec3d(
							muzzleCamRel.x - rearCamRel.x,
							muzzleCamRel.y - rearCamRel.y,
							muzzleCamRel.z - rearCamRel.z
					);
					beamForward = dir.lengthSquared() > 1.0E-6 ? dir.normalize() : look;
				} else {
					startPos = computeFallbackThirdPersonMuzzlePos(holder, look, tickDelta);
					beamForward = look;
				}
			}

			Vec3d endPos = new Vec3d(
					MathHelper.lerp(tickDelta, target.prevX, target.getX()),
					MathHelper.lerp(tickDelta, target.prevY, target.getY()) + target.getHeight() * 0.5,
					MathHelper.lerp(tickDelta, target.prevZ, target.getZ())
			);

			drawCurvedCyanBeam(buffer, posMatrix, camPos, startPos, endPos, beamForward, time);
		}

		tessellator.draw();

		RenderSystem.depthMask(true);
		RenderSystem.enableCull();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
		matrices.pop();
	}

	private static Vec3d computeFirstPersonMuzzlePos(Camera camera, PlayerEntity holder, Vec3d look) {
		double armSign = holder.getMainArm() == Arm.RIGHT ? 1.0 : -1.0;
		Vec3d camPos = camera.getPos();
		Vector3f rightF = camera.getHorizontalPlane().cross(camera.getVerticalPlane(), new Vector3f());
		if (rightF.lengthSquared() < 1.0E-4f) {
			rightF.set(1.0f, 0.0f, 0.0f);
		} else {
			rightF.normalize();
		}
		Vector3f upF = new Vector3f(camera.getVerticalPlane()).normalize();
		Vec3d right = new Vec3d(rightF.x, rightF.y, rightF.z);
		Vec3d up = new Vec3d(upF.x, upF.y, upF.z);

		return camPos
				.add(look.multiply(0.76))
				.add(right.multiply(armSign * 0.27))
				.add(up.multiply(-0.20));
	}

	private static Vec3d computeFallbackThirdPersonMuzzlePos(PlayerEntity holder, Vec3d look, float tickDelta) {
		double armSign = holder.getMainArm() == Arm.RIGHT ? 1.0 : -1.0;
		double bodyYawRad = Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, holder.prevBodyYaw, holder.bodyYaw));
		Vec3d bodyRight = new Vec3d(-Math.cos(bodyYawRad), 0.0, -Math.sin(bodyYawRad));
		double shoulderHeight = holder.isInSneakingPose() ? 1.15 : 1.375;

		Vec3d feetPos = new Vec3d(
				MathHelper.lerp(tickDelta, holder.prevX, holder.getX()),
				MathHelper.lerp(tickDelta, holder.prevY, holder.getY()),
				MathHelper.lerp(tickDelta, holder.prevZ, holder.getZ())
		);
		Vec3d shoulderPos = feetPos.add(0.0, shoulderHeight, 0.0).add(bodyRight.multiply(armSign * 0.3125));
		return shoulderPos.add(look.multiply(1.32));
	}

	private static void drawCurvedCyanBeam(BufferBuilder buffer, Matrix4f matrix, Vec3d camPos,
										   Vec3d start, Vec3d end, Vec3d look, float time) {
		double distance = start.distanceTo(end);
		if (distance < 0.05) {
			return;
		}

		Vec3d control = start.add(look.multiply(distance * 0.46));

		// Compute orthonormal basis perpendicular to overall beam for subtle sinusoidal undulation
		Vec3d beamDir = end.subtract(start).normalize();
		Vec3d perpA = beamDir.crossProduct(new Vec3d(0.0, 1.0, 0.0));
		if (perpA.lengthSquared() < 1.0E-4) {
			perpA = beamDir.crossProduct(new Vec3d(1.0, 0.0, 0.0));
		}
		perpA = perpA.normalize();
		Vec3d perpB = beamDir.crossProduct(perpA).normalize();

		Vec3d[] points = new Vec3d[SEGMENTS + 1];
		double waveAmp = Math.min(0.075, distance * 0.014);

		for (int i = 0; i <= SEGMENTS; i++) {
			double t = (double) i / SEGMENTS;
			double omt = 1.0 - t;
			// Quadratic Bezier point
			Vec3d p = start.multiply(omt * omt)
					.add(control.multiply(2.0 * omt * t))
					.add(end.multiply(t * t));

			if (i > 0 && i < SEGMENTS) {
				double env = Math.sin(t * Math.PI);
				double wave1 = Math.sin(t * 14.0 - time * 5.2) * waveAmp * env;
				double wave2 = Math.cos(t * 9.0 - time * 3.8) * (waveAmp * 0.65) * env;
				p = p.add(perpA.multiply(wave1)).add(perpB.multiply(wave2));
			}
			points[i] = p;
		}

		float pulse = 0.86f + 0.14f * MathHelper.sin(time * 5.5f);

		// Layer 1: Wide outer luminous cyan aura
		emitRibbon(buffer, matrix, camPos, points, 0.095f * pulse, 0.0f, 0.72f, 1.0f, 0.28f);
		// Layer 2: Mid electric cyan energy stream
		emitRibbon(buffer, matrix, camPos, points, 0.048f * pulse, 0.12f, 0.94f, 1.0f, 0.68f);
		// Layer 3: Intense white-cyan plasma core
		emitRibbon(buffer, matrix, camPos, points, 0.018f * pulse, 0.88f, 1.0f, 1.0f, 0.96f);

		// Target lock-on glow flare & muzzle glow flare
		emitBillboardFlare(buffer, matrix, camPos, end, 0.26f * pulse, 0.1f, 0.92f, 1.0f, 0.55f);
		emitBillboardFlare(buffer, matrix, camPos, end, 0.11f * pulse, 0.9f, 1.0f, 1.0f, 0.95f);
		emitBillboardFlare(buffer, matrix, camPos, start, 0.09f * pulse, 0.35f, 0.96f, 1.0f, 0.75f);
	}

	private static void emitRibbon(BufferBuilder buffer, Matrix4f matrix, Vec3d camPos,
								   Vec3d[] points, float halfWidth, float r, float g, float b, float a) {
		for (int i = 0; i < points.length - 1; i++) {
			Vec3d p0 = points[i];
			Vec3d p1 = points[i + 1];
			Vec3d seg = p1.subtract(p0);
			if (seg.lengthSquared() < 1.0E-8) {
				continue;
			}

			Vec3d toCam0 = camPos.subtract(p0);
			Vec3d side0 = seg.crossProduct(toCam0);
			if (side0.lengthSquared() < 1.0E-8) {
				continue;
			}
			side0 = side0.normalize().multiply(halfWidth);

			Vec3d toCam1 = camPos.subtract(p1);
			Vec3d side1 = seg.crossProduct(toCam1);
			if (side1.lengthSquared() < 1.0E-8) {
				side1 = side0;
			} else {
				side1 = side1.normalize().multiply(halfWidth);
			}

			Vec3d v0 = p0.subtract(side0);
			Vec3d v1 = p0.add(side0);
			Vec3d v2 = p1.add(side1);
			Vec3d v3 = p1.subtract(side1);

			buffer.vertex(matrix, (float) v0.x, (float) v0.y, (float) v0.z).color(r, g, b, a).next();
			buffer.vertex(matrix, (float) v1.x, (float) v1.y, (float) v1.z).color(r, g, b, a).next();
			buffer.vertex(matrix, (float) v2.x, (float) v2.y, (float) v2.z).color(r, g, b, a).next();
			buffer.vertex(matrix, (float) v3.x, (float) v3.y, (float) v3.z).color(r, g, b, a).next();
		}
	}

	private static void emitBillboardFlare(BufferBuilder buffer, Matrix4f matrix, Vec3d camPos,
										   Vec3d center, float radius, float r, float g, float b, float a) {
		Vec3d lookToCam = camPos.subtract(center);
		if (lookToCam.lengthSquared() < 1.0E-6) {
			return;
		}
		lookToCam = lookToCam.normalize();
		Vec3d right = lookToCam.crossProduct(new Vec3d(0.0, 1.0, 0.0));
		if (right.lengthSquared() < 1.0E-4) {
			right = lookToCam.crossProduct(new Vec3d(1.0, 0.0, 0.0));
		}
		right = right.normalize().multiply(radius);
		Vec3d up = right.crossProduct(lookToCam).normalize().multiply(radius);

		Vec3d v0 = center.subtract(right).subtract(up);
		Vec3d v1 = center.add(right).subtract(up);
		Vec3d v2 = center.add(right).add(up);
		Vec3d v3 = center.subtract(right).add(up);

		buffer.vertex(matrix, (float) v0.x, (float) v0.y, (float) v0.z).color(r, g, b, a).next();
		buffer.vertex(matrix, (float) v1.x, (float) v1.y, (float) v1.z).color(r, g, b, a).next();
		buffer.vertex(matrix, (float) v2.x, (float) v2.y, (float) v2.z).color(r, g, b, a).next();
		buffer.vertex(matrix, (float) v3.x, (float) v3.y, (float) v3.z).color(r, g, b, a).next();
	}
}
