package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.pureneko.buildswarm.data.Cell;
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
    private final boolean inWorld;
    private Map<BlockPos,BlockState> states;

    PreviewBlocks(List<Cell> cells,boolean inWorld) {
        this.cells=cells;
        this.inWorld=inWorld;
    }

    void draw(Cell cell,PoseStack poses,MultiBufferSource buffers) {
        var state=cell.state();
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

    @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos,Blocks.AIR.defaultBlockState()); }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public int getHeight() { return mc.level.getHeight(); }
    @Override public int getMinBuildHeight() { return mc.level.getMinBuildHeight(); }
    @Override public float getShade(Direction face,boolean shade) { return mc.level.getShade(face,shade); }
    @Override public int getBrightness(LightLayer layer,BlockPos pos) { return 15; }
    @Override public LevelLightEngine getLightEngine() { return mc.level.getLightEngine(); }
    @Override public int getBlockTint(BlockPos pos,ColorResolver resolver) {
        return mc.level.getBlockTint(inWorld?pos:mc.player.blockPosition(),resolver);
    }
}
