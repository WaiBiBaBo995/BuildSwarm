package com.pureneko.buildswarm.data;

import lombok.var;
import com.pureneko.buildswarm.compat.MachinePresets;
import java.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.block.BlockLiquid;
import net.minecraft.util.Rotation;

public final class Placement {
    public static BlockPos minimum(BlockPos a, BlockPos b) {
        return new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
    }
    public static BlockPos maximum(BlockPos a, BlockPos b) {
        return new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));
    }
    public static boolean hasMek(List<Definition> parts) {
        for(var part:parts) {
            if(MachinePresets.isMek(part.id())) return true;
            for(var assembly:part.assemblies()) if(MachinePresets.isMek(assembly.type())) return true;
        }
        return false;
    }
    public static boolean sectional(List<Definition> parts) {
        return parts.size()>1&&parts.stream().allMatch(d->"external".equals(d.category())&&d.id().equals(com.pureneko.buildswarm.BuildSwarm.id("copied_blocks")));
    }
    public static int droneWork(List<Definition> parts,int total) {
        return sectional(parts)?parts.stream().mapToInt(d->d.cells().size()).max().orElse(total):total;
    }
    public static Rotation rotation(int turns) { return Rotation.values()[Math.floorMod(turns,4)]; }

    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Bounds {
        BlockPos min;
        BlockPos max;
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

    /** Downsampled icons only. Never use this visual approximation for billing or placement. */
    public static List<Cell> iconCells(List<Definition> parts,BlockPos anchor,int step) {
        var samples=new LinkedHashMap<BlockPos,Cell>();
        var cursor=new BlockPos.MutableBlockPos();
        for(var part:parts) for(var cell:part.cells()) {
            var pos=cell.pos();
            cursor.setPos((pos.getX()-anchor.getX())/step,(pos.getY()-anchor.getY())/step,
                (pos.getZ()-anchor.getZ())/step);
            if(!samples.containsKey(cursor)) {
                var key=cursor.toImmutable();
                samples.put(key,new Cell(key,cell.state(),null));
            }
        }
        return com.google.common.collect.ImmutableList.copyOf(samples.values());
    }

    public static BlockPos anchor(List<Definition> parts) {
        var box=bounds(parts);
        return box==null ? BlockPos.ORIGIN : box.anchor();
    }

    /** Rotated cell offsets from the same bottom anchor that transform() uses. */
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    public static class Footprint {
        BlockPos anchor;
        BlockPos min;
        BlockPos max;
        private int coord(BlockPos p, EnumFacing.Axis axis) { return axis==EnumFacing.Axis.X ? p.getX() : axis==EnumFacing.Axis.Y ? p.getY() : p.getZ(); }
        public int extent(EnumFacing side) {
            var axis=side.getAxis();
            return side.getAxisDirection()==EnumFacing.AxisDirection.POSITIVE ? coord(max,axis) : -coord(min,axis);
        }

        public BlockPos touching(BlockPos target, EnumFacing face) {
            var origin=target.offset(face,1+extent(face.getOpposite()));
            return face.getAxis()==EnumFacing.Axis.Y ? origin : origin.down(max.getY()/2);
        }
    }

    public static Footprint footprint(List<Definition> parts,int turns) {
        var box=bounds(parts);
        if(box==null) return new Footprint(BlockPos.ORIGIN,BlockPos.ORIGIN,BlockPos.ORIGIN);
        var anchor=box.anchor();
        var rotation=rotation(turns);
        // Rotate around the original anchor so even widths keep the correct extra block.
        var a=box.min().subtract(anchor).rotate(rotation);
        var b=box.max().subtract(anchor).rotate(rotation);
        return new Footprint(anchor,minimum(a,b),maximum(a,b));
    }

    public static BlockPos snappedOrigin(List<Definition> parts, int turns, BlockPos target, EnumFacing face) {
        return footprint(parts,turns).touching(target,face);
    }
    public static List<Cell> transform(Definition part,BlockPos anchorOffset,BlockPos origin,int turns) {
        // Finish each retaining wall before a source can start ticking, even during a slow or paused build.
        var rotation=rotation(turns);
        var offset=origin.subtract(anchorOffset.rotate(rotation));
        return part.cells().stream().map(c->c.at(offset,rotation))
            .sorted(Comparator.comparingInt((Cell c)->c.pos().getY())
                .thenComparingInt(c->c.state().getBlock() instanceof BlockLiquid?1:0)
                .thenComparingInt(c->c.pos().getX()).thenComparingInt(c->c.pos().getZ())).collect(java.util.stream.Collectors.toList());
    }
    public static BlockPos size(List<Definition> parts,int turns) {
        var box=bounds(parts);
        if(box==null) return BlockPos.ORIGIN;
        var span=box.max().subtract(box.min()).rotate(rotation(turns));
        return new BlockPos(Math.abs(span.getX())+1,span.getY()+1,Math.abs(span.getZ())+1);
    }
}
