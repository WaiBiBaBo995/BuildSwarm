package com.pureneko.buildswarm.client;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.Projection;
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
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Project the center of the emitter panel into the same space as the construction targets. */
final class RayEmitter {
    private static final Map<UUID,Vec3> world=new HashMap<>();
    private static Vector3f hand;

    static void clear() { world.clear(); hand=null; }

    static void capture(Player player,ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose) {
        var mc=Minecraft.getInstance();
        // Resolve the actual display transform, including any resource-pack overrides.
        var state=new ItemStackRenderState();
        mc.getItemModelResolver().updateForLiving(state,stack,context,player);
        var point=new Vector3f();
        var nodes=new SubmitNodeStorage() {
            @Override public void submitItem(PoseStack transform,ItemDisplayContext display,int light,int overlay,
                    int outline,int[] tint,net.minecraft.client.resources.model.geometry.ItemQuads quads,ItemStackRenderState.FoilType foil) {
                transform.last().pose().transformPosition(-0.5f,14.5f/16,0.5f,point);
            }
        };
        state.submit(pose,nodes,15728880,0,0);
        if(point.lengthSquared()==0) return;
        if(context.firstPerson()) {
            // The hand renders after the world with its own FOV. Keep its screen position
            // for the next world pass, so turning the camera cannot drag the beam behind it.
            RenderSystem.getModelViewStack().transformPosition(point);
            if(point.z<-0.05f) {
                var projection=new Projection();
                projection.setupPerspective(0.05f,100,mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.hudFov,
                    mc.getWindow().getWidth(),mc.getWindow().getHeight());
                hand=projection.getMatrix(new Matrix4f()).transformProject(point);
            }
        } else {
            world.put(player.getUUID(),mc.gameRenderer.mainCamera().position().add(point.x,point.y,point.z));
        }
    }

    static Vec3 position(Player player,LevelRenderContext event) {
        var camera=Minecraft.getInstance().gameRenderer.mainCamera();
        int side=player.getMainArm()==HumanoidArm.RIGHT?1:-1;
        if(camera.entity()==player&&!camera.isDetached()) {
            // The first scan frame can precede the first hand render.
            var p=hand==null?new Vector3f(0.46f*side,-0.296f,-1.127f):new Vector3f(hand);
            if(hand!=null) new Matrix4f(event.levelState().cameraRenderState.projectionMatrix).invert().transformProject(p);
            p.rotate(camera.rotation());
            return camera.position().add(p.x,p.y,p.z);
        }
        var captured=world.get(player.getUUID());
        if(captured!=null) return captured;
        // A culled player may still be projecting onto a visible target.
        float partial=Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var forward=player.getViewVector(partial);
        var right=forward.cross(new Vec3(0,1,0)).normalize();
        return player.getEyePosition(partial).add(forward.scale(0.7)).add(right.scale(0.3*side)).add(0,-0.22,0);
    }
}
