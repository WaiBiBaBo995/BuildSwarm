package com.pureneko.buildswarm.data;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.server.DummyBlueprints;
import com.pureneko.buildswarm.server.PersonalTemplate;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

public final class StructureCatalog extends SimplePreparableReloadListener<StructureCatalog.Resources> {
    private static final String DIRECTORY = "buildswarm/structures";
    private static final String CATEGORY_DIRECTORY = "buildswarm/categories";
    public static volatile Map<ResourceLocation, Definition> ALL = Map.of();
    public static volatile List<StructureCategory> CATEGORIES = List.of();
    public static volatile Map<ResourceLocation, StructureRecipe> recipesByStructure = Map.of();
    public static volatile Set<ResourceLocation> templateIds = Set.of();
    public static volatile long revision;
    private static volatile Map<ResourceLocation, byte[]> legacyShapes = Map.of();
    record Template(List<Cell> cells, List<Assembly> assemblies, byte[] legacyShape) {}
    record Resources(Map<ResourceLocation, Template> structures, List<StructureCategory> categories,
                     Map<ResourceLocation, StructureRecipe> defaults) {}
    private final HolderLookup.Provider lookup;
    private final RecipeManager recipes;

    // Only a template actually upgraded from an old on-disk resource gets a second
    // digest. A changed footprint or new explicit machine reference still invalidates a share.
    public static boolean matchesLegacyShape(Definition source, byte[] shape) {
        return ALL.get(source.id()) == source && shape.length == 32
            && Arrays.equals(legacyShapes.get(source.id()), shape);
    }

    public static boolean hidden(ResourceLocation id) {
        var recipe = recipesByStructure.get(id);
        return recipe != null && recipe.enabled() && recipe.hidden();
    }

    private StructureCatalog(HolderLookup.Provider lookup, RecipeManager recipes) {
        this.lookup = lookup;
        this.recipes = recipes;
    }

    public static void reload(AddReloadListenerEvent event) {
        event.addListener(new StructureCatalog(event.getRegistryAccess(), event.getServerResources().getRecipeManager()));
    }

