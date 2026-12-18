package com.pureneko.buildswarm.data;

import com.google.gson.*;
import com.pureneko.buildswarm.BuildSwarm;
import java.util.*;
import net.minecraft.util.ResourceLocation;

@lombok.Value @lombok.experimental.Accessors(fluent=true) @lombok.AllArgsConstructor
public class StructureRecipe {
    ResourceLocation id;
    Optional<ResourceLocation> structure;
    Optional<String> category;
    Optional<List<Material>> materials;
    boolean allowSpecial;
    boolean autoMaterials;
    boolean enabled;
    boolean hidden;

    public StructureRecipe(Optional<ResourceLocation> structure,Optional<String> category,Optional<List<Material>> materials,
                           boolean allowSpecial,boolean autoMaterials,boolean enabled,boolean hidden) {
        this(BuildSwarm.id("unregistered"),structure,category,materials,allowSpecial,autoMaterials,enabled,hidden);
    }
    public ResourceLocation getId() { return id; }
    private static boolean flag(JsonObject obj,String key,boolean fallback) {
        return obj.has(key)?obj.get(key).getAsBoolean():fallback;
    }
    public static StructureRecipe parse(ResourceLocation id,JsonObject json) {
        Optional<List<Material>> materials=Optional.empty();
        if(json.has("materials")) {
            List<Material> rows=new ArrayList<>();
            for(JsonElement row:json.getAsJsonArray("materials")) rows.add(Material.parse(row.getAsJsonObject()));
            materials=Optional.of(rows);
        }
        boolean auto=flag(json,"auto_materials",false),enabled=flag(json,"enabled",true);
        if(!auto&&enabled&&!materials.isPresent()) throw new IllegalArgumentException("Missing recipe materials");
        return new StructureRecipe(id,
            json.has("structure")?Optional.of(com.pureneko.buildswarm.BuildSwarm.requireId(json.get("structure").getAsString())):Optional.empty(),
            json.has("category")?Optional.of(json.get("category").getAsString()):Optional.empty(),
            materials,flag(json,"allow_special_blocks",false),auto,enabled,flag(json,"hidden",false));
    }
}
