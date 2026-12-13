package com.pureneko.buildswarm.util;

/** Pure arithmetic shared by authoritative server logic and client previews. */
public final class Rules {
    private Rules() {}
    public static int drones(int blocks, int free, int perDrone) { return blocks <= free ? 0 : 1 + (blocks - free - 1) / perDrone; }
    public static double demolitionSeconds(int blocks, double base) { return base + Math.log1p(blocks / 64.0) / Math.log(2.0); }
    public static int secondsToTicks(double seconds) { return Math.max(1, (int)Math.ceil(seconds * 20)); }
}
