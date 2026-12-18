package com.pureneko.buildswarm.client;

import lombok.var;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwitchMotionTest {
    private static final long START=1_000_000_000L;

    @Test void colourChangesAtTheDetentInBothDirections() {
        var forward=SwitchMotion.begin(START,true,null);
        var reverse=SwitchMotion.begin(START,false,null);
        assertEquals(SwitchMotion.REST,forward.pose(START));
        assertEquals(SwitchMotion.REST,reverse.pose(START));
        for(int ms=0;ms<=350;ms++) {
            long now=START+ms*1_000_000L;
            assertEquals(ms>=175,forward.red(now));
            assertEquals(ms<175,reverse.red(now));
            assertEquals(ms>=350,forward.done(now));
            var a=forward.pose(now);
            var b=reverse.pose(now);
            assertEquals(-a.turn(),b.turn(),0.0001f);
            assertEquals(a.dip(),b.dip(),0.0001f);
            assertEquals(a.lift(),b.lift(),0.0001f);
        }
        assertTrue(forward.pose(START+175_000_000L).dip()>0.99f);
        assertTrue(forward.pose(START+280_000_000L).dip()<0);
        assertEquals(SwitchMotion.REST,forward.pose(START+350_000_000L));
    }

    @Test void quickReversalPreservesWristPoseAndCurrentLight() {
        var forward=SwitchMotion.begin(START,true,null);
        for(long time:new long[]{START+90_000_000L,START+210_000_000L}) {
            var reverse=SwitchMotion.begin(time,false,forward);
            assertEquals(forward.pose(time),reverse.pose(time));
            assertEquals(forward.red(time),reverse.red(time));
            assertFalse(reverse.red(time+SwitchMotion.DURATION));
            assertEquals(SwitchMotion.REST,reverse.pose(time+SwitchMotion.DURATION));
        }
    }
}
