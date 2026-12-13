package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.client.RaySwitch;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void buildswarm$poseTool(LivingEntity entity,float swing,float amount,float age,float yaw,float pitch,CallbackInfo ci) {
        if(entity instanceof Player player) {
            var model=(HumanoidModel<?>)(Object)this;
            RaySwitch.poseArm(player,player.getMainArm()==HumanoidArm.RIGHT?model.rightArm:model.leftArm);
        }
    }
}
