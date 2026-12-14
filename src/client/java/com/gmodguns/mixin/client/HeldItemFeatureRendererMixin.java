package com.gmodguns.mixin.client;

import com.gmodguns.client.render.PhysicsBeamRenderer;
import com.gmodguns.item.PhysicsGunItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemFeatureRenderer.class)
public abstract class HeldItemFeatureRendererMixin {
	@Inject(
			method = "renderItem",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V"
			)
	)
	private void gmodguns$capturePhysicsGunMuzzle(LivingEntity entity, ItemStack stack,
												  ModelTransformationMode transformationMode, Arm arm,
												  MatrixStack matrices, VertexConsumerProvider vertexConsumers,
												  int light, CallbackInfo ci) {
		if (!(entity instanceof PlayerEntity player)) {
			return;
		}
		if (!(stack.getItem() instanceof PhysicsGunItem)) {
			return;
		}
		if (transformationMode != ModelTransformationMode.THIRD_PERSON_RIGHT_HAND
				&& transformationMode != ModelTransformationMode.THIRD_PERSON_LEFT_HAND) {
			return;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || client.currentScreen != null) {
			return;
		}

		// Capture view-space coordinates of the Physics Gun's front glowing focal point between the 3 claws.
		// thirdperson translation [0, 3.0, -3.8] / 16 = (0, 0.1875, -0.2375)
		// Emitter crystal + claw focus offset scaled by 0.64 -> total local Z ~= -0.66
		Matrix4f viewModelMatrix = matrices.peek().getPositionMatrix();
		Vector3f muzzleView = viewModelMatrix.transformPosition(new Vector3f(0.0f, 0.1875f, -0.66f));
		Vector3f rearView = viewModelMatrix.transformPosition(new Vector3f(0.0f, 0.1875f, -0.15f));

		PhysicsBeamRenderer.recordThirdPersonMuzzleView(player.getUuid(), muzzleView, rearView);
	}
}
