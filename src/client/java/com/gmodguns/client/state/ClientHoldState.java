package com.gmodguns.client.state;

import com.gmodguns.physics.GunType;
import net.minecraft.client.MinecraftClient;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientHoldState {
	public record HoldInfo(UUID holderUuid, int entityId, GunType gunType) {
	}

	private static final Map<UUID, HoldInfo> ACTIVE_HOLDS = new ConcurrentHashMap<>();

	private ClientHoldState() {
	}

	public static void update(UUID holderUuid, boolean holding, int entityId, GunType gunType) {
		if (holding && entityId >= 0) {
			ACTIVE_HOLDS.put(holderUuid, new HoldInfo(holderUuid, entityId, gunType));
		} else {
			ACTIVE_HOLDS.remove(holderUuid);
		}
	}

	@Nullable
	public static HoldInfo getHold(UUID playerUuid) {
		return ACTIVE_HOLDS.get(playerUuid);
	}

	public static boolean isLocalPlayerHolding(MinecraftClient client) {
		return client.player != null && ACTIVE_HOLDS.containsKey(client.player.getUuid());
	}

	public static Collection<HoldInfo> getAllHolds() {
		return Collections.unmodifiableCollection(ACTIVE_HOLDS.values());
	}

	public static void clear() {
		ACTIVE_HOLDS.clear();
	}
}