    @Override protected Resources prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Template> structures = new TreeMap<>();
        var presets = MachinePresets.catalog(manager,lookup);
        var ingredients = DummyBlueprints.ingredients(presets);
        manager.listResources(DIRECTORY, id -> id.getPath().endsWith(".nbt")).forEach((path, resource) -> {
            String name = path.getPath().substring(DIRECTORY.length() + 1, path.getPath().length() - 4);
            var id = ResourceLocation.fromNamespaceAndPath(path.getNamespace(), name);
            try (var in = resource.open()) {
                var tag = NbtIo.readCompressed(in, NbtAccounter.create(64L * 1024 * 1024));
                var assemblies = Assembly.read(tag);
                for (var assembly : assemblies) com.pureneko.buildswarm.compat.Assemblies.adapter(assembly.type());
                DummyBlueprints.checkPalette(tag, lookup);
                var cells = Voxels.read(tag, lookup);
                if (cells.isEmpty() || cells.size() > 1_000_000) throw new IllegalArgumentException("Invalid block count");
                var prepared = DummyBlueprints.prepare(cells, assemblies, ingredients);
                byte[] oldShape = prepared.inferred() ? PersonalTemplate.fingerprint(cells, assemblies) : null;
                structures.put(id, new Template(List.copyOf(prepared.cells()), prepared.assemblies(), oldShape));
            } catch (Exception ex) {
                BuildSwarm.LOG.error("Invalid BuildSwarm structure {}", id, ex);
            }
        });
        var defaults=new HashMap<ResourceLocation,StructureRecipe>();
        var machines=new LinkedHashMap<ResourceLocation,List<ResourceLocation>>();
        for(var preset:presets) {
            var id=preset.id();
            if(structures.putIfAbsent(id,new Template(preset.cells(),preset.assemblies(),null))!=null) continue;
            defaults.put(id,new StructureRecipe(Optional.of(id),Optional.of(preset.category()),Optional.empty(),false,true,true,false));
            machines.computeIfAbsent(BuildSwarm.id(preset.category()),ignored->new ArrayList<>()).add(id);
        }
        var categories = new ArrayList<StructureCategory>();
        manager.listResources(CATEGORY_DIRECTORY, id -> id.getPath().endsWith(".json")).forEach((path, resource) -> {
            String name = path.getPath().substring(CATEGORY_DIRECTORY.length() + 1, path.getPath().length() - 5);
            var id = ResourceLocation.fromNamespaceAndPath(path.getNamespace(), name);
            try (var reader = resource.openAsReader()) {
                var fields = StructureCategory.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow();
                List<ResourceLocation> members = fields.structures().stream().distinct().filter(member -> {
                    if (structures.containsKey(member)) return true;
                    BuildSwarm.LOG.warn("Category {} refers to missing BuildSwarm structure {}", id, member);
                    return false;
                }).toList();
                categories.add(new StructureCategory(id, fields.order(), members));
            } catch (Exception ex) {
                BuildSwarm.LOG.error("Invalid BuildSwarm category {}", id, ex);
            }
        });
        var assigned=new HashSet<ResourceLocation>();
        for(var category:categories) assigned.addAll(category.structures());
        machines.forEach((id,members)->{
            if(categories.stream().noneMatch(group->group.id().equals(id)))
                categories.add(new StructureCategory(id,50+categories.size(),members.stream().filter(member->!assigned.contains(member)).toList()));
        });
        return new Resources(structures, categories,defaults);
    }

    @Override protected void apply(Resources resources, ResourceManager manager, ProfilerFiller profiler) {
        var structures = resources.structures();
        // Vanilla's recipe listener applies before listeners added via AddReloadListenerEvent.
        var indexed = new TreeMap<ResourceLocation, List<ResourceLocation>>();
        var byStructure = new HashMap<>(resources.defaults());
        for (var holder : recipes.getAllRecipesFor(StructureRecipe.TYPE.get())) {
            var recipe = holder.value();
            var target = recipe.structure().orElse(holder.id());
            indexed.computeIfAbsent(target, key -> new ArrayList<>()).add(holder.id());
            byStructure.put(target, recipe);
        }
        indexed.forEach((target, ids) -> {
            if (ids.size() > 1) {
                ids.sort(Comparator.naturalOrder());
                BuildSwarm.LOG.error("Multiple BuildSwarm recipes for {}: {}", target, ids);
                byStructure.remove(target);
            } else if (!structures.containsKey(target)) {
                BuildSwarm.LOG.warn("BuildSwarm recipe {} refers to missing structure {}", ids.getFirst(), target);
            }
        });
        var definitions = new TreeMap<ResourceLocation, Definition>();
        var upgraded = new HashMap<ResourceLocation, byte[]>();
        structures.forEach((id, template) -> {
            var cells = template.cells();
            var recipe = byStructure.get(id);
            if (recipe != null && !recipe.enabled()) return;
            boolean buildable = recipe != null;
            List<Material> materials = List.of();
            if (buildable) {
                try {
                    materials = recipe.autoMaterials() ? StructureMaterials.fromTemplate(cells) : recipe.materials().orElseThrow();
                } catch (IllegalArgumentException ex) {
                    BuildSwarm.LOG.error("Cannot generate materials for BuildSwarm structure {}: {}", id, ex.getMessage());
                    buildable = false;
                }
            }
            if (template.legacyShape() != null) upgraded.put(id, template.legacyShape());
            definitions.put(id, new Definition(id, recipe == null ? "" : recipe.category().orElse(""),
                cells, materials, buildable, buildable && recipe.allowSpecial(), template.assemblies()));
        });
        legacyShapes = Map.copyOf(upgraded);
        ALL = Collections.unmodifiableMap(definitions);
        CATEGORIES = resources.categories().stream()
            .map(group -> new StructureCategory(group.id(), group.order(), group.structures().stream().filter(definitions::containsKey).toList()))
            .sorted(Comparator.comparingInt(StructureCategory::order).thenComparing(StructureCategory::id)).toList();
        // Keep the original manual list even when the effective cost is calculated from the template.
        recipesByStructure = Map.copyOf(byStructure);
        templateIds = Set.copyOf(structures.keySet());
        revision++;
        BuildSwarm.LOG.info("Loaded {} BuildSwarm structures ({} buildable)", ALL.size(), ALL.values().stream().filter(Definition::buildable).count());
    }
}
