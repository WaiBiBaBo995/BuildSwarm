package com.pureneko.buildswarm;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.nbt.CompoundTag;

public final class Settings {
    public static final class Value<T> {
        private final T fallback;
        private volatile T value;
        private final Function<String,T> parse;
        private Value(T fallback, Function<String,T> parse) {
            this.fallback = value = fallback;
            this.parse = parse;
        }
        public T get() { return value; }
        private void read(String name, String text) {
            try { value = text == null ? fallback : parse.apply(text.strip()); }
            catch (IllegalArgumentException e) {
                BuildSwarm.LOG.warn("Invalid setting {}, using {}",name,fallback);
                value = fallback;
            }
        }
    }
    private final Map<String,Value<?>> entries = new LinkedHashMap<>();
    static Path path(String side) {
        return FabricLoader.getInstance().getConfigDir().resolve("buildswarm-"+side+".properties");
    }
    private <T> Value<T> setting(String name, T fallback, Function<String,T> parser) {
        var result = new Value<>(fallback,parser);
        entries.put(name,result);
        return result;
    }
    Value<Integer> add(String name,int value,int min,int max) {
        return setting(name,value,text -> Math.clamp(Integer.parseInt(text),min,max));
    }
    Value<Double> add(String name,double value,double min,double max) {
        return setting(name,value,text -> {
            double number = Double.parseDouble(text);
            if (!Double.isFinite(number)) throw new IllegalArgumentException();
            return Math.clamp(number,min,max);
        });
    }
    Value<Boolean> add(String name,boolean value) {
        return setting(name,value,text -> {
            if (!text.equalsIgnoreCase("true") && !text.equalsIgnoreCase("false")) throw new IllegalArgumentException();
            return Boolean.valueOf(text);
        });
    }
    <T extends Enum<T>> Value<T> add(String name,T value) {
        return setting(name,value,text -> Enum.valueOf(value.getDeclaringClass(),text.toUpperCase(Locale.ROOT)));
    }
    void load(Path path) {
        var props = new Properties();
        try {
            if (Files.exists(path)) {
                try(var in = Files.newBufferedReader(path)) { props.load(in); }
            } else {
                Files.createDirectories(path.getParent());
                entries.forEach((key,entry) -> props.setProperty(key,entry.fallback.toString()));
                try(var out = Files.newBufferedWriter(path)) { props.store(out,"BuildSwarm"); }
            }
        } catch (IOException | IllegalArgumentException error) {
            BuildSwarm.LOG.error("Cannot read or create {}",path,error);
        }
        entries.forEach((key,entry) -> entry.read(key,props.getProperty(key)));
    }
    CompoundTag sync() {
        var tag = new CompoundTag();
        entries.forEach((key,entry) -> tag.putString(key,entry.get().toString()));
        return tag;
    }
    void receive(CompoundTag tag) {
        entries.forEach((key,entry) -> entry.read(key,tag.getString(key).orElse(null)));
    }
}
