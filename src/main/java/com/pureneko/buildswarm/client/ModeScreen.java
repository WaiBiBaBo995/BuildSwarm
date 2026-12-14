package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

public final class ModeScreen extends Screen {
    private static final long OPEN_MS=300,CLOSE_MS=150;
    private final long opened=now();
    private final ModeWheelRender wheel=new ModeWheelRender();
    private long closing,lastFrame;
    private int hovered=-1;
    private float upper,lower,arrow,angle;
    private static final ItemStack SINGLE=new ItemStack(Items.IRON_BLOCK), BATCH=new ItemStack(Items.PISTON);
    public ModeScreen() { super(Component.translatable("buildswarm.mode")); }
    @Override protected void init() {
        var window=minecraft.getWindow();
        GLFW.glfwSetCursorPos(window.getWindow(),window.getScreenWidth()/2.0,window.getScreenHeight()/2.0);
    }
    @Override public void tick() {
        var window=minecraft.getWindow().getWindow(); var key=ClientBootstrap.MODE.getKey();
        boolean pressed=key.getType()==InputConstants.Type.MOUSE?GLFW.glfwGetMouseButton(window,key.getValue())==GLFW.GLFW_PRESS:InputConstants.isKeyDown(window,key.getValue());
        if(!pressed&&closing==0) {
            double x=minecraft.mouseHandler.xpos()*width/minecraft.getWindow().getScreenWidth();
            double y=minecraft.mouseHandler.ypos()*height/minecraft.getWindow().getScreenHeight();
            int pick=selection(x,y);
            hovered=pick;
            if(pick>=0) { ClientState.batch=pick==1; ClientState.batchStart=null; ClientSound.click(); }
            closing=now();
        }
        if(closing!=0&&now()-closing>=CLOSE_MS) minecraft.setScreen(null);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        int cx=width/2,cy=height/2,shortSide=Math.min(width,height);
        int radius=Math.max(18,Math.round(shortSide*0.385f));
        int inner=Math.max(9,Math.round(shortSide*0.135f));
        long now=now();
        float opening=ease(net.minecraft.util.Mth.clamp((now-opened)/(float)OPEN_MS,0,1));
        float scale=closing==0?opening:opening*(1-ease(net.minecraft.util.Mth.clamp((now-closing)/(float)CLOSE_MS,0,1)));
        if(scale<=0.02f) return;
        if(closing==0) {
            float dt=net.minecraft.util.Mth.clamp(now-lastFrame,1,50)/1000f;
            int pick=selection(mx,my);
            hovered=pick;
            float weight=1-(float)Math.exp(-dt*17);
            upper+=((pick==0?1:0)-upper)*weight;
            lower+=((pick==1?1:0)-lower)*weight;
            arrow+=((pick<0?0:1)-arrow)*weight;
            if(pick>=0) {
                float target=(float)Math.atan2(mx-cx,cy-my);
                if(arrow<0.12f) angle=target;
                else angle+=Math.IEEEremainder(target-angle,Math.PI*2)*weight;
            }
        }
        lastFrame=now;
        g.pose().pushPose();
        g.pose().translate(cx,cy,0);
        g.pose().scale(scale,scale,1);
        if(!wheel.draw(g,radius,inner,angle,upper,lower,arrow)) drawFallback(g,radius,inner);
        int middle=(radius+inner)/2;
        // Idle icons retain the original 16px size. Only the pointed segment grows.
        float hoverScale=net.minecraft.util.Mth.clamp((radius-inner)/20f,1f,2.4f);
        drawModeIcon(g,SINGLE,-middle,upper,hoverScale);
        drawModeIcon(g,BATCH,middle,lower,hoverScale);
        if(hovered>=0) {
            var name=Component.translatable(hovered==0?"buildswarm.single":"buildswarm.batch");
            var label=(hovered==1)==ClientState.batch?Component.translatable("buildswarm.mode_active",name):name;
            g.drawCenteredString(font,label,0,-4,0xFFFFFFFF);
        }
        g.pose().popPose();
    }

    private static void drawModeIcon(GuiGraphics g,ItemStack icon,int centerY,float highlight,float hoverScale) {
        g.pose().pushPose();
        g.pose().translate(0,centerY,0);
        float scale=1f+highlight*(hoverScale-1f);
        g.pose().scale(scale,scale,1);
        g.renderItem(icon,-8,-8);
        g.pose().popPose();
    }

    private void drawFallback(GuiGraphics g,int radius,int inner) {
        double dx=Math.sin(angle),dy=-Math.cos(angle);
        for(int y=-radius;y<=radius;y++) {
            int spanStart=-radius,previous=0;
            float highlight=y<0?upper:lower;
            for(int x=-radius;x<=radius;x++) {
                double r=Math.hypot(x,y);
                int color=0;
                if(r<=radius) {
                    color=0xE322232B;
                    if(r>inner+4&&Math.abs(y)>1&&highlight>0.02f) {
                        color=0xFF000000 | ((int)(34+105*highlight)<<16) | ((int)(35+38*highlight)<<8) | 40;
                    }
                    if(radius-r<1||Math.abs(r-inner)<0.7) color=0xC4ECF0F6;
                    double along=x*dx+y*dy-inner,side=Math.abs(x*dy-y*dx);
                    if(arrow>0.12f&&along>=-9&&along<=0&&side<=7&&Math.abs(along+side-(-2))<1.25) color=0xFFFFFFFF;
                }
                if(color==previous) continue;
                if(previous!=0) g.fill(spanStart,y,x,y+1,previous);
                spanStart=x; previous=color;
            }
            if(previous!=0) g.fill(spanStart,y,radius+1,y+1,previous);
        }
    }
    @Override public void removed() { wheel.close(); }
    private int selection(double x,double y) { return Math.hypot(x-width/2.0,y-height/2.0)<15?-1:y<height/2.0?0:1; }
    private static float ease(float t) { return 1-(1-t)*(1-t)*(1-t); }
    private static long now() { return System.nanoTime()/1_000_000; }
    @Override public boolean isPauseScreen() { return false; }
}
