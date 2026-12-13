package com.pureneko.buildswarm.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

// Blockbench Java layer exported from swarm_drone.bbmodel. The rotor pivots drive flight.
final class SwarmDroneLayer {
    private SwarmDroneLayer() {}

    static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition parts = mesh.getRoot();

        PartDefinition root = parts.addOrReplaceChild("root", CubeListBuilder.create(), PartPose.offset(0, 24, 0));

        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
            .texOffs(4, 4).addBox(-4.5F, -2, -5, 9, 4, 10)
            .texOffs(50, 4).addBox(-5, -4, -5, 10, 2, 10)
            .texOffs(4, 44).addBox(-3, -5, -3, 6, 1, 7)
            .texOffs(84, 26).addBox(-6.5F, -2, -3, 2, 3, 6)
            .texOffs(84, 26).addBox(4.5F, -2, -3, 2, 3, 6)
            .texOffs(4, 60).addBox(-7.5F, -1.5F, -2, 1, 2, 4)
            .texOffs(4, 60).addBox(6.5F, -1.5F, -2, 1, 2, 4)
            .texOffs(22, 60).addBox(-3.5F, -2, 5, 7, 3, 2)
            .texOffs(4, 97).addBox(-2.5F, -1, 7, 5, 1, 1)
            .texOffs(26, 86).addBox(-1.5F, -6, 2, 3, 1, 2)
            .texOffs(60, 86).addBox(-0.5F, -8, 2.5F, 1, 2, 1)
            .texOffs(98, 60).addBox(-4, 2, -3, 1, 4, 1)
            .texOffs(98, 60).addBox(3, 2, -3, 1, 4, 1)
            .texOffs(98, 60).addBox(-4, 2, 2, 1, 4, 1)
            .texOffs(98, 60).addBox(3, 2, 2, 1, 4, 1)
            .texOffs(98, 4).addBox(-4, 6, -4.5F, 1, 1, 9)
            .texOffs(98, 4).addBox(3, 6, -4.5F, 1, 1, 9),
            PartPose.offset(0, -10, 0));

        body.addOrReplaceChild("scanner_head", CubeListBuilder.create()
            .texOffs(70, 44).addBox(-4.5F, -2, -2, 9, 4, 2)
            .texOffs(48, 60).addBox(-4, -2, -3, 8, 4, 1)
            .texOffs(4, 86).addBox(-3, -1, -4, 6, 2, 1)
            .texOffs(4, 74).addBox(-4.5F, -3, -3, 9, 1, 3),
            PartPose.offset(0, -1, -5));

        body.addOrReplaceChild("beam_turret", CubeListBuilder.create()
            .texOffs(38, 44).addBox(-3, 0, -3, 6, 1, 6)
            .texOffs(100, 44).addBox(-2.5F, 1, -2.5F, 5, 1, 5)
            .texOffs(74, 60).addBox(-2, 2, -2, 4, 1, 4)
            .texOffs(36, 74).addBox(-1.5F, 2.5F, -1.5F, 3, 1, 3)
            .texOffs(44, 86).addBox(-1, 3, -1, 2, 1, 2),
            PartPose.offset(0, 2, 0));

        PartDefinition arm_fl = body.addOrReplaceChild("arm_fl", CubeListBuilder.create()
            .texOffs(76, 74).addBox(-11, -0.5F, -11, 2, 2, 2)
            .texOffs(56, 74).addBox(-11.5F, -1.5F, -11.5F, 3, 1, 3)
            .texOffs(84, 86).addBox(-15, -2, -15, 10, 1, 1)
            .texOffs(84, 86).addBox(-15, -2, -6, 10, 1, 1)
            .texOffs(32, 26).addBox(-15, -2, -14, 1, 1, 8)
            .texOffs(58, 26).addBox(-6, -2, -14, 1, 1, 8),
            PartPose.ZERO);

        arm_fl.addOrReplaceChild("arm_fl_strut_r1", CubeListBuilder.create()
            .texOffs(4, 26).addBox(-1, -1, -13, 2, 2, 8),
            PartPose.offsetAndRotation(0, 0, 0, 0, Mth.PI / 4, 0));

        arm_fl.addOrReplaceChild("rotor_fl", CubeListBuilder.create()
            .texOffs(72, 86).addBox(-0.5F, -1.5F, -0.5F, 1, 2, 1)
            .texOffs(24, 97).addBox(-3.5F, -0.5F, -0.5F, 3, 1, 1)
            .texOffs(92, 74).addBox(-0.5F, -0.5F, 0.5F, 1, 1, 3)
            .texOffs(40, 97).addBox(0.5F, -0.5F, -0.5F, 3, 1, 1)
            .texOffs(108, 74).addBox(-0.5F, -0.5F, -3.5F, 1, 1, 3),
            PartPose.offset(-10, -2, -10));

        PartDefinition arm_fr = body.addOrReplaceChild("arm_fr", CubeListBuilder.create()
            .texOffs(76, 74).addBox(9, -0.5F, -11, 2, 2, 2)
            .texOffs(56, 74).addBox(8.5F, -1.5F, -11.5F, 3, 1, 3)
            .texOffs(84, 86).addBox(5, -2, -15, 10, 1, 1)
            .texOffs(84, 86).addBox(5, -2, -6, 10, 1, 1)
            .texOffs(58, 26).addBox(5, -2, -14, 1, 1, 8)
            .texOffs(32, 26).addBox(14, -2, -14, 1, 1, 8),
            PartPose.ZERO);

        arm_fr.addOrReplaceChild("arm_fr_strut_r1", CubeListBuilder.create()
            .texOffs(4, 26).addBox(-1, -1, -13, 2, 2, 8),
            PartPose.offsetAndRotation(0, 0, 0, 0, -Mth.PI / 4, 0));

        arm_fr.addOrReplaceChild("rotor_fr", CubeListBuilder.create()
            .texOffs(72, 86).addBox(-0.5F, -1.5F, -0.5F, 1, 2, 1)
            .texOffs(24, 97).addBox(-3.5F, -0.5F, -0.5F, 3, 1, 1)
            .texOffs(92, 74).addBox(-0.5F, -0.5F, 0.5F, 1, 1, 3)
            .texOffs(40, 97).addBox(0.5F, -0.5F, -0.5F, 3, 1, 1)
            .texOffs(108, 74).addBox(-0.5F, -0.5F, -3.5F, 1, 1, 3),
            PartPose.offset(10, -2, -10));

        PartDefinition arm_bl = body.addOrReplaceChild("arm_bl", CubeListBuilder.create()
            .texOffs(76, 74).addBox(-11, -0.5F, 9, 2, 2, 2)
            .texOffs(56, 74).addBox(-11.5F, -1.5F, 8.5F, 3, 1, 3)
            .texOffs(84, 86).addBox(-15, -2, 5, 10, 1, 1)
            .texOffs(84, 86).addBox(-15, -2, 14, 10, 1, 1)
            .texOffs(32, 26).addBox(-15, -2, 6, 1, 1, 8)
            .texOffs(58, 26).addBox(-6, -2, 6, 1, 1, 8),
            PartPose.ZERO);

        arm_bl.addOrReplaceChild("arm_bl_strut_r1", CubeListBuilder.create()
            .texOffs(4, 26).addBox(-1, -1, 5, 2, 2, 8),
            PartPose.offsetAndRotation(0, 0, 0, 0, -Mth.PI / 4, 0));

        arm_bl.addOrReplaceChild("rotor_bl", CubeListBuilder.create()
            .texOffs(72, 86).addBox(-0.5F, -1.5F, -0.5F, 1, 2, 1)
            .texOffs(24, 97).addBox(-3.5F, -0.5F, -0.5F, 3, 1, 1)
            .texOffs(92, 74).addBox(-0.5F, -0.5F, 0.5F, 1, 1, 3)
            .texOffs(40, 97).addBox(0.5F, -0.5F, -0.5F, 3, 1, 1)
            .texOffs(108, 74).addBox(-0.5F, -0.5F, -3.5F, 1, 1, 3),
            PartPose.offset(-10, -2, 10));

        PartDefinition arm_br = body.addOrReplaceChild("arm_br", CubeListBuilder.create()
            .texOffs(76, 74).addBox(9, -0.5F, 9, 2, 2, 2)
            .texOffs(56, 74).addBox(8.5F, -1.5F, 8.5F, 3, 1, 3)
            .texOffs(84, 86).addBox(5, -2, 5, 10, 1, 1)
            .texOffs(84, 86).addBox(5, -2, 14, 10, 1, 1)
            .texOffs(58, 26).addBox(5, -2, 6, 1, 1, 8)
            .texOffs(32, 26).addBox(14, -2, 6, 1, 1, 8),
            PartPose.ZERO);

        arm_br.addOrReplaceChild("arm_br_strut_r1", CubeListBuilder.create()
            .texOffs(4, 26).addBox(-1, -1, 5, 2, 2, 8),
            PartPose.offsetAndRotation(0, 0, 0, 0, Mth.PI / 4, 0));

        arm_br.addOrReplaceChild("rotor_br", CubeListBuilder.create()
            .texOffs(72, 86).addBox(-0.5F, -1.5F, -0.5F, 1, 2, 1)
            .texOffs(24, 97).addBox(-3.5F, -0.5F, -0.5F, 3, 1, 1)
            .texOffs(92, 74).addBox(-0.5F, -0.5F, 0.5F, 1, 1, 3)
            .texOffs(40, 97).addBox(0.5F, -0.5F, -0.5F, 3, 1, 1)
            .texOffs(108, 74).addBox(-0.5F, -0.5F, -3.5F, 1, 1, 3),
            PartPose.offset(10, -2, 10));

        return LayerDefinition.create(mesh, 128, 128);
    }
}
