package com.pureneko.buildswarm.client;

import blusunrize.immersiveengineering.api.IEProperties;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.data.Assembly;
import com.pureneko.buildswarm.data.Cell;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Loaded only for IE machines. No world block entities are needed to render their static parts. */
final class IEDummyPreview {
    private static final Map<BlockPos,ModelData> OFFSETS=new HashMap<>();

    static void draw(Minecraft mc,Cell cell,Assembly machine,boolean thumbnail,PoseStack poses,MultiBufferSource buffers) {
        var state=cell.state();
        if(machine==null) {
            // Reduced icons, drone hints and raw components of larger IE templates lack a separate record.
            var base=IEDummyAdapter.atBase(cell.pos(),state);
            if(base!=null) item(mc,cell,base.facing(),thumbnail,poses,buffers);
            return;
        }
        boolean base=machine.origin().equals(cell.pos());
        // The wheel and turret have invisible block models. The drill and fan normally move
        // in a block entity renderer. IE supplies complete, stationary OBJ models for their items.
        var offset=switch(machine.type().getPath()) {
            case "watermill","turret_chem","turret_gun","sample_drill","blastfurnace_preheater","fluid_pump" -> null;
            case "workbench","circuit_table" -> base?BlockPos.ZERO:BlockPos.ZERO.east();
            case "tesla_coil" -> base?BlockPos.ZERO:BlockPos.ZERO.north();
            case "current_transformer" -> base?BlockPos.ZERO.below():BlockPos.ZERO;
            default -> cell.pos().subtract(machine.origin());
        };
        if(offset==null) {
            if(base) item(mc,cell,machine.facing(),false,poses,buffers);
            return;
        }
        // IE's split model uses local coordinates before blockstate rotation.
        var data=OFFSETS.computeIfAbsent(offset,p->ModelData.builder().with(IEProperties.Model.SUBMODEL_OFFSET,p).build());
        mc.getBlockRenderer().renderSingleBlock(state,poses,buffers,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,data,null);
    }

    private static void item(Minecraft mc,Cell cell,Direction facing,boolean compact,PoseStack poses,MultiBufferSource buffers) {
        var renderer=mc.getItemRenderer();
        var stack=new ItemStack(cell.state().getBlock());
        var model=renderer.getModel(stack,mc.level,null,0);
        poses.pushPose();
        poses.translate(0.5,0.5,0.5);
        if(compact) model=model.applyTransform(net.minecraft.world.item.ItemDisplayContext.GUI,poses,false);
        else if(facing.getAxis().isHorizontal()) poses.mulPose(Axis.YP.rotationDegrees(180-facing.toYRot()));
        else poses.mulPose(Axis.XP.rotationDegrees(facing==Direction.UP?90:-90));
        poses.translate(-0.5,-0.5,-0.5);
        renderer.renderModelLists(model,stack,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,poses,
            buffers.getBuffer(Sheets.translucentCullBlockSheet()));
        poses.popPose();
    }
}
