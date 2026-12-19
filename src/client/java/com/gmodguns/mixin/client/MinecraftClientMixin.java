package com.gmodguns.mixin.client;

import com.gmodguns.client.input.GunInputHandler;
import com.gmodguns.item.GravityGunItem;
import com.gmodguns.item.PhysicsGunItem;
import com.gmodguns.item.PortalGunItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
	@Shadow
	@Nullable
	public ClientPlayerEntity player;

	@Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
	private void gmodguns$onDoAttack(CallbackInfoReturnable<Boolean> cir) {
		MinecraftClient self = (MinecraftClient) (Object) this;
		if (GunInputHandler.onLeftClick(self)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
	private void gmodguns$onHandleBlockBreaking(boolean breaking, CallbackInfo ci) {
		if (this.player != null) {
			Item item = this.player.getMainHandStack().getItem();
			if (item instanceof GravityGunItem || item instanceof PhysicsGunItem || item instanceof PortalGunItem) {
				ci.cancel();
			}
		}
	}

	@Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
	private void gmodguns$onDoItemUse(CallbackInfo ci) {
		MinecraftClient self = (MinecraftClient) (Object) this;
		if (GunInputHandler.shouldCancelVanillaUse(self)) {
			ci.cancel();
		}
	}
}
