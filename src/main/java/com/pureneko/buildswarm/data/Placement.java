package com.pureneko.buildswarm.data;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;

public final class Placement {
    public static BlockPos minimum(BlockPos a, BlockPos b) {
        return new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
    }
    private static BlockPos maximum(BlockPos a, BlockPos b) {
        return new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));
    }
    public static Rotation rotation(int turns) { return Rotation.values()[Math.floorMod(turns,4)]; }

    private record Bounds(BlockPos min, BlockPos max) {
        BlockPos anchor() {
            return new BlockPos(Math.floorDiv(min.getX()+max.getX(),2), min.getY(),
                Math.floorDiv(min.getZ()+max.getZ(),2));
        }
    }

    // Voxels.read has already discarded air. Treat all parts of a blueprint as one box.
    private static Bounds bounds(List<Definition> parts) {
        int x0=Integer.MAX_VALUE,y0=x0,z0=x0,x1=Integer.MIN_VALUE,y1=x1,z1=x1;
        for(var part:parts) for(var cell:part.cells()) {
            var p=cell.pos();
            x0=Math.min(x0,p.getX()); x1=Math.max(x1,p.getX());
            y0=Math.min(y0,p.getY()); y1=Math.max(y1,p.getY());
            z0=Math.min(z0,p.getZ()); z1=Math.max(z1,p.getZ());
        }
        return x0>x1 ? null : new Bounds(new BlockPos(x0,y0,z0),new BlockPos(x1,y1,z1));
    }

    public static BlockPos anchor(List<Definition> parts) {
        var box=bounds(parts);
        return box==null ? BlockPos.ZERO : box.anchor();
    }

    /** Rotated cell offsets from the same bottom anchor that transform() uses. */
    public record Footprint(BlockPos anchor, BlockPos min, BlockPos max) {
        public int extent(Direction side) {
            var axis=side.getAxis();
            return side.getAxisDirection()==Direction.AxisDirection.POSITIVE ? max.get(axis) : -min.get(axis);
        }

        public BlockPos touching(BlockPos target, Direction face) {
            var origin=target.relative(face,1+extent(face.getOpposite()));
            return face.getAxis()==Direction.Axis.Y ? origin : origin.below(max.getY()/2);
        }
    }

    public static Footprint footprint(List<Definition> parts,int turns) {
        var box=bounds(parts);
        if(box==null) return new Footprint(BlockPos.ZERO,BlockPos.ZERO,BlockPos.ZERO);
        var anchor=box.anchor();
        var rotation=rotation(turns);
        // Rotate around the original anchor so even widths keep the correct extra block.
        var a=box.min().subtract(anchor).rotate(rotation);
        var b=box.max().subtract(anchor).rotate(rotation);
        return new Footprint(anchor,minimum(a,b),maximum(a,b));
    }

    public static BlockPos snappedOrigin(List<Definition> parts, int turns, BlockPos target, Direction face) {
        return footprint(parts,turns).touching(target,face);
    }
    public static List<Cell> transform(Definition part,BlockPos anchorOffset,BlockPos origin,int turns) {
        // Finish each retaining wall before a source can start ticking, even during a slow or paused build.
        var rotation=rotation(turns);
        return part.cells().stream().map(c->new Cell(c.pos().subtract(anchorOffset),c.state(),c.nbt()).at(origin,rotation))
            .sorted(Comparator.comparingInt((Cell c)->c.pos().getY())
                .thenComparingInt(c->c.state().getBlock() instanceof LiquidBlock?1:0)
                .thenComparingInt(c->c.pos().getX()).thenComparingInt(c->c.pos().getZ())).toList();
    }
    public static BlockPos size(List<Definition> parts,int turns) {
        var box=bounds(parts);
        if(box==null) return BlockPos.ZERO;
        var span=box.max().subtract(box.min()).rotate(rotation(turns));
        return new BlockPos(Math.abs(span.getX())+1,span.getY()+1,Math.abs(span.getZ())+1);
    }
}
