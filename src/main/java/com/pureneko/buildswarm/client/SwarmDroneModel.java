package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.BuildSwarm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.Vec3d;

/** Original swarm_drone.bbmodel geometry with independent rotor pivots, baked once per client. */
final class SwarmDroneModel extends ModelBase {
    private static final ResourceLocation TEXTURE=BuildSwarm.id("textures/item/swarm_drone.png");
    private static final float SCALE=.72F/30;
    private final ModelRenderer root,rotor_fl,rotor_fr,rotor_bl,rotor_br;

    SwarmDroneModel() {
        textureWidth=textureHeight=128;
        root=new ModelRenderer(this);
        root.setRotationPoint(0,24,0);

        ModelRenderer body=new ModelRenderer(this);
        root.addChild(body);
        body.setRotationPoint(0,-10,0);
        body.setTextureOffset(4, 4).addBox(-4.5F, -2, -5, 9, 4, 10);
        body.setTextureOffset(50, 4).addBox(-5, -4, -5, 10, 2, 10);
        body.setTextureOffset(4, 44).addBox(-3, -5, -3, 6, 1, 7);
        body.setTextureOffset(84, 26).addBox(-6.5F, -2, -3, 2, 3, 6);
        body.setTextureOffset(84, 26).addBox(4.5F, -2, -3, 2, 3, 6);
        body.setTextureOffset(4, 60).addBox(-7.5F, -1.5F, -2, 1, 2, 4);
        body.setTextureOffset(4, 60).addBox(6.5F, -1.5F, -2, 1, 2, 4);
        body.setTextureOffset(22, 60).addBox(-3.5F, -2, 5, 7, 3, 2);
        body.setTextureOffset(4, 97).addBox(-2.5F, -1, 7, 5, 1, 1);
        body.setTextureOffset(26, 86).addBox(-1.5F, -6, 2, 3, 1, 2);
        body.setTextureOffset(60, 86).addBox(-0.5F, -8, 2.5F, 1, 2, 1);
        body.setTextureOffset(98, 60).addBox(-4, 2, -3, 1, 4, 1);
        body.setTextureOffset(98, 60).addBox(3, 2, -3, 1, 4, 1);
        body.setTextureOffset(98, 60).addBox(-4, 2, 2, 1, 4, 1);
        body.setTextureOffset(98, 60).addBox(3, 2, 2, 1, 4, 1);
        body.setTextureOffset(98, 4).addBox(-4, 6, -4.5F, 1, 1, 9);
        body.setTextureOffset(98, 4).addBox(3, 6, -4.5F, 1, 1, 9);

        ModelRenderer scanner_head=new ModelRenderer(this);
        body.addChild(scanner_head);
        scanner_head.setRotationPoint(0,-1,-5);
        scanner_head.setTextureOffset(70, 44).addBox(-4.5F, -2, -2, 9, 4, 2);
        scanner_head.setTextureOffset(48, 60).addBox(-4, -2, -3, 8, 4, 1);
        scanner_head.setTextureOffset(4, 86).addBox(-3, -1, -4, 6, 2, 1);
        scanner_head.setTextureOffset(4, 74).addBox(-4.5F, -3, -3, 9, 1, 3);

        ModelRenderer beam_turret=new ModelRenderer(this);
        body.addChild(beam_turret);
        beam_turret.setRotationPoint(0,2,0);
        beam_turret.setTextureOffset(38, 44).addBox(-3, 0, -3, 6, 1, 6);
        beam_turret.setTextureOffset(100, 44).addBox(-2.5F, 1, -2.5F, 5, 1, 5);
        beam_turret.setTextureOffset(74, 60).addBox(-2, 2, -2, 4, 1, 4);
        beam_turret.setTextureOffset(36, 74).addBox(-1.5F, 2.5F, -1.5F, 3, 1, 3);
        beam_turret.setTextureOffset(44, 86).addBox(-1, 3, -1, 2, 1, 2);

        ModelRenderer arm_fl=new ModelRenderer(this);
        body.addChild(arm_fl);
        arm_fl.setTextureOffset(76, 74).addBox(-11, -0.5F, -11, 2, 2, 2);
        arm_fl.setTextureOffset(56, 74).addBox(-11.5F, -1.5F, -11.5F, 3, 1, 3);
        arm_fl.setTextureOffset(84, 86).addBox(-15, -2, -15, 10, 1, 1);
        arm_fl.setTextureOffset(84, 86).addBox(-15, -2, -6, 10, 1, 1);
        arm_fl.setTextureOffset(32, 26).addBox(-15, -2, -14, 1, 1, 8);
        arm_fl.setTextureOffset(58, 26).addBox(-6, -2, -14, 1, 1, 8);

        ModelRenderer arm_fl_strut_r1=new ModelRenderer(this);
        arm_fl.addChild(arm_fl_strut_r1);
        arm_fl_strut_r1.setRotationPoint(0,0,0);
        arm_fl_strut_r1.rotateAngleY=(float)Math.PI / 4;
        arm_fl_strut_r1.setTextureOffset(4, 26).addBox(-1, -1, -13, 2, 2, 8);

        rotor_fl=new ModelRenderer(this);
        arm_fl.addChild(rotor_fl);
        rotor_fl.setRotationPoint(-10,-2,-10);
        rotor_fl.setTextureOffset(72, 86).addBox(-0.5F, -1.5F, -0.5F, 1, 2, 1);
        rotor_fl.setTextureOffset(24, 97).addBox(-3.5F, -0.5F, -0.5F, 3, 1, 1);
        rotor_fl.setTextureOffset(92, 74).addBox(-0.5F, -0.5F, 0.5F, 1, 1, 3);
        rotor_fl.setTextureOffset(40, 97).addBox(0.5F, -0.5F, -0.5F, 3, 1, 1);
        rotor_fl.setTextureOffset(108, 74).addBox(-0.5F, -0.5F, -3.5F, 1, 1, 3);

        ModelRenderer arm_fr=new ModelRenderer(this);
        body.addChild(arm_fr);
        arm_fr.setTextureOffset(76, 74).addBox(9, -0.5F, -11, 2, 2, 2);
        arm_fr.setTextureOffset(56, 74).addBox(8.5F, -1.5F, -11.5F, 3, 1, 3);
        arm_fr.setTextureOffset(84, 86).addBox(5, -2, -15, 10, 1, 1);
        arm_fr.setTextureOffset(84, 86).addBox(5, -2, -6, 10, 1, 1);
        arm_fr.setTextureOffset(58, 26).addBox(5, -2, -14, 1, 1, 8);
        arm_fr.setTextureOffset(32, 26).addBox(14, -2, -14, 1, 1, 8);

        ModelRenderer arm_fr_strut_r1=new ModelRenderer(this);
        arm_fr.addChild(arm_fr_strut_r1);
        arm_fr_strut_r1.setRotationPoint(0,0,0);
        arm_fr_strut_r1.rotateAngleY=-(float)Math.PI / 4;
        arm_fr_strut_r1.setTextureOffset(4, 26).addBox(-1, -1, -13, 2, 2, 8);

        rotor_fr=new ModelRenderer(this);
        arm_fr.addChild(rotor_fr);
        rotor_fr.setRotationPoint(10,-2,-10);
        rotor_fr.setTextureOffset(72, 86).addBox(-0.5F, -1.5F, -0.5F, 1, 2, 1);
        rotor_fr.setTextureOffset(24, 97).addBox(-3.5F, -0.5F, -0.5F, 3, 1, 1);
        rotor_fr.setTextureOffset(92, 74).addBox(-0.5F, -0.5F, 0.5F, 1, 1, 3);
        rotor_fr.setTextureOffset(40, 97).addBox(0.5F, -0.5F, -0.5F, 3, 1, 1);
        rotor_fr.setTextureOffset(108, 74).addBox(-0.5F, -0.5F, -3.5F, 1, 1, 3);

        ModelRenderer arm_bl=new ModelRenderer(this);
        body.addChild(arm_bl);
        arm_bl.setTextureOffset(76, 74).addBox(-11, -0.5F, 9, 2, 2, 2);
        arm_bl.setTextureOffset(56, 74).addBox(-11.5F, -1.5F, 8.5F, 3, 1, 3);
        arm_bl.setTextureOffset(84, 86).addBox(-15, -2, 5, 10, 1, 1);
        arm_bl.setTextureOffset(84, 86).addBox(-15, -2, 14, 10, 1, 1);
        arm_bl.setTextureOffset(32, 26).addBox(-15, -2, 6, 1, 1, 8);
        arm_bl.setTextureOffset(58, 26).addBox(-6, -2, 6, 1, 1, 8);

        ModelRenderer arm_bl_strut_r1=new ModelRenderer(this);
        arm_bl.addChild(arm_bl_strut_r1);
        arm_bl_strut_r1.setRotationPoint(0,0,0);
        arm_bl_strut_r1.rotateAngleY=-(float)Math.PI / 4;
        arm_bl_strut_r1.setTextureOffset(4, 26).addBox(-1, -1, 5, 2, 2, 8);

        rotor_bl=new ModelRenderer(this);
        arm_bl.addChild(rotor_bl);
        rotor_bl.setRotationPoint(-10,-2,10);
        rotor_bl.setTextureOffset(72, 86).addBox(-0.5F, -1.5F, -0.5F, 1, 2, 1);
        rotor_bl.setTextureOffset(24, 97).addBox(-3.5F, -0.5F, -0.5F, 3, 1, 1);
        rotor_bl.setTextureOffset(92, 74).addBox(-0.5F, -0.5F, 0.5F, 1, 1, 3);
        rotor_bl.setTextureOffset(40, 97).addBox(0.5F, -0.5F, -0.5F, 3, 1, 1);
        rotor_bl.setTextureOffset(108, 74).addBox(-0.5F, -0.5F, -3.5F, 1, 1, 3);

        ModelRenderer arm_br=new ModelRenderer(this);
        body.addChild(arm_br);
        arm_br.setTextureOffset(76, 74).addBox(9, -0.5F, 9, 2, 2, 2);
        arm_br.setTextureOffset(56, 74).addBox(8.5F, -1.5F, 8.5F, 3, 1, 3);
        arm_br.setTextureOffset(84, 86).addBox(5, -2, 5, 10, 1, 1);
        arm_br.setTextureOffset(84, 86).addBox(5, -2, 14, 10, 1, 1);
        arm_br.setTextureOffset(58, 26).addBox(5, -2, 6, 1, 1, 8);
        arm_br.setTextureOffset(32, 26).addBox(14, -2, 6, 1, 1, 8);

        ModelRenderer arm_br_strut_r1=new ModelRenderer(this);
        arm_br.addChild(arm_br_strut_r1);
        arm_br_strut_r1.setRotationPoint(0,0,0);
        arm_br_strut_r1.rotateAngleY=(float)Math.PI / 4;
        arm_br_strut_r1.setTextureOffset(4, 26).addBox(-1, -1, 5, 2, 2, 8);

        rotor_br=new ModelRenderer(this);
        arm_br.addChild(rotor_br);
        rotor_br.setRotationPoint(10,-2,10);
        rotor_br.setTextureOffset(72, 86).addBox(-0.5F, -1.5F, -0.5F, 1, 2, 1);
        rotor_br.setTextureOffset(24, 97).addBox(-3.5F, -0.5F, -0.5F, 3, 1, 1);
        rotor_br.setTextureOffset(92, 74).addBox(-0.5F, -0.5F, 0.5F, 1, 1, 3);
        rotor_br.setTextureOffset(40, 97).addBox(0.5F, -0.5F, -0.5F, 3, 1, 1);
        rotor_br.setTextureOffset(108, 74).addBox(-0.5F, -0.5F, -3.5F, 1, 1, 3);

    }

