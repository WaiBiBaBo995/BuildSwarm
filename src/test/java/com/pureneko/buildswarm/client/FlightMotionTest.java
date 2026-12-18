package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Cell;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.Predicate;
import lombok.var;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FlightMotionTest {
    private static final Predicate<Vec3d> OPEN=p->true;
    private static final Vec3d SITE=new Vec3d(0,0,12);

    @Test void theFleetKeepsItsSpatialOrderEvenWhenAFloorChanges() {
        for(boolean alongZ:new boolean[]{false,true}) {
            var cells=new ArrayList<Cell>();
            for(int layer=0;layer<2;layer++) for(int x=-6;x<=6;x++)
                cells.add(new Cell(new BlockPos(alongZ?0:x,layer,alongZ?x:0),null,null));
            ScanSurface.groupBySite(cells,3,alongZ);
            double previous=-100;
            for(int group=0;group<3;group++) {
                var anchor=ScanSurface.anchor(cells,group,3);
                var drone=new DroneMotion(group,3,alongZ);
                drone.update(Vec3d.ZERO,Legacy.center(anchor),true,2000,0,0,OPEN);
                double coordinate=alongZ?drone.position.z:drone.position.x;
                assertTrue(coordinate>previous+1);
                previous=coordinate;
            }
        }
    }

    @Test void launchAndReturnAreStaggeredWithinTheServerWindow() {
        var first=new DroneMotion(0,4,false);
        var last=new DroneMotion(3,4,false);
        assertTrue(first.update(Vec3d.ZERO,SITE,false,0,0,0,OPEN));
        assertFalse(last.update(Vec3d.ZERO,SITE,false,0,0,0,OPEN));
        for(var drone:new DroneMotion[]{first,last}) {
            for(int t=50;t<=1200;t+=50) drone.update(Vec3d.ZERO,SITE,false,t,0,0,OPEN);
            assertTrue(drone.position.distanceTo(SITE)<3);
            assertTrue(drone.update(Vec3d.ZERO,null,false,1500,0,1500,OPEN));
        }
        assertTrue(first.position.distanceTo(last.position)>1);
        assertFalse(last.update(Vec3d.ZERO,null,false,2500,0,1500,OPEN));
        assertTrue(first.update(Vec3d.ZERO,null,false,2500,0,1500,OPEN));
        assertFalse(first.update(Vec3d.ZERO,null,false,2700,0,1500,OPEN));
    }

    @Test void nearWorkStaysLevelAndFarWorkArcsWithoutSnapping() {
        var drone=new DroneMotion(0,1,false);
        drone.update(Vec3d.ZERO,SITE,true,2000,0,0,OPEN);
        var start=drone.position;
        var near=SITE.add(1,0,0);
        drone.update(Vec3d.ZERO,near,true,2050,0,0,OPEN);
        assertEquals(start,drone.position);
        drone.update(Vec3d.ZERO,near,true,2140,0,0,OPEN);
        assertEquals(start.y,drone.position.y,1e-6);
        assertTrue(drone.position.x>start.x&&drone.position.x<start.x+1);
        drone.update(Vec3d.ZERO,near,true,2300,0,0,OPEN);
        assertEquals(start.add(1,0,0),drone.position);
        var far=near.add(0,0,12);
        drone.update(Vec3d.ZERO,far,true,2350,0,0,OPEN);
        drone.update(Vec3d.ZERO,far,true,2650,0,0,OPEN);
        assertTrue(drone.position.y>start.y+1);
        var before=drone.position;
        drone.update(Vec3d.ZERO,SITE,true,2666,0,0,OPEN);
        assertTrue(before.distanceTo(drone.position)<0.6);
        assertTrue(Math.abs(drone.roll)<=0.24&&Math.abs(drone.pitch)<=0.16);
    }

    @Test void routesLiftOrSidestepAndAlwaysReachTheirDestination() {
        for(Predicate<Vec3d> free:Arrays.<Predicate<Vec3d>>asList(
                p->Math.abs(p.z-6)>1||p.y>1,
                p->Math.abs(p.z-6)>1||Math.abs(p.x)>1)) {
            var path=DroneMotion.plan(Vec3d.ZERO,SITE,Vec3d.ZERO,Vec3d.ZERO,free);
            assertTrue(path.clear(free));
            assertTrue(free.test(path.at(0.5)));
            assertEquals(Vec3d.ZERO,path.at(0));
            assertEquals(SITE,path.at(1));
        }
        var sealed=DroneMotion.plan(Vec3d.ZERO,SITE,Vec3d.ZERO,Vec3d.ZERO,p->false);
        assertEquals(SITE,sealed.at(1));
    }

    @Test void materialsFanOutTumbleAndSettleOnTheChosenCell() {
        var a=MaterialMotion.launch(Vec3d.ZERO,SITE,0);
        var b=MaterialMotion.launch(Vec3d.ZERO,SITE,1);
        assertTrue(a.from().x*b.from().x<0);
        assertNotEquals(a.axis(),b.axis());
        assertEquals(1,a.axis().length(),1e-6);
        assertTrue(a.axis().x!=0&&a.axis().z!=0);
        assertTrue(a.at(0.5).distanceTo(b.at(0.5))>0.4);
        assertTrue(a.at(0.5).y>0.5);
        assertEquals(SITE,a.at(1));
        assertEquals(0,MaterialMotion.rotation(1),1e-6);
        assertEquals(0,MaterialMotion.scale(1,8),1e-6);
        assertTrue(MaterialMotion.scale(0.25,0.5)<MaterialMotion.scale(0.25,5)*0.33);
        assertTrue(Math.abs(MaterialMotion.rotation(0.9))<Math.abs(MaterialMotion.rotation(0.1)-MaterialMotion.rotation(0)));
    }
}
