package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.QuickLayout;
import lombok.var;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class QuickWheelTest {
    private static final ResourceLocation PUBLIC=new ResourceLocation("buildswarm:platform");
    private static final ResourceLocation PRIVATE=new ResourceLocation("buildswarm_personal:1590b666-9055-4435-bef9-bb3029004b7b");
    private static final ResourceLocation MACHINE=new ResourceLocation("buildswarm:mekanism/tank/5_6_7_1_2");

    @Test void controlsFitAtMinimumScreenAndAtFullHdWithDifferentGuiScales() {
        for(int[] size:new int[][]{{320,240},{427,240},{456,256},{480,270},{640,360},{960,540},{1920,1080}}) {
            int width=size[0],height=size[1];
            int w=Math.min(650,width-16),h=Math.min(430,height-12);
            int x=(width-w)/2,y=(height-h)/2,split=x+MathHelper.clamp(w*2/5,104,225)+16;
            try(var wheel=QuickDial.overlay(width,height); var editor=QuickDial.editor(split,y+31,x+w-8,y+h-27)) {
                assertTrue(wheel.cx-wheel.radius>0&&wheel.cx+wheel.radius<width);
                assertTrue(wheel.cy-wheel.radius>0&&wheel.tabBottom()+13<height);
                assertTrue(editor.cx-editor.radius>=split&&editor.cx+editor.radius<x+w-8);
                assertTrue(editor.cy-editor.radius>=y+31&&editor.tabBottom()<y+h-32);
                assertTrue(editor.radius>=66);
            }
        }
    }

    @Test void wheelMovesClockwiseFromNorthAndIgnoresTheCenter() {
        try(var dial=new QuickDial(100,100,80)) {
            for(int i=0;i<8;i++) {
                double angle=i*Math.PI/4;
                assertEquals(i,dial.sector(100+60*Math.sin(angle),100-60*Math.cos(angle),true));
            }
            assertEquals(-1,dial.sector(100,100,false));
            assertEquals(-1,dial.sector(250,100,true));
            assertEquals(2,dial.sector(250,100,false));
            for(int i=0;i<4;i++) {
                assertEquals(i,dial.tab(67+i*22,190));
                assertEquals(-1,dial.sector(67+i*22,190,false));
            }
        }
    }

    @Test void scrollSkipsEmptyAndUnavailableSlotsWithoutChangingPage() {
        var wheel=new QuickLayout();
        assertEquals(-1,wheel.step(-1,1,id->true));
        wheel.set(1,PUBLIC);
        wheel.page(1);
        wheel.set(wheel.index(2),PRIVATE);
        wheel.set(wheel.index(3),PUBLIC);
        wheel.set(wheel.index(6),MACHINE);
        assertEquals(2,wheel.step(-1,1,id->true));
        assertEquals(6,wheel.step(-1,-1,id->true));
        assertEquals(6,wheel.step(2,1,id->!id.equals(PUBLIC)));
        assertEquals(2,wheel.step(6,1,id->true));
        assertEquals(6,wheel.step(2,-1,id->true));
        assertEquals(-1,wheel.step(6,-1,id->false));
        assertEquals(1,wheel.page());
    }

    @Test void saveAndReloadRetainsExactSlotsAndPageAcrossSwapsAndClears() {
        var wheel=new QuickLayout();
        for(int i=0;i<8;i++) {
            assertEquals(i,wheel.firstFree());
            wheel.set(i,PUBLIC);
        }
        assertEquals(-1,wheel.firstFree());
        wheel.set(9,PRIVATE);
        wheel.page(3);
        wheel.set(wheel.firstFree(),MACHINE);
        wheel.swap(9,31);
        wheel.swap(24,31);
        wheel.clearPage(0);
        var decoded=QuickLayout.load(wheel.save(new NBTTagCompound()));
        assertEquals(3,decoded.page());
        assertEquals(25,decoded.firstFree());
        assertEquals(PRIVATE,decoded.get(24));
        assertEquals(MACHINE,decoded.get(31));
        for(int i=0;i<24;i++) assertNull(decoded.get(i));
        assertThrows(IndexOutOfBoundsException.class,()->decoded.page(4));
        assertThrows(IndexOutOfBoundsException.class,()->decoded.index(8));
    }
}
