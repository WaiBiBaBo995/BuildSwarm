package com.pureneko.buildswarm;

import net.minecraftforge.common.ForgeConfigSpec;

public final class Config {
    public enum BreakPolicy { WHOLE_REFUND, PROTECTED, VANILLA }
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue DRONE_SLOTS, FREE_BLOCKS, BLOCKS_PER_DRONE, MAX_AXIS, MAX_BLOCKS, MAX_BATCH, MAX_DEMOLITION, RANGE, HIGHLIGHT_RANGE, BASE_SPEED, DRONE_SPEED, MAX_SPEED;
    public static final ForgeConfigSpec.DoubleValue DEMOLISH_BASE, DEMOLISH_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue OWNER_ONLY;
    public static final ForgeConfigSpec.EnumValue<BreakPolicy> BREAK_POLICY;
    static {
        var b = new ForgeConfigSpec.Builder();
        b.push("construction");
        DRONE_SLOTS = b.comment("Drone slots per Constructor Ray. Each slot holds 64 drones.").defineInRange("droneSlots", 1, 1, 16);
        FREE_BLOCKS = b.defineInRange("freeBlocks", 64, 0, 1000000);
        BLOCKS_PER_DRONE = b.defineInRange("blocksPerDrone", 256, 1, 1000000);
        MAX_AXIS = b.defineInRange("maxStructureAxis", 64, 1, 256);
        MAX_BLOCKS = b.defineInRange("maxStructureBlocks", 32768, 1, 1000000);
        MAX_BATCH = b.defineInRange("maxBuildBatch", 64, 1, 256);
        RANGE = b.defineInRange("interactionRange", 32, 1, 128);
        HIGHLIGHT_RANGE = b.defineInRange("highlightRange", 64, 1, 256);
        BASE_SPEED = b.defineInRange("baseBlocksPerSecond", 64, 1, 100000);
        DRONE_SPEED = b.defineInRange("additionalBlocksPerDronePerSecond", 64, 0, 100000);
        MAX_SPEED = b.defineInRange("maxBlocksPerSecond", 1024, 1, 100000);
        b.pop().push("demolition");
        DEMOLISH_BASE = b.defineInRange("baseSeconds", 2.0, 0.1, 3600.0);
        DEMOLISH_MULTIPLIER = b.defineInRange("durationMultiplier", 0.25, 0.01, 10.0);
        MAX_DEMOLITION = b.defineInRange("maxSelected", 16, 1, 256);
        OWNER_ONLY = b.define("ownerOrAdminOnly", false);
        BREAK_POLICY = b.comment("PROTECTED: deny external break; WHOLE_REFUND: dismantle once; VANILLA: individual drops and invalidate refund.").defineEnum("externalBreakPolicy", BreakPolicy.PROTECTED);
        b.pop(); SPEC = b.build();
    }
}
