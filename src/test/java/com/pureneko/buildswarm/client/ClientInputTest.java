package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Definition;
import java.util.Arrays;
import java.util.UUID;
import lombok.var;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientInputTest {
    private static final BlockPos START=new BlockPos(0,64,0);
    private static final Vec3d EYE=new Vec3d(0.5,68,0.5);

    @Test void staleHoverCannotHighlightThePreviousStructure() {
        var id=UUID.randomUUID();
        try {
            ClientState.aimedPos=ClientState.hoverPos=START;
            ClientState.hoverId=id;
            assertEquals(id,ClientState.hoveredStructure());
            ClientState.aimedPos=START.east();
            assertNull(ClientState.hoveredStructure());
            ClientState.clearHover();
            ClientState.aimedPos=START;
            assertNull(ClientState.hoveredStructure());
        } finally {
            ClientState.clearHover();
        }
    }

    private static BlockPos aimAtAir(BlockPos start,Vec3d end) {
        var miss=new RayTraceResult(RayTraceResult.Type.MISS,end,EnumFacing.WEST,new BlockPos(end));
        return ClientInput.projectionTarget(miss,EYE,start);
    }

    @Test void onlySnapBeforeTheFirstClickAndWhileCtrlIsHeld() {
        var parts=Arrays.asList(new Definition(null,"test",Arrays.asList(
            new Cell(BlockPos.ORIGIN,null,null),new Cell(new BlockPos(4,2,6),null,null)),Arrays.asList(),true,false));
        var hit=new RayTraceResult(new Vec3d(1,64.5,0.5),EnumFacing.EAST,START);
        ClientState.blueprint=parts;
        ClientState.paste=true;
        try {
            ClientInput.aim(hit,EYE,false,START::equals);
            assertEquals(START.east(),ClientState.origin);
            ClientInput.aim(hit,EYE,true,START::equals);
            assertEquals(START.east(3).down(),ClientState.origin);
            ClientState.rotation=1;
            ClientInput.aim(hit,EYE,true,START::equals);
            assertEquals(START.east(4).down(),ClientState.origin);
            ClientState.batchStart=START;
            ClientInput.aim(hit,EYE,true,START::equals);
            assertEquals(START.east(),ClientState.origin);
            assertNull(ClientState.snap);
        } finally {
            ClientState.paste=false;
            ClientState.blueprint=Arrays.asList();
            ClientState.rotation=0;
            ClientState.origin=ClientState.batchStart=null;
            ClientState.snap=null;
        }
    }

    @Test void airNeedsAStartAndRespondsToPitch() {
        var end=EYE.add(24,-8,-4);
        assertNull(aimAtAir(null,end));
        assertEquals(new BlockPos(12,64,-2),aimAtAir(START,end));
        assertEquals(new BlockPos(6,64,-1),aimAtAir(START,EYE.add(24,-16,-4)));
        assertEquals(new BlockPos(-12,72,2),aimAtAir(START.up(8),EYE.add(-24,8,4)));
    }

    @Test void parallelUpwardAndShallowRaysStayWithinReach() {
        assertEquals(START.east(32),aimAtAir(START,EYE.add(32,0,0)));
        assertEquals(START.west(31),aimAtAir(START,EYE.add(-31,-0.001,0)));
        assertEquals(START.north(24),aimAtAir(START,EYE.add(0,20,-24)));
        assertEquals(START,aimAtAir(START,EYE.add(0,32,0)));
    }

    @Test void airUsesWholeStructuresInOneCardinalDirectionUpToTheBatchLimit() {
        var size=new BlockPos(4,3,6);
        var east=aimAtAir(START,EYE.add(24,-8,-4));
        var north=aimAtAir(START,EYE.add(-4,-8,-24));
        assertArrayEquals(new int[]{1,0,4},ClientInput.batchLayout(START,east,size,64));
        assertArrayEquals(new int[]{0,-1,3},ClientInput.batchLayout(START,north,size,64));
        assertArrayEquals(new int[]{1,0,2},ClientInput.batchLayout(START,east,size,2));
    }
}
