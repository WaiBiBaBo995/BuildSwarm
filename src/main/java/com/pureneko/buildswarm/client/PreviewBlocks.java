package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Assembly;
import com.mojang.math.Axis;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;

/** Give the fluid tessellator the template's actual neighbors instead of the terrain behind it. */
final class PreviewBlocks implements BlockAndTintGetter {
    private final Minecraft mc=Minecraft.getInstance();
    private final List<Cell> cells;
    private final boolean inWorld,thumbnail;
    private final Map<BlockPos,Assembly> wheels;
    private final Map<BlockPos,Assembly> machines;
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

    PreviewBlocks(List<Cell> cells,boolean inWorld) { this(cells,inWorld,List.of()); }

    PreviewBlocks(List<Cell> cells,boolean inWorld,List<Assembly> assemblies) {
        wheels=assemblies.isEmpty()?Map.of():new HashMap<>();
        machines=assemblies.isEmpty()?Map.of():new HashMap<>();
        for(var assembly:assemblies) {
            if(assembly.type().equals(Assembly.WHEEL)) wheels.put(assembly.origin(),assembly);
            else if(IEDummyAdapter.isDummy(assembly.type()))
                for(var part:IEDummyAdapter.preview(assembly)) machines.put(part.pos(),assembly);
        }
        this.cells=cells;
        this.inWorld=inWorld;
        thumbnail=!inWorld&&assemblies.isEmpty();
    }

    void draw(Cell cell,PoseStack poses,MultiBufferSource buffers) {
        if(!wheels.isEmpty()) {
            var wheel=wheels.get(cell.pos());
            if(wheel!=null) { drawWheel(wheel,poses,buffers); return; }
            if(Assembly.WHEEL_PART.equals(BuiltInRegistries.BLOCK.getKey(cell.state().getBlock()))) return;
        }
        var state=cell.state();
        if(state.hasBlockEntity()&&IEDummyAdapter.isDummy(BuiltInRegistries.BLOCK.getKey(state.getBlock()))) {
            IEDummyPreview.draw(mc,cell,machines.get(cell.pos()),thumbnail,poses,buffers);
            return;
        }
        var renderer=mc.getBlockRenderer();
        renderer.renderSingleBlock(state,poses,buffers,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
        if(state.getFluidState().isEmpty()) return;
        if(states==null) {
            states=new HashMap<>(cells.size());
            for(var c:cells) states.put(c.pos(),c.state());
        }
        var pose=poses.last();
        var pos=cell.pos();
        var sink=new VertexConsumerWrapper(buffers.getBuffer(Sheets.translucentCullBlockSheet())) {
            @Override public VertexConsumer vertex(double x,double y,double z) {
                // LiquidBlockRenderer emits coordinates relative to the chunk section, not the block.
                parent.vertex(pose.pose(),(float)x-(pos.getX()&15),(float)y-(pos.getY()&15),(float)z-(pos.getZ()&15));
                return this;
            }
            @Override public VertexConsumer uv(float u, float v) {
                parent.uv(u,v).overlayCoords(OverlayTexture.NO_OVERLAY);
                return this;
            }
            @Override public VertexConsumer normal(float x,float y,float z) {
                parent.normal(pose.normal(),x,y,z);
                return this;
            }
        };
        renderer.renderLiquid(pos,this,sink,state,state.getFluidState());
    }

    // Static wheel preview. The live kinetic model requires a world and a running axle.
    private void drawWheel(Assembly wheel,PoseStack poses,MultiBufferSource buffers) {
        var wood=wheel.finish().flatMap(BuiltInRegistries.BLOCK::getOptional).orElse(Blocks.SPRUCE_PLANKS).defaultBlockState();
        var hub=Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        poses.pushPose();
        poses.translate(0.5,0.5,0.5);
        switch(wheel.facing().getAxis()) {
            case X -> poses.mulPose(Axis.YP.rotationDegrees(90));
            case Y -> poses.mulPose(Axis.XP.rotationDegrees(-90));
            default -> {}
        }
        timber(poses,buffers,hub,0,0,0.52f,0.52f,1);
        for(int i=0;i<12;i++) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(30*i));
            if((i&1)==0) timber(poses,buffers,hub,0.64,0,0.15f,0.92f,0.47f);
            timber(poses,buffers,wood,1.07,0.29,0.59f,0.15f,0.12f);
            timber(poses,buffers,wood,1.07,-0.29,0.59f,0.15f,0.12f);
            poses.mulPose(Axis.ZP.rotationDegrees(15));
            timber(poses,buffers,wood,1.27,0,0.13f,0.38f,0.85f);
            poses.popPose();
        }
        poses.popPose();
    }

    private void timber(PoseStack poses,MultiBufferSource buffers,BlockState state,double y,double z,float w,float h,float depth) {
        poses.pushPose();
        poses.translate(-w/2,y-h/2,z-depth/2);
        poses.scale(w,h,depth);
        mc.getBlockRenderer().renderSingleBlock(state,poses,buffers,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
        poses.popPose();
    }

    @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos,Blocks.AIR.defaultBlockState()); }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public int getHeight() { return mc.level.getHeight(); }
    @Override public int getMinBuildHeight() { return mc.level.getMinBuildHeight(); }
    @Override public float getShade(Direction face,boolean shade) { return mc.level.getShade(face,shade); }
    @Override public int getBrightness(LightLayer layer,BlockPos pos) { return 15; }
    @Override public LevelLightEngine getLightEngine() { return mc.level.getLightEngine(); }
    @Override public int getBlockTint(BlockPos pos,ColorResolver resolver) {
        return mc.level.getBlockTint(inWorld?pos.offset(origin):mc.player.blockPosition(),resolver);
    }
}
