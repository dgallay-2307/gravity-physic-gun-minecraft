package com.gmodguns.client.network;

import com.gmodguns.client.state.ClientHoldState;
import com.gmodguns.network.ModNetworking;
import com.gmodguns.physics.GunType;
import com.gmodguns.portal.PortalColor;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.PacketByteBuf;

import java.util.UUID;

public final class ModClientNetworking {
	private ModClientNetworking() {
	}

	public static void registerClientReceivers() {
		ClientPlayNetworking.registerGlobalReceiver(ModNetworking.S2C_HOLD_STATE, (client, handler, buf, responseSender) -> {
			UUID holderUuid = buf.readUuid();
			boolean holding = buf.readBoolean();
			int entityId = buf.readVarInt();
			GunType gunType = GunType.fromId(buf.readByte());
			client.execute(() -> ClientHoldState.update(holderUuid, holding, entityId, gunType));
		});

		ClientPlayNetworking.registerGlobalReceiver(ModNetworking.S2C_PORTAL_VELOCITY, (client, handler, buf, responseSender) -> {
			double vx = buf.readDouble();
			double vy = buf.readDouble();
			double vz = buf.readDouble();
			client.execute(() -> {
				if (client.player != null) {
					client.player.setVelocity(vx, vy, vz);
					client.player.fallDistance = 0.0f;
				}
			});
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
				client.execute(ClientHoldState::clear));
	}

	public static void sendGrabStart(GunType gunType) {
		PacketByteBuf buf = PacketByteBufs.create();
		buf.writeByte(gunType.getId());
		ClientPlayNetworking.send(ModNetworking.C2S_GRAB_START, buf);
	}

	public static void sendGrabRelease() {
		ClientPlayNetworking.send(ModNetworking.C2S_GRAB_RELEASE, PacketByteBufs.empty());
	}

	public static void sendGravityLaunch() {
		ClientPlayNetworking.send(ModNetworking.C2S_GRAVITY_LAUNCH, PacketByteBufs.empty());
	}

	public static void sendPhysicsScroll(double scrollDelta) {
		PacketByteBuf buf = PacketByteBufs.create();
		buf.writeDouble(scrollDelta);
		ClientPlayNetworking.send(ModNetworking.C2S_PHYSICS_SCROLL, buf);
	}

	public static void sendPhysicsRotate(float deltaYaw, float deltaPitch) {
		PacketByteBuf buf = PacketByteBufs.create();
		buf.writeFloat(deltaYaw);
		buf.writeFloat(deltaPitch);
		ClientPlayNetworking.send(ModNetworking.C2S_PHYSICS_ROTATE, buf);
	}

	public static void sendPhysicsFreeze() {
		ClientPlayNetworking.send(ModNetworking.C2S_PHYSICS_FREEZE, PacketByteBufs.empty());
	}

	public static void sendPhysicsUnfreezeRay() {
		ClientPlayNetworking.send(ModNetworking.C2S_PHYSICS_UNFREEZE_RAY, PacketByteBufs.empty());
	}

	public static void sendPortalFire(PortalColor color) {
		PacketByteBuf buf = PacketByteBufs.create();
		buf.writeByte(color.getId());
		ClientPlayNetworking.send(ModNetworking.C2S_PORTAL_FIRE, buf);
	}

	public static void sendPortalClear() {
		ClientPlayNetworking.send(ModNetworking.C2S_PORTAL_CLEAR, PacketByteBufs.empty());
	}
}
