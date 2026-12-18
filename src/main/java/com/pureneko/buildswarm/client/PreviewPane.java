package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.compat.JeiIntegration;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.Material;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.fabricmc.loader.api.FabricLoader;

import static com.pureneko.buildswarm.client.SwarmUi.*;

/** Shared viewport and material tray. Their rendered bounds also define the input regions. */
final class PreviewPane {
    private final int x,y,w,h;
    private final Font font;
    private ScenePreview scene=new ScenePreview();
    private List<Material> materials=List.of();
    private int offset,columns,rows,cellWidth,maxOffset;
    private int noRecipes=-1;

    PreviewPane(Font font,int x,int y,int w,int h) {
        this.font=font;
        this.x=x; this.y=y; this.w=w; this.h=h;
        setMaterials(List.of());
    }

    void setMaterials(List<Material> entries) {
        scene=new ScenePreview();
        offset=0;
        refreshMaterials(entries);
    }

    // Re-syncing the same entry should not reset the user's camera or scroll position.
    void refreshMaterials(List<Material> entries) {
        materials=entries;
        noRecipes=-1;
        int digits=entries.stream().mapToInt(m->font.width(Integer.toString(m.count()))).max().orElse(0);
        int minWidth=Math.max(40,32+digits);
        columns=Math.max(1,(w+4)/minWidth);
        rows=h>=132&&entries.size()>columns?2:1;
        cellWidth=Math.min(minWidth+8,(w+4)/Math.min(columns,Math.max(1,entries.size())));
        maxOffset=Math.max(0,((entries.size()+columns-1)/columns-rows)*columns);
        offset=Math.min(maxOffset,offset/columns*columns);
    }

    void restoreView(PreviewPane previous) {
        if(previous==null) return;
        scene=previous.scene;
        offset=Math.min(maxOffset,previous.offset/columns*columns);
    }

    int labelY() { return y+h-rows*25-22; }
    int viewHeight() { return labelY()-y-16; }
    boolean inView(double mx,double my) { return mx>=x&&mx<x+w&&my>=y&&my<y+viewHeight(); }

    void renderScene(GuiGraphicsExtractor g,List<Definition> parts) {
        int height=viewHeight();
        viewport(g,x,y,w,height);
        if(!parts.isEmpty()) scene.draw(g,parts,x+1,y+1,w-2,height-2,false);
        var hint=Component.translatable("buildswarm.preview_controls");
        if(parts.stream().anyMatch(part->!part.assemblies().isEmpty())) {
            hint=Component.translatable("buildswarm.machine.preview");
            var controls=Component.translatable("buildswarm.ui.controls_short");
            if(font.width(hint)+font.width(controls)+14<w) hint.append("  ·  ").append(controls);
        } else if(font.width(hint)>w) hint=Component.translatable("buildswarm.ui.controls_short");
        g.text(font,font.plainSubstrByWidth(hint.getString(),w),x,y+height+4,MUTED,false);
    }

    void renderTray(GuiGraphicsExtractor g,int mx,int my,boolean editable,boolean buildable) {
        int label=labelY(),right=x+w-(editable?24:0);
        var heading=Component.translatable("buildswarm.ui.materials");
        g.text(font,heading,x,label+6,TEXT,false);
        int start=x+font.width(heading)+7;
        if(maxOffset>0) {
            var page=(offset/columns+1)+" / "+(maxOffset/columns+1);
            g.text(font,page,right-font.width(page),label+6,CYAN,false);
            right-=font.width(page)+6;
        }
        if(right>start) g.fill(start,label+10,right,label+11,LINE);
        int top=label+22;
        if(!buildable||materials.isEmpty()) {
            var text=Component.translatable(buildable?"buildswarm.ui.free":"buildswarm.missing_recipe");
            g.text(font,font.plainSubstrByWidth(text.getString(),w),x,top+6,buildable?MUTED:RED,false);
            return;
        }
        int hovered=materialAt(mx,my);
        for(int i=0;i<Math.min(rows*columns,materials.size()-offset);i++) {
            var material=materials.get(i+offset);
            int sx=x+(i%columns)*cellWidth,sy=top+i/columns*25,cw=cellWidth-4;
            boolean over=hovered==i+offset;
            box(g,sx,sy,cw,22,over?HOVER:ROW,over?CYAN:LINE);
            g.item(material.icon(),sx+3,sy+3);
            String count=Integer.toString(material.count());
            g.text(font,count,sx+cw-5-font.width(count),sy+7,TEXT,false);
        }
        if(noRecipes!=hovered) noRecipes=-1;
        if(hovered<0) return;
        var material=materials.get(hovered);
        var description=Component.translatable("buildswarm.missing_material_entry",material.displayName(),material.count());
        if(hasJei()) {
            var hint=Component.translatable(noRecipes==hovered?"buildswarm.jei.no_recipes":"buildswarm.jei.show_recipes")
                .withStyle(noRecipes==hovered?ChatFormatting.GOLD:ChatFormatting.GRAY);
            g.setComponentTooltipForNextFrame(font,List.of(description,hint),mx,my);
        } else g.setTooltipForNextFrame(font,description,mx,my);
    }

    private int materialAt(double mx,double my) {
        double dx=mx-x,dy=my-labelY()-22;
        if(dx<0||dy<0||dx>=columns*cellWidth||dy>=rows*25||dx%cellWidth>=cellWidth-4||dy%25>=22) return -1;
        int index=offset+(int)dy/25*columns+(int)dx/cellWidth;
        return index<materials.size()?index:-1;
    }

    private static boolean hasJei() { return FabricLoader.getInstance().isModLoaded("jei")&&JeiIntegration.available(); }
    boolean clickMaterial(double mx,double my) {
        int index=materialAt(mx,my);
        if(index<0||!hasJei()) return false;
        if(JeiIntegration.showRecipes(materials.get(index))) {
            noRecipes=-1;
            ClientSound.click();
        } else noRecipes=index;
        return true;
    }

    boolean drag(double mx,double my,double dx,double dy,int button) {
        if(button>1||!inView(mx,my)) return false;
        scene.drag(dx,dy,button);
        return true;
    }

    boolean scroll(double mx,double my,double delta) {
        if(inView(mx,my)) scene.scroll(delta);
        else if(mx>=x&&mx<x+w&&my>=labelY()&&my<y+h)
            offset=Math.clamp(offset-(int)Math.signum(delta)*columns,0,maxOffset);
        else return false;
        return true;
    }
}
