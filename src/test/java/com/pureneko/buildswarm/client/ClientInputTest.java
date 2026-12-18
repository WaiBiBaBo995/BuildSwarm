package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Definition;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.*;

class ClientInputTest {
    private static final BlockPos START=new BlockPos(0,64,0);
    private static final Vec3 EYE=new Vec3(0.5,68,0.5);

    @Test void cancelBindingLeavesSelectionAndToolGesturesAvailable() {
        int left=GLFW.GLFW_MOUSE_BUTTON_LEFT,right=GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        for(var mode:ClientState.Mode.values()) {
            assertTrue(ClientInput.reservedGesture(mode,right,true,false,false));
            for(int button:new int[]{left,right,GLFW.GLFW_MOUSE_BUTTON_MIDDLE,GLFW.GLFW_MOUSE_BUTTON_4})
                assertFalse(ClientInput.reservedGesture(mode,button,false,false,false));
        }
        assertTrue(ClientInput.reservedGesture(ClientState.Mode.COPY,left,true,false,false));
        assertTrue(ClientInput.reservedGesture(ClientState.Mode.DEMOLISH,left,false,true,false));
        assertTrue(ClientInput.reservedGesture(ClientState.Mode.BUILD,left,false,true,false));
        assertTrue(ClientInput.reservedGesture(ClientState.Mode.BUILD,left,false,false,true));
    }

    @Test void cancelSelectionRestoresThePreviousProjectionAndClearsBothCorners() {
        ClientState.paste=true;
        ClientState.locked=START;
        ClientState.batchStart=START.east();
        try {
            ClientState.switchMode(ClientState.Mode.COPY);
            ClientState.cornerA=START;
            ClientState.cornerB=START.above();
            assertTrue(ClientInput.cancelAction());
            assertEquals(ClientState.Mode.BUILD,ClientState.mode);
            assertNull(ClientState.cornerA);
            assertNull(ClientState.cornerB);
            assertTrue(ClientState.paste);
            assertEquals(START,ClientState.locked);
            assertEquals(START.east(),ClientState.batchStart);
        } finally {
            ClientState.finishCopy();
            ClientState.paste=false;
            ClientState.locked=ClientState.batchStart=null;
        }
    }

    @Test void noProjectionLeavesRightClickFreeToOpenTheMenu() {
        // H can set the aim lock before a structure has been selected.
        ClientState.locked=START;
        try {
            assertFalse(ClientInput.cancelAction());
        } finally {
            ClientState.locked=null;
        }
    }

    @Test void aSaveReplyOnlyEndsSelectionMode() {
        try {
            ClientState.switchMode(ClientState.Mode.COPY);
            ClientState.cornerA=ClientState.cornerB=START;
            ClientState.finishCopy();
            assertEquals(ClientState.Mode.BUILD,ClientState.mode);
            assertNull(ClientState.cornerA);
            assertNull(ClientState.cornerB);
            ClientState.mode=ClientState.Mode.DEMOLISH;
            ClientState.finishCopy();
            assertEquals(ClientState.Mode.DEMOLISH,ClientState.mode);
        } finally {
            ClientState.mode=ClientState.Mode.BUILD;
            ClientState.cornerA=ClientState.cornerB=null;
        }
    }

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

    private static BlockPos aimAtAir(BlockPos start,Vec3 end) {
        var miss=BlockHitResult.miss(end,Direction.WEST,BlockPos.containing(end));
        return ClientInput.projectionTarget(miss,EYE,start);
    }

    @Test void onlySnapBeforeTheFirstClickAndWhileCtrlIsHeld() {
        var parts=List.of(new Definition(null,"test",List.of(
            new Cell(BlockPos.ZERO,null,null),new Cell(new BlockPos(4,2,6),null,null)),List.of(),true,false));
        var hit=new BlockHitResult(new Vec3(1,64.5,0.5),Direction.EAST,START,false);
        ClientState.blueprint=parts;
        ClientState.paste=true;
        try {
            ClientInput.aim(hit,EYE,false,START::equals);
            assertEquals(START.east(),ClientState.origin);
            ClientInput.aim(hit,EYE,true,START::equals);
            assertEquals(START.east(3).below(),ClientState.origin);
            ClientState.rotation=1;
            ClientInput.aim(hit,EYE,true,START::equals);
            assertEquals(START.east(4).below(),ClientState.origin);
            ClientState.batchStart=START;
            ClientInput.aim(hit,EYE,true,START::equals);
            assertEquals(START.east(),ClientState.origin);
            assertNull(ClientState.snap);
        } finally {
            ClientState.paste=false;
            ClientState.blueprint=List.of();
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
        assertEquals(new BlockPos(-12,72,2),aimAtAir(START.above(8),EYE.add(-24,8,4)));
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
