package com.pureneko.buildswarm.data;

import com.pureneko.buildswarm.compat.IEDummyAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

public record Cell(BlockPos pos, BlockState state, CompoundTag nbt) {
    public Cell at(BlockPos origin, Rotation rotation) {
        return new Cell(pos.rotate(rotation).offset(origin), IEDummyAdapter.rotate(state,rotation), nbt == null ? null : nbt.copy());
    }
}
