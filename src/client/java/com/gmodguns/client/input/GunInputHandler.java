package com.gmodguns.client.input;

import com.gmodguns.client.network.ModClientNetworking;
import com.gmodguns.client.state.ClientHoldState;
import com.gmodguns.item.GravityGunItem;
import com.gmodguns.item.PhysicsGunItem;
import com.gmodguns.item.PortalGunItem;
import com.gmodguns.physics.GunType;
import com.gmodguns.portal.PortalColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;

public final class GunInputHandler {
	private static boolean wasUsePressed = false;
	private static boolean wasRotateKeyPressed = false;
	private static int actionCooldownTicks = 0;

	private static float pendingDeltaYaw = 0.0f;
	private static float pendingDeltaPitch = 0.0f;

	private GunInputHandler() {
	}

	public static void tick(MinecraftClient client) {
		if (actionCooldownTicks > 0) {
			actionCooldownTicks--;
		}

		if (client.player == null || client.world == null) {
			wasUsePressed = false;
			wasRotateKeyPressed = false;
			pendingDeltaYaw = 0.0f;
			pendingDeltaPitch = 0.0f;
			return;
		}

		// Dedicated key (G) closes the player's active portals at any time
		if (client.currentScreen == null && ModKeyBindings.CLOSE_PORTALS_KEY != null) {
			while (ModKeyBindings.CLOSE_PORTALS_KEY.wasPressed()) {
				ModClientNetworking.sendPortalClear();
			}
		}

		ItemStack mainHand = client.player.getMainHandStack();
		Item item = mainHand.getItem();
		boolean holdingGravityGun = item instanceof GravityGunItem;
		boolean holdingPhysicsGun = item instanceof PhysicsGunItem;
		boolean holdingPortalGun = item instanceof PortalGunItem;
		boolean holdingAnyGun = holdingGravityGun || holdingPhysicsGun || holdingPortalGun;

		if (!holdingAnyGun || client.currentScreen != null) {
			if (wasUsePressed) {
				wasUsePressed = false;
				if (ClientHoldState.isLocalPlayerHolding(client)) {
					ModClientNetworking.sendGrabRelease();
				}
			}
			wasRotateKeyPressed = false;
			pendingDeltaYaw = 0.0f;
			pendingDeltaPitch = 0.0f;
			return;
		}

		boolean usePressed = client.options.useKey.isPressed();

		if (holdingPortalGun) {
			// Right-Click fires Orange Portal projectile
			if (usePressed && !wasUsePressed && actionCooldownTicks <= 0) {
				ModClientNetworking.sendPortalFire(PortalColor.ORANGE);
				client.player.swingHand(Hand.MAIN_HAND);
				actionCooldownTicks = 5;
			}
			wasUsePressed = usePressed;
			wasRotateKeyPressed = false;
			pendingDeltaYaw = 0.0f;
			pendingDeltaPitch = 0.0f;
			return;
		}

		GunType activeGunType = holdingPhysicsGun ? GunType.PHYSICS : GunType.GRAVITY;

		if (usePressed && !wasUsePressed) {
			ModClientNetworking.sendGrabStart(activeGunType);
		} else if (!usePressed && wasUsePressed) {
			if (ClientHoldState.isLocalPlayerHolding(client)) {
				ModClientNetworking.sendGrabRelease();
			}
		}
		wasUsePressed = usePressed;

		// Flush accumulated mouse rotation deltas cleanly once per tick
		if (isHoldingWithPhysicsGun(client)) {
			if (Math.abs(pendingDeltaYaw) > 0.01f || Math.abs(pendingDeltaPitch) > 0.01f) {
				ModClientNetworking.sendPhysicsRotate(pendingDeltaYaw, pendingDeltaPitch);
				pendingDeltaYaw = 0.0f;
				pendingDeltaPitch = 0.0f;
			}
		} else {
			pendingDeltaYaw = 0.0f;
			pendingDeltaPitch = 0.0f;
		}

		// Key R without holding an object: unfreeze targeted frozen entity/block
		boolean rotateKeyPressed = ModKeyBindings.ROTATE_UNFREEZE_KEY != null && ModKeyBindings.ROTATE_UNFREEZE_KEY.isPressed();
		if (holdingPhysicsGun && rotateKeyPressed && !wasRotateKeyPressed && !isHoldingWithPhysicsGun(client)) {
			ModClientNetworking.sendPhysicsUnfreezeRay();
		}
		if (ModKeyBindings.ROTATE_UNFREEZE_KEY != null) {
			while (ModKeyBindings.ROTATE_UNFREEZE_KEY.wasPressed()) {
				// handled by rising edge above
			}
		}
		wasRotateKeyPressed = rotateKeyPressed;
	}

