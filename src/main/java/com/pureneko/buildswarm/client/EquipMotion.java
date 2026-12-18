package com.pureneko.buildswarm.client;

import net.minecraft.util.math.MathHelper;

/** One upward backflip around the grip, followed by a small catch. */
final class EquipMotion {
    static final long DURATION=450_000_000L;
    private static final long TURN=380_000_000L;
    static final Pose REST=new Pose(0,0,0);
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    static class Pose {
        float pitch;
        float drop;
        float lift;
    }

    private final long selected;
    private long firstFrame;
    private boolean rendered;

    EquipMotion(long now) { selected=firstFrame=now; }

    boolean done(long now) { return now-firstFrame>=DURATION; }

    Pose hand(long now) {
        // Vanilla first lowers the outgoing stack. Start the full turn when the new
        // stack actually reaches the renderer, without replaying it after a camera change.
        if(!rendered&&now-selected<200_000_000L) firstFrame=now;
        rendered=true;
        return sample(now-firstFrame);
    }

    Pose arm(long now) { return sample(now-selected); }

    private static float smooth(float t) {
        t=MathHelper.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    static Pose sample(long elapsed) {
        if(elapsed>=DURATION) return REST;
        float t=MathHelper.clamp(elapsed/(float)TURN,0,1);
        float settle=smooth((elapsed-TURN)/(float)(DURATION-TURN));
        // Positive X rotation takes the muzzle from -Z toward +Y on either hand.
        // Start at -360 so the last sample joins the zero-degree rest pose.
        float pitch=-360+364*t*(1+t*(1-t))-4*settle;
        float lift=smooth(t/0.26f)*(1-smooth((t-0.55f)/0.45f));
        float drop=0.055f*(1-smooth(t/0.18f))-0.39f*lift;
        return new Pose(pitch,drop,lift);
    }
}
