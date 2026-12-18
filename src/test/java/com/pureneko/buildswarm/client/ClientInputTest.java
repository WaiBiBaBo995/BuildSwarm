package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.pureneko.buildswarm.client.ClientInput.MouseAction;
import com.pureneko.buildswarm.client.ClientState.Mode;
import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Definition;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientInputTest {
    private static final BlockPos START=new BlockPos(0,64,0);
    private static final Vec3 EYE=new Vec3(0.5,68,0.5);
    private static final int LEFT=InputConstants.MOUSE_BUTTON_LEFT,RIGHT=InputConstants.MOUSE_BUTTON_RIGHT,
        MIDDLE=InputConstants.MOUSE_BUTTON_MIDDLE,SIDE=InputConstants.MOUSE_BUTTON_4;

    @Test void activeRightClickCancelsOnlyWhenBound() {
        for(var mode:Mode.values()) {
            boolean projection=mode==Mode.BUILD;
            assertEquals(MouseAction.CANCEL,ClientInput.mouseAction(RIGHT,RIGHT,mode,projection,false,false,false));
            assertEquals(MouseAction.BLOCK,ClientInput.mouseAction(RIGHT,-1,mode,projection,false,false,false));
            assertEquals(MouseAction.BLOCK,ClientInput.mouseAction(RIGHT,SIDE,mode,projection,false,false,false));
            for(int button:new int[]{LEFT,MIDDLE,SIDE})
                assertEquals(MouseAction.CANCEL,ClientInput.mouseAction(button,button,mode,projection,false,false,false));
        }
    }

    @Test void rebindingDoesNotOverrideIdleMouseControls() {
        for(int cancel:new int[]{LEFT,MIDDLE,RIGHT,SIDE,-1}) {
            assertEquals(MouseAction.MENU,ClientInput.mouseAction(RIGHT,cancel,Mode.BUILD,false,false,false,false));
            assertEquals(MouseAction.PICK,ClientInput.mouseAction(MIDDLE,cancel,Mode.BUILD,false,false,false,false));
            assertEquals(MouseAction.PASS,ClientInput.mouseAction(LEFT,cancel,Mode.BUILD,false,false,false,false));
            assertEquals(MouseAction.PASS,ClientInput.mouseAction(SIDE,cancel,Mode.BUILD,false,false,false,false));
        }
    }

    @Test void modifiedClicksTakePriorityOverCancel() {
        assertEquals(MouseAction.CORNER_A,ClientInput.mouseAction(LEFT,LEFT,Mode.COPY,true,true,false,false));
        assertEquals(MouseAction.CORNER_B,ClientInput.mouseAction(RIGHT,RIGHT,Mode.COPY,true,true,false,false));
        assertEquals(MouseAction.MENU,ClientInput.mouseAction(RIGHT,RIGHT,Mode.BUILD,true,true,false,false));
        assertEquals(MouseAction.MENU,ClientInput.mouseAction(RIGHT,RIGHT,Mode.DEMOLISH,false,true,false,false));
        assertEquals(MouseAction.BUILD,ClientInput.mouseAction(LEFT,LEFT,Mode.BUILD,true,false,false,true));
        assertEquals(MouseAction.BUILD,ClientInput.mouseAction(LEFT,LEFT,Mode.BUILD,true,false,true,false));
        assertEquals(MouseAction.DEMOLISH,ClientInput.mouseAction(LEFT,LEFT,Mode.DEMOLISH,false,false,true,false));
    }

    @Test void cancelCopyClearsBothCornersAndRestoresThePreviousProjection() {
        var id=UUID.randomUUID();
        try {
            ClientState.personalProjection=id;
            ClientState.paste=true;
            ClientState.locked=START;
            ClientState.batchStart=START.north();
            ClientState.switchMode(ClientState.Mode.COPY);
            ClientState.cornerA=START;
            ClientState.cornerB=START.east();
            assertTrue(ClientInput.cancelAction());
            assertEquals(ClientState.Mode.BUILD,ClientState.mode);
            assertNull(ClientState.cornerA);
            assertNull(ClientState.cornerB);
            assertEquals(id,ClientState.personalProjection);
            assertTrue(ClientState.paste);
            assertEquals(START,ClientState.locked);
            assertEquals(START.north(),ClientState.batchStart);
        } finally {
            ClientState.switchMode(ClientState.Mode.BUILD);
            ClientState.personalProjection=null;
            ClientState.paste=false;
            ClientState.locked=ClientState.batchStart=null;
        }
    }

    @Test void idleBuildHasNoActionToCancel() {
        assertFalse(ClientInput.cancelAction());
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
