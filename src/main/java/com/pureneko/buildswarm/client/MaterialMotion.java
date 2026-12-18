package com.pureneko.buildswarm.client;

import lombok.var;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Each item keeps its own departure point after the builder moves away. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
class MaterialMotion {
    Vec3d from;
    Vec3d to;
    Vec3d bend;
    Vec3d axis;
    float yaw;

    static MaterialMotion launch(Vec3d chest,Vec3d target,long sequence) {
        var diff=target.subtract(chest);
        var forward=new Vec3d(diff.x,0,diff.z).normalize();
        if(forward.lengthSquared()<0.01) forward=new Vec3d(0,0,1);
        var side=new Vec3d(-forward.z,0,forward.x);
        double sign=(sequence&1)==0?1:-1;
        double angle=sequence*2.39996323;
        double distance=diff.length();
        var from=chest.add(side.scale(0.32*sign)).add(forward.scale(0.22)).add(0,0.07*Math.sin(angle),0);
        double height=MathHelper.clamp(0.28+distance*0.065,0.38,1.55)+0.12*Math.cos(angle);
        var bend=side.scale(sign*(0.21+0.13*Math.sin(angle))).add(0,height,0);
        var axis=new Vec3d(sign,0.28+0.35*Math.cos(angle),0.5+0.4*Math.sin(angle)).normalize();
        return new MaterialMotion(from,target,bend,axis,(float)Math.atan2(forward.x,forward.z));
    }

    Vec3d at(double t) {
        double s=t+t*(1-t)*0.24;
        return from.add(to.subtract(from).scale(s)).add(bend.scale(4*s*(1-s)));
    }

    static float rotation(double t) {
        return (float)(-(2 * Math.PI)*Math.pow(1-t,1.45));
    }

    static float scale(double t,double cameraDistance) {
        return (float)(0.46*Math.min(1,cameraDistance/1.7)*Math.min(1,0.35+t*6)*Math.min(1,(1-t)*4.5));
    }
}
