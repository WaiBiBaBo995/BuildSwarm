package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.dispatch.*;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/** Retain the original baked faces. Complex, tinted and dynamic models use the normal dispatcher. */
final class CubePreview {
    private static final Direction[] SIDES={Direction.WEST,Direction.EAST,Direction.DOWN,Direction.UP,Direction.NORTH,Direction.SOUTH};
    private final IdentityHashMap<BlockState,Cube> cache=new IdentityHashMap<>();
    private final QuadInstance attributes=new QuadInstance();
    private record Cube(BlockStateModel model,BakedQuad[] quads) {}

    boolean draw(BlockState state,PoseStack pose,MultiBufferSource buffers,int faces) {
        if(state.getRenderShape()!=RenderShape.MODEL) return false;
        var model=Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
        var cube=cache.get(state);
        if(cube==null || cube.model()!=model) {
            cube=new Cube(model,quads(model));
            cache.put(state,cube);
        }
        if(cube.quads()==null) return false;
        var sink=buffers.getBuffer(RenderTypes.translucentMovingBlock());
        var lighting=CardinalLighting.DEFAULT;
        for(int bits=faces;bits!=0;bits&=bits-1) {
            var quad=cube.quads()[Integer.numberOfTrailingZeros(bits)];
            attributes.setColor(ARGB.gray(quad.materialInfo().shade()?lighting.byFace(quad.direction()):lighting.up()));
            sink.putBakedQuad(pose.last(),quad,attributes);
        }
        return true;
    }

    private static BakedQuad[] quads(BlockStateModel model) {
        if(!(model instanceof SingleVariant) || model.getClass()!=SingleVariant.class) return null;
        var parts=new ArrayList<BlockStateModelPart>();
        model.collectParts(RandomSource.create(42),parts);
        if(parts.size()!=1 || !(parts.get(0) instanceof SimpleModelWrapper part) || !part.getQuads(null).isEmpty()) return null;
        var quads=new BakedQuad[6];
        for(int i=0;i<SIDES.length;i++) {
            var list=part.getQuads(SIDES[i]);
            if(list.size()!=1) return null;
            var quad=list.get(0);
            if(quad.materialInfo().tintIndex()>=0 || quad.direction()!=SIDES[i] || quad.materialInfo().layer()!=ChunkSectionLayer.SOLID)
                return null;
            for(int k=0;k<4;k++) if(quad.position(k).get(i/2)!=(i&1)) return null;
            quads[i]=quad;
        }
        return quads;
    }
}
