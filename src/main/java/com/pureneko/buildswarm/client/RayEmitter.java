package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

/** Project the center of the emitter panel into the same space as the construction targets. */
final class RayEmitter {
    private static final Map<UUID,Vector3f> view=new HashMap<>();
    private static Vector3f hand;

    static void clear() { view.clear(); hand=null; }

    static void capture(Player player,ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose) {
        var mc=Minecraft.getInstance();
        var model=mc.getItemRenderer().getItemModelShaper().getItemModel(stack);
        pose.pushPose();
        model.applyTransform(context,pose,left);
        // Center of the front face (-8, 14.5, 8), relative to the model center (8, 8, 8).
        var point=pose.last().pose().transformPosition(-1,6.5f/16,0,new Vector3f());
        pose.popPose();
        if(context.firstPerson()) {
            // The hand renders after the world with its own FOV. Keep its screen position
            // for the next world pass, so turning the camera cannot drag the beam behind it.
            RenderSystem.getModelViewMatrix().transformPosition(point);
            if(point.z<-0.05f) hand=RenderSystem.getProjectionMatrix().transformProject(point);
        } else {
            // Entity poses in 1.20.1 already contain the camera rotation.
            view.put(player.getUUID(),point);
        }
    }

    static Vec3 position(Player player,RenderLevelStageEvent event) {
        var camera=event.getCamera();
        int side=player.getMainArm()==HumanoidArm.RIGHT?1:-1;
        if(camera.getEntity()==player&&!camera.isDetached()) {
            // The first scan frame can precede the first hand render.
            var p=hand==null?new Vector3f(0.46f*side,-0.296f,-1.127f):new Vector3f(hand);
            if(hand!=null) RenderTransforms.unprojectHand(p,event.getProjectionMatrix());
            return RenderTransforms.worldPoint(p,camera.getPosition(),RenderSystem.getInverseViewRotationMatrix());
        }
        var captured=view.get(player.getUUID());
        if(captured!=null) return RenderTransforms.worldPoint(captured,camera.getPosition(),RenderSystem.getInverseViewRotationMatrix());
        // A culled player may still be projecting onto a visible target.
        float partial=event.getPartialTick();
        var forward=player.getViewVector(partial);
        var right=forward.cross(new Vec3(0,1,0)).normalize();
        return player.getEyePosition(partial).add(forward.scale(0.7)).add(right.scale(0.3*side)).add(0,-0.22,0);
    }
}
