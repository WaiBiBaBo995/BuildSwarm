package com.pureneko.buildswarm;

import java.io.File;
import net.minecraftforge.common.config.Configuration;

public final class ClientConfig {
    public static final Config.Value<Boolean> UI_BLUR=new Config.Value<>(true), SOUNDS=new Config.Value<>(true);
    public static final Config.Value<Double> VOLUME=new Config.Value<>(0.7);

    static void load(File directory) {
        Configuration c=new Configuration(new File(directory,"buildswarm-client.cfg"));
        c.load();
        UI_BLUR.set(c.getBoolean("uiShader","client",true,""));
        SOUNDS.set(c.getBoolean("constructionSounds","client",true,""));
        VOLUME.set((double)c.getFloat("soundVolume","client",0.7f,0f,1f,""));
        if(c.hasChanged()) c.save();
    }
}
