package com.pureneko.buildswarm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import static com.pureneko.buildswarm.client.SwarmUi.*;

/** Compact actions in the title bar. Full labels stay available to narration and tooltips. */
final class TerminalAction extends Button {
    enum Icon {
        SAVE, CODE, FILES, WHEEL;

        void draw(GuiGraphics g,int x,int y,int color) {
            switch(this) {
                case SAVE -> {
                    g.renderOutline(x+1,y+1,10,10,color);
                    g.fill(x+3,y+1,x+8,y+4,color);
                    g.renderOutline(x+3,y+6,6,5,color);
                }
                case CODE -> {
                    for(int i=0;i<4;i++) {
                        g.fill(x+3-i,y+2+i,x+4-i,y+4+i,color);
                        g.fill(x+3-i,y+8-i,x+4-i,y+10-i,color);
                        g.fill(x+8+i,y+2+i,x+9+i,y+4+i,color);
                        g.fill(x+8+i,y+8-i,x+9+i,y+10-i,color);
                        g.fill(x+7-i,y+2*i+2,x+8-i,y+2*i+4,color);
                    }
                }
                case FILES -> {
                    g.fill(x,y+1,x+5,y+3,color);
                    g.renderOutline(x,y+3,12,8,color);
                    g.fill(x+1,y+5,x+11,y+6,color);
                }
                case WHEEL -> {
                    for(int i=0;i<=10;i+=10) {
                        g.fill(x+4,y+i,x+8,y+i+2,color);
                        g.fill(x+i,y+4,x+i+2,y+8,color);
                    }
                    for(int i=1;i<=8;i+=7) for(int j=1;j<=8;j+=7) g.fill(x+i,y+j,x+i+3,y+j+3,color);
                    g.fill(x+5,y+5,x+7,y+7,color);
                }
            }
        }
    }
    private final Icon icon;
    private final boolean labelled;

    static int width(int textWidth) { return textWidth+27; }
    TerminalAction(int x,int y,Icon icon,Component label,Component hint,boolean labelled,OnPress action) {
        super(x,y,labelled?width(Minecraft.getInstance().font.width(label)):22,18,label,action,t->t.get());
        this.icon=icon;
        this.labelled=labelled;
        setTooltip(Tooltip.create(label.copy().withStyle(s->s.withColor(CYAN&0xFFFFFF)).append("\n").append(hint.copy().withStyle(s->s.withColor(TEXT&0xFFFFFF)))));
    }

    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
        int x=getX(),y=getY();
        boolean hot=active&&isHoveredOrFocused();
        if(hot) {
            g.fill(x,y,x+getWidth(),y+18,HOVER);
            g.fill(x+2,y+17,x+getWidth()-2,y+18,AMBER);
        }
        icon.draw(g,x+5,y+3,!active?0xFF65727E:hot?AMBER:CYAN);
        if(labelled) g.drawString(Minecraft.getInstance().font,getMessage(),x+21,y+5,!active?0xFF83919E:hot?AMBER:TEXT,false);
    }
    @Override public void playDownSound(SoundManager sound) { ClientSound.click(); }
}
