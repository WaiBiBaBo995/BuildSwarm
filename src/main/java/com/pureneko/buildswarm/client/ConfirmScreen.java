package com.pureneko.buildswarm.client;

import java.util.function.Consumer;
import net.minecraft.util.text.*;

final class ConfirmScreen extends Screen {
    final Consumer<Boolean> action;
    final ITextComponent detail,yes,no;
    ConfirmScreen(Consumer<Boolean> action,ITextComponent title,ITextComponent detail) {
        this(action,title,detail,new TextComponentTranslation("gui.yes"),new TextComponentTranslation("gui.no"));
    }
    ConfirmScreen(Consumer<Boolean> action,ITextComponent title,ITextComponent detail,ITextComponent yes,ITextComponent no) {
        super(title);
        this.action=action; this.detail=detail; this.yes=yes; this.no=no;
    }
    @Override protected void init() {
        int w=Math.min(146,width/2-12);
        addRenderableWidget(SwarmUi.button(width/2-w-4,height/2+30,w,20,yes,true,b->action.accept(true)));
        addRenderableWidget(SwarmUi.button(width/2+4,height/2+30,w,20,no,false,b->onClose()));
    }
    @Override public void render(GuiGraphics g,int x,int y,float tick) {
        drawDefaultBackground();
        g.drawCenteredString(font,title,width/2,height/2-42,SwarmUi.AMBER);
        int line=height/2-20;
        for(String part:font.split(detail,Math.min(360,width-32))) {
            g.drawCenteredString(font,part,width/2,line,SwarmUi.TEXT);
            line+=11;
        }
        super.render(g,x,y,tick);
    }
    @Override public void onClose() { action.accept(false); }
}
