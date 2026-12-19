package com.gmodguns.mixin.client;

import com.gmodguns.item.GravityGunItem;
import com.gmodguns.item.PhysicsGunItem;
import com.gmodguns.item.PortalGunItem;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.item.Item;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
	@Inject(method = "getArmPose", at = @At("HEAD"), cancellable = true)
	private static void gmodguns$getArmPose(AbstractClientPlayerEntity player, Hand hand,
											CallbackInfoReturnable<BipedEntityModel.ArmPose> cir) {
		Item item = player.getStackInHand(hand).getItem();
		if (item instanceof GravityGunItem || item instanceof PhysicsGunItem || item instanceof PortalGunItem) {
			cir.setReturnValue(BipedEntityModel.ArmPose.BOW_AND_ARROW);
		}
	}
}
