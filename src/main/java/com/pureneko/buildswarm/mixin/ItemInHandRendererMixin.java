package com.pureneko.buildswarm.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.pureneko.buildswarm.client.RaySwitch;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Inject(method="renderItem",at=@At("HEAD"))
    private void buildswarm$heldItem(LivingEntity entity,ItemStack stack,ItemDisplayContext context,
                                     PoseStack pose,SubmitNodeCollector buffers,int light,CallbackInfo ci) {
        if(entity instanceof Player player) RaySwitch.heldItem(player,stack,context,context.leftHand(),pose);
    }
}
