package com.pureneko.buildswarm.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;

final class EditorIcon extends Button {
    private static final String[] GEAR={
        "   ##   ", " # ## # ", " ###### ", "###  ###",
        "###  ###", " ###### ", " # ## # ", "   ##   "
    };
    private static final String[] PENCIL={
        "      # ", "     ###", "    ### ", "   ###  ",
        "  ###   ", " ###    ", " ##     ", "#       "
    };
    private final String[] pixels;

    EditorIcon(int x,int y,boolean gear,OnPress action) {
        super(x,y,20,20,StructureEditor.tr(gear?"new":"edit"),action,DEFAULT_NARRATION);
        pixels=gear?GEAR:PENCIL;
        setTooltip(Tooltip.create(getMessage()));
    }

    @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float partial) {
        int x=getX(),y=getY();
        boolean highlight=active&&isHoveredOrFocused();
        SwarmUi.face(g,x,y,20,20,false,active,highlight);
        for(int row=0;row<pixels.length;row++) {
            for(int col=0;col<pixels[row].length();col++) {
                if(pixels[row].charAt(col)!='#') continue;
                int px=x+2+col*2,py=y+2+row*2;
                g.fill(px,py,px+2,py+2,active?(highlight?SwarmUi.TEXT:SwarmUi.AMBER):SwarmUi.MUTED);
            }
        }
    }
}
