package com.pureneko.buildswarm.client;

import lombok.var;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EquipMotionTest {
    private static final long MS=1_000_000L;

    @Test void fullBackflipLiftsAndSettlesWithNoResidualTransform() {
        var start=EquipMotion.sample(0);
        assertEquals(-360,start.pitch());
        assertTrue(start.drop()>0);
        float last=start.pitch();
        for(int ms=1;ms<=380;ms++) {
            float angle=EquipMotion.sample(ms*MS).pitch();
            assertTrue(angle>=last&&angle<=4);
            last=angle;
        }
        assertTrue(EquipMotion.sample(160*MS).lift()>0.99f);
        assertEquals(4,EquipMotion.sample(380*MS).pitch());
        assertEquals(2,EquipMotion.sample(415*MS).pitch());
        assertEquals(EquipMotion.REST,EquipMotion.sample(450*MS));
    }

    @Test void firstPersonGetsTheWholeTurnAfterVanillaLowersTheOldStack() {
        var draw=new EquipMotion(0);
        assertTrue(draw.arm(120*MS).lift()>0);
        assertEquals(-360,draw.hand(120*MS).pitch());
        assertTrue(draw.hand(165*MS).pitch()>-360);
        assertEquals(EquipMotion.REST,draw.arm(450*MS));
        assertFalse(draw.done(569*MS));
        assertTrue(draw.done(570*MS));
        assertEquals(EquipMotion.REST,draw.hand(570*MS));
        var late=new EquipMotion(0);
        assertEquals(late.arm(300*MS),late.hand(300*MS));
    }
}
