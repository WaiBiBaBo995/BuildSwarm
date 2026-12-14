package com.pureneko.buildswarm.client;

import com.mojang.math.Axis;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;

/** The same block-model preview is embedded in the building menu and JEI. */
public final class ScenePreview {
    public float yaw=35,pitch=25,zoom=1,panX,panY;
    private List<Definition> cached=List.of();
    private List<PreviewBlocks> models=List.of();
    private Placement.Footprint bounds;

    private void prepare(List<Definition> parts) {
        // The menu and JEI may wrap the same immutable definition in a new list every frame.
        if(cached.equals(parts)) return;
        cached=List.copyOf(parts);
        bounds=Placement.footprint(parts,0);
        models=parts.stream().map(d->new PreviewBlocks(d.cells(),false)).toList();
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
        var matrix=pose.last().pose(); var first=matrix.transformPosition(new org.joml.Vector3f(x,y,0)); var last=matrix.transformPosition(new org.joml.Vector3f(x+width,y+height,0));
        g.enableScissor((int)Math.floor(Math.min(first.x,last.x)),(int)Math.floor(Math.min(first.y,last.y)),(int)Math.ceil(Math.max(first.x,last.x)),(int)Math.ceil(Math.max(first.y,last.y))); g.flush();
        pose.pushPose(); pose.translate(x+width/2f+panX,y+height/2f+panY,150);
        // Fit the rotated bounds to the available width and height, including flat platforms.
        double sx=max.getX()-min.getX()+1,sy=max.getY()-min.getY()+1,sz=max.getZ()-min.getZ()+1;
        double cy=Math.abs(Math.cos(Math.toRadians(yaw))),syaw=Math.abs(Math.sin(Math.toRadians(yaw)));
        double cp=Math.abs(Math.cos(Math.toRadians(pitch))),sp=Math.abs(Math.sin(Math.toRadians(pitch)));
        double projectedWidth=sx*cy+sz*syaw,projectedHeight=sy*cp+(sx*syaw+sz*cy)*sp;
        float scale=(float)(Math.min(width/projectedWidth,height/projectedHeight)*0.87)*zoom;
        RenderTransforms.previewScale(pose,scale);
        pose.mulPose(Axis.XP.rotationDegrees(pitch)); pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-anchor.getX()-min.getX()-sx/2,-anchor.getY()-min.getY()-sy/2,-anchor.getZ()-min.getZ()-sz/2);
        int n=0;
        parts: for(int i=0;i<cached.size();i++) {
            var model=models.get(i);
            for(var c:cached.get(i).cells()) {
                if(n++>=32768) break parts;
                pose.pushPose();
                pose.translate(c.pos().getX(),c.pos().getY(),c.pos().getZ());
                model.draw(c,pose,g.bufferSource());
                pose.popPose();
            }
        }
        g.flush(); pose.popPose(); g.disableScissor();
    }
    static Definition compact(Definition definition) {
        var parts=List.of(definition);
        var size=Placement.size(parts,0);
        int step=(Math.max(size.getX(),Math.max(size.getY(),size.getZ()))+8)/9;
        if(step<=1) return definition;
        var anchor=Placement.anchor(parts);
        var reduced=new LinkedHashMap<net.minecraft.core.BlockPos,Cell>();
        for(var cell:definition.cells()) {
            var relative=cell.pos().subtract(anchor);
            var position=new net.minecraft.core.BlockPos(relative.getX()/step,relative.getY()/step,relative.getZ()/step);
            reduced.putIfAbsent(position,new Cell(position,cell.state(),null));
        }
        return new Definition(definition.id(),definition.category(),List.copyOf(reduced.values()),List.of(),definition.buildable(),false);
    }
    public void drag(double dx,double dy,int button) { if(button==0) { yaw+=(float)dx; pitch=net.minecraft.util.Mth.clamp(pitch+(float)dy,-85,85); } else { panX+=(float)dx; panY+=(float)dy; } }
    public void scroll(double delta) { zoom=net.minecraft.util.Mth.clamp(zoom*(float)Math.pow(1.12,delta),0.2f,5f); }
}
