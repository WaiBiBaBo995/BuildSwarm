package com.pureneko.buildswarm.client;

import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;

/** One visual drone. Route probes run at a change of work site, not per rendered frame. */
final class DroneMotion {
    static final int FLIGHT_MS=1200;
    private static final Vec3 UP=new Vec3(0,1,0);
    private final int index,delay,spread;
    private final Vec3 outward;
    private final double radius,height;
    private Vec3 target,station,velocity=Vec3.ZERO;
    private Route route;
    private long lastFrame,moveStart;
    private double moveTime;
    private boolean returning,atWork;
    Vec3 position;
    double yaw,pitch,roll;

    DroneMotion(int index,int count,boolean alongZ) {
        this.index=index;
        int ring=index/8, ringSize=Math.min(8,count-8*ring);
        // Order slots along the same axis as the scan groups. Adjacent groups alternate sides.
        int step=index%8;
        int slot=ringSize/2+((ringSize+step)%2==0?1:-1)*((step+1)/2);
        double angle=ringSize==1?0:(2 * Math.PI)*(slot+0.25)/ringSize;
        outward=alongZ?new Vec3(Math.sin(angle),0,Math.cos(angle)):new Vec3(Math.cos(angle),0,Math.sin(angle));
        radius=1.65+ring*1.05;
        height=1.55+ring*0.45+(index%2)*0.18;
        spread=Math.min(360,(count-1)*90);
        delay=count<2?0:spread*index/(count-1);
    }

    /** Smooth position and velocity at both ends, with optional inherited momentum on a retarget. */
    record Route(Vec3 from,Vec3 to,Vec3 bend,Vec3 tangent) {
        Vec3 at(double phase) {
            double u=net.minecraft.util.Mth.clamp(phase,0,1);
            double s=u*u*(3-2*u);
            return from.lerp(to,s).add(bend.scale(4*s*(1-s))).add(tangent.scale(u*(1-u)*(1-u)));
        }
        boolean clear(Predicate<Vec3> open) {
            int samples=net.minecraft.util.Mth.clamp((int)Math.ceil((from.distanceTo(to)+2*bend.length())/0.55),3,64);
            for(int i=1;i<samples;i++) if(!open.test(at(i/(double)samples))) return false;
            return true;
        }
    }

    static Route plan(Vec3 from,Vec3 to,Vec3 bend,Vec3 tangent,Predicate<Vec3> open) {
        var direct=new Route(from,to,bend,tangent);
        if(direct.clear(open)) return direct;
        var side=to.subtract(from).cross(UP).normalize();
        if(side.lengthSqr()<0.01) side=new Vec3(1,0,0);
        for(double amount:new double[]{1.5,3.5,6.0}) {
            for(var offset:new Vec3[]{UP.scale(amount),side.scale(amount),side.scale(-amount)}) {
                var detour=new Route(from,to,bend.add(offset),tangent);
                if(detour.clear(open)) return detour;
            }
        }
        return direct; // Sealed rooms must never block construction.
    }

    private Vec3 station(Vec3 focus,Predicate<Vec3> open) {
        var preferred=focus.add(outward.scale(radius)).add(0,height,0);
        if(open.test(preferred)) return preferred;
        var side=outward.cross(UP);
        for(int i=1;i<=3;i++) {
            for(var step:new Vec3[]{UP,side,side.reverse(),outward.reverse()}) {
                var candidate=preferred.add(step.scale(i));
                if(open.test(candidate)) return candidate;
            }
        }
        return preferred;
    }

    boolean update(Vec3 home,Vec3 focus,boolean scanning,long now,long appeared,long returned,Predicate<Vec3> open) {
        double dt=net.minecraft.util.Mth.clamp(now-lastFrame,0,100)/1000.0;
        var previous=position;
        lastFrame=now;
        boolean changed=focus!=null&&!focus.equals(target);
        if(changed) {
            target=focus;
            station=station(target,open);
        }
        if(station==null) return false;
        if(returned>0) {
            double phase=(now-returned-(spread-delay))/(double)(FLIGHT_MS-spread);
            if(phase>=1||previous==null) return false;
            if(phase>=0) {
                if(!returning) {
                    returning=true;
                    route=plan(previous,home,outward.scale(0.8).add(0,1.05,0),Vec3.ZERO,open);
                }
                // Keep the departure point fixed while following a moving owner on approach.
                position=new Route(route.from,home,route.bend,Vec3.ZERO).at(phase);
            }
        } else if(now-appeared<FLIGHT_MS) {
            double phase=(now-appeared-delay)/(double)(FLIGHT_MS-spread);
            if(phase<0) return false;
            if(route==null) {
                double lift=Math.min(3,0.75+home.distanceTo(station)*0.12);
                route=plan(home.add(outward.scale(0.32)),station,outward.scale(0.95).add(0,lift,0),Vec3.ZERO,open);
            }
            position=route.at(phase);
        } else {
            if(!atWork||changed) {
                var start=atWork?route.at((now-moveStart)/moveTime):previous==null?station:previous;
                double distance=start.distanceTo(station);
                moveTime=net.minecraft.util.Mth.clamp(155+distance*37,175,620);
                var bend=distance<=2.5?Vec3.ZERO:outward.scale(0.35).add(0,Math.min(2.5,(distance-2.5)*0.18),0);
                var carried=velocity.scale(Math.min(moveTime/1000,Math.min(2.5,distance)/Math.max(0.01,velocity.length())));
                route=plan(start,station,bend,carried,open);
                moveStart=now;
                atWork=true;
            }
            position=route.at((now-moveStart)/moveTime);
        }
        var motion=previous==null||dt==0?Vec3.ZERO:position.subtract(previous).scale(1/dt);
        velocity=velocity.lerp(motion,1-Math.exp(-dt*16));
        Vec3 heading=returned>0?home.subtract(position):
                scanning||motion.horizontalDistanceSqr()<0.1?target.subtract(position):motion;
        double turn=0;
        if(heading.horizontalDistanceSqr()>1e-8) {
            double desired=Math.atan2(heading.x,heading.z);
            if(previous==null) yaw=desired;
            turn=Math.IEEEremainder(desired-yaw,(2 * Math.PI));
            yaw+=turn*(1-Math.exp(-dt*9));
        }
        double forward=velocity.x*Math.sin(yaw)+velocity.z*Math.cos(yaw);
        double side=velocity.x*Math.cos(yaw)-velocity.z*Math.sin(yaw);
        double blend=1-Math.exp(-dt*10);
        pitch+=(net.minecraft.util.Mth.clamp(forward*0.026,-0.16,0.16)-pitch)*blend;
        roll+=(net.minecraft.util.Mth.clamp(-side*0.035-turn*0.12,-0.24,0.24)-roll)*blend;
        return true;
    }

    Vec3 center(long now,boolean paused) {
        double amount=paused?0.08:0.035;
        return position.add(0,Math.sin(now/315.0+index*1.35)*amount,0);
    }
}
