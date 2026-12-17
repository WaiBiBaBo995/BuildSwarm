package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.IdentityHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Retain the original baked faces. Complex, tinted and dynamic models use the normal dispatcher. */
final class CubePreview {
    private static final Direction[] SIDES={Direction.WEST,Direction.EAST,Direction.DOWN,Direction.UP,Direction.NORTH,Direction.SOUTH};
    private final IdentityHashMap<BlockState,Cube> cache=new IdentityHashMap<>();
    private record Cube(BakedModel model,RenderType layer,BakedQuad[] quads) {}

    boolean draw(BlockState state,PoseStack pose,MultiBufferSource buffers,int faces) {
        if(state.getRenderShape()!=RenderShape.MODEL) return false;
        var model=Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var cube=cache.get(state);
        // Resource packs can replace models and atlas sprites while the preview is open.
        if(cube==null || cube.model()!=model) {
            var quads=quads(model,state);
            cube=new Cube(model,quads==null?null:RenderTypeHelper.getEntityRenderType(RenderType.solid(),false),quads);
            cache.put(state,cube);
        }
        if(cube.quads()==null) return false;
        var sink=buffers.getBuffer(cube.layer());
        for(int bits=faces;bits!=0;bits&=bits-1) {
            var quad=cube.quads()[Integer.numberOfTrailingZeros(bits)];
            sink.putBulkData(pose.last(),quad,1,1,1,1,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
        }
        return true;
    }

    private static BakedQuad[] quads(BakedModel model,BlockState state) {
        if(!(model instanceof SimpleBakedModel) || model.getClass()!=SimpleBakedModel.class) return null;
        var random=RandomSource.create(42);
        var layers=model.getRenderTypes(state,random,ModelData.EMPTY).iterator();
        if(!layers.hasNext() || layers.next()!=RenderType.solid() || layers.hasNext()) return null;
        if(!model.getQuads(state,null,random,ModelData.EMPTY,RenderType.solid()).isEmpty()) return null;
        var quads=new BakedQuad[6];
        for(int i=0;i<SIDES.length;i++) {
            var list=model.getQuads(state,SIDES[i],random,ModelData.EMPTY,RenderType.solid());
            if(list.size()!=1) return null;
            var quad=list.get(0);
            if(quad.isTinted() || quad.getDirection()!=SIDES[i]) return null;
            int[] vertices=quad.getVertices();
            if(vertices.length!=32) return null;
            for(int k=0;k<4;k++) if(Float.intBitsToFloat(vertices[k*8+i/2])!=(i&1)) return null;
            quads[i]=quad;
        }
        return quads;
    }
}
