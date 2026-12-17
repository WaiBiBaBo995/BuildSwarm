package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.*;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;

/** Give the fluid tessellator the template's actual neighbors instead of the terrain behind it. */
final class PreviewBlocks implements BlockAndTintGetter {
    private final Minecraft mc=Minecraft.getInstance();
    private final ModelBlockRenderer renderer=new ModelBlockRenderer(false,false,mc.getBlockColors());
    private final BlockModelRenderState blockModel=new BlockModelRenderState();
    private FluidStateModelSet fluidModels;
    private FluidRenderer fluidRenderer;
    private final List<Cell> cells;
    private final boolean inWorld;
    private Map<BlockPos,BlockState> states;
    private PreviewSurface surface;
    private final CubePreview cubes=new CubePreview();

    void draw(Cell cell,PoseStack poses,MultiBufferSource buffers,int faces) {
        if(faces>0 && cubes.draw(cell.state(),poses,buffers,faces)) return;
        draw(cell,poses,buffers);
    }
    private BlockPos origin=BlockPos.ZERO;

    PreviewSurface surface() {
        if(surface==null) surface=new PreviewSurface(cells);
        return surface;
    }
    void origin(BlockPos pos) { origin=pos; }

    PreviewBlocks(List<Cell> cells,boolean inWorld) {
        this.cells=cells;
        this.inWorld=inWorld;
    }

    void draw(Cell cell,PoseStack poses,MultiBufferSource buffers) {
        var state=cell.state();
        if(states==null) {
            states=HashMap.newHashMap(cells.size());
            for(var c:cells) states.put(c.pos(),c.state());
        }
        var pose=poses.last();
        if(state.getRenderShape()==RenderShape.MODEL) {
            var model=mc.getModelManager().getBlockStateModelSet().get(state);
            var vertices=buffers.getBuffer(RenderTypes.translucentMovingBlock());
            renderer.tesselateBlock((x,y,z,quad,attributes)->{
                attributes.setLightCoords(LightCoordsUtil.FULL_BRIGHT);
                if(x==0&&y==0&&z==0) vertices.putBakedQuad(pose,quad,attributes);
                else {
                    poses.pushPose();
                    poses.translate(x,y,z);
                    vertices.putBakedQuad(poses.last(),quad,attributes);
                    poses.popPose();
                }
            },0,0,0,this,cell.pos(),state,model,state.getSeed(cell.pos()));
        }
        // A chest or bed has a separate model. Keep its own atlas and the preview tint.
        if(state.hasBlockEntity()) {
            mc.getBlockModelResolver().update(blockModel,state,DisplayRenderer.BLOCK_DISPLAY_CONTEXT);
            if(!blockModel.isEmpty()) blockModel.submit(poses,new SpecialModels(buffers),LightCoordsUtil.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,0);
        }
        var fluid=state.getFluidState();
        if(fluid.isEmpty()) return;
        // ScenePreview can survive resource reloads. Old fluid sprites may point at unrelated atlas tiles.
        var currentModels=mc.getModelManager().getFluidStateModelSet();
        if(fluidModels!=currentModels) {
            fluidModels=currentModels;
            fluidRenderer=new FluidRenderer(fluidModels);
        }
        var fluidVertices=buffers.getBuffer(RenderTypes.translucentMovingBlock());
        var pos=cell.pos();
        var sink=new VertexConsumerWrapper(fluidVertices) {
            @Override public VertexConsumer addVertex(float x,float y,float z) {
                // FluidRenderer emits section-local positions. The pose already includes the block position.
                parent.addVertex(pose.pose(),x-(pos.getX()&15),y-(pos.getY()&15),z-(pos.getZ()&15));
                return this;
            }
            @Override public VertexConsumer setNormal(float x,float y,float z) {
                parent.setNormal(pose,x,y,z);
                return this;
            }
        };
        FluidRenderer.Output output=layer->sink;
        var custom=fluidModels.get(fluid).customRenderer();
        if(custom==null||!custom.renderFluid(fluidRenderer,fluid,this,pos,output,state)) {
            fluidRenderer.tesselate(this,pos,output,state,fluid);
        }
    }

    // Standard quads were tessellated above. Only consume additional models and model parts here.
    private static final class SpecialModels extends SubmitNodeStorage {
        private final MultiBufferSource buffers;
        SpecialModels(MultiBufferSource buffers) { this.buffers=buffers; }

        private VertexConsumer vertices(RenderType type,TextureAtlasSprite sprite) {
            return sprite==null ? buffers.getBuffer(type)
                : sprite.wrap(buffers.getBuffer(RenderTypes.entityTranslucent(sprite.atlasLocation())));
        }

        @Override public <S> void submitModel(Model<? super S> model,S state,PoseStack pose,RenderType type,
                int light,int overlay,int color,TextureAtlasSprite sprite,int outline,CrumblingOverlay cracks) {
            model.setupAnim(state);
            model.renderToBuffer(pose,vertices(type,sprite),light,overlay,color);
        }

        @Override public void submitModelPart(ModelPart part,PoseStack pose,RenderType type,int light,int overlay,
                TextureAtlasSprite sprite,boolean sheeted,boolean foil,int color,CrumblingOverlay cracks,int outline) {
            part.render(pose,vertices(type,sprite),light,overlay,color);
        }
    }

    @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos,Blocks.AIR.defaultBlockState()); }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public int getHeight() { return mc.level.getHeight(); }
    @Override public int getMinY() { return mc.level.getMinY(); }
    @Override public CardinalLighting cardinalLighting() { return CardinalLighting.DEFAULT; }
    @Override public int getBrightness(LightLayer layer,BlockPos pos) { return 15; }
    @Override public LevelLightEngine getLightEngine() { return mc.level.getLightEngine(); }
    @Override public int getBlockTint(BlockPos pos,ColorResolver resolver) {
        return mc.level.getBlockTint(inWorld?pos.offset(origin):mc.player.blockPosition(),resolver);
    }
}
