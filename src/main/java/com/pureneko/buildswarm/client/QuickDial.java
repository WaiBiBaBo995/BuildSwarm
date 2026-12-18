package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.QuickLayout;
import java.util.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static com.pureneko.buildswarm.client.SwarmUi.*;
import static com.pureneko.buildswarm.client.QuickWheel.*;

/** Shared wheel geometry keeps the editor, pointer sectors and quick selector aligned. */
final class QuickDial implements AutoCloseable {
    private static final double STEP=2*Math.PI/QuickLayout.SLOTS;
    private static final int TAB_WIDTH=22;
    final int cx,cy,radius,inner;
    private final ModeWheelRender wheel=new ModeWheelRender();
    private final Map<ResourceLocation,Icon> icons=new HashMap<>();
    private record Icon(Definition source,Definition small,ScenePreview view) {}

    QuickDial(int cx,int cy,int radius) {
        this.cx=cx;
        this.cy=cy;
        this.radius=radius;
        inner=Math.max(12,Math.round(radius*.38f));
    }
    static QuickDial overlay(int width,int height) {
        int radius=Math.min(height/2-36,(int)(Math.min(width,height)*.385));
        return new QuickDial(width/2,height/2,radius);
    }
    static QuickDial editor(int left,int top,int right,int bottom) {
        int radius=Math.min((right-left)/2-2,(bottom-top-29)/2);
        return new QuickDial((left+right)/2,top+radius+1,radius);
    }

    static int direction(double dx,double dy) {
        return Math.floorMod((int)Math.floor(Math.atan2(dx,-dy)/STEP+.5),QuickLayout.SLOTS);
    }
    int sector(double x,double y,boolean bounded) {
        double distance=Math.hypot(x-cx,y-cy);
        return distance<inner||bounded&&distance>radius||tab(x,y)>=0?-1:direction(x-cx,y-cy);
    }
    private int tabLeft() { return cx-QuickLayout.PAGES*TAB_WIDTH/2; }
    private int tabTop() { return cy+radius+5; }
    int tabBottom() { return tabTop()+15; }
    int tab(double x,double y) {
        if(y<tabTop()||y>=tabBottom()||x<tabLeft()||x>=tabLeft()+QuickLayout.PAGES*TAB_WIDTH) return -1;
        return (int)(x-tabLeft())/TAB_WIDTH;
    }
    void icon(GuiGraphics g,Definition row,int x,int y,int size) {
        if(row.cells().isEmpty()) {
            g.renderItem(new ItemStack(Items.MAP),x-8,y-8);
            return;
        }
        var icon=icons.get(row.id());
        if(icon==null||icon.source()!=row) {
            var scene=new ScenePreview();
            scene.yaw=45;
            icon=new Icon(row,ScenePreview.compact(row),scene);
            icons.put(row.id(),icon);
        }
        icon.view().draw(g,List.of(icon.small()),x-size/2,y-size/2,size,size,false);
    }
    void render(GuiGraphics g,Font font,int hover,float scale) {
        if(scale<.03f) return;
        g.pose().pushPose();
        g.pose().translate(cx,cy,0);
        g.pose().scale(scale,scale,1);
        float angle=(float)(hover*STEP);
        boolean shader=wheel.draw(g,radius,inner,angle,0,0,hover<0?0:1);
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        if(!shader) {
            arc(g,0,radius,0,2*Math.PI,0xED161C24);
            arc(g,inner-1,inner,0,2*Math.PI,0xCCD9E3E7);
            arc(g,radius-1,radius,0,2*Math.PI,0xCCD9E3E7);
        }
        for(int i=0;i<QuickLayout.SLOTS;i++) {
            double edge=(i-.5)*STEP;
            arc(g,inner+1,radius-1,edge-.008,edge+.008,0x77485967);
            if(i==hover) {
                arc(g,inner+2,radius-1,edge+.016,edge+STEP-.016,0x886E3C1E);
                arc(g,radius-3,radius,edge+.016,edge+STEP-.016,AMBER);
            }
        }
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        int mid=(radius+inner)/2;
        for(int i=0;i<QuickLayout.SLOTS;i++) {
            int x=(int)Math.round(Math.sin(i*STEP)*mid);
            int y=-(int)Math.round(Math.cos(i*STEP)*mid);
            var id=layout.get(layout.index(i));
            var row=resolve(id);
            if(!available(row)) {
                g.drawCenteredString(font,id==null?"+":"!",x,y-4,id==null?MUTED:RED);
                continue;
            }
            int size=Math.max(14,(int)(radius*(hover==i?.47:.37)));
            icon(g,row,x,y,size);
        }
        if(hover>=0) {
            var id=layout.get(layout.index(hover));
            if(id!=null) {
                var row=resolve(id);
                int space=(int)(inner*1.55);
                var lines=font.split(name(row),space);
                float textScale=1;
                while(lines.size()*9*textScale>inner&&textScale>.65f) {
                    textScale-=.1f;
                    lines=font.split(name(row),(int)(space/textScale));
                }
                int count=Math.min(Math.max(1,(int)(inner/(9*textScale))),lines.size());
                g.pose().pushPose();
                g.pose().scale(textScale,textScale,1);
                for(int i=0;i<count;i++) {
                    var line=lines.get(i);
                    g.drawString(font,line,-font.width(line)/2,i*9-count*9/2,available(row)?TEXT:RED,true);
                }
                g.pose().popPose();
            }
        }
        g.pose().popPose();
        for(int i=0;i<QuickLayout.PAGES;i++) {
            int x=tabLeft()+i*TAB_WIDTH;
            boolean active=layout.page()==i;
            face(g,x+1,tabTop(),TAB_WIDTH-2,15,active,true,false);
            var label=Integer.toString(i+1);
            g.drawString(font,label,x+(TAB_WIDTH-font.width(label))/2,tabTop()+3,active?DEEP:TEXT,false);
        }
    }
    private static void arc(GuiGraphics g,int min,int max,double start,double end,int color) {
        var buffer=Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
        var matrix=g.pose().last().pose();
        int steps=Math.max(1,(int)Math.ceil((end-start)*Math.sqrt(max)*2));
        for(int i=0;i<=steps;i++) {
            double angle=start+(end-start)*i/steps;
            float x=(float)Math.sin(angle),y=(float)-Math.cos(angle);
            buffer.vertex(matrix,x*min,y*min,0).color(color).endVertex();
            buffer.vertex(matrix,x*max,y*max,0).color(color).endVertex();
        }
        BufferUploader.drawWithShader(buffer.end());
    }
    @Override public void close() { wheel.close(); }
}
