package com.pureneko.buildswarm.data;

import com.pureneko.buildswarm.compat.IEDummyAdapter;
import net.minecraft.util.math.BlockPos;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.Rotation;
import net.minecraft.block.state.IBlockState;

@lombok.Value @lombok.experimental.Accessors(fluent=true)
public class Cell {
    BlockPos pos;
    IBlockState state;
    NBTTagCompound nbt;
    public Cell at(BlockPos origin, Rotation rotation) {
        return new Cell(pos.rotate(rotation).add(origin), IEDummyAdapter.rotate(state,rotation), nbt == null ? null : nbt.copy());
    }
}
