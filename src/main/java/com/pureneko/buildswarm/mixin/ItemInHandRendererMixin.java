package com.pureneko.buildswarm.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.pureneko.buildswarm.client.RaySwitch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.state.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class ItemInHandRendererMixin {
    @Inject(method="submitArmWithItem",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",shift=At.Shift.AFTER))
    private void buildswarm$transform(PlayerRenderState state,FirstPersonHandsAndItemsRenderState hands,
            float partial,float pitch,InteractionHand hand,float swing,ItemStack stack,float equip,
            PoseStack pose,SubmitNodeCollector nodes,int light,CallbackInfo ci) {
        var player=Minecraft.getInstance().player;
        if(player!=null && hand==InteractionHand.MAIN_HAND && ItemStack.isSameItemSameComponents(stack,player.getMainHandItem()))
            RaySwitch.applyHandTransform(pose,player,player.getMainArm(),player.getMainHandItem(),partial,equip,swing);
    }
    @Inject(method="submitArmWithItem",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void buildswarm$heldItem(PlayerRenderState state,FirstPersonHandsAndItemsRenderState hands,
            float partial,float pitch,InteractionHand hand,float swing,ItemStack stack,float equip,
            PoseStack pose,SubmitNodeCollector nodes,int light,CallbackInfo ci) {
        var player=Minecraft.getInstance().player;
        if(player==null||hand!=InteractionHand.MAIN_HAND||!ItemStack.isSameItemSameComponents(stack,player.getMainHandItem())) return;
        boolean left=player.getMainArm()==HumanoidArm.LEFT;
        RaySwitch.heldItem(player,player.getMainHandItem(),left?ItemDisplayContext.FIRST_PERSON_LEFT_HAND:ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,left,pose);
    }
}