	public static boolean onLeftClick(MinecraftClient client) {
		if (client.player == null || client.world == null || client.currentScreen != null) {
			return false;
		}

		Item item = client.player.getMainHandStack().getItem();
		if (item instanceof GravityGunItem) {
			if (actionCooldownTicks <= 0) {
				ModClientNetworking.sendGravityLaunch();
				client.player.swingHand(Hand.MAIN_HAND);
				actionCooldownTicks = 5;
			}
			return true;
		}

		if (item instanceof PhysicsGunItem) {
			if (actionCooldownTicks <= 0 && isHoldingWithPhysicsGun(client)) {
				ModClientNetworking.sendPhysicsFreeze();
				client.player.swingHand(Hand.MAIN_HAND);
				actionCooldownTicks = 6;
			}
			return true;
		}

		if (item instanceof PortalGunItem) {
			if (actionCooldownTicks <= 0) {
				ModClientNetworking.sendPortalFire(PortalColor.BLUE);
				client.player.swingHand(Hand.MAIN_HAND);
				actionCooldownTicks = 5;
			}
			return true;
		}

		return false;
	}

	public static boolean shouldCancelVanillaUse(MinecraftClient client) {
		if (client.player == null || client.currentScreen != null) {
			return false;
		}
		Item item = client.player.getMainHandStack().getItem();
		return item instanceof GravityGunItem || item instanceof PhysicsGunItem || item instanceof PortalGunItem;
	}

	public static boolean isHoldingWithPhysicsGun(MinecraftClient client) {
		if (client.player == null || client.world == null) {
			return false;
		}
		if (!(client.player.getMainHandStack().getItem() instanceof PhysicsGunItem)) {
			return false;
		}
		ClientHoldState.HoldInfo hold = ClientHoldState.getHold(client.player.getUuid());
		return hold != null && hold.gunType() == GunType.PHYSICS;
	}

	public static boolean isRotatingPhysicsTarget(MinecraftClient client) {
		return isHoldingWithPhysicsGun(client)
				&& ModKeyBindings.ROTATE_UNFREEZE_KEY != null
				&& ModKeyBindings.ROTATE_UNFREEZE_KEY.isPressed();
	}

	public static void accumulateMouseRotation(double deltaX, double deltaY) {
		float sensitivity = 0.35f;
		pendingDeltaYaw += (float) (deltaX * sensitivity);
		pendingDeltaPitch += (float) (deltaY * sensitivity);
	}

	public static boolean onMouseScroll(MinecraftClient client, double vertical) {
		if (client.player == null || client.currentScreen != null || vertical == 0.0) {
			return false;
		}
		if (!isHoldingWithPhysicsGun(client)) {
			return false;
		}

		if (isRotatingPhysicsTarget(client)) {
			float step = vertical > 0 ? 15.0f : -15.0f;
			if (client.player.isSneaking()) {
				ModClientNetworking.sendPhysicsRotate(0.0f, step);
			} else {
				ModClientNetworking.sendPhysicsRotate(step, 0.0f);
			}
		} else {
			ModClientNetworking.sendPhysicsScroll(vertical);
		}
		return true;
	}
}
