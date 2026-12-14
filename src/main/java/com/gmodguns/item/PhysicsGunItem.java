package com.gmodguns.item;

import net.minecraft.block.BlockState;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class PhysicsGunItem extends Item {
	public PhysicsGunItem(Settings settings) {
		super(settings);
	}

	@Override
	public boolean canMine(BlockState state, World world, BlockPos pos, PlayerEntity miner) {
		return false;
	}

	@Override
	public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
		tooltip.add(Text.translatable("item.gmodguns.physics_gun.tooltip.1").formatted(Formatting.AQUA));
		tooltip.add(Text.translatable("item.gmodguns.physics_gun.tooltip.2").formatted(Formatting.GRAY));
		tooltip.add(Text.translatable("item.gmodguns.physics_gun.tooltip.3").formatted(Formatting.GRAY));
	}
}
