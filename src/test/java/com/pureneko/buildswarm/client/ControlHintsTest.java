package com.pureneko.buildswarm.client;

import java.util.Arrays;
import lombok.var;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ControlHintsTest {
    private static final long SECOND=1_000_000_000L;

    @Test void introIdleAndResumingWorkHaveSeparateTimers() {
        var hints=new ControlHints();
        hints.enter(0);
        assertTrue(hints.expanded(3*SECOND-1));
        assertFalse(hints.expanded(3*SECOND));
        assertFalse(hints.expanded(5*SECOND-1));
        assertTrue(hints.expanded(5*SECOND));
        assertTrue(hints.expanded(60*SECOND));
        for(long t=60*SECOND;t<=75*SECOND;t+=SECOND/10) {
            hints.used(t);
            assertFalse(hints.expanded(t));
        }
        assertFalse(hints.expanded(80*SECOND-1));
        assertTrue(hints.expanded(80*SECOND));
        hints.used(81*SECOND);
        hints.enter(82*SECOND);
        assertTrue(hints.expanded(84*SECOND));
        assertFalse(hints.expanded(85*SECOND));
    }

    @Test void compactAndFullListsStayLeftOfCrosshairAndVerticallyCentred() {
        for(int[] size:new int[][]{{320,240},{427,240},{640,360},{854,480}}) {
            for(int count:new int[]{2,3,7,14,15}) {
                int[] widths=new int[count];
                Arrays.fill(widths,125);
                var layout=ControlHints.layout(size[0],size[1],widths,61,200);
                float height=(layout.step()*count-1)*layout.scale();
                assertEquals(size[1]/2f,layout.top()+height/2,1);
                assertTrue(layout.top()>=4);
                assertTrue(5+125*layout.scale()<size[0]/2f-8);
                if(size[0]==320) assertTrue(layout.top()+height<=size[1]-60);
            }
        }
    }

    @Test void projectionAndDemolitionReserveSpaceAboveTheActionBar() {
        int[] widths=new int[15];
        Arrays.fill(widths,130);
        for(int bottom:new int[]{91,105}) {
            var layout=ControlHints.layout(427,240,widths,bottom,268);
            assertTrue(layout.top()>=4);
            assertTrue(layout.top()+(layout.step()*15-1)*layout.scale()<=240-bottom);
        }
    }

    @Test void longMovementBindingDoesNotShrinkTheWholeColumn() {
        int[] widths={65,74,65,80,45,216,122,82,75,85,96,70,74,44,43};
        var layout=ControlHints.layout(427,240,widths,61,204);
        assertEquals(1f,layout.scale());
        assertTrue(layout.step()>=14);
    }
}
