package com.pureneko.buildswarm.external;

import com.pureneko.buildswarm.server.WorldSafety;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Shared by the import picker and authoritative validation. */
public final class ImportableBlock {
    private ImportableBlock() {}

    public static boolean ordinary(BlockState state) {
        var block=state.getBlock();
        if(com.pureneko.buildswarm.compat.Assemblies.owner(state)!=null) return false;
        if(state.isAir()||WorldSafety.special(state)||block instanceof GameMasterBlock||block.defaultDestroyTime()<0
            ||block==Blocks.LIGHT||block==Blocks.STRUCTURE_VOID||block==Blocks.SPAWNER||block==Blocks.TRIAL_SPAWNER
            ||block==Blocks.VAULT||block==Blocks.MOVING_PISTON||block==Blocks.PISTON_HEAD) return false;
        if(!state.getFluidState().isEmpty()||state.getOptionalValue(BlockStateProperties.WATERLOGGED).orElse(false)
            ||block.asItem()==Items.AIR&&!(block instanceof FlowerPotBlock)
            ||block instanceof AbstractCauldronBlock&&block!=Blocks.CAULDRON
            ||block instanceof CandleCakeBlock||state.getOptionalValue(BlockStateProperties.CAN_SUMMON).orElse(false)
            ||state.getOptionalValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES).orElse(0)>0
            ||state.getOptionalValue(BlockStateProperties.LEVEL_HONEY).orElse(0)>0
            ||block==Blocks.COMPOSTER&&state.getValue(ComposterBlock.LEVEL)>0) return false;
        return true;
    }
}
