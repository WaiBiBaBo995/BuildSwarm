package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Cell;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A single exposed strip of the construction preview. Both axes are half extents. */
record ScanSurface(Vec3 center,Vec3 across,Vec3 along) {
    private static final AABB CUBE=new AABB(0,0,0,1,1,1);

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
            var center=new Vec3(x,y,z).scale(1.0/(end-first));
            double best=Double.MAX_VALUE;
            int nearest=first;
            for(int i=first;i<end;i++) {
                double distance=Vec3.atLowerCornerOf(cells.get(i).pos()).distanceToSqr(center);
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

    static ScanSurface select(BlockGetter level,List<Cell> cells,int group,int groups,Vec3 source,Vec3 camera,boolean drone) {
        int first=group*cells.size()/groups, end=(group+1)*cells.size()/groups;
        var section=HashMap.<BlockPos,Cell>newHashMap(end-first);
        for(int i=first;i<end;i++) section.put(cells.get(i).pos(),cells.get(i));

        // A midpoint between the first and last positions can be in empty space.
        var anchor=anchor(cells,group,groups);
        var delta=source.subtract(Vec3.atCenterOf(anchor));
        boolean flat=!section.containsKey(anchor.above())&&!section.containsKey(anchor.below());
        var face=delta.y>0.5&&(drone||flat) ? Direction.UP : Direction.getApproximateNearest(delta.x,delta.y,delta.z);
        while(section.containsKey(anchor.relative(face))) anchor=anchor.relative(face);
        // Across a floor, keep the contact line broad even for a low viewing angle.
        var view=camera.subtract(Vec3.atCenterOf(anchor));
        var width=switch(face.getAxis()) {
            case X -> Direction.SOUTH;
            case Z -> Direction.EAST;
            case Y -> Math.abs(view.x)>Math.abs(view.z)?Direction.SOUTH:Direction.EAST;
        };
        var bounds=shape(section.get(anchor),level);
        var strip=bounds.move(anchor);
        if(bounds.equals(CUBE)) {
            for(int sign:new int[]{-1,1}) {
                for(int i=1;i<=(drone?1:2);i++) {
                    var pos=anchor.relative(width,sign*i);
                    var neighbor=section.get(pos);
                    if(neighbor==null||section.containsKey(pos.relative(face))||!shape(neighbor,level).equals(CUBE)) break;
                    strip=strip.minmax(new AABB(pos));
                }
            }
        }
        return onFace(strip,face,width);
    }

    private static AABB shape(Cell cell,BlockGetter level) {
        var shape=cell.state().getShape(level,cell.pos());
        return shape.isEmpty()?CUBE:shape.bounds();
    }

    static ScanSurface onFace(AABB box,Direction face,Direction width) {
        var sweep=face.getAxis()!=Direction.Axis.Y ? Direction.UP :
            width.getAxis()==Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        var center=box.getCenter().relative(face,extent(box,face)*0.5+0.009);
        var across=Vec3.atLowerCornerOf(width.getUnitVec3i()).scale(extent(box,width)*0.49);
        var along=Vec3.atLowerCornerOf(sweep.getUnitVec3i()).scale(extent(box,sweep)*0.495);
        return new ScanSurface(center,across,along);
    }

    private static double extent(AABB box,Direction direction) {
        return box.max(direction.getAxis())-box.min(direction.getAxis());
    }

    Vec3 line(double phase) {
        return center.add(along.scale(-0.92*Math.cos(phase*Math.TAU)));
    }
}
