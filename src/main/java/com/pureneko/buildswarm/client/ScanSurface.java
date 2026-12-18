package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Cell;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import lombok.var;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.IBlockAccess;

/** A single exposed strip of the construction preview. Both axes are half extents. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
class ScanSurface {
    Vec3d center;
    Vec3d across;
    Vec3d along;

    private static final AxisAlignedBB CUBE=new AxisAlignedBB(0,0,0,1,1,1);

    static double phase(long elapsed,int index) {
        double cycles=elapsed/1150.0+index*0.381966;
        return cycles-Math.floor(cycles);
    }

    static int emitters(int drones,int cells) {
        return Math.max(1,Math.min(Math.min(8,drones),cells));
    }

    // Group a freshly decoded preview once. Row-by-row build order can put the tail of
    // one floor and the beginning of the next on opposite sides of a building.
    static void groupBySite(List<Cell> cells,int drones,boolean alongZ) {
        if(drones==0||cells.size()<2) return;
        int groups=emitters(drones,cells.size());
        if(groups>1) cells.sort(Comparator.comparingInt((Cell c)->alongZ?c.pos().getZ():c.pos().getX())
            .thenComparingInt(c->alongZ?c.pos().getX():c.pos().getZ()));
        for(int group=0;group<groups;group++) {
            int first=group*cells.size()/groups,end=(group+1)*cells.size()/groups;
            double x=0,y=0,z=0;
            for(int i=first;i<end;i++) {
                var pos=cells.get(i).pos();
                x+=pos.getX(); y+=pos.getY(); z+=pos.getZ();
            }
            var center=new Vec3d(x,y,z).scale(1.0/(end-first));
            double best=Double.MAX_VALUE;
            int nearest=first;
            for(int i=first;i<end;i++) {
                double distance=new Vec3d(cells.get(i).pos()).squareDistanceTo(center);
                if(distance<best) { nearest=i; best=distance; }
            }
            // Keep a real cell as the shared anchor for both the beam and the aircraft.
            Collections.swap(cells,nearest,(first+end-1)/2);
        }
    }

    static BlockPos anchor(List<Cell> cells,int group,int groups) {
        int first=group*cells.size()/groups,end=(group+1)*cells.size()/groups;
        return cells.get((first+end-1)/2).pos();
    }

    static ScanSurface select(IBlockAccess level,List<Cell> cells,int group,int groups,Vec3d source,Vec3d camera,boolean drone) {
        int first=group*cells.size()/groups, end=(group+1)*cells.size()/groups;
        var section=new HashMap<BlockPos,Cell>(end-first);
        for(int i=first;i<end;i++) section.put(cells.get(i).pos(),cells.get(i));

        // A midpoint between the first and last positions can be in empty space.
        var anchor=anchor(cells,group,groups);
        var delta=source.subtract(Legacy.center(anchor));
        boolean flat=!section.containsKey(anchor.up())&&!section.containsKey(anchor.down());
        var face=delta.y>0.5&&(drone||flat) ? EnumFacing.UP : EnumFacing.getFacingFromVector((float)delta.x,(float)delta.y,(float)delta.z);
        while(section.containsKey(anchor.offset(face))) anchor=anchor.offset(face);
        // Across a floor, keep the contact line broad even for a low viewing angle.
        var view=camera.subtract(Legacy.center(anchor));
        EnumFacing width=face.getAxis()==EnumFacing.Axis.X||
            face.getAxis()==EnumFacing.Axis.Y&&Math.abs(view.x)>Math.abs(view.z)?EnumFacing.SOUTH:EnumFacing.EAST;
        var bounds=shape(section.get(anchor),level);
        var strip=bounds.offset(anchor);
        if(bounds.equals(CUBE)) {
            for(int sign:new int[]{-1,1}) {
                for(int i=1;i<=(drone?1:2);i++) {
                    var pos=anchor.offset(width,sign*i);
                    var neighbor=section.get(pos);
                    if(neighbor==null||section.containsKey(pos.offset(face))||!shape(neighbor,level).equals(CUBE)) break;
                    strip=strip.union(new AxisAlignedBB(pos));
                }
            }
        }
        return onFace(strip,face,width);
    }

    private static AxisAlignedBB shape(Cell cell,IBlockAccess level) {
        try { return cell.state().getBoundingBox(level,cell.pos()); }
        catch(RuntimeException foreignBlock) { return CUBE; }
    }

    static ScanSurface onFace(AxisAlignedBB box,EnumFacing face,EnumFacing width) {
        var sweep=face.getAxis()!=EnumFacing.Axis.Y ? EnumFacing.UP :
            width.getAxis()==EnumFacing.Axis.X ? EnumFacing.SOUTH : EnumFacing.EAST;
        var center=Legacy.shift(box.getCenter(),face,extent(box,face)*0.5+0.009);
        var across=new Vec3d(width.getDirectionVec()).scale(extent(box,width)*0.49);
        var along=new Vec3d(sweep.getDirectionVec()).scale(extent(box,sweep)*0.495);
        return new ScanSurface(center,across,along);
    }

    private static double extent(AxisAlignedBB box,EnumFacing direction) {
        return direction.getAxis()==EnumFacing.Axis.X?box.maxX-box.minX:direction.getAxis()==EnumFacing.Axis.Y?box.maxY-box.minY:box.maxZ-box.minZ;
    }

    Vec3d line(double phase) {
        return center.add(along.scale(-0.92*Math.cos(phase*(2 * Math.PI))));
    }
}
