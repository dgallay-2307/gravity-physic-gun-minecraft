package com.gmodguns.mixin.client;

import com.gmodguns.client.input.GunInputHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class MouseMixin {
	@Shadow
	@Final
	private MinecraftClient client;

	@Shadow
	private double cursorDeltaX;

	@Shadow
	private double cursorDeltaY;

	@Shadow
	public abstract boolean isCursorLocked();

	@Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
	private void gmodguns$onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
		if (window == this.client.getWindow().getHandle()) {
			if (GunInputHandler.onMouseScroll(this.client, vertical)) {
				ci.cancel();
			}
		}
	}

	@Inject(method = "updateMouse", at = @At("HEAD"), cancellable = true)
	private void gmodguns$onUpdateMouse(CallbackInfo ci) {
		if (this.isCursorLocked() && this.client.currentScreen == null
				&& GunInputHandler.isRotatingPhysicsTarget(this.client)) {
			if (this.cursorDeltaX != 0.0 || this.cursorDeltaY != 0.0) {
				GunInputHandler.accumulateMouseRotation(this.cursorDeltaX, this.cursorDeltaY);
				this.cursorDeltaX = 0.0;
				this.cursorDeltaY = 0.0;
			}
			ci.cancel();
		}
	}
}
