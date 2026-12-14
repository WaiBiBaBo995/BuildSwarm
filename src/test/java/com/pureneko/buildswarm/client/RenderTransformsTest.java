package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RenderTransformsTest {
    @Test void worldOverlayAndThirdPersonEmitterUseOppositeRotations() {
        var view = new Matrix3f().rotationXYZ(0.4f, 1.75f, -0.1f);
        var inverse = new Matrix3f(view).invert();
        var camera = new Vec3(1234567.25, 58.0, -654321.5);
        var offset = new Vector3f(4, -2, 1);
        var captured = view.transform(new Vector3f(offset));
        var world = RenderTransforms.worldPoint(captured, camera, inverse);
        assertEquals(0, camera.add(4, -2, 1).distanceTo(world), 1e-5);
        var pose = RenderTransforms.worldPose(inverse).last();
        assertTrue(pose.pose().transformPosition(offset).equals(captured, 1e-5f));
        assertTrue(pose.normal().equals(view, 1e-5f));
        assertTrue(new Matrix3f(view).invert().equals(inverse, 1e-6f));
    }

    @Test void handAndBeamStayAlignedAcrossDifferentFieldsOfView() {
        var hand = new Matrix4f().perspective(1.1f, 1.77f, 0.05f, 512);
        var world = new Matrix4f().perspective(1.5f, 1.77f, 0.05f, 512);
        var screen = hand.transformProject(new Vector3f(-0.35f, -0.2f, -1.15f));
        var beam = new Vector3f(screen);
        RenderTransforms.unprojectHand(beam, world);
        assertTrue(world.transformProject(beam).equals(screen, 1e-5f));
    }

    @Test void previewKeepsNormalsAlignedWithUnreflectedGuiLightsAtEveryZoom() {
        for (float scale : new float[]{0.2f, 1, 14.5f, 125}) {
            var pose = new PoseStack();
            RenderTransforms.previewScale(pose, scale);
            var expected = new Vector3f(scale, -scale, scale);
            assertEquals(expected, pose.last().pose().transformPosition(new Vector3f(1)));
            assertEquals(new Vector3f(1), pose.last().normal().transform(new Vector3f(1)));
        }
    }
}
