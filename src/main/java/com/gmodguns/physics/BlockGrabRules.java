package com.gmodguns.physics;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Set;

public final class BlockGrabRules {
	private static final Set<Block> FORBIDDEN_BLOCKS = Set.of(
			Blocks.BEDROCK,
			Blocks.BARRIER,
			Blocks.COMMAND_BLOCK,
			Blocks.CHAIN_COMMAND_BLOCK,
			Blocks.REPEATING_COMMAND_BLOCK,
			Blocks.STRUCTURE_BLOCK,
			Blocks.STRUCTURE_VOID,
			Blocks.JIGSAW,
			Blocks.LIGHT,
			Blocks.NETHER_PORTAL,
			Blocks.END_PORTAL,
			Blocks.END_PORTAL_FRAME,
			Blocks.END_GATEWAY,
			Blocks.SPAWNER,
			Blocks.PISTON_HEAD,
			Blocks.MOVING_PISTON,
			Blocks.FIRE,
			Blocks.SOUL_FIRE,
			Blocks.REINFORCED_DEEPSLATE
	);

	private BlockGrabRules() {
	}

	public static boolean canGrab(World world, BlockPos pos, BlockState state) {
		if (state.isAir()) {
			return false;
		}
		if (state.getBlock() instanceof FluidBlock) {
			return false;
		}
		if (FORBIDDEN_BLOCKS.contains(state.getBlock())) {
			return false;
		}
		// Indestructible blocks have negative hardness (-1.0f)
		if (state.getHardness(world, pos) < 0.0f) {
			return false;
		}
		// Avoid splitting multi-block structures (beds, doors, tall plants)
		if (state.contains(Properties.DOUBLE_BLOCK_HALF) || state.contains(Properties.BED_PART)) {
			return false;
		}
		return true;
	}
}
