package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.compat.JeiIntegration;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.Material;
import java.util.Arrays;
import java.util.List;
import lombok.var;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.common.Loader;

import static com.pureneko.buildswarm.client.SwarmUi.*;

/** Shared viewport and material tray. Their rendered bounds also define the input regions. */
final class PreviewPane {
    private final int x,y,w,h;
    private final Font font;
    private ScenePreview scene=new ScenePreview();
    private List<Material> materials=Arrays.asList();
    private int offset,columns,rows,cellWidth,maxOffset;
    private int noRecipes=-1;

    PreviewPane(Font font,int x,int y,int w,int h) {
        this.font=font;
        this.x=x; this.y=y; this.w=w; this.h=h;
        setMaterials(Arrays.asList());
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

    void renderScene(GuiGraphics g,List<Definition> parts) {
        int height=viewHeight();
        viewport(g,x,y,w,height);
        if(!parts.isEmpty()) scene.draw(g,parts,x+1,y+1,w-2,height-2,false);
        var hint=new TextComponentTranslation("buildswarm.preview_controls");
        if(parts.stream().anyMatch(part->!part.assemblies().isEmpty())) {
            hint=new TextComponentTranslation("buildswarm.machine.preview");
            var controls=new TextComponentTranslation("buildswarm.ui.controls_short");
            if(font.width(hint)+font.width(controls)+14<w) hint.appendText("  ·  ").appendSibling(controls);
        } else if(font.width(hint)>w) hint=new TextComponentTranslation("buildswarm.ui.controls_short");
        g.drawString(font,font.plainSubstrByWidth(hint.getUnformattedText(),w),x,y+height+4,MUTED,false);
    }

    void renderTray(GuiGraphics g,int mx,int my,boolean editable,boolean buildable) {
        int label=labelY(),right=x+w-(editable?24:0);
        var heading=new TextComponentTranslation("buildswarm.ui.materials");
        g.drawString(font,heading,x,label+6,TEXT,false);
        int start=x+font.width(heading)+7;
        if(maxOffset>0) {
            var page=(offset/columns+1)+" / "+(maxOffset/columns+1);
            g.drawString(font,page,right-font.width(page),label+6,CYAN,false);
            right-=font.width(page)+6;
        }
        if(right>start) g.fill(start,label+10,right,label+11,LINE);
        int top=label+22;
        if(!buildable||materials.isEmpty()) {
            var text=new TextComponentTranslation(buildable?"buildswarm.ui.free":"buildswarm.missing_recipe");
            g.drawString(font,font.plainSubstrByWidth(text.getUnformattedText(),w),x,top+6,buildable?MUTED:RED,false);
            return;
        }
        int hovered=materialAt(mx,my);
        for(int i=0;i<Math.min(rows*columns,materials.size()-offset);i++) {
            var material=materials.get(i+offset);
            int sx=x+(i%columns)*cellWidth,sy=top+i/columns*25,cw=cellWidth-4;
            boolean over=hovered==i+offset;
            box(g,sx,sy,cw,22,over?HOVER:ROW,over?CYAN:LINE);
            g.renderItem(material.icon(),sx+3,sy+3);
            String count=Integer.toString(material.count());
            g.drawString(font,count,sx+cw-5-font.width(count),sy+7,TEXT,false);
        }
        if(noRecipes!=hovered) noRecipes=-1;
        if(hovered<0) return;
        var material=materials.get(hovered);
        var description=new TextComponentTranslation("buildswarm.missing_material_entry",material.displayName(),material.count());
        if(hasJei()) {
            var hint=new TextComponentTranslation(noRecipes==hovered?"buildswarm.jei.no_recipes":"buildswarm.jei.show_recipes");
            hint.getStyle().setColor(noRecipes==hovered?TextFormatting.GOLD:TextFormatting.GRAY);
            g.renderComponentTooltip(font,Arrays.asList(description,hint),mx,my);
        } else g.renderTooltip(font,description,mx,my);
    }

    private int materialAt(double mx,double my) {
        double dx=mx-x,dy=my-labelY()-22;
        if(dx<0||dy<0||dx>=columns*cellWidth||dy>=rows*25||dx%cellWidth>=cellWidth-4||dy%25>=22) return -1;
        int index=offset+(int)dy/25*columns+(int)dx/cellWidth;
        return index<materials.size()?index:-1;
    }

    private static boolean hasJei() { return Loader.isModLoaded("jei")&&JeiIntegration.available(); }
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
            offset=MathHelper.clamp(offset-(int)Math.signum(delta)*columns,0,maxOffset);
        else return false;
        return true;
    }
}
