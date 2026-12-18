package com.pureneko.buildswarm.client;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RenderTransformsTest {
    @Test void snapMarkerStaysOnTheSelectedFaceAtLargeCoordinates() {
        BlockPos p=new BlockPos(1234567,58,-654321);
        Vec3d center=Legacy.center(p);
        for(EnumFacing face:EnumFacing.values()) {
            Vec3d marker=Legacy.shift(center,face,.506);
            assertEquals(.506,center.distanceTo(marker),1e-7);
            assertEquals(face.getAxisDirection().getOffset()*.506,Legacy.coord(marker.subtract(center),face.getAxis()),1e-7);
        }
    }

    @Test void oppositeViewingOctantsUseComplementaryFaceMasks() {
        for(int x:new int[]{-1,1}) for(int y:new int[]{-1,1}) for(int z:new int[]{-1,1}) {
            int front=PreviewSurface.view(x,y,z),back=PreviewSurface.view(-x,-y,-z);
            assertEquals(0,front&back);
            assertEquals(63,front|back);
        }
    }
}
