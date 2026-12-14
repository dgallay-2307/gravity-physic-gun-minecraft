package com.gmodguns.physics;

public enum GunType {
	GRAVITY((byte) 0),
	PHYSICS((byte) 1);

	private final byte id;

	GunType(byte id) {
		this.id = id;
	}

	public byte getId() {
		return id;
	}

	public static GunType fromId(byte id) {
		return id == 1 ? PHYSICS : GRAVITY;
	}
}
