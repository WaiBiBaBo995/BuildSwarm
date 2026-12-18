package com.pureneko.buildswarm.external;

import com.pureneko.buildswarm.server.WorldSafety;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraftforge.fluids.IFluidBlock;

/** The upload picker and authoritative import validation share the same deny list. */
public final class ImportableBlock {
    private ImportableBlock() {}

    public static boolean ordinary(IBlockState state) {
        Block block=state.getBlock();
        if(block==Blocks.AIR||WorldSafety.special(state)||state.getMaterial().isLiquid()||block instanceof IFluidBlock
            ||block==Blocks.STRUCTURE_VOID||block==Blocks.STRUCTURE_BLOCK||block==Blocks.MOB_SPAWNER
            ||block==Blocks.PISTON_EXTENSION||block==Blocks.PISTON_HEAD||block==Blocks.BEDROCK
            ||block==Blocks.COMMAND_BLOCK||block==Blocks.CHAIN_COMMAND_BLOCK||block==Blocks.REPEATING_COMMAND_BLOCK
            ||block==Blocks.BARRIER||block==Blocks.END_PORTAL_FRAME||block==Blocks.END_PORTAL) return false;
        return Item.getItemFromBlock(block)!=Items.AIR||block==Blocks.STANDING_SIGN||block==Blocks.WALL_SIGN
            ||block==Blocks.STANDING_BANNER||block==Blocks.WALL_BANNER||block==Blocks.BED;
    }
}
