package com.pureneko.buildswarm.client;

import com.google.common.collect.ImmutableSet;
import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.Placement;
import java.util.Arrays;
import java.util.Set;
import lombok.var;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static net.minecraft.util.EnumFacing.*;
import static org.junit.jupiter.api.Assertions.*;

class SnapTargetTest {
    private static final BlockPos BASE=new BlockPos(-8,64,-4);
    private static final Vec3d TOP=Legacy.shift(Legacy.center(BASE),UP,.5);
    private static final Set<BlockPos> PLATFORM=ImmutableSet.of(BASE,BASE.north(),BASE.south());

    private static Definition cell(BlockPos pos) {
        return new Definition(null,"test",Arrays.asList(new Cell(pos,null,null)),Arrays.asList(),true,false);
    }
    private static RayTraceResult miss(Vec3d point) {
        return new RayTraceResult(RayTraceResult.Type.MISS,point,UP,new BlockPos(point));
    }
    private static SnapTarget vertical(double x,double z,Set<BlockPos> solid,SnapTarget previous) {
        var point=TOP.add(x,0,z);
        return SnapTarget.find(point.add(0,4,0),miss(point.add(0,-10,0)),solid::contains,previous);
    }

    @Test void findsAllVisibleEdgesFromAirAndAlignsTheRotatedBlueprint() {
        var parts=Arrays.asList(cell(new BlockPos(-4,3,1)),cell(new BlockPos(1,6,9)));
        for(var surface:EnumFacing.values()) for(var edge:EnumFacing.values()) {
            if(surface.getAxis()==edge.getAxis()) continue;
            var point=Legacy.shift(Legacy.shift(Legacy.center(BASE),surface,.5),edge,.75);
            var snap=SnapTarget.find(Legacy.shift(point,surface,3),miss(Legacy.shift(point,surface,-6)),BASE::equals,null);
            assertEquals(new SnapTarget(BASE,surface,edge,null),snap);
            for(int turns=0;turns<4;turns++) {
                var origin=snap.origin(parts,turns,BASE::equals);
                var a=parts.get(0).cells().get(0).pos().subtract(Placement.anchor(parts)).rotate(Placement.rotation(turns)).add(origin);
                var b=parts.get(parts.size()-1).cells().get(0).pos().subtract(Placement.anchor(parts)).rotate(Placement.rotation(turns)).add(origin);
                assertEquals(0,Math.max(distance(surface,a),distance(surface,b)),snap.toString());
                assertEquals(1,Math.min(distance(edge,a),distance(edge,b)),snap.toString());
            }
        }
    }
    private static int distance(EnumFacing side,BlockPos pos) {
        return side.getAxisDirection().getOffset()*(Legacy.coord(pos,side.getAxis())-Legacy.coord(BASE,side.getAxis()));
    }

    @Test void holdsTheSameEdgeUntilReleaseButCannotAcquireAnotherAtThatDistance() {
        var edge=new SnapTarget(BASE,UP,EAST,null);
        assertNull(vertical(0.901,0,PLATFORM,null));
        assertEquals(edge,vertical(0.9,0,PLATFORM,null));
        assertEquals(edge,vertical(1.1,0,PLATFORM,edge));
        assertNull(vertical(1.101,0,PLATFORM,edge));
        assertNull(vertical(1.0,0,PLATFORM,new SnapTarget(BASE.north(8),UP,EAST,null)));
        assertNull(vertical(1.0,0,PLATFORM,null));
    }

