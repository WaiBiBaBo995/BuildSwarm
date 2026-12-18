package com.pureneko.buildswarm.data;

import lombok.var;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.util.text.*;
import net.minecraft.util.ResourceLocation;

@lombok.Value @lombok.experimental.Accessors(fluent=true)
public class Definition {
    ResourceLocation id;
    String category;
    List<Cell> cells;
    List<Material> materials;
    boolean buildable;
    boolean allowSpecial;
    List<Assembly> assemblies;
    List<GlueBox> glue;
    public Definition(ResourceLocation id,String category,List<Cell> cells,List<Material> materials,boolean buildable,boolean allowSpecial,List<Assembly> assemblies) {
        this(id,category,cells,materials,buildable,allowSpecial,assemblies,com.google.common.collect.ImmutableList.of());
    }
    public Definition(ResourceLocation id,String category,List<Cell> cells,List<Material> materials,boolean buildable,boolean allowSpecial) {
        this(id,category,cells,materials,buildable,allowSpecial,com.google.common.collect.ImmutableList.of());
    }
    public Definition(ResourceLocation id,String category,List<Cell> cells,List<Material> materials,boolean buildable,boolean allowSpecial,List<Assembly> assemblies,List<GlueBox> glue) {
        this.id=id; this.category=category; this.cells=cells; this.materials=materials; this.buildable=buildable; this.allowSpecial=allowSpecial;
        this.assemblies=com.google.common.collect.ImmutableList.copyOf(assemblies);
        this.glue=com.google.common.collect.ImmutableList.copyOf(glue);
    }
    public ITextComponent title() {
        if(com.pureneko.buildswarm.compat.MachinePresets.isMachine(id))
            return com.pureneko.buildswarm.compat.MachinePresets.title(id);
        return new TextComponentTranslation(translationKey());
    }
    public String translationKey() {
        return id.getNamespace() + ".structure." + id.getPath().replace('/', '.');
    }
    static String readablePath(String path) {
        String leaf = path.substring(path.lastIndexOf('/') + 1);
        var words = Arrays.stream(leaf.split("[_.-]+")).filter(word -> !word.isEmpty())
            .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1)).collect(java.util.stream.Collectors.toList());
        return words.isEmpty() ? leaf : String.join(" ", words);
    }
    public NBTTagCompound save() {
        var t = Voxels.writeInternal(cells);
        Assembly.write(t,assemblies);
        GlueBox.write(t,glue);
        t.setString("id", id.toString());
        t.setString("category", category);
        t.setBoolean("buildable", buildable);
        t.setBoolean("allowSpecial", allowSpecial);
        Material.writeList(t, "materials", materials);
        return t;
    }
    public static Definition load(NBTTagCompound t) {
        return new Definition(com.pureneko.buildswarm.BuildSwarm.requireId(t.getString("id")), t.getString("category"), Voxels.read(t),
            Material.readList(t, "materials"), t.getBoolean("buildable"), t.getBoolean("allowSpecial"), Assembly.read(t),GlueBox.read(t));
    }
}
