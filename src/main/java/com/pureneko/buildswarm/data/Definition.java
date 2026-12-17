package com.pureneko.buildswarm.data;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public record Definition(Identifier id, String category, List<Cell> cells, List<Material> materials, boolean buildable, boolean allowSpecial,
                         List<Assembly> assemblies) {
    public Definition(Identifier id,String category,List<Cell> cells,List<Material> materials,boolean buildable,boolean allowSpecial) {
        this(id,category,cells,materials,buildable,allowSpecial,List.of());
    }
    public Definition {
        assemblies=List.copyOf(assemblies);
    }
    public Component title() {
        return Component.translatableWithFallback(translationKey(), readablePath(id.getPath()));
    }
    public String translationKey() {
        return id.getNamespace() + ".structure." + id.getPath().replace('/', '.');
    }
    static String readablePath(String path) {
        String leaf = path.substring(path.lastIndexOf('/') + 1);
        var words = Arrays.stream(leaf.split("[_.-]+")).filter(word -> !word.isEmpty())
            .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1)).toList();
        return words.isEmpty() ? leaf : String.join(" ", words);
    }
    public CompoundTag save(HolderLookup.Provider lookup) {
        var t = Voxels.writeInternal(cells);
        Assembly.write(t,assemblies);
        t.putString("id", id.toString());
        t.putString("category", category);
        t.putBoolean("buildable", buildable);
        t.putBoolean("allowSpecial", allowSpecial);
        Material.writeList(t, "materials", materials, lookup);
        return t;
    }
    public static Definition load(CompoundTag t, HolderLookup.Provider lookup) {
        return new Definition(Identifier.parse(t.getStringOr("id", "")), t.getStringOr("category", ""), Voxels.read(t, lookup),
            Material.readList(t, "materials", lookup), t.getBooleanOr("buildable", false), t.getBooleanOr("allowSpecial", false), Assembly.read(t));
    }
}
