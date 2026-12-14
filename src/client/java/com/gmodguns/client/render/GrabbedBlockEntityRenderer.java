package com.gmodguns.client.render;

import com.gmodguns.entity.GrabbedBlockEntity;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

public class GrabbedBlockEntityRenderer extends EntityRenderer<GrabbedBlockEntity> {
	private final BlockRenderManager blockRenderManager;

	public GrabbedBlockEntityRenderer(EntityRendererFactory.Context context) {
		super(context);
		this.blockRenderManager = context.getBlockRenderManager();
		this.shadowRadius = 0.45f;
	}

	@Override
	public void render(GrabbedBlockEntity entity, float yaw, float tickDelta, MatrixStack matrices,
					   VertexConsumerProvider vertexConsumers, int light) {
		BlockState state = entity.getBlockState();
		if (state.getRenderType() == BlockRenderType.INVISIBLE) {
			return;
		}

		float renderYaw = MathHelper.lerpAngleDegrees(tickDelta, entity.prevBlockYaw, entity.getBlockYaw());
		float renderPitch = MathHelper.lerp(tickDelta, entity.prevBlockPitch, entity.getBlockPitch());

		matrices.push();
		matrices.translate(0.0, 0.5, 0.0);
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-renderYaw));
		matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(renderPitch));
		matrices.translate(-0.5, -0.5, -0.5);

		this.blockRenderManager.renderBlockAsEntity(
				state,
				matrices,
				vertexConsumers,
				light,
				OverlayTexture.DEFAULT_UV
		);

		matrices.pop();
		super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
	}

	@Override
	@SuppressWarnings("deprecation")
	public Identifier getTexture(GrabbedBlockEntity entity) {
		return SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE;
	}
}
