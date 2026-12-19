package com.gmodguns.network;

import com.gmodguns.GModGunsMod;
import com.gmodguns.physics.GrabManager;
import com.gmodguns.physics.GunType;
import com.gmodguns.portal.PortalColor;
import com.gmodguns.portal.PortalManager;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.UUID;

public final class ModNetworking {
	public static final Identifier C2S_GRAB_START = GModGunsMod.id("grab_start");
	public static final Identifier C2S_GRAB_RELEASE = GModGunsMod.id("grab_release");
	public static final Identifier C2S_GRAVITY_LAUNCH = GModGunsMod.id("gravity_launch");
	public static final Identifier C2S_PHYSICS_SCROLL = GModGunsMod.id("physics_scroll");
	public static final Identifier C2S_PHYSICS_ROTATE = GModGunsMod.id("physics_rotate");
	public static final Identifier C2S_PHYSICS_FREEZE = GModGunsMod.id("physics_freeze");
	public static final Identifier C2S_PHYSICS_UNFREEZE_RAY = GModGunsMod.id("physics_unfreeze_ray");
	public static final Identifier C2S_PORTAL_FIRE = GModGunsMod.id("portal_fire");
	public static final Identifier C2S_PORTAL_CLEAR = GModGunsMod.id("portal_clear");

	public static final Identifier S2C_HOLD_STATE = GModGunsMod.id("hold_state");
	public static final Identifier S2C_PORTAL_VELOCITY = GModGunsMod.id("portal_velocity");

	private ModNetworking() {
	}

	public static void registerServerReceivers() {
		ServerPlayNetworking.registerGlobalReceiver(C2S_GRAB_START, (server, player, handler, buf, responseSender) -> {
			GunType gunType = GunType.fromId(buf.readByte());
			server.execute(() -> GrabManager.handleGrabStart(player, gunType));
		});

		ServerPlayNetworking.registerGlobalReceiver(C2S_GRAB_RELEASE, (server, player, handler, buf, responseSender) -> {
			server.execute(() -> GrabManager.releaseGrab(player, true));
		});

		ServerPlayNetworking.registerGlobalReceiver(C2S_GRAVITY_LAUNCH, (server, player, handler, buf, responseSender) -> {
			server.execute(() -> GrabManager.handleGravityLaunch(player));
		});

		ServerPlayNetworking.registerGlobalReceiver(C2S_PHYSICS_SCROLL, (server, player, handler, buf, responseSender) -> {
			double scrollDelta = buf.readDouble();
			server.execute(() -> GrabManager.handlePhysicsScroll(player, scrollDelta));
		});

		ServerPlayNetworking.registerGlobalReceiver(C2S_PHYSICS_ROTATE, (server, player, handler, buf, responseSender) -> {
			float deltaYaw = buf.readFloat();
			float deltaPitch = buf.readFloat();
			server.execute(() -> GrabManager.handlePhysicsRotate(player, deltaYaw, deltaPitch));
		});

		ServerPlayNetworking.registerGlobalReceiver(C2S_PHYSICS_FREEZE, (server, player, handler, buf, responseSender) -> {
			server.execute(() -> GrabManager.handlePhysicsFreeze(player));
		});

		ServerPlayNetworking.registerGlobalReceiver(C2S_PHYSICS_UNFREEZE_RAY, (server, player, handler, buf, responseSender) -> {
			server.execute(() -> GrabManager.handlePhysicsUnfreezeRay(player));
		});

		ServerPlayNetworking.registerGlobalReceiver(C2S_PORTAL_FIRE, (server, player, handler, buf, responseSender) -> {
			PortalColor color = PortalColor.fromId(buf.readByte());
			server.execute(() -> PortalManager.handleFirePortal(player, color));
		});

		ServerPlayNetworking.registerGlobalReceiver(C2S_PORTAL_CLEAR, (server, player, handler, buf, responseSender) -> {
			server.execute(() -> PortalManager.handleClearPortals(player));
		});
	}

	public static void broadcastHoldState(ServerWorld world, UUID holderUuid, boolean holding, int entityId, GunType gunType) {
		for (ServerPlayerEntity player : world.getPlayers()) {
			sendHoldStateToPlayer(player, holderUuid, holding, entityId, gunType);
		}
	}

	public static void sendHoldStateToPlayer(ServerPlayerEntity recipient, UUID holderUuid, boolean holding, int entityId, GunType gunType) {
		PacketByteBuf buf = PacketByteBufs.create();
		buf.writeUuid(holderUuid);
		buf.writeBoolean(holding);
		buf.writeVarInt(entityId);
		buf.writeByte(gunType.getId());
		ServerPlayNetworking.send(recipient, S2C_HOLD_STATE, buf);
	}

	public static void sendPortalVelocity(ServerPlayerEntity player, Vec3d velocity) {
		PacketByteBuf buf = PacketByteBufs.create();
		buf.writeDouble(velocity.x);
		buf.writeDouble(velocity.y);
		buf.writeDouble(velocity.z);
		ServerPlayNetworking.send(player, S2C_PORTAL_VELOCITY, buf);
	}
}
