package com.gmodguns.client.render;

import com.gmodguns.entity.PortalEntity;
import com.gmodguns.portal.PortalColor;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;

public class PortalEntityRenderer extends EntityRenderer<PortalEntity> {
	private static final int SEGMENTS = 40;

	public PortalEntityRenderer(EntityRendererFactory.Context context) {
		super(context);
		this.shadowRadius = 0.0f;
	}

	@Override
	public void render(PortalEntity entity, float yaw, float tickDelta, MatrixStack matrices,
					   VertexConsumerProvider vertexConsumers, int light) {
		Direction facing = entity.getFacing();
		PortalColor color = entity.getColor();
		boolean orange = (color == PortalColor.ORANGE);
		boolean linked = entity.isLinked();
		float age = entity.age + tickDelta;
		float time = age * 0.14f;

		// Smooth elastic pop-in scale when portal opens
		float rawScale = MathHelper.clamp(age / 5.5f, 0.05f, 1.0f);
		float scale = rawScale < 1.0f
				? rawScale * (1.0f + 0.12f * MathHelper.sin(rawScale * (float) Math.PI))
				: 1.0f;

		float rx = (facing.getAxis().isHorizontal() ? 0.56f : 0.66f) * scale;
		float ry = (facing.getAxis().isHorizontal() ? 0.96f : 0.90f) * scale;

		matrices.push();
		orientToFace(matrices, facing, entity.getOrientation());

		Matrix4f mat = matrices.peek().getPositionMatrix();

		// Exact Portal colors: Blue #00A2FF vs Orange #FF6A00
		float rimR = color.r();
		float rimG = color.g();
		float rimB = color.b();

		float coreR = orange ? 1.0f : 0.72f;
		float coreG = orange ? 0.85f : 0.95f;
		float coreB = orange ? 0.48f : 1.0f;

		Tessellator tessellator = Tessellator.getInstance();
		BufferBuilder buf = tessellator.getBuffer();

		RenderSystem.enableBlend();
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);

		// --- Pass 1: Portal Interior ---
		// Unlinked: solid opaque colored center; Linked: deep dark swirling active vortex!
		RenderSystem.defaultBlendFunc();
		buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
		if (!linked) {
			emitFilledRing(buf, mat, rx, ry, 0.0f, 0.62f, 0.0f,
					rimR * 0.78f, rimG * 0.78f, rimB * 0.78f, 0.97f,
					rimR * 0.92f, rimG * 0.92f, rimB * 0.92f, 0.97f, time);
			emitFilledRing(buf, mat, rx, ry, 0.62f, 0.88f, 0.002f,
					rimR * 0.92f, rimG * 0.92f, rimB * 0.92f, 0.97f,
					rimR, rimG, rimB, 0.98f, time);
		} else {
			float darkR = orange ? 0.14f : 0.01f;
			float darkG = orange ? 0.04f : 0.07f;
			float darkB = orange ? 0.01f : 0.22f;
			emitFilledRing(buf, mat, rx, ry, 0.0f, 0.56f, 0.0f,
					darkR, darkG, darkB, 0.95f,
					rimR * 0.45f, rimG * 0.45f, rimB * 0.45f, 0.92f, time);
			emitFilledRing(buf, mat, rx, ry, 0.56f, 0.88f, 0.002f,
					rimR * 0.45f, rimG * 0.45f, rimB * 0.45f, 0.92f,
					rimR, rimG, rimB, 0.94f, time);
		}
		tessellator.draw();

