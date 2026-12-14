package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One baked model shared by all drones on the client render thread. */
final class SwarmDroneModel {
    private static final float WIDTH = 0.72f;
    private static final float SCALE = WIDTH * 16 / 30;
    private static final float CENTER_Y = (24 - 10) / 16f;
    private static final float LENS_Y = (4 - 10) * SCALE / 16;
    private static final double DIAGONAL = WIDTH * Math.sqrt(2);
    private static final double ROTOR_RPS = 1.65;

    private final ModelPart root = SwarmDroneLayer.createBodyLayer().bakeRoot().getChild("root");
    private final ModelPart frontLeft = rotor("fl");
    private final ModelPart frontRight = rotor("fr");
    private final ModelPart backLeft = rotor("bl");
    private final ModelPart backRight = rotor("br");

    private ModelPart rotor(String corner) {
        return root.getChild("body").getChild("arm_" + corner).getChild("rotor_" + corner);
    }

    static AABB bounds(Vec3 center) {
        return AABB.ofSize(center, DIAGONAL, WIDTH, DIAGONAL);
    }

    // Cap the apparent size as a flight passes the camera on departure or return.
    private static float proximity(Vec3 center,Vec3 camera) {
        return (float)Math.min(1,center.distanceTo(camera)/2.15);
    }

    static Vec3 lens(DroneMotion drone,long now,Vec3 camera) {
        var center=drone.center(now,false);
        var offset=new Vec3(0,LENS_Y,0).zRot((float)-drone.roll).xRot((float)-drone.pitch).yRot((float)drone.yaw);
        return center.add(offset.scale(proximity(center,camera)));
    }

    void render(PoseStack pose, VertexConsumer vertices, Vec3 center, Vec3 camera, DroneMotion drone, long now, int index) {
        double turns = now * (ROTOR_RPS / 1000) + index * 0.137;
        float angle = (float) ((turns % 1) * (2 * Math.PI));
        // Blockbench's Java export flips X, reversing the sign of rotations about Y.
        frontLeft.yRot = backRight.yRot = -angle;
        frontRight.yRot = backLeft.yRot = angle;

        pose.pushPose();
        pose.translate(center.x - camera.x, center.y - camera.y, center.z - camera.z);
        pose.mulPose(Axis.YP.rotation((float)drone.yaw));
        pose.mulPose(Axis.XP.rotation((float)drone.pitch));
        pose.mulPose(Axis.ZP.rotation((float)drone.roll));
        // ModelPart uses down-positive Y and a -Z nose. Flight yaw starts at +Z.
        float scale=SCALE*proximity(center,camera);
        pose.scale(scale, -scale, -scale);
        pose.translate(0, -CENTER_Y, 0);
        root.render(pose, vertices, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
