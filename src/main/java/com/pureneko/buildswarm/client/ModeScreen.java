package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ModeScreen extends Screen {
    private static final long OPEN_MS=300,CLOSE_MS=150;
    private final long opened=now();
    private long closing,lastFrame;
    private int hovered=-1;
    private float upper,lower,arrow,angle;
    private static final ItemStack SINGLE=new ItemStack(Items.IRON_BLOCK), BATCH=new ItemStack(Items.PISTON);
    public ModeScreen() { super(Component.translatable("buildswarm.mode")); }
    @Override protected void init() {
        var window=minecraft.getWindow();
        org.lwjgl.sdl.SDLMouse.SDL_WarpMouseInWindow(window.handle(),window.getScreenWidth()/2f,window.getScreenHeight()/2f);
    }
    @Override public void tick() {
        var window=minecraft.getWindow(); var key=net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(ClientBootstrap.MODE);
        boolean pressed=key.getType()==InputConstants.Type.MOUSE?(org.lwjgl.sdl.SDLMouse.nSDL_GetMouseState(0,0)&(1<<(key.getValue()-1)))!=0:InputConstants.isKeyDown(key.getValue());
        if(!pressed&&closing==0) {
            double x=minecraft.mouseHandler.xpos()*width/minecraft.getWindow().getScreenWidth();
            double y=minecraft.mouseHandler.ypos()*height/minecraft.getWindow().getScreenHeight();
            int pick=selection(x,y);
            hovered=pick;
            if(pick>=0) { ClientState.batch=pick==1; ClientState.batchStart=null; ClientSound.click(); }
            closing=now();
        }
        if(closing!=0&&now()-closing>=CLOSE_MS) minecraft.gui.setScreen(null);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        if(com.pureneko.buildswarm.ClientConfig.UI_BLUR.get()) extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        int cx=width/2,cy=height/2,shortSide=Math.min(width,height);
        int radius=Math.max(18,Math.round(shortSide*0.385f));
        int inner=Math.max(9,Math.round(shortSide*0.135f));
        long now=now();
        float opening=ease(Math.clamp((now-opened)/(float)OPEN_MS,0,1));
        float scale=closing==0?opening:opening*(1-ease(Math.clamp((now-closing)/(float)CLOSE_MS,0,1)));
        if(scale<=0.02f) return;
        if(closing==0) {
            float dt=Math.clamp(now-lastFrame,1,50)/1000f;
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
        g.pose().pushMatrix();
        g.pose().translate(cx,cy);
        g.pose().scale(scale,scale);
        ModeWheelRender.draw(g,radius,inner,angle,upper,lower,arrow);
        int middle=(radius+inner)/2;
        // Idle icons retain the original 16px size. Only the pointed segment grows.
        float hoverScale=Math.clamp((radius-inner)/20f,1f,2.4f);
        drawModeIcon(g,SINGLE,-middle,upper,hoverScale);
        drawModeIcon(g,BATCH,middle,lower,hoverScale);
        if(hovered>=0) {
            var name=Component.translatable(hovered==0?"buildswarm.single":"buildswarm.batch");
            var label=(hovered==1)==ClientState.batch?Component.translatable("buildswarm.mode_active",name):name;
            g.centeredText(font,label,0,-4,0xFFFFFFFF);
        }
        g.pose().popMatrix();
    }

    private static void drawModeIcon(GuiGraphicsExtractor g,ItemStack icon,int centerY,float highlight,float hoverScale) {
        g.pose().pushMatrix();
        g.pose().translate(0,centerY);
        float scale=1f+highlight*(hoverScale-1f);
        g.pose().scale(scale,scale);
        g.item(icon,-8,-8);
        g.pose().popMatrix();
    }

    private int selection(double x,double y) { return Math.hypot(x-width/2.0,y-height/2.0)<15?-1:y<height/2.0?0:1; }
    private static float ease(float t) { return 1-(1-t)*(1-t)*(1-t); }
    private static long now() { return System.nanoTime()/1_000_000; }
    @Override public boolean isPauseScreen() { return false; }
}
