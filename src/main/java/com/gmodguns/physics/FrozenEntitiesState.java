package com.gmodguns.physics;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.world.PersistentState;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class FrozenEntitiesState extends PersistentState {
	public static final String STATE_KEY = "gmodguns_frozen_entities";

	public record FrozenRecord(
			double x,
			double y,
			double z,
			float yaw,
			float pitch,
			boolean originalNoGravity,
			boolean originalAiDisabled
	) {
	}

	private final Map<UUID, FrozenRecord> frozenEntities = new HashMap<>();

	public FrozenEntitiesState() {
	}

	public static FrozenEntitiesState fromNbt(NbtCompound nbt) {
		FrozenEntitiesState state = new FrozenEntitiesState();
		NbtList list = nbt.getList("FrozenEntities", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < list.size(); i++) {
			NbtCompound entry = list.getCompound(i);
			if (!entry.containsUuid("Uuid")) {
				continue;
			}
			UUID uuid = entry.getUuid("Uuid");
			FrozenRecord record = new FrozenRecord(
					entry.getDouble("X"),
					entry.getDouble("Y"),
					entry.getDouble("Z"),
					entry.getFloat("Yaw"),
					entry.getFloat("Pitch"),
					entry.getBoolean("OrigNoGravity"),
					entry.getBoolean("OrigAiDisabled")
			);
			state.frozenEntities.put(uuid, record);
		}
		return state;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound nbt) {
		NbtList list = new NbtList();
		for (Map.Entry<UUID, FrozenRecord> mapEntry : this.frozenEntities.entrySet()) {
			NbtCompound entry = new NbtCompound();
			FrozenRecord r = mapEntry.getValue();
			entry.putUuid("Uuid", mapEntry.getKey());
			entry.putDouble("X", r.x());
			entry.putDouble("Y", r.y());
			entry.putDouble("Z", r.z());
			entry.putFloat("Yaw", r.yaw());
			entry.putFloat("Pitch", r.pitch());
			entry.putBoolean("OrigNoGravity", r.originalNoGravity());
			entry.putBoolean("OrigAiDisabled", r.originalAiDisabled());
			list.add(entry);
		}
		nbt.put("FrozenEntities", list);
		return nbt;
	}

	public Map<UUID, FrozenRecord> getEntries() {
		return this.frozenEntities;
	}

	public boolean isFrozen(UUID uuid) {
		return this.frozenEntities.containsKey(uuid);
	}

	@Nullable
	public FrozenRecord get(UUID uuid) {
		return this.frozenEntities.get(uuid);
	}

	public void put(UUID uuid, FrozenRecord record) {
		this.frozenEntities.put(uuid, record);
		this.markDirty();
	}

	@Nullable
	public FrozenRecord remove(UUID uuid) {
		FrozenRecord removed = this.frozenEntities.remove(uuid);
		if (removed != null) {
			this.markDirty();
		}
		return removed;
	}
}
