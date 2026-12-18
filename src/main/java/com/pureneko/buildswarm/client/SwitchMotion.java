package com.pureneko.buildswarm.client;

import lombok.var;

/** A reversible seven-tick gesture. The gameplay mode itself changes immediately. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
class SwitchMotion {
    long start;
    boolean targetRed;
    boolean fromRed;
    Pose initial;

    static final long DURATION=350_000_000L;
    static final Pose REST=new Pose(0,0,0);
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    static class Pose {
        float turn;
        float dip;
        float lift;

        Pose blend(Pose next,float t) {
            float f=t*t*(3-2*t);
            return new Pose(turn+(next.turn-turn)*f,dip+(next.dip-dip)*f,lift+(next.lift-lift)*f);
        }
    }

    static SwitchMotion begin(long now,boolean red,SwitchMotion previous) {
        // Reversing mid-stroke starts at the current wrist pose and light, even before the detent.
        if(previous!=null&&!previous.done(now)) return new SwitchMotion(now,red,previous.red(now),previous.pose(now));
        return new SwitchMotion(now,red,!red,REST);
    }

    boolean done(long now) { return now-start>=DURATION; }
    boolean red(long now) { return now-start<DURATION/2?fromRed:targetRed; }

    Pose pose(long now) {
        if(done(now)) return REST;
        float t=Math.max(0,(now-start)/(float)DURATION);
        float direction=targetRed?1:-1;
        var cock=new Pose(0.58f*direction,-0.22f,0.65f);
        var press=new Pose(direction,1,1);
        var rebound=new Pose(-0.12f*direction,-0.14f,0.08f);
        if(t<0.24f) return initial.blend(cock,t/0.24f);
        if(t<0.5f) return cock.blend(press,(t-0.24f)/0.26f);
        if(t<0.8f) return press.blend(rebound,(t-0.5f)/0.3f);
        return rebound.blend(REST,(t-0.8f)/0.2f);
    }
}
