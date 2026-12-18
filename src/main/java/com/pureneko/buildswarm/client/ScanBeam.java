package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.pureneko.buildswarm.BuildSwarm;
import net.minecraft.client.renderer.rendertype.*;
import com.pureneko.buildswarm.data.Cell;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** One active projector. Rebuild the contact geometry only on a new server preview. */
final class ScanBeam {
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
        .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withLocation(BuildSwarm.id("pipeline/scan"))
        .withVertexShader(BuildSwarm.id("core/scan_beam"))
        .withFragmentShader(BuildSwarm.id("core/scan_beam"))
        .withCull(false).withVertexBinding(0,DefaultVertexFormat.POSITION_TEX_COLOR).withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).build();
    static final RenderType LAYER=RenderType.create("buildswarm_scan",RenderSetup.builder(PIPELINE).createRenderSetup());
    private static final int SHEET=0, CONTACT=128, LENS=255;
    private List<Cell> window;
    private ScanSurface surface,previous;
    private long changed;

    void draw(BlockGetter level,PoseStack pose,FrameGeometry buffers,Camera camera,Vec3 source,
              List<Cell> cells,int index,int count,boolean drone,long now,long appeared) {
        if(window!=cells) {
            window=cells;
            var next=ScanSurface.select(level,cells,index,count,source,camera.position(),drone);
            previous=next.equals(surface)?null:surface;
            surface=next;
            changed=now;
        }
        var origin=source.subtract(camera.position());
        var out=buffers.getBuffer(LAYER);
        int phase=(int)Math.round(ScanSurface.phase(now-appeared,index)*255);
        var mesh=new Mesh(out,pose.last().pose(),phase,drone?178:255);
        // Fade between real faces instead of sliding a bright stripe through gaps.
        double mix=previous==null?1:Math.clamp((now-changed)/95.0,0,1);
        if(mix<1) mesh.project(previous,origin,camera.position(),1-mix);
        else previous=null;
        mesh.project(surface,origin,camera.position(),mix);
        double radius=drone?0.17:0.105;
        mesh.quad(origin,new Vec3(camera.leftVector()).scale(radius),new Vec3(camera.upVector()).scale(radius),LENS,255);
    }

    // UV describes the triangle or face. Color carries phase, beam weight, part and opacity.
    private record Mesh(VertexConsumer out,Matrix4f matrix,int phase,int weight) {
        void project(ScanSurface strip,Vec3 origin,Vec3 camera,double blend) {
            int alpha=(int)Math.round(255*blend);
            var hit=strip.line(phase/255.0).subtract(camera);
            var width=strip.across();
            vertex(origin,0,0,SHEET,alpha);
            vertex(hit.subtract(width),-1,1,SHEET,alpha);
            vertex(hit.add(width),1,1,SHEET,alpha);
            quad(strip.center().subtract(camera),width,strip.along(),CONTACT,alpha);
        }

        void quad(Vec3 center,Vec3 x,Vec3 y,int part,int alpha) {
            var a=center.subtract(x).subtract(y);
            var b=center.add(x).subtract(y);
            var c=center.add(x).add(y);
            var d=center.subtract(x).add(y);
            vertex(a,-1,-1,part,alpha); vertex(b,1,-1,part,alpha); vertex(c,1,1,part,alpha);
            vertex(a,-1,-1,part,alpha); vertex(c,1,1,part,alpha); vertex(d,-1,1,part,alpha);
        }

        void vertex(Vec3 v,float u,float w,int part,int alpha) {
            out.addVertex(matrix,(float)v.x,(float)v.y,(float)v.z).setUv(u,w).setColor(phase,weight,part,alpha);
        }
    }
}
