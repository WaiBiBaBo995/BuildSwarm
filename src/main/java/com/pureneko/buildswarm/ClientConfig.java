package com.pureneko.buildswarm;

public final class ClientConfig {
    private static final Settings SETTINGS = new Settings();
    public static final Settings.Value<Boolean> UI_BLUR = SETTINGS.add("uiShader",true);
    public static final Settings.Value<Boolean> SOUNDS = SETTINGS.add("constructionSounds",true);
    public static final Settings.Value<Double> VOLUME = SETTINGS.add("soundVolume",0.7,0.0,1.0);
    public static void load() { SETTINGS.load(Settings.path("client")); }
}
