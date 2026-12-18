package com.pureneko.buildswarm.data;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public record Definition(ResourceLocation id, String category, List<Cell> cells, List<Material> materials, boolean buildable, boolean allowSpecial,
                         List<Assembly> assemblies,List<GlueBox> glue) {
    public Definition(ResourceLocation id,String category,List<Cell> cells,List<Material> materials,boolean buildable,boolean allowSpecial,List<Assembly> assemblies) {
        this(id,category,cells,materials,buildable,allowSpecial,assemblies,List.of());
    }
    public Definition(ResourceLocation id,String category,List<Cell> cells,List<Material> materials,boolean buildable,boolean allowSpecial) {
        this(id,category,cells,materials,buildable,allowSpecial,List.of());
    }
    public Definition {
        assemblies=List.copyOf(assemblies);
        glue=List.copyOf(glue);
    }
    public Component title() {
        if(com.pureneko.buildswarm.compat.MachinePresets.isMachine(id))
            return com.pureneko.buildswarm.compat.MachinePresets.title(id);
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
        GlueBox.write(t,glue);
        t.putString("id", id.toString());
        t.putString("category", category);
        t.putBoolean("buildable", buildable);
        t.putBoolean("allowSpecial", allowSpecial);
        Material.writeList(t, "materials", materials, lookup);
        return t;
    }
    public static Definition load(CompoundTag t, HolderLookup.Provider lookup) {
        return new Definition(ResourceLocation.parse(t.getString("id")), t.getString("category"), Voxels.read(t, lookup),
            Material.readList(t, "materials", lookup), t.getBoolean("buildable"), t.getBoolean("allowSpecial"), Assembly.read(t),GlueBox.read(t));
    }
}
