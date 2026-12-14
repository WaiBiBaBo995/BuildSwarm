package com.pureneko.buildswarm.client;

import net.minecraft.world.phys.Vec3;

/** Each item keeps its own departure point after the builder moves away. */
record MaterialMotion(Vec3 from,Vec3 to,Vec3 bend,Vec3 axis,float yaw) {
    static MaterialMotion launch(Vec3 chest,Vec3 target,long sequence) {
        var diff=target.subtract(chest);
        var forward=new Vec3(diff.x,0,diff.z).normalize();
        if(forward.lengthSqr()<0.01) forward=new Vec3(0,0,1);
        var side=new Vec3(-forward.z,0,forward.x);
        double sign=(sequence&1)==0?1:-1;
        double angle=sequence*2.39996323;
        double distance=diff.length();
        var from=chest.add(side.scale(0.32*sign)).add(forward.scale(0.22)).add(0,0.07*Math.sin(angle),0);
        double height=net.minecraft.util.Mth.clamp(0.28+distance*0.065,0.38,1.55)+0.12*Math.cos(angle);
        var bend=side.scale(sign*(0.21+0.13*Math.sin(angle))).add(0,height,0);
        var axis=new Vec3(sign,0.28+0.35*Math.cos(angle),0.5+0.4*Math.sin(angle)).normalize();
        return new MaterialMotion(from,target,bend,axis,(float)Math.atan2(forward.x,forward.z));
    }

    Vec3 at(double t) {
        double s=t+t*(1-t)*0.24;
        return from.lerp(to,s).add(bend.scale(4*s*(1-s)));
    }

    static float rotation(double t) {
        return (float)(-(2 * Math.PI)*Math.pow(1-t,1.45));
    }

    static float scale(double t,double cameraDistance) {
        return (float)(0.46*Math.min(1,cameraDistance/1.7)*Math.min(1,0.35+t*6)*Math.min(1,(1-t)*4.5));
    }
}
