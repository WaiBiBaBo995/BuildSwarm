package com.pureneko.buildswarm;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ClientConfig {
    private static final ForgeConfigSpec.Builder BUILDER=new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.BooleanValue UI_BLUR=BUILDER
        .comment("Enable background blur in BuildSwarm menus and inside the mode wheel.")
        .define("uiShader",true);
    public static final ForgeConfigSpec.BooleanValue SOUNDS=BUILDER.define("constructionSounds",true);
    public static final ForgeConfigSpec.DoubleValue VOLUME=BUILDER.defineInRange("soundVolume",0.7,0,1);
    public static final ForgeConfigSpec SPEC=BUILDER.build();
    private ClientConfig() {}
}