    private static float scale(Vec3d center,Vec3d camera) {
        return SCALE*(float)Math.min(1,center.distanceTo(camera)/2.15);
    }

    static Vec3d lens(DroneMotion drone,long now,Vec3d camera) {
        Vec3d center=drone.center(now,false);
        double y=-6*scale(center,camera);
        Vec3d offset=new Vec3d(-y*Math.sin(drone.roll),y*Math.cos(drone.roll),0);
        return center.add(offset.rotatePitch((float)-drone.pitch).rotateYaw((float)drone.yaw));
    }

    void render(Vec3d center,Vec3d camera,DroneMotion drone,long now,int index) {
        double turns=now*.00165+index*.137;
        float angle=(float)((turns%1)*2*Math.PI);
        rotor_fl.rotateAngleY=rotor_br.rotateAngleY=-angle;
        rotor_fr.rotateAngleY=rotor_bl.rotateAngleY=angle;
        float scale=scale(center,camera);
        Minecraft.getMinecraft().getTextureManager().bindTexture(TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate(center.x,center.y,center.z);
        GlStateManager.rotate((float)Math.toDegrees(drone.yaw),0,1,0);
        GlStateManager.rotate((float)Math.toDegrees(drone.pitch),1,0,0);
        GlStateManager.rotate((float)Math.toDegrees(drone.roll),0,0,1);
        GlStateManager.scale(scale,-scale,-scale);
        GlStateManager.translate(0,-14,0);
        root.render(1);
        GlStateManager.popMatrix();
    }
}
