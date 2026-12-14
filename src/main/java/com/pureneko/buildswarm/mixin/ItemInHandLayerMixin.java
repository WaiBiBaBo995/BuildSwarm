package com.pureneko.buildswarm.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.pureneko.buildswarm.client.RaySwitch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerMixin {
    @Inject(method="submitArmWithItem",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void buildswarm$thirdPerson(ArmedEntityRenderState state,ItemStackRenderState item,ItemStack stack,
                                       HumanoidArm arm,PoseStack pose,SubmitNodeCollector collector,int light,CallbackInfo ci) {
        var level=Minecraft.getInstance().level;
        if(arm!=state.mainArm||!(state instanceof AvatarRenderState avatar)||level==null
            ||!(level.getEntity(avatar.id) instanceof Player player)||!ItemStack.isSameItemSameComponents(stack,player.getMainHandItem())) return;
        boolean left=arm==HumanoidArm.LEFT;
        RaySwitch.heldItem(player,player.getMainHandItem(),left?ItemDisplayContext.THIRD_PERSON_LEFT_HAND:
            ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,left,pose);
    }
}
