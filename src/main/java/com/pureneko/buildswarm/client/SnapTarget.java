package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.Placement;
import java.util.List;
import java.util.function.Predicate;
import lombok.var;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.EnumFacing.AxisDirection;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

/** A visible face, optionally its outward edge and the perpendicular edge at a corner. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
class SnapTarget {
    BlockPos block;
    EnumFacing surface;
    EnumFacing edge;
    EnumFacing corner;

    private static final double ENTER=0.4, RELEASE=0.6, TIE=0.08;

    static SnapTarget find(Vec3d eye, RayTraceResult hit, Predicate<BlockPos> solid, SnapTarget previous) {
        var direct=hit!=null && hit.typeOfHit==RayTraceResult.Type.BLOCK
            ? new SnapTarget(hit.getBlockPos().toImmutable(),hit.sideHit,null,null) : null;
        var ray=hit.hitVec.subtract(eye);
        double length=ray.length();
        double bestScore=Double.POSITIVE_INFINITY;
        SnapTarget best=null;

        // Intersect the three families of grid planes, never looking through a real hit.
        // Only the cells immediately bordering the ray on each plane can be in range.
        for(Axis axis:Axis.values()) {
            double start=Legacy.coord(eye,axis), travel=Legacy.coord(ray,axis);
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
                var gap=new BlockPos(Legacy.shift(point,surface,-0.5));
                if(solid.test(gap)) continue;
                double x=Legacy.coord(point,u)-Legacy.coord(gap,u), y=Legacy.coord(point,v)-Legacy.coord(gap,v);
                for(int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) {
                    if(i==0 && j==0) continue;
                    double dx=i==0 ? 0 : i<0 ? x : 1-x;
                    double dy=j==0 ? 0 : j<0 ? y : 1-y;
                    double distance=Math.sqrt(dx*dx+dy*dy);
                    if(distance>RELEASE+1e-8) continue;
                    var block=gap.offset(direction(u,1),i).offset(direction(v,1),j);
                    if((direct!=null && direct.block.equals(block)) || !solid.test(block)
                        || solid.test(block.offset(surface))) continue;

                    EnumFacing edge,corner;
                    if(i!=0 && j!=0) {
                        var a=direction(u,-i);
                        var b=direction(v,-j);
                        if(solid.test(block.offset(a)) || solid.test(block.offset(b))) continue;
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
                        && Legacy.coord(previous.block,axis)==Legacy.coord(block,axis)
                        && Legacy.coord(previous.block,edge.getAxis())==Legacy.coord(block,edge.getAxis())
                        && previous.block.distanceSq(block)<=1;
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

    private static EnumFacing direction(Axis axis,int sign) {
        return EnumFacing.getFacingFromAxis(sign>0 ? AxisDirection.POSITIVE : AxisDirection.NEGATIVE,axis);
    }

    private static EnumFacing cornerAt(BlockPos block,Axis tangent,double fraction,Predicate<BlockPos> solid) {
        var positive=direction(tangent,1);
        boolean low=!solid.test(block.offset(direction(tangent,1),-1));
        boolean high=!solid.test(block.offset(direction(tangent,1),1));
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
            origin=block.offset(edge,1+box.extent(edge.getOpposite()))
                .offset(surface,-box.extent(surface));
            if(corner!=null) origin=origin.offset(corner,-box.extent(corner));
            else if(surface.getAxis()!=Axis.Y && edge.getAxis()!=Axis.Y) origin=origin.down(box.max().getY()/2);
        }
        if(fits.test(origin)) return origin;
        // Only slide along the selected edge. On a face, try horizontal in-plane shifts.
        for(Axis axis:Axis.values()) {
            if(axis==surface.getAxis() || (edge==null ? axis==Axis.Y : axis==edge.getAxis())) continue;
            var left=origin.offset(direction(axis,1),-1);
            if(fits.test(left)) return left;
            var right=origin.offset(direction(axis,1),1);
            if(fits.test(right)) return right;
        }
        return origin;
    }

    private static boolean fits(List<Definition> parts,int turns,BlockPos anchor,BlockPos origin,Predicate<BlockPos> solid) {
        var rotation=Placement.rotation(turns);
        var offset=origin.subtract(anchor.rotate(rotation));
        for(var part:parts) for(var cell:part.cells()) {
            if(solid.test(cell.pos().rotate(rotation).add(offset))) return false;
        }
        return true;
    }
}
