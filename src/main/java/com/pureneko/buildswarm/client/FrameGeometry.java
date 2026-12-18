package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.ARGB;

/** Freeze the tessellated preview during extraction. Render callbacks never read a live level or a mutable camera. */
final class FrameGeometry {
    interface Sink { VertexConsumer getBuffer(RenderType type); }
    private final Map<RenderType,Mesh> meshes = new LinkedHashMap<>();

    VertexConsumer getBuffer(RenderType type) {
        return meshes.computeIfAbsent(type, ignored -> new Mesh());
    }

    void submit(SubmitNodeCollector nodes) {
        var identity = new PoseStack();
        meshes.forEach((type,mesh) -> {
            if(mesh.count>0) nodes.submitCustomGeometry(identity,type,mesh);
        });
    }

    static class Forwarding implements VertexConsumer {
        protected final VertexConsumer parent;
        Forwarding(VertexConsumer parent) { this.parent=parent; }
        public VertexConsumer addVertex(float x,float y,float z) { parent.addVertex(x,y,z); return this; }
        public VertexConsumer setColor(int r,int g,int b,int a) { parent.setColor(r,g,b,a); return this; }
        public VertexConsumer setColor(int c) { parent.setColor(c); return this; }
        public VertexConsumer setUv(float u,float v) { parent.setUv(u,v); return this; }
        public VertexConsumer setUv1(int u,int v) { parent.setUv1(u,v); return this; }
        public VertexConsumer setUv2(int u,int v) { parent.setUv2(u,v); return this; }
        public VertexConsumer setUv3(float u,float v) { parent.setUv3(u,v); return this; }
        public VertexConsumer setNormal(float x,float y,float z) { parent.setNormal(x,y,z); return this; }
        public VertexConsumer setLineWidth(float width) { parent.setLineWidth(width); return this; }
    }

    // Linked pages avoid copying the entire projection when a large blueprint grows.
    private static final class Mesh implements VertexConsumer, SubmitNodeCollector.CustomGeometryRenderer {
        private static final int STRIDE=15, PAGE=STRIDE*1024;
        private final java.util.List<int[]> pages=new java.util.ArrayList<>();
        private int count, offset;
        private int[] page;
        private static int bits(float v) { return Float.floatToRawIntBits(v); }
        private static float decode(int bits) { return Float.intBitsToFloat(bits); }
        public VertexConsumer addVertex(float x,float y,float z) {
            if(count==0 || offset+STRIDE==page.length) {
                page=new int[pages.isEmpty()?64*STRIDE:PAGE];
                pages.add(page);
                offset=0;
            } else offset+=STRIDE;
            count++;
            page[offset]=bits(x); page[offset+1]=bits(y); page[offset+2]=bits(z);
            return this;
        }
        public VertexConsumer setColor(int r,int g,int b,int a) { return setColor(ARGB.color(a,r,g,b)); }
        public VertexConsumer setColor(int c) { page[offset+3]|=1; page[offset+4]=c; return this; }
        public VertexConsumer setUv(float u,float v) { page[offset+3]|=2; page[offset+5]=bits(u);page[offset+6]=bits(v);return this; }
        public VertexConsumer setUv1(int u,int v) { page[offset+3]|=4; page[offset+7]=(u&65535)|(v<<16); return this; }
        public VertexConsumer setUv2(int u,int v) { page[offset+3]|=8; page[offset+8]=(u&65535)|(v<<16); return this; }
        public VertexConsumer setUv3(float u,float v) { page[offset+3]|=16; page[offset+9]=bits(u); page[offset+10]=bits(v); return this; }
        public VertexConsumer setNormal(float x,float y,float z) {
            page[offset+3]|=32; page[offset+11]=bits(x); page[offset+12]=bits(y); page[offset+13]=bits(z); return this;
        }
        public VertexConsumer setLineWidth(float width) { page[offset+3]|=64; page[offset+14]=bits(width); return this; }
        public void render(PoseStack.Pose ignored,VertexConsumer out) {
            for(var data:pages) {
                int size=data==page?offset+STRIDE:data.length;
                for(int i=0;i<size;i+=STRIDE) {
                    out.addVertex(decode(data[i]),decode(data[i+1]),decode(data[i+2]));
                    int mask=data[i+3];
                    if((mask&1)!=0) out.setColor(data[i+4]);
                    if((mask&2)!=0) out.setUv(decode(data[i+5]),decode(data[i+6]));
                    if((mask&4)!=0) out.setUv1(data[i+7]&65535,data[i+7]>>>16);
                    if((mask&8)!=0) out.setUv2(data[i+8]&65535,data[i+8]>>>16);
                    if((mask&16)!=0) out.setUv3(decode(data[i+9]),decode(data[i+10]));
                    if((mask&32)!=0) out.setNormal(decode(data[i+11]),decode(data[i+12]),decode(data[i+13]));
                    if((mask&64)!=0) out.setLineWidth(decode(data[i+14]));
                }
            }
        }
    }
}
