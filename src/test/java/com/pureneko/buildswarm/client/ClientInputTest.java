package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Definition;
import java.util.Arrays;
import java.util.UUID;
import lombok.var;
import net.minecraft.client.resources.LanguageManager;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import static com.pureneko.buildswarm.client.ClientInput.MouseAction.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientInputTest {
    private static final BlockPos START=new BlockPos(0,64,0);
    private static final Vec3d EYE=new Vec3d(0.5,68,0.5);

    @Test void cancelOnlyOncePerPressEvenWithQueuedRepeatEvents() {
        class CancelKey extends KeyBinding {
            int pending;
            boolean down;
            CancelKey() { super("test.cancel",Keyboard.KEY_J,"test"); }
            @Override public boolean isPressed() {
                if(pending==0) return false;
                pending--;
                return true;
            }
            @Override public boolean isKeyDown() { return down; }
        }
        CancelKey key=new CancelKey();
        key.down=true;
        key.pending=2;
        assertTrue(ClientInput.pollCancel(key));
        assertEquals(0,key.pending);
        key.pending=1;
        assertFalse(ClientInput.pollCancel(key));
        key.down=false;
        assertFalse(ClientInput.pollCancel(key));
        key.pending=1;
        assertTrue(ClientInput.pollCancel(key));
        assertFalse(ClientInput.pollCancel(key));
        key.setKeyCode(-99);
        key.pending=1;
        assertFalse(ClientInput.pollCancel(key));
        assertEquals(0,key.pending);
    }

    @Test void activeRightClickFollowsBindingAndIdleRightClickStillOpensMenu() {
        var key=ClientBootstrap.CANCEL;
        try {
            assertEquals(-99,key.getKeyCodeDefault());
            assertFalse(key.isActiveAndMatches(-99),"Vanilla must receive unhandled use-item clicks");
            assertEquals(MENU,ClientInput.mouseAction(1,false,false,false,false));
            assertEquals(PASS,ClientInput.mouseAction(1,false,false,false,true));
            ClientState.paste=true;
            ClientState.blueprint=Arrays.asList(new Definition(null,"test",Arrays.asList(),Arrays.asList(),true,false));
            assertEquals(CANCEL,ClientInput.mouseAction(1,false,false,false,false));
            assertEquals(PASS,ClientInput.mouseAction(1,false,false,false,true));
            assertEquals(MENU,ClientInput.mouseAction(1,true,false,false,true));
            for(var mode:ClientState.Mode.values()) {
                ClientState.mode=mode;
                key.setKeyCode(-99);
                assertEquals(CANCEL,ClientInput.mouseAction(1,false,false,false,false));
                for(int code:new int[]{0,Keyboard.KEY_J,-100,-98,-97}) {
                    key.setKeyCode(code);
                    assertEquals(IGNORE,ClientInput.mouseAction(1,false,false,false,false));
                    if(code<0) assertEquals(CANCEL,ClientInput.mouseAction(code+100,false,false,false,false));
                }
            }
        } finally {
            ClientState.mode=ClientState.Mode.BUILD;
            ClientState.paste=false;
            ClientState.blueprint=Arrays.asList();
            key.setKeyCode(key.getKeyCodeDefault());
        }
    }

    @Test void reservedMouseCombinationsWinOverCancel() {
        var key=ClientBootstrap.CANCEL;
        try {
            ClientState.mode=ClientState.Mode.COPY;
            assertEquals(CORNER_B,ClientInput.mouseAction(1,true,false,false,true));
            key.setKeyCode(-100);
            assertEquals(CORNER_A,ClientInput.mouseAction(0,true,false,false,false));
            ClientState.mode=ClientState.Mode.DEMOLISH;
            assertEquals(DEMOLISH,ClientInput.mouseAction(0,false,true,false,false));
            ClientState.mode=ClientState.Mode.BUILD;
            assertEquals(PASS,ClientInput.mouseAction(0,false,false,false,false));
            ClientState.paste=true;
            ClientState.blueprint=Arrays.asList(new Definition(null,"test",Arrays.asList(),Arrays.asList(),true,false));
            assertEquals(BUILD,ClientInput.mouseAction(0,false,true,false,false));
            assertEquals(BUILD,ClientInput.mouseAction(0,false,false,true,false));
            key.setKeyCode(-98);
            assertEquals(CANCEL,ClientInput.mouseAction(2,false,false,false,false));
            ClientState.paste=false;
            assertEquals(PICK,ClientInput.mouseAction(2,false,false,false,false));
        } finally {
            ClientState.mode=ClientState.Mode.BUILD;
            ClientState.paste=false;
            ClientState.blueprint=Arrays.asList();
            key.setKeyCode(key.getKeyCodeDefault());
        }
    }

    @Test void compactAndExpandedHintsFollowTheSingleBinding() {
        new LanguageManager(null,"en_us");
        var key=ClientBootstrap.CANCEL;
        String action=new TextComponentTranslation("buildswarm.hud.cancel").getUnformattedText();
        String right=new TextComponentTranslation("buildswarm.hud.right").getUnformattedText();
        String build=new TextComponentTranslation("buildswarm.hud.build").getUnformattedText();
        String pick=new TextComponentTranslation("buildswarm.hud.pick").getUnformattedText();
        try {
            for(boolean expanded:new boolean[]{false,true}) {
                for(var mode:ClientState.Mode.values()) {
                    ClientState.mode=mode;
                    boolean projecting=mode==ClientState.Mode.BUILD;
                    key.setKeyCode(-99);
                    var defaults=ClientGui.controls(projecting,expanded,false);
                    assertEquals(1,defaults.stream().filter(h->h.action().equals(action)).count());
                    assertTrue(defaults.contains(new ControlHints.Hint(right,action)));
                    key.setKeyCode(Keyboard.KEY_J);
                    assertTrue(ClientGui.controls(projecting,expanded,false).contains(new ControlHints.Hint("J",action)));
                    key.setKeyCode(0);
                    assertFalse(ClientGui.controls(projecting,expanded,false).stream().anyMatch(h->h.action().equals(action)));
                }
            }
            ClientState.mode=ClientState.Mode.BUILD;
            key.setKeyCode(-100);
            assertFalse(ClientGui.controls(true,true,false).stream().anyMatch(h->h.action().equals(build)));
            key.setKeyCode(-98);
            assertFalse(ClientGui.controls(true,true,false).stream().anyMatch(h->h.action().equals(pick)));
            assertTrue(ClientGui.controls(false,true,false).stream().anyMatch(h->h.action().equals(pick)));
        } finally {
            ClientState.mode=ClientState.Mode.BUILD;
            key.setKeyCode(key.getKeyCodeDefault());
        }
    }

    @Test void cancelSelectionResumesLockedProjectionAndClearsBothCorners() {
        try {
            ClientState.paste=true;
            ClientState.locked=START;
            ClientState.switchMode(ClientState.Mode.COPY);
            ClientState.cornerA=START;
            ClientState.cornerB=START.up();
            assertTrue(ClientInput.cancelAction());
            assertEquals(ClientState.Mode.BUILD,ClientState.mode);
            assertNull(ClientState.cornerA);
            assertNull(ClientState.cornerB);
            assertTrue(ClientState.paste);
            assertEquals(START,ClientState.locked);
        } finally {
            ClientState.mode=ClientState.Mode.BUILD;
            ClientState.cornerA=ClientState.cornerB=ClientState.locked=null;
            ClientState.paste=false;
        }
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
