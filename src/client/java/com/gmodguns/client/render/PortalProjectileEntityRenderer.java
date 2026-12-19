package com.gmodguns.client.render;

import com.gmodguns.entity.PortalProjectileEntity;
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
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;

public class PortalProjectileEntityRenderer extends EntityRenderer<PortalProjectileEntity> {
	public PortalProjectileEntityRenderer(EntityRendererFactory.Context context) {
		super(context);
		this.shadowRadius = 0.0f;
	}

	@Override
	public void render(PortalProjectileEntity entity, float yaw, float tickDelta, MatrixStack matrices,
					   VertexConsumerProvider vertexConsumers, int light) {
		PortalColor color = entity.getColor();
		float pulse = 0.9f + 0.12f * MathHelper.sin((entity.age + tickDelta) * 1.4f);

		matrices.push();
		matrices.multiply(this.dispatcher.getRotation());
		Matrix4f mat = matrices.peek().getPositionMatrix();

		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);

		Tessellator tessellator = Tessellator.getInstance();
		BufferBuilder buf = tessellator.getBuffer();
		buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

		// Outer colored energy halo
		emitQuad(buf, mat, 0.34f * pulse, color.r(), color.g(), color.b(), 0.55f);
		// Mid intense colored plasma orb
		emitQuad(buf, mat, 0.20f * pulse, color.r(), color.g(), color.b(), 0.90f);
		// Bright incandescent white-tinted center
		emitQuad(buf, mat, 0.10f * pulse, 1.0f, 1.0f, 1.0f, 0.98f);

		tessellator.draw();

		RenderSystem.depthMask(true);
		RenderSystem.enableCull();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
		matrices.pop();
	}

	private static void emitQuad(BufferBuilder buf, Matrix4f mat, float r, float cr, float cg, float cb, float ca) {
		buf.vertex(mat, -r, -r, 0.0f).color(cr, cg, cb, ca).next();
		buf.vertex(mat, r, -r, 0.0f).color(cr, cg, cb, ca).next();
		buf.vertex(mat, r, r, 0.0f).color(cr, cg, cb, ca).next();
		buf.vertex(mat, -r, r, 0.0f).color(cr, cg, cb, ca).next();
	}

	@Override
	@SuppressWarnings("deprecation")
	public Identifier getTexture(PortalProjectileEntity entity) {
		return SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE;
	}
}
