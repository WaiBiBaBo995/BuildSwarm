package com.pureneko.buildswarm.data;

import com.google.gson.*;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.*;
import com.pureneko.buildswarm.server.DummyBlueprints;
import com.pureneko.buildswarm.util.LimitedNbt;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;

/** Forge 1.12 lacks data packs. Built-ins are overlaid with server-owned files in each save. */
public final class StructureCatalog {
    public static volatile Map<ResourceLocation,Definition> ALL=Collections.emptyMap();
    public static volatile List<StructureCategory> CATEGORIES=Collections.emptyList();
    public static volatile Map<ResourceLocation,StructureRecipe> recipesByStructure=Collections.emptyMap();
    public static volatile Set<ResourceLocation> templateIds=Collections.emptySet();
    public static volatile long revision;

    private interface Source { InputStream open() throws IOException; }
    private static Map<ResourceLocation,Source> files(Path root,String type,String extension,String... defaults) throws IOException {
        Map<ResourceLocation,Source> sources=new TreeMap<>();
        for(String name:defaults) {
            String dir=type.equals("recipes")?type:"buildswarm/"+type;
            sources.put(BuildSwarm.id(name),()->StructureCatalog.class.getResourceAsStream("/data/buildswarm/"+dir+"/"+name+extension));
        }
        Path folder=root.resolve(type);
        if(!Files.isDirectory(folder,LinkOption.NOFOLLOW_LINKS)) return sources;
        try(Stream<Path> paths=Files.walk(folder)) {
            paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&p.toString().endsWith(extension)).forEach(p->{
                String relative=folder.relativize(p).toString().replace(File.separatorChar,'/');
                if(!relative.contains("/")) return;
                ResourceLocation id=BuildSwarm.parse(relative.substring(0,relative.length()-extension.length()).replaceFirst("/",":"));
                if(id!=null) sources.put(id,()->Files.newInputStream(p));
            });
        }
        return sources;
    }
    private static JsonObject json(Source source) throws IOException {
        try(Reader reader=new InputStreamReader(source.open(),StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonObject();
        }
    }
    public static boolean hidden(ResourceLocation id) {
        StructureRecipe recipe=recipesByStructure.get(id);
        return recipe!=null && recipe.enabled() && recipe.hidden();
    }
    public static void reload(MinecraftServer server) {
        Path root=server.getWorld(0).getSaveHandler().getWorldDirectory().toPath().resolve("buildswarm");
        try { load(root); }
        catch(IOException e) { throw new UncheckedIOException("Could not read BuildSwarm catalog",e); }
    }
    private static void load(Path root) throws IOException {
        Map<ResourceLocation,Definition> templates=new TreeMap<>();
        Map<ResourceLocation,StructureRecipe> recipes=new TreeMap<>();
        Map<ResourceLocation,StructureCategory> groups=new TreeMap<>();
        Map<ResourceLocation,List<ResourceLocation>> machines=new LinkedHashMap<>();
        List<Definition> presets=MachinePresets.catalog();
        for(Definition preset:presets) {
            ResourceLocation id=preset.id();
            templates.put(id,preset);
            recipes.put(id,new StructureRecipe(id,Optional.of(id),Optional.of(preset.category()),Optional.empty(),false,true,true,false));
            machines.computeIfAbsent(BuildSwarm.id(preset.category()),k->new ArrayList<>()).add(id);
        }
        String[] builtins={"platform","calibration_station","water_basin"};
        files(root,"structures",".nbt",builtins).forEach((id,source)->{
            try(InputStream stream=source.open()) {
                NBTTagCompound tag=LimitedNbt.read(stream,64L*1024*1024);
                List<Assembly> refs=Assembly.read(tag);
                for(Assembly a:refs) Assemblies.adapter(a.type());
                DummyBlueprints.checkPalette(tag);
                List<Cell> cells=Voxels.read(tag);
                if(cells.isEmpty() || cells.size()>1000000) throw new IllegalArgumentException("Invalid block count");
                DummyBlueprints.Prepared part=DummyBlueprints.prepare(cells,refs,DummyBlueprints.ingredients(presets));
                templates.put(id,new Definition(id,"",part.cells(),Collections.emptyList(),false,false,part.assemblies()));
            } catch(Exception ex) { BuildSwarm.LOG.error("Invalid structure {}",id,ex); }
        });
        Set<ResourceLocation> seen=new HashSet<>();
        files(root,"recipes",".json",builtins).forEach((id,source)->{
            try {
                StructureRecipe recipe=StructureRecipe.parse(id,json(source));
                ResourceLocation target=recipe.structure().orElse(id);
                if(seen.add(target)) recipes.put(target,recipe);
                else { recipes.remove(target); BuildSwarm.LOG.error("Duplicate recipe for {}",target); }
            } catch(Exception ex) { BuildSwarm.LOG.error("Invalid recipe {}",id,ex); }
        });
        Map<ResourceLocation,Definition> definitions=new TreeMap<>();
        templates.forEach((id,template)->{
            StructureRecipe recipe=recipes.get(id);
            if(recipe!=null&&!recipe.enabled()) return;
            try {
                List<Material> materials=recipe==null?Collections.emptyList():recipe.autoMaterials()
                    ? StructureMaterials.fromTemplate(template.cells()) : recipe.materials().get();
                definitions.put(id,new Definition(id,recipe==null?"":recipe.category().orElse(""),template.cells(),materials,
                    recipe!=null,recipe!=null&&recipe.allowSpecial(),template.assemblies()));
            } catch(IllegalArgumentException ex) { BuildSwarm.LOG.error("Cannot calculate bill for {}",id,ex); }
        });
        files(root,"categories",".json","buildings","workstations").forEach((id,source)->{
            try {
                JsonObject obj=json(source);
                Set<ResourceLocation> members=new LinkedHashSet<>();
                for(JsonElement entry:obj.getAsJsonArray("structures")) {
                    ResourceLocation member=com.pureneko.buildswarm.BuildSwarm.requireId(entry.getAsString());
                    if(definitions.containsKey(member)) members.add(member);
                }
                groups.put(id,new StructureCategory(id,obj.has("order")?obj.get("order").getAsInt():0,new ArrayList<>(members)));
            } catch(Exception ex) { BuildSwarm.LOG.error("Invalid category {}",id,ex); }
        });
        machines.forEach((id,members)->groups.putIfAbsent(id,new StructureCategory(id,50+groups.size(),
            members.stream().filter(definitions::containsKey).collect(Collectors.toList()))));
        recipesByStructure=Collections.unmodifiableMap(recipes);
        templateIds=Collections.unmodifiableSet(templates.keySet());
        ALL=Collections.unmodifiableMap(definitions);
        CATEGORIES=groups.values().stream().sorted(Comparator.comparingInt(StructureCategory::order).thenComparing(StructureCategory::id))
            .collect(Collectors.toList());
        revision++;
        BuildSwarm.LOG.info("Loaded {} BuildSwarm structures ({} buildable)",ALL.size(),ALL.values().stream().filter(Definition::buildable).count());
    }
}
