package com.pureneko.buildswarm;

import java.nio.file.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

public final class Config {
    public enum BreakPolicy { WHOLE_REFUND, PROTECTED, VANILLA }
    private static final Settings SETTINGS = new Settings();
    public static final Settings.Value<Integer> DRONE_SLOTS = SETTINGS.add("construction.droneSlots", 1, 1, 16);
    public static final Settings.Value<Integer> FREE_BLOCKS = SETTINGS.add("construction.freeBlocks", 64, 0, 1000000);
    public static final Settings.Value<Integer> BLOCKS_PER_DRONE = SETTINGS.add("construction.blocksPerDrone", 256, 1, 1000000);
    public static final Settings.Value<Integer> MAX_AXIS = SETTINGS.add("construction.maxStructureAxis", 64, 1, 256);
    public static final Settings.Value<Integer> MAX_BLOCKS = SETTINGS.add("construction.maxStructureBlocks", 32768, 1, 1000000);
    public static final Settings.Value<Integer> MAX_BATCH = SETTINGS.add("construction.maxBuildBatch", 64, 1, 256);
    public static final Settings.Value<Integer> RANGE = SETTINGS.add("construction.interactionRange", 32, 1, 128);
    public static final Settings.Value<Integer> HIGHLIGHT_RANGE = SETTINGS.add("construction.highlightRange", 64, 1, 256);
    public static final Settings.Value<Integer> BASE_SPEED = SETTINGS.add("construction.baseBlocksPerSecond", 64, 1, 100000);
    public static final Settings.Value<Integer> DRONE_SPEED = SETTINGS.add("construction.additionalBlocksPerDronePerSecond", 64, 0, 100000);
    public static final Settings.Value<Integer> MAX_SPEED = SETTINGS.add("construction.maxBlocksPerSecond", 1024, 1, 100000);
    public static final Settings.Value<Double> DEMOLISH_BASE = SETTINGS.add("demolition.baseSeconds", 2.0, 0.1, 3600.0);
    public static final Settings.Value<Double> DEMOLISH_MULTIPLIER = SETTINGS.add("demolition.durationMultiplier", 0.25, 0.01, 10.0);
    public static final Settings.Value<Integer> MAX_DEMOLITION = SETTINGS.add("demolition.maxSelected", 16, 1, 256);
    public static final Settings.Value<Boolean> OWNER_ONLY = SETTINGS.add("demolition.ownerOrAdminOnly", false);
    public static final Settings.Value<BreakPolicy> BREAK_POLICY = SETTINGS.add("demolition.externalBreakPolicy", BreakPolicy.PROTECTED);
    public static void load(MinecraftServer server) {
        var override = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig/buildswarm-server.properties");
        SETTINGS.load(Files.exists(override) ? override : Settings.path("server"));
    }
    public static CompoundTag sync() { return SETTINGS.sync(); }
    public static void receive(CompoundTag tag) { SETTINGS.receive(tag); }
}
