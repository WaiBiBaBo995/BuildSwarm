package com.pureneko.buildswarm.client;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScanSurfaceTest {
    private static final double EPS=1e-6;

    @Test void theWholeLineStaysOnEachFaceThroughBothSweepDirections() {
        var box=new AABB(-4,32,7,-1,32.5,8);
        for(var face:Direction.values()) {
            var width=face.getAxis()==Direction.Axis.X?Direction.SOUTH:Direction.EAST;
            var strip=ScanSurface.onFace(box,face,width);
            assertEquals(0,strip.across().dot(strip.along()),EPS);
            assertEquals(strip.line(0),strip.line(1));
            assertTrue(strip.line(0).distanceTo(strip.line(0.5))>0.4);
            var normal=Vec3.atLowerCornerOf(face.getUnitVec3i());
            for(int step=0;step<=32;step++) {
                var center=strip.line(step/32.0);
                for(var tip:new Vec3[]{center.add(strip.across()),center.subtract(strip.across())}) {
                    assertEquals(0.009,Math.sqrt(box.distanceToSqr(tip)),EPS);
                    assertTrue(box.contains(tip.subtract(normal.scale(0.01))));
                }
            }
        }
    }

    @Test void dronesSweepOutOfPhaseAndRepeatWithoutADiscontinuity() {
        for(int i=0;i<8;i++) {
            double phase=ScanSurface.phase(350,i);
            assertTrue(phase>=0&&phase<1);
            assertEquals(phase,ScanSurface.phase(1500,i),EPS);
            for(int j=0;j<i;j++) assertNotEquals(phase,ScanSurface.phase(350,j),0.05);
        }
    }
}
