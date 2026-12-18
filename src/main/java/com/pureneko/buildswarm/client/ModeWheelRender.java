package com.pureneko.buildswarm.client;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.blaze3d.vertex.*;
import com.pureneko.buildswarm.BuildSwarm;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

// GUI extraction batches the disc as one quad. Encode the per-wheel parameters in the vertex colors.
final class ModeWheelRender {
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
        .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withLocation(BuildSwarm.id("pipeline/mode_wheel"))
        .withVertexShader(BuildSwarm.id("core/mode_wheel"))
        .withFragmentShader(BuildSwarm.id("core/mode_wheel"))
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withVertexBinding(0,DefaultVertexFormat.POSITION_TEX_COLOR).withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS).build();

    static void draw(GuiGraphicsExtractor g,int radius,int inner,float angle,float upper,float lower,float arrow) {
        var pose=new Matrix3x2f(g.pose());
        int edge=radius+5;
        var bounds=new ScreenRectangle(-edge,-edge,edge*2,edge*2).transformMaxBounds(pose);
        g.guiRenderState.addGuiElement(new Wheel(pose,edge,inner,angle,upper,lower,arrow,bounds));
    }

    private record Wheel(Matrix3x2f pose,int edge,int inner,float angle,float upper,float lower,float arrow,
                         ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return PIPELINE; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer v) {
            point(v,-edge,-edge);
            point(v,-edge,edge);
            point(v,edge,edge);
            point(v,edge,-edge);
        }
        private void point(VertexConsumer v,int x,int y) {
            float turn=(float)(angle/(2*Math.PI));
            // The square uses the same extent on both axes, so the second UV can carry the inner radius.
            v.addVertexWith2DPose(pose,x,y).setUv(x,y<0?-inner:inner).setColor(upper,lower,turn-(float)Math.floor(turn),arrow);
        }
    }
}
