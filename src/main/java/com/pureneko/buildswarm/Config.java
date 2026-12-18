package com.pureneko.buildswarm;

import java.io.File;
import net.minecraftforge.common.config.Configuration;

public final class Config {
    public enum BreakPolicy { WHOLE_REFUND, PROTECTED, VANILLA }
    public static final class Value<T> {
        private T value;
        Value(T initial) { value=initial; }
        public T get() { return value; }
        public void set(T next) { value=next; }
    }
    public static final Value<Integer> DRONE_SLOTS=new Value<>(1), FREE_BLOCKS=new Value<>(64),
        BLOCKS_PER_DRONE=new Value<>(256), MAX_AXIS=new Value<>(64), MAX_BLOCKS=new Value<>(32768),
        MAX_BATCH=new Value<>(64), MAX_DEMOLITION=new Value<>(16), RANGE=new Value<>(32),
        HIGHLIGHT_RANGE=new Value<>(64), BASE_SPEED=new Value<>(64), DRONE_SPEED=new Value<>(64), MAX_SPEED=new Value<>(1024);
    public static final Value<Double> DEMOLISH_BASE=new Value<>(2.0), DEMOLISH_MULTIPLIER=new Value<>(0.25);
    public static final Value<Boolean> OWNER_ONLY=new Value<>(false);
    public static final Value<BreakPolicy> BREAK_POLICY=new Value<>(BreakPolicy.PROTECTED);

    static void load(File file) {
        Configuration c=new Configuration(file);
        c.load();
        DRONE_SLOTS.set(c.getInt("droneSlots","construction",1,1,16,"Each slot holds 64 drones."));
        FREE_BLOCKS.set(c.getInt("freeBlocks","construction",64,0,1000000,""));
        BLOCKS_PER_DRONE.set(c.getInt("blocksPerDrone","construction",256,1,1000000,""));
        MAX_AXIS.set(c.getInt("maxStructureAxis","construction",64,1,256,""));
        MAX_BLOCKS.set(c.getInt("maxStructureBlocks","construction",32768,1,1000000,""));
        MAX_BATCH.set(c.getInt("maxBuildBatch","construction",64,1,256,""));
        RANGE.set(c.getInt("interactionRange","construction",32,1,128,""));
        HIGHLIGHT_RANGE.set(c.getInt("highlightRange","construction",64,1,256,""));
        BASE_SPEED.set(c.getInt("baseBlocksPerSecond","construction",64,1,100000,""));
        DRONE_SPEED.set(c.getInt("additionalBlocksPerDronePerSecond","construction",64,0,100000,""));
        MAX_SPEED.set(c.getInt("maxBlocksPerSecond","construction",1024,1,100000,""));
        DEMOLISH_BASE.set((double)c.getFloat("baseSeconds","demolition",2f,0.1f,3600f,""));
        DEMOLISH_MULTIPLIER.set((double)c.getFloat("durationMultiplier","demolition",0.25f,0.01f,10f,""));
        MAX_DEMOLITION.set(c.getInt("maxSelected","demolition",16,1,256,""));
        OWNER_ONLY.set(c.getBoolean("ownerOrAdminOnly","demolition",false,""));
        String policy=c.getString("externalBreakPolicy","demolition","PROTECTED","PROTECTED, WHOLE_REFUND or VANILLA");
        try { BREAK_POLICY.set(BreakPolicy.valueOf(policy)); }
        catch(IllegalArgumentException ex) { BuildSwarm.LOG.warn("Unknown break policy {}, using PROTECTED",policy); }
        if(c.hasChanged()) c.save();
    }
}
