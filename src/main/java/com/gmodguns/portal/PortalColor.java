package com.gmodguns.portal;

import net.minecraft.particle.DustParticleEffect;
import org.joml.Vector3f;

public enum PortalColor {
	BLUE((byte) 0, 0x00A2FF, 0.0f, 0.635f, 1.0f),
	ORANGE((byte) 1, 0xFF6A00, 1.0f, 0.416f, 0.0f);

	private final byte id;
	private final int rgbHex;
	private final float r;
	private final float g;
	private final float b;
	private final DustParticleEffect dustParticle;

	PortalColor(byte id, int rgbHex, float r, float g, float b) {
		this.id = id;
		this.rgbHex = rgbHex;
		this.r = r;
		this.g = g;
		this.b = b;
		this.dustParticle = new DustParticleEffect(new Vector3f(r, g, b), 1.0f);
	}

	public byte getId() {
		return this.id;
	}

	public int getRgbHex() {
		return this.rgbHex;
	}

	public float r() {
		return this.r;
	}

	public float g() {
		return this.g;
	}

	public float b() {
		return this.b;
	}

	public DustParticleEffect getDustParticle() {
		return this.dustParticle;
	}

	public PortalColor opposite() {
		return this == BLUE ? ORANGE : BLUE;
	}

	public static PortalColor fromId(byte id) {
		return id == 1 ? ORANGE : BLUE;
	}
}
