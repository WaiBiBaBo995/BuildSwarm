package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.Placement;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static net.minecraft.core.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

class SnapTargetTest {
    private static final BlockPos BASE=new BlockPos(-8,64,-4);
    private static final Vec3 TOP=Vec3.atCenterOf(BASE).relative(UP,0.5);
    private static final Set<BlockPos> PLATFORM=Set.of(BASE,BASE.north(),BASE.south());

    private static Definition cell(BlockPos pos) {
        return new Definition(null,"test",List.of(new Cell(pos,null,null)),List.of(),true,false);
    }
    private static BlockHitResult miss(Vec3 point) {
        return BlockHitResult.miss(point,UP,BlockPos.containing(point));
    }
    private static SnapTarget vertical(double x,double z,Set<BlockPos> solid,SnapTarget previous) {
        var point=TOP.add(x,0,z);
        return SnapTarget.find(point.add(0,4,0),miss(point.add(0,-10,0)),solid::contains,previous);
    }

    @Test void findsAllVisibleEdgesFromAirAndAlignsTheRotatedBlueprint() {
        var parts=List.of(cell(new BlockPos(-4,3,1)),cell(new BlockPos(1,6,9)));
        for(var surface:Direction.values()) for(var edge:Direction.values()) {
            if(surface.getAxis()==edge.getAxis()) continue;
            var point=Vec3.atCenterOf(BASE).relative(surface,0.5).relative(edge,0.75);
            var snap=SnapTarget.find(point.relative(surface,3),miss(point.relative(surface,-6)),BASE::equals,null);
            assertEquals(new SnapTarget(BASE,surface,edge,null),snap);
            for(int turns=0;turns<4;turns++) {
                var origin=snap.origin(parts,turns,BASE::equals);
                var a=parts.getFirst().cells().getFirst().pos().subtract(Placement.anchor(parts)).rotate(Placement.rotation(turns)).offset(origin);
                var b=parts.getLast().cells().getFirst().pos().subtract(Placement.anchor(parts)).rotate(Placement.rotation(turns)).offset(origin);
                assertEquals(0,Math.max(distance(surface,a),distance(surface,b)),snap.toString());
                assertEquals(1,Math.min(distance(edge,a),distance(edge,b)),snap.toString());
            }
        }
    }
    private static int distance(Direction side,BlockPos pos) {
        return side.getAxisDirection().getStep()*(pos.get(side.getAxis())-BASE.get(side.getAxis()));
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
        var far=new BlockHitResult(point.add(0,-7,0),UP,BASE.east().below(7),false);
        var eye=point.add(0,3,0);
        assertEquals(new SnapTarget(BASE,UP,EAST,null),SnapTarget.find(eye,far,PLATFORM::contains,null));
        var direct=new BlockHitResult(TOP,UP,BASE,false);
        assertEquals(new SnapTarget(BASE,UP,null,null),SnapTarget.find(eye,direct,PLATFORM::contains,null));
        assertNull(vertical(0.7,0,Set.of(BASE,BASE.east()),null));
        assertNull(SnapTarget.find(eye,miss(point.add(0,0.1,0)),BASE::equals,null));
    }

    @Test void cornerChoosesOneDirectionAndKeepsItWhenNearlyTied() {
        var east=new SnapTarget(BASE,UP,EAST,SOUTH);
        var south=new SnapTarget(BASE,UP,SOUTH,EAST);
        var corner=Set.of(BASE,BASE.north(),BASE.west());
        assertEquals(east,vertical(0.7,0.3,corner,null));
        assertEquals(east,vertical(0.7,0.71,corner,east));
        assertEquals(east,vertical(0.7,0.96,corner,east));
        assertEquals(south,vertical(0.59,0.8,corner,east));
        assertNull(vertical(0.8,0.8,corner,null));
        var parts=List.of(cell(BlockPos.ZERO),cell(new BlockPos(3,2,6)));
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
        ClientState.blueprint=List.of(cell(BlockPos.ZERO));
        try {
            ClientInput.aim(miss,eye,true,PLATFORM::contains);
            assertEquals(BASE.east(),ClientState.origin);
            assertEquals(EAST,ClientState.snap.edge());
            ClientInput.aim(miss,eye,false,PLATFORM::contains);
            assertNull(ClientState.origin);
            assertNull(ClientState.snap);
            ClientState.batchStart=BASE.above(3);
            ClientInput.aim(miss,eye,true,pos->{throw new AssertionError("Batch end must ignore edge candidates");});
            assertEquals(BASE.east().above(3),ClientState.origin);
            assertNull(ClientState.snap);
        } finally {
            ClientState.paste=false;
            ClientState.blueprint=List.of();
            ClientState.batchStart=ClientState.origin=null;
            ClientState.snap=null;
        }
    }

    @Test void triesOnlyOneCellOnEitherSideAndPreservesTheConflictIfNeitherFits() {
        var edge=new SnapTarget(BASE,UP,EAST,null);
        var parts=List.of(cell(BlockPos.ZERO),cell(new BlockPos(1,0,0)));
        var expected=BASE.east();
        var obstruction=expected.east();
        assertEquals(expected,edge.origin(parts,0,BASE::equals));
        assertEquals(expected.north(),edge.origin(parts,0,Set.of(BASE,obstruction)::contains));
        assertEquals(expected.south(),edge.origin(parts,0,Set.of(BASE,obstruction,obstruction.north())::contains));
        assertEquals(expected,edge.origin(parts,0,Set.of(BASE,obstruction,obstruction.north(),obstruction.south())::contains));
        var hollow=List.of(cell(BlockPos.ZERO),cell(new BlockPos(2,0,0)));
        assertEquals(expected.east(),edge.origin(hollow,0,Set.of(BASE,obstruction)::contains));
    }
}
