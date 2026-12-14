package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

final class RenderTransforms {
    private RenderTransforms() {}

    static PoseStack worldPose(Matrix3fc inverseView) {
        var pose = new PoseStack();
        var rotation = pose.last().normal().set(inverseView).transpose();
        pose.last().pose().set(rotation);
        return pose;
    }

    static Vec3 worldPoint(Vector3fc viewPoint, Vec3 camera, Matrix3fc inverseView) {
        var offset = inverseView.transform(viewPoint, new Vector3f());
        return camera.add(offset.x, offset.y, offset.z);
    }

    static void unprojectHand(Vector3f screenPoint, Matrix4fc projection) {
        new Matrix4f(projection).invert().transformProject(screenPoint);
    }

    static void previewScale(PoseStack pose, float scale) {
        // 1.20.1 GUI lights lack the Y reflection applied in 1.21.1. Mirror only
        // positions so the light and normals stay in the same coordinate system.
        // This also avoids PoseStack.scale's inverse cube root of a negative determinant.
        pose.last().pose().scale(scale, -scale, scale);
    }
}
