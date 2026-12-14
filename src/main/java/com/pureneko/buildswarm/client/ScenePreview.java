package com.pureneko.buildswarm.client;

import com.mojang.math.Axis;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.joml.Matrix3x2f;
import net.minecraft.client.gui.GuiGraphicsExtractor;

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
    public void draw(GuiGraphicsExtractor g,List<Definition> parts,int x,int y,int width,int height) {
        draw(g,parts,x,y,width,height,true);
    }
    public void draw(GuiGraphicsExtractor g,List<Definition> parts,int x,int y,int width,int height,boolean background) {
        if(parts.isEmpty()||width<=0||height<=0) return;
        prepare(parts);
        if(background) g.fill(x,y,x+width,y+height,0xFF121218);
        var matrix=new Matrix3x2f(g.pose());
        var clip=g.peekScissorStack();
        var area=new ScreenRectangle(x,y,width,height).transformMaxBounds(matrix);
        var visible=clip==null?area:area.intersection(clip);
        if(visible!=null) g.submitPictureInPictureRenderState(new Frame(x,y,x+width,y+height,matrix,clip,visible,
            cached,models,bounds,yaw,pitch,zoom,panX,panY));
    }

    // Snapshot camera controls as each thumbnail is extracted, including JEI's local translation.
    record Frame(int x0,int y0,int x1,int y1,Matrix3x2f pose,ScreenRectangle scissorArea,ScreenRectangle bounds,
                 List<Definition> parts,List<PreviewBlocks> models,Placement.Footprint footprint,
                 float yaw,float pitch,float zoom,float panX,float panY) implements PictureInPictureRenderState {
        @Override public float scale() { return 1; }
    }

    static final class Renderer extends PictureInPictureRenderer<Frame> {
        Renderer(MultiBufferSource.BufferSource source) { super(source); }
        @Override public Class<Frame> getRenderStateClass() { return Frame.class; }
        @Override protected String getTextureLabel() { return "BuildSwarm structure"; }
        @Override protected float getTranslateY(int height,int guiScale) { return height/2f; }
        @Override protected void renderToTexture(Frame frame,PoseStack pose) {
            renderModel(frame,pose,bufferSource);
        }
    }

    private static void renderModel(Frame frame,PoseStack pose,MultiBufferSource buffers) {
        var box=frame.footprint();
        var min=box.min(); var max=box.max(); var anchor=box.anchor();
        int width=frame.x1()-frame.x0(),height=frame.y1()-frame.y0();
        float pitch=frame.pitch(),yaw=frame.yaw(),zoom=frame.zoom();
        var cached=frame.parts();
        var models=frame.models();
        pose.pushPose();
        pose.translate(frame.panX(),frame.panY(),0);
        // Fit the rotated bounds to the available width and height, including flat platforms.
        double sx=max.getX()-min.getX()+1,sy=max.getY()-min.getY()+1,sz=max.getZ()-min.getZ()+1;
        double cy=Math.abs(Math.cos(Math.toRadians(yaw))),syaw=Math.abs(Math.sin(Math.toRadians(yaw)));
        double cp=Math.abs(Math.cos(Math.toRadians(pitch))),sp=Math.abs(Math.sin(Math.toRadians(pitch)));
        double projectedWidth=sx*cy+sz*syaw,projectedHeight=sy*cp+(sx*syaw+sz*cy)*sp;
        float scale=(float)(Math.min(width/projectedWidth,height/projectedHeight)*0.87)*zoom;
        pose.scale(scale,-scale,-scale); pose.mulPose(Axis.XP.rotationDegrees(pitch)); pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-anchor.getX()-min.getX()-sx/2,-anchor.getY()-min.getY()-sy/2,-anchor.getZ()-min.getZ()-sz/2);
        int n=0;
        parts: for(int i=0;i<cached.size();i++) {
            var model=models.get(i);
            for(var c:cached.get(i).cells()) {
                if(n++>=32768) break parts;
                pose.pushPose();
                pose.translate(c.pos().getX(),c.pos().getY(),c.pos().getZ());
                model.draw(c,pose,buffers);
                pose.popPose();
            }
        }
        pose.popPose();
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
    public void drag(double dx,double dy,int button) { if(button==0) { yaw+=(float)dx; pitch=Math.clamp(pitch+(float)dy,-85,85); } else { panX+=(float)dx; panY+=(float)dy; } }
    public void scroll(double delta) { zoom=Math.clamp(zoom*(float)Math.pow(1.12,delta),0.2f,5f); }
}
