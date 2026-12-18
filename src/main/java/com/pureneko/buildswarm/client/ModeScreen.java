package com.pureneko.buildswarm.client;

import lombok.var;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextComponentTranslation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

public final class ModeScreen extends Screen {
    private static final long OPEN_MS=300,CLOSE_MS=150;
    private final long opened=now();

    private long closing,lastFrame;
    private int hovered=-1;
    private float upper,lower,arrow,angle;
    private static final ItemStack SINGLE=new ItemStack(net.minecraft.init.Blocks.IRON_BLOCK), BATCH=new ItemStack(net.minecraft.init.Blocks.PISTON);
    public ModeScreen() { super(new TextComponentTranslation("buildswarm.mode")); }
    @Override protected void init() {
        Mouse.setCursorPosition(minecraft.displayWidth/2,minecraft.displayHeight/2);
    }
    @Override public void tick() {
        int key=ClientBootstrap.MODE.getKeyCode();
        boolean pressed=key<0?Mouse.isButtonDown(key+100):Keyboard.isKeyDown(key);
        if(!pressed&&closing==0) {
            double x=Mouse.getX()*width/(double)minecraft.displayWidth;
            double y=height-Mouse.getY()*height/(double)minecraft.displayHeight;
            int pick=selection(x,y);
            hovered=pick;
            if(pick>=0) { ClientState.batch=pick==1; ClientState.batchStart=null; ClientSound.click(); }
            closing=now();
        }
        if(closing!=0&&now()-closing>=CLOSE_MS) minecraft.displayGuiScreen(null);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        int cx=width/2,cy=height/2,shortSide=Math.min(width,height);
        int radius=Math.max(18,Math.round(shortSide*0.385f));
        int inner=Math.max(9,Math.round(shortSide*0.135f));
        long now=now();
        float opening=ease(MathHelper.clamp((now-opened)/(float)OPEN_MS,0,1));
        float scale=closing==0?opening:opening*(1-ease(MathHelper.clamp((now-closing)/(float)CLOSE_MS,0,1)));
        if(scale<=0.02f) return;
        if(closing==0) {
            float dt=MathHelper.clamp(now-lastFrame,1,50)/1000f;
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
        drawFallback(g,radius,inner);
        int middle=(radius+inner)/2;
        // Idle icons retain the original 16px size. Only the pointed segment grows.
        float hoverScale=MathHelper.clamp((radius-inner)/20f,1f,2.4f);
        drawModeIcon(g,SINGLE,-middle,upper,hoverScale);
        drawModeIcon(g,BATCH,middle,lower,hoverScale);
        if(hovered>=0) {
            var name=new TextComponentTranslation(hovered==0?"buildswarm.single":"buildswarm.batch");
            var label=(hovered==1)==ClientState.batch?new TextComponentTranslation("buildswarm.mode_active",name):name;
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

    private int selection(double x,double y) { return Math.hypot(x-width/2.0,y-height/2.0)<15?-1:y<height/2.0?0:1; }
    private static float ease(float t) { return 1-(1-t)*(1-t)*(1-t); }
    private static long now() { return System.nanoTime()/1_000_000; }
    @Override public boolean isPauseScreen() { return false; }
}
