package com.gmodguns.client.input;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public final class ModKeyBindings {
	public static KeyBinding ROTATE_UNFREEZE_KEY;
	public static KeyBinding CLOSE_PORTALS_KEY;

	private ModKeyBindings() {
	}

	public static void register() {
		ROTATE_UNFREEZE_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.gmodguns.rotate_unfreeze",
				InputUtil.Type.KEYSYM,
				GLFW.GLFW_KEY_R,
				"category.gmodguns"
		));
		CLOSE_PORTALS_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.gmodguns.close_portals",
				InputUtil.Type.KEYSYM,
				GLFW.GLFW_KEY_G,
				"category.gmodguns"
		));
	}
}