    @Test void exposedEdgeWinsOverDistantFloorButNotDirectFaceOrHiddenSeam() {
        var point=TOP.add(0.7,0,0);
        var far=new RayTraceResult(point.add(0,-7,0),UP,BASE.east().down(7));
        var eye=point.add(0,3,0);
        assertEquals(new SnapTarget(BASE,UP,EAST,null),SnapTarget.find(eye,far,PLATFORM::contains,null));
        var direct=new RayTraceResult(TOP,UP,BASE);
        assertEquals(new SnapTarget(BASE,UP,null,null),SnapTarget.find(eye,direct,PLATFORM::contains,null));
        assertNull(vertical(0.7,0,ImmutableSet.of(BASE,BASE.east()),null));
        assertNull(SnapTarget.find(eye,miss(point.add(0,0.1,0)),BASE::equals,null));
    }

    @Test void cornerChoosesOneDirectionAndKeepsItWhenNearlyTied() {
        var east=new SnapTarget(BASE,UP,EAST,SOUTH);
        var south=new SnapTarget(BASE,UP,SOUTH,EAST);
        var corner=ImmutableSet.of(BASE,BASE.north(),BASE.west());
        assertEquals(east,vertical(0.7,0.3,corner,null));
        assertEquals(east,vertical(0.7,0.71,corner,east));
        assertEquals(east,vertical(0.7,0.96,corner,east));
        assertEquals(south,vertical(0.59,0.8,corner,east));
        assertNull(vertical(0.8,0.8,corner,null));
        var parts=Arrays.asList(cell(BlockPos.ORIGIN),cell(new BlockPos(3,2,6)));
        for(int turns=0;turns<4;turns++) {
            var origin=east.origin(parts,turns,corner::contains);
            var box=Placement.footprint(parts,turns);
            assertEquals(BASE.east().getX(),origin.getX()+box.min().getX());
            assertEquals(BASE.getY(),origin.getY()+box.max().getY());
            assertEquals(BASE.getZ(),origin.getZ()+box.max().getZ());
        }
    }

    @Test void releasingCtrlOrSettingABatchStartImmediatelyClearsTheGuide() {
        var eye=TOP.add(0.8,5,0);
        var miss=miss(eye.add(0,-12,0));
        ClientState.paste=true;
        ClientState.blueprint=Arrays.asList(cell(BlockPos.ORIGIN));
        try {
            ClientInput.aim(miss,eye,true,PLATFORM::contains);
            assertEquals(BASE.east(),ClientState.origin);
            assertEquals(EAST,ClientState.snap.edge());
            ClientInput.aim(miss,eye,false,PLATFORM::contains);
            assertNull(ClientState.origin);
            assertNull(ClientState.snap);
            ClientState.batchStart=BASE.up(3);
            ClientInput.aim(miss,eye,true,pos->{throw new AssertionError("Batch end must ignore edge candidates");});
            assertEquals(BASE.east().up(3),ClientState.origin);
            assertNull(ClientState.snap);
        } finally {
            ClientState.paste=false;
            ClientState.blueprint=Arrays.asList();
            ClientState.batchStart=ClientState.origin=null;
            ClientState.snap=null;
        }
    }

    @Test void triesOnlyOneCellOnEitherSideAndPreservesTheConflictIfNeitherFits() {
        var edge=new SnapTarget(BASE,UP,EAST,null);
        var parts=Arrays.asList(cell(BlockPos.ORIGIN),cell(new BlockPos(1,0,0)));
        var expected=BASE.east();
        var obstruction=expected.east();
        assertEquals(expected,edge.origin(parts,0,BASE::equals));
        assertEquals(expected.north(),edge.origin(parts,0,ImmutableSet.of(BASE,obstruction)::contains));
        assertEquals(expected.south(),edge.origin(parts,0,ImmutableSet.of(BASE,obstruction,obstruction.north())::contains));
        assertEquals(expected,edge.origin(parts,0,ImmutableSet.of(BASE,obstruction,obstruction.north(),obstruction.south())::contains));
        var hollow=Arrays.asList(cell(BlockPos.ORIGIN),cell(new BlockPos(2,0,0)));
        assertEquals(expected.east(),edge.origin(hollow,0,ImmutableSet.of(BASE,obstruction)::contains));
    }
}