		// --- Pass 2: Additive Luminous Rim & Active Vortex Swirl ---
		RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);
		buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

		// Wide outer glowing aura
		emitAnimatedRim(buf, mat, rx, ry, 0.82f, 1.16f, 0.005f,
				rimR, rimG, rimB, 0.72f,
				rimR, rimG, rimB, 0.0f, time, 0.045f);

		// Bright inner incandescent border
		emitAnimatedRim(buf, mat, rx, ry, 0.84f, 0.98f, 0.009f,
				coreR, coreG, coreB, 0.95f,
				rimR, rimG, rimB, 0.65f, time, 0.028f);

		// Animated swirling energy arms when both portals are linked
		if (linked) {
			emitSwirlArcs(buf, mat, rx * 0.82f, ry * 0.82f, 0.007f, coreR, coreG, coreB, time);
		}

		tessellator.draw();

		RenderSystem.depthMask(true);
		RenderSystem.enableCull();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
		matrices.pop();
	}

	private static void orientToFace(MatrixStack matrices, Direction facing, Direction orientation) {
		switch (facing) {
			case SOUTH -> {
				// Local +Z faces South
			}
			case NORTH -> matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0f));
			case EAST -> matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90.0f));
			case WEST -> matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-90.0f));
			case UP -> {
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-orientation.asRotation()));
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-90.0f));
			}
			case DOWN -> {
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-orientation.asRotation()));
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90.0f));
			}
		}
	}

	private static void emitFilledRing(BufferBuilder buf, Matrix4f mat, float rx, float ry,
									   float innerFrac, float outerFrac, float zOffset,
									   float r0, float g0, float b0, float a0,
									   float r1, float g1, float b1, float a1, float time) {
		for (int i = 0; i < SEGMENTS; i++) {
			float ang0 = (float) (i * 2.0 * Math.PI / SEGMENTS);
			float ang1 = (float) ((i + 1) * 2.0 * Math.PI / SEGMENTS);

			float pulse0 = 1.0f + 0.02f * MathHelper.sin(ang0 * 5.0f + time * 3.0f);
			float pulse1 = 1.0f + 0.02f * MathHelper.sin(ang1 * 5.0f + time * 3.0f);

			float c0 = MathHelper.cos(ang0), s0 = MathHelper.sin(ang0);
			float c1 = MathHelper.cos(ang1), s1 = MathHelper.sin(ang1);

			buf.vertex(mat, c0 * rx * innerFrac, s0 * ry * innerFrac, zOffset).color(r0, g0, b0, a0).next();
			buf.vertex(mat, c1 * rx * innerFrac, s1 * ry * innerFrac, zOffset).color(r0, g0, b0, a0).next();
			buf.vertex(mat, c1 * rx * outerFrac * pulse1, s1 * ry * outerFrac * pulse1, zOffset).color(r1, g1, b1, a1).next();
			buf.vertex(mat, c0 * rx * outerFrac * pulse0, s0 * ry * outerFrac * pulse0, zOffset).color(r1, g1, b1, a1).next();
		}
	}

	private static void emitAnimatedRim(BufferBuilder buf, Matrix4f mat, float rx, float ry,
										float innerFrac, float outerFrac, float zOffset,
										float r0, float g0, float b0, float a0,
										float r1, float g1, float b1, float a1,
										float time, float rippleAmp) {
		for (int i = 0; i < SEGMENTS; i++) {
			float ang0 = (float) (i * 2.0 * Math.PI / SEGMENTS);
			float ang1 = (float) ((i + 1) * 2.0 * Math.PI / SEGMENTS);

			float w0 = 1.0f + rippleAmp * (MathHelper.sin(ang0 * 6.0f + time * 4.2f) + 0.5f * MathHelper.cos(ang0 * 11.0f - time * 5.5f));
			float w1 = 1.0f + rippleAmp * (MathHelper.sin(ang1 * 6.0f + time * 4.2f) + 0.5f * MathHelper.cos(ang1 * 11.0f - time * 5.5f));

			float c0 = MathHelper.cos(ang0), s0 = MathHelper.sin(ang0);
			float c1 = MathHelper.cos(ang1), s1 = MathHelper.sin(ang1);

			buf.vertex(mat, c0 * rx * innerFrac, s0 * ry * innerFrac, zOffset).color(r0, g0, b0, a0).next();
			buf.vertex(mat, c1 * rx * innerFrac, s1 * ry * innerFrac, zOffset).color(r0, g0, b0, a0).next();
			buf.vertex(mat, c1 * rx * outerFrac * w1, s1 * ry * outerFrac * w1, zOffset).color(r1, g1, b1, a1).next();
			buf.vertex(mat, c0 * rx * outerFrac * w0, s0 * ry * outerFrac * w0, zOffset).color(r1, g1, b1, a1).next();
		}
	}

	private static void emitSwirlArcs(BufferBuilder buf, Matrix4f mat, float rx, float ry, float zOffset,
									  float r, float g, float b, float time) {
		int arcs = 3;
		int steps = 14;
		for (int arm = 0; arm < arcs; arm++) {
			float baseAngle = time * 2.4f + arm * (float) (2.0 * Math.PI / arcs);
			for (int i = 0; i < steps; i++) {
				float t0 = (float) i / steps;
				float t1 = (float) (i + 1) / steps;
				float a0 = baseAngle + t0 * 3.5f;
				float a1 = baseAngle + t1 * 3.5f;

				float rad0 = 0.14f + t0 * 0.78f;
				float rad1 = 0.14f + t1 * 0.78f;
				float thick = 0.058f * MathHelper.sin(t0 * (float) Math.PI);
				float alpha0 = 0.58f * MathHelper.sin(t0 * (float) Math.PI);
				float alpha1 = 0.58f * MathHelper.sin(t1 * (float) Math.PI);

				float c0 = MathHelper.cos(a0), s0 = MathHelper.sin(a0);
				float c1 = MathHelper.cos(a1), s1 = MathHelper.sin(a1);

				buf.vertex(mat, c0 * rx * (rad0 - thick), s0 * ry * (rad0 - thick), zOffset).color(r, g, b, alpha0).next();
				buf.vertex(mat, c0 * rx * (rad0 + thick), s0 * ry * (rad0 + thick), zOffset).color(r, g, b, alpha0).next();
				buf.vertex(mat, c1 * rx * (rad1 + thick), s1 * ry * (rad1 + thick), zOffset).color(r, g, b, alpha1).next();
				buf.vertex(mat, c1 * rx * (rad1 - thick), s1 * ry * (rad1 - thick), zOffset).color(r, g, b, alpha1).next();
			}
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public Identifier getTexture(PortalEntity entity) {
		return SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE;
	}
}
