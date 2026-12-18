package com.pureneko.buildswarm.client;

import com.google.common.collect.ImmutableList;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import java.util.stream.Collectors;
import lombok.var;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** The same block-model preview is embedded in the building menu and JEI. */
public final class ScenePreview {
    public float yaw=35,pitch=25,zoom=1,panX,panY;
    private List<Definition> cached=Arrays.asList();
    private List<PreviewBlocks> models=Arrays.asList();
    private Placement.Footprint bounds;
    private double overhang;

    private void prepare(List<Definition> parts) {
        // The menu and JEI may wrap the same immutable definition in a new list every frame.
        if(cached.equals(parts)) return;
        cached=ImmutableList.copyOf(parts);
        bounds=Placement.footprint(parts,0);
        // Tools and switches on IE desks extend above the occupied cells.
        int top=bounds.anchor().getY()+bounds.max().getY();
        overhang=parts.stream().flatMap(d->d.assemblies().stream()).anyMatch(a->a.origin().getY()==top
            &&a.type().getNamespace().equals("immersiveengineering")
            &&(a.type().getPath().equals("workbench")||a.type().getPath().equals("circuit_table")))?0.5:0;
        models=parts.stream().map(d->new PreviewBlocks(d.cells(),false,d.assemblies())).collect(Collectors.toList());
    }
    public void draw(GuiGraphics g,List<Definition> parts,int x,int y,int width,int height) {
        draw(g,parts,x,y,width,height,true);
    }
    public void draw(GuiGraphics g,List<Definition> parts,int x,int y,int width,int height,boolean background) {
        if(parts.isEmpty()||width<=0||height<=0) return;
        prepare(parts);
        var box=bounds;
        var min=box.min(); var max=box.max(); var anchor=box.anchor();
        var pose=g.pose();
        if(background) g.fill(x,y,x+width,y+height,0xFF121218);
        // JEI translates the pose to the recipe/widget origin; scissor bounds remain in screen coordinates.
        var matrix=BufferUtils.createFloatBuffer(16);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX,matrix);
        double x0=matrix.get(0)*x+matrix.get(12),y0=matrix.get(5)*y+matrix.get(13);
        double x1=x0+matrix.get(0)*width,y1=y0+matrix.get(5)*height;
        g.enableScissor((int)Math.floor(Math.min(x0,x1)),(int)Math.floor(Math.min(y0,y1)),(int)Math.ceil(Math.max(x0,x1)),(int)Math.ceil(Math.max(y0,y1))); g.flush();
        pose.pushPose(); pose.translate(x+width/2f+panX,y+height/2f+panY,150);
        // Fit the rotated bounds to the available width and height, including flat platforms.
        double sx=max.getX()-min.getX()+1,sy=max.getY()-min.getY()+1+overhang,sz=max.getZ()-min.getZ()+1;
        double cy=Math.abs(Math.cos(Math.toRadians(yaw))),syaw=Math.abs(Math.sin(Math.toRadians(yaw)));
        double cp=Math.abs(Math.cos(Math.toRadians(pitch))),sp=Math.abs(Math.sin(Math.toRadians(pitch)));
        double projectedWidth=sx*cy+sz*syaw,projectedHeight=sy*cp+(sx*syaw+sz*cy)*sp;
        float scale=(float)(Math.min(width/projectedWidth,height/projectedHeight)*0.87)*zoom;
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableCull();
        pose.scale(scale,-scale,scale);
        GlStateManager.rotate(pitch,1,0,0); GlStateManager.rotate(yaw,0,1,0);
        pose.translate(-anchor.getX()-min.getX()-sx/2,-anchor.getY()-min.getY()-sy/2,-anchor.getZ()-min.getZ()-sz/2);
        double angle=Math.toRadians(yaw);
        int view=PreviewSurface.view(-Math.sin(angle),pitch,Math.cos(angle));
        int n=0;
        var buffer=PreviewBlocks.begin();
        parts: for(int i=0;i<cached.size();i++) {
            var model=models.get(i);
            var surface=model.surface();
            for(int j=0;j<surface.exposed.size();j++) {
                int faces=surface.visible(j,view,0);
                if(faces==0) continue;
                var c=surface.exposed.get(j);
                if(n++>=32768) break parts;
                model.draw(buffer,c,faces,0xFFFFFFFF);
            }
        }
        PreviewBlocks.end();
        GlStateManager.enableCull();
        GlStateManager.disableDepth();
        GlStateManager.disableBlend();
        g.flush(); pose.popPose(); g.disableScissor();
    }
    static Definition compact(Definition definition) {
        var parts=Arrays.asList(definition);
        var size=Placement.size(parts,0);
        int step=(Math.max(size.getX(),Math.max(size.getY(),size.getZ()))+8)/9;
        if(step<=1) return definition;
        var reduced=Placement.iconCells(parts,Placement.anchor(parts),step);
        return new Definition(definition.id(),definition.category(),reduced,Arrays.asList(),definition.buildable(),false);
    }
    public void drag(double dx,double dy,int button) { if(button==0) { yaw+=(float)dx; pitch=MathHelper.clamp(pitch+(float)dy,-85,85); } else { panX+=(float)dx; panY+=(float)dy; } }
    public void scroll(double delta) { zoom=MathHelper.clamp(zoom*(float)Math.pow(1.12,delta),0.2f,5f); }
}
