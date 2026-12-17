package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.Placement;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A visible face, optionally its outward edge and the perpendicular edge at a corner. */
record SnapTarget(BlockPos block, Direction surface, Direction edge, Direction corner) {
    private static final double ENTER=0.4, RELEASE=0.6, TIE=0.08;

    static SnapTarget find(Vec3 eye, HitResult hit, Predicate<BlockPos> solid, SnapTarget previous) {
        var direct=hit instanceof BlockHitResult b && hit.getType()==HitResult.Type.BLOCK
            ? new SnapTarget(b.getBlockPos().immutable(),b.getDirection(),null,null) : null;
        var ray=hit.getLocation().subtract(eye);
        double length=ray.length();
        double bestScore=Double.POSITIVE_INFINITY;
        SnapTarget best=null;

        // Intersect the three families of grid planes, never looking through a real hit.
        // Only the cells immediately bordering the ray on each plane can be in range.
        for(Axis axis:Axis.values()) {
            double start=eye.get(axis), travel=ray.get(axis);
            if(Math.abs(travel)<1e-8) continue;
            int step=travel>0 ? 1 : -1;
            var surface=direction(axis,-step);
            Axis u=axis==Axis.X ? Axis.Y : Axis.X;
            Axis v=axis==Axis.Z ? Axis.Y : Axis.Z;
            int first=step>0 ? (int)Math.floor(start)+1 : (int)Math.ceil(start)-1;
            for(int plane=first; ;plane+=step) {
                double t=(plane-start)/travel;
                double depth=t*length;
                if(t>1 || depth>bestScore+TIE || (direct!=null && length-depth<RELEASE)) break;
                var point=eye.add(ray.scale(t));
                var gap=BlockPos.containing(point.relative(surface,-0.5));
                if(solid.test(gap)) continue;
                double x=point.get(u)-gap.get(u), y=point.get(v)-gap.get(v);
                for(int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) {
                    if(i==0 && j==0) continue;
                    double dx=i==0 ? 0 : i<0 ? x : 1-x;
                    double dy=j==0 ? 0 : j<0 ? y : 1-y;
                    double distance=Math.sqrt(dx*dx+dy*dy);
                    if(distance>RELEASE+1e-8) continue;
                    var block=gap.relative(u,i).relative(v,j);
                    if((direct!=null && direct.block.equals(block)) || !solid.test(block)
                        || solid.test(block.relative(surface))) continue;

                    Direction edge,corner;
                    if(i!=0 && j!=0) {
                        var a=direction(u,-i);
                        var b=direction(v,-j);
                        if(solid.test(block.relative(a)) || solid.test(block.relative(b))) continue;
                        // Beyond both ends of a corner, break a close tie with the last direction.
                        boolean alongU=dx>=dy;
                        if((Math.abs(dx-dy)<=TIE || distance>ENTER) && previous!=null && previous.block.equals(block)
                            && previous.surface==surface && (previous.edge==a || previous.edge==b)) alongU=previous.edge==a;
                        edge=alongU ? a : b;
                        corner=alongU ? b : a;
                    } else {
                        edge=i!=0 ? direction(u,-i) : direction(v,-j);
                        corner=cornerAt(block,i!=0 ? v : u,i!=0 ? y : x,solid);
                    }
                    boolean held=previous!=null && previous.surface==surface && previous.edge==edge
                        && previous.block.get(axis)==block.get(axis)
                        && previous.block.get(edge.getAxis())==block.get(edge.getAxis())
                        && previous.block.distManhattan(block)<=1;
                    if(!held && distance>ENTER+1e-8) continue;
                    double score=depth+distance-(held ? TIE : 0);
                    if(score<bestScore) {
                        bestScore=score;
                        best=new SnapTarget(block,surface,edge,corner);
                    }
                }
            }
        }
        return best!=null ? best : direct;
    }

    private static Direction direction(Axis axis,int sign) {
        return Direction.fromAxisAndDirection(axis,sign>0 ? AxisDirection.POSITIVE : AxisDirection.NEGATIVE);
    }

    private static Direction cornerAt(BlockPos block,Axis tangent,double fraction,Predicate<BlockPos> solid) {
        var positive=direction(tangent,1);
        boolean low=!solid.test(block.relative(tangent,-1));
        boolean high=!solid.test(block.relative(tangent,1));
        // A one-block-wide support has two ends. Leave its middle available for centering.
        if(low && fraction<=(high ? ENTER : RELEASE)) return positive.getOpposite();
        if(high && 1-fraction<=(low ? ENTER : RELEASE)) return positive;
        return null;
    }

    BlockPos origin(List<Definition> parts,int turns,Predicate<BlockPos> solid) {
        var box=Placement.footprint(parts,turns);
        return origin(box,pos->fits(parts,turns,box.anchor(),pos,solid));
    }

    BlockPos origin(Placement.Footprint box,Predicate<BlockPos> fits) {
        BlockPos origin;
        if(edge==null) {
            origin=box.touching(block,surface);
        } else {
            // Extend across the edge, keeping the visible surface flush with the old one.
            origin=block.relative(edge,1+box.extent(edge.getOpposite()))
                .relative(surface,-box.extent(surface));
            if(corner!=null) origin=origin.relative(corner,-box.extent(corner));
            else if(surface.getAxis()!=Axis.Y && edge.getAxis()!=Axis.Y) origin=origin.below(box.max().getY()/2);
        }
        if(fits.test(origin)) return origin;
        // Only slide along the selected edge. On a face, try horizontal in-plane shifts.
        for(Axis axis:Axis.values()) {
            if(axis==surface.getAxis() || (edge==null ? axis==Axis.Y : axis==edge.getAxis())) continue;
            var left=origin.relative(axis,-1);
            if(fits.test(left)) return left;
            var right=origin.relative(axis,1);
            if(fits.test(right)) return right;
        }
        return origin;
    }

    private static boolean fits(List<Definition> parts,int turns,BlockPos anchor,BlockPos origin,Predicate<BlockPos> solid) {
        var rotation=Placement.rotation(turns);
        var offset=origin.subtract(anchor.rotate(rotation));
        for(var part:parts) for(var cell:part.cells()) {
            if(solid.test(cell.pos().rotate(rotation).offset(offset))) return false;
        }
        return true;
    }
}
