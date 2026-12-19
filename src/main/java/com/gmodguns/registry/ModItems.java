package com.gmodguns.registry;

import com.gmodguns.GModGunsMod;
import com.gmodguns.item.GravityGunItem;
import com.gmodguns.item.PhysicsGunItem;
import com.gmodguns.item.PortalGunItem;
import net.fabricmc.fabric.api.item.v1.FabricItemSettings;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Rarity;

public final class ModItems {
	public static final Item GRAVITY_GUN = registerItem("gravity_gun",
			new GravityGunItem(new FabricItemSettings().maxCount(1).rarity(Rarity.RARE)));

	public static final Item PHYSICS_GUN = registerItem("physics_gun",
			new PhysicsGunItem(new FabricItemSettings().maxCount(1).rarity(Rarity.EPIC)));

	public static final Item PORTAL_GUN = registerItem("portal_gun",
			new PortalGunItem(new FabricItemSettings().maxCount(1).rarity(Rarity.EPIC)));

	public static final ItemGroup GMOD_GUNS_GROUP = Registry.register(
			Registries.ITEM_GROUP,
			GModGunsMod.id("main"),
			FabricItemGroup.builder()
					.displayName(Text.translatable("itemGroup.gmodguns.main"))
					.icon(() -> new ItemStack(PHYSICS_GUN))
					.entries((displayContext, entries) -> {
						entries.add(GRAVITY_GUN);
						entries.add(PHYSICS_GUN);
						entries.add(PORTAL_GUN);
					})
					.build()
	);

	private ModItems() {
	}

	private static Item registerItem(String name, Item item) {
		return Registry.register(Registries.ITEM, GModGunsMod.id(name), item);
	}

	public static void register() {
		GModGunsMod.LOGGER.debug("Registered items and creative tab for {}", GModGunsMod.MOD_ID);
	}
}
