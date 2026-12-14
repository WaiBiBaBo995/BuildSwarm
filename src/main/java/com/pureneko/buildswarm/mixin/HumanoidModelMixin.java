package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.client.RaySwitch;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",at=@At("TAIL"))
    private void buildswarm$poseTool(HumanoidRenderState state,CallbackInfo ci) {
        var level=Minecraft.getInstance().level;
        if(state instanceof AvatarRenderState avatar&&level!=null&&level.getEntity(avatar.id) instanceof Player player) {
            var model=(HumanoidModel<?>)(Object)this;
            RaySwitch.poseArm(player,player.getMainArm()==HumanoidArm.RIGHT?model.rightArm:model.leftArm);
        }
    }
}
