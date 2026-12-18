package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.BuildSwarm;
import java.util.Optional;
import net.minecraft.block.Block;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.*;

final class Legacy {
    static ResourceLocation id(String raw) { return BuildSwarm.parse(raw); }
    static Optional<Block> block(ResourceLocation key) {
        return key!=null&&Block.REGISTRY.containsKey(key)?Optional.ofNullable(Block.REGISTRY.getObject(key)):Optional.empty();
    }
    static Vec3d center(BlockPos p) { return new Vec3d(p).add(0.5,0.5,0.5); }
    static Vec3d shift(Vec3d p,EnumFacing side,double amount) { return p.add(new Vec3d(side.getDirectionVec()).scale(amount)); }
    static double coord(Vec3d p,EnumFacing.Axis axis) { return axis==EnumFacing.Axis.X?p.x:axis==EnumFacing.Axis.Y?p.y:p.z; }
    static int coord(BlockPos p,EnumFacing.Axis axis) { return axis==EnumFacing.Axis.X?p.getX():axis==EnumFacing.Axis.Y?p.getY():p.getZ(); }
    static double horizontal(Vec3d v) { return v.x*v.x+v.z*v.z; }
    private Legacy() {}
}
