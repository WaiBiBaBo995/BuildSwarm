package com.pureneko.buildswarm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/** Pixel-aligned controls shared by the construction terminal and its secondary screens. */
public final class SwarmUi {
    public static final int PANEL=0xFA171C22, DEEP=0xFF10151B, ROW=0xFF222931, HOVER=0xFF303A44,
        LINE=0xFF39434D, TEXT=0xFFF2F4F5, MUTED=0xFFA5B2BF, AMBER=0xFFFFAD42, CYAN=0xFF59E3DE, RED=0xFFFF7163;
    private SwarmUi() {}

    public static void box(GuiGraphicsExtractor g,int x,int y,int w,int h,int fill,int outline) {
        g.fill(x,y,x+w,y+h,fill);
        g.outline(x,y,w,h,outline);
    }

    /** The same three stepped strips run across the title mark and the primary action. */
    private static void mark(GuiGraphicsExtractor g,int x,int y,int color) {
        for(int i=0;i<3;i++) {
            int left=x+(2-i)*2;
            g.fill(left,y+i*4,left+9,y+i*4+3,color);
        }
    }

    public static void window(GuiGraphicsExtractor g,Font font,int x,int y,int w,int h,Component title) {
        g.fill(x+3,y+4,x+w+3,y+h+4,0x55000000);
        box(g,x,y,w,h,PANEL,0xFF505B67);
        g.fill(x+1,y+1,x+w-1,y+24,0xFF242C35);
        g.fill(x+1,y+24,x+w-1,y+25,LINE);
        g.fill(x+1,y+1,x+43,y+2,AMBER);
        mark(g,x+8,y+7,AMBER);
        g.text(font,font.plainSubstrByWidth(title.getString(),w-38),x+28,y+8,TEXT,false);
    }

    public static void face(GuiGraphicsExtractor g,int x,int y,int w,int h,boolean primary,boolean enabled,boolean hover) {
        boolean hot=enabled&&hover;
        int bg=!enabled?0xFF20262C:primary?(hot?0xFFFFC265:AMBER):hot?HOVER:0xFF29323C;
        int border=!enabled?LINE:primary?(hot?0xFFFFE6BA:0xFFFFBD60):hot?AMBER:0xFF485564;
        box(g,x,y,w,h,bg,border);
        if(primary&&enabled) {
            g.fill(x,y+h-2,x+w,y+h,0xFFBA7027);
            if(w>=76) {
                for(int i=0;i<3;i++) {
                    int right=x+w-4-i*4;
                    for(int j=0;j<4;j++) g.fill(right-j,y+h-11+2*j,right+2-j,y+h-9+2*j,0x40613615);
                }
            }
        }
    }

    public static Button button(int x,int y,int w,int h,Component label,boolean primary,Button.OnPress action) {
        return new Button(x,y,w,h,label,action,text->text.get()) {
            @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float partial) {
                face(g,getX(),getY(),getWidth(),getHeight(),primary,active,isHoveredOrFocused());
                var font=Minecraft.getInstance().font;
                String text=font.plainSubstrByWidth(getMessage().getString(),getWidth()-6);
                g.text(font,text,getX()+(getWidth()-font.width(text))/2,getY()+(getHeight()-8)/2,
                    !active?0xFF82909D:primary?DEEP:TEXT,false);
            }
            @Override public void playDownSound(SoundManager sound) { ClientSound.click(); }
        };
    }

    static EditBox input(Font font,int x,int y,int w,int h,Component label) {
        var field=new EditBox(font,x,y,w,h,label) {
            @Override public void extractWidgetRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
                box(g,getX(),getY(),getWidth(),getHeight(),DEEP,isFocused()?CYAN:isHovered()?0xFF607180:LINE);
                g.pose().pushMatrix();
                g.pose().translate(4,(getHeight()-8)/2);
                super.extractWidgetRenderState(g,mx,my,partial);
                g.pose().popMatrix();
            }
            @Override public int getInnerWidth() { return getWidth()-8; }
            @Override public void onClick(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick) {
                super.onClick(new net.minecraft.client.input.MouseButtonEvent(Math.max(getX(),event.x()-4),event.y(),event.buttonInfo()),doubleClick);
            }
        };
        field.setBordered(false);
        field.setTextColor(TEXT);
        field.setTextColorUneditable(MUTED);
        field.setHint(Component.literal(font.plainSubstrByWidth(label.getString(),w-8)));
        return field;
    }

    static void right(GuiGraphicsExtractor g,Font font,Component text,int right,int y,int color) {
        g.text(font,text,right-font.width(text),y,color,false);
    }

    public static void viewport(GuiGraphicsExtractor g,int x,int y,int w,int h) {
        g.fillGradient(x,y,x+w,y+h,0xFF10171E,0xFF18212B);
        int step=w>300?20:16;
        int cx=x+w/2,cy=y+h/2;
        for(int i=cx%step+(x/step)*step;i<x+w;i+=step)
            if(i>x) g.fill(i,y,i+1,y+h,0x152F859A);
        for(int j=cy%step+(y/step)*step;j<y+h;j+=step)
            if(j>y) g.fill(x,j,x+w,j+1,0x152F859A);
        g.outline(x,y,w,h,LINE);
        for(int corner=0;corner<4;corner++) {
            boolean left=(corner&1)==0,top=(corner&2)==0;
            int a=left?x:x+w-1,b=top?y:y+h-1;
            g.fill(a,b,a+(left?7:-6),b+1,0xFF629899);
            g.fill(a,b,a+1,b+(top?7:-6),0xFF629899);
        }
    }
}
