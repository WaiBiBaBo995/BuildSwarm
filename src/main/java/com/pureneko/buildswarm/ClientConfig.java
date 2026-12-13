package com.pureneko.buildswarm;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class ClientConfig {
    private static final ModConfigSpec.Builder BUILDER=new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue UI_BLUR=BUILDER
        .comment("Enable background blur in BuildSwarm menus and inside the mode wheel.")
        .define("uiShader",true);
    public static final ModConfigSpec.BooleanValue SOUNDS=BUILDER.define("constructionSounds",true);
    public static final ModConfigSpec.DoubleValue VOLUME=BUILDER.defineInRange("soundVolume",0.7,0,1);
    public static final ModConfigSpec SPEC=BUILDER.build();
    private ClientConfig() {}
}
