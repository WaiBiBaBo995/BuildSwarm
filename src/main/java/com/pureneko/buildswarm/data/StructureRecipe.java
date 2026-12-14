package com.pureneko.buildswarm.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.pureneko.buildswarm.BuildSwarm;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.Container;
import net.minecraft.network.FriendlyByteBuf;
import com.mojang.serialization.JsonOps;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;

public record StructureRecipe(ResourceLocation id, Optional<ResourceLocation> structure, Optional<String> category,
                              Optional<List<Material>> materials, boolean allowSpecial,
                              boolean autoMaterials, boolean enabled, boolean hidden) implements Recipe<Container> {
    public StructureRecipe(Optional<ResourceLocation> structure, Optional<String> category, Optional<List<Material>> materials,
                           boolean allowSpecial, boolean autoMaterials, boolean enabled, boolean hidden) {
        this(BuildSwarm.id("unregistered"), structure, category, materials, allowSpecial, autoMaterials, enabled, hidden);
    }
    private static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, BuildSwarm.ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, BuildSwarm.ID);
    public static final java.util.function.Supplier<RecipeType<StructureRecipe>> TYPE =
        TYPES.register("structure", () -> RecipeType.simple(BuildSwarm.id("structure")));

    public static final Codec<StructureRecipe> CODEC = RecordCodecBuilder.<StructureRecipe>create(instance -> instance.group(
        ResourceLocation.CODEC.optionalFieldOf("structure").forGetter(StructureRecipe::structure),
        Codec.STRING.optionalFieldOf("category").forGetter(StructureRecipe::category),
        new Material.StrictOptionalField<>("materials", Material.CODEC.listOf()).forGetter(StructureRecipe::materials),
        Codec.BOOL.optionalFieldOf("allow_special_blocks", false).forGetter(StructureRecipe::allowSpecial),
        Codec.BOOL.optionalFieldOf("auto_materials", false).forGetter(StructureRecipe::autoMaterials),
        Codec.BOOL.optionalFieldOf("enabled", true).forGetter(StructureRecipe::enabled),
        Codec.BOOL.optionalFieldOf("hidden", false).forGetter(StructureRecipe::hidden)
    ).apply(instance, StructureRecipe::new)).comapFlatMap(recipe -> {
        if (recipe.enabled() && !recipe.autoMaterials() && recipe.materials().isEmpty()) {
            return DataResult.error(() -> "Specify materials or set auto_materials to true for an enabled BuildSwarm recipe");
        }
        return DataResult.success(recipe);
    }, recipe -> recipe);
    @Override public ResourceLocation getId() { return id; }
    private StructureRecipe withId(ResourceLocation id) {
        return new StructureRecipe(id, structure, category, materials, allowSpecial, autoMaterials, enabled, hidden);
    }
    private static final java.util.function.Supplier<RecipeSerializer<StructureRecipe>> SERIALIZER =
        SERIALIZERS.register("structure", () -> new RecipeSerializer<StructureRecipe>() {
            @Override public StructureRecipe fromJson(ResourceLocation id, JsonObject json) {
                return CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(false, BuildSwarm.LOG::error).withId(id);
            }
            @Override public StructureRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
                return buf.readWithCodec(net.minecraft.nbt.NbtOps.INSTANCE, CODEC).withId(id);
            }
            @Override public void toNetwork(FriendlyByteBuf buf, StructureRecipe recipe) {
                buf.writeWithCodec(net.minecraft.nbt.NbtOps.INSTANCE, CODEC, recipe);
            }
        });

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        SERIALIZERS.register(bus);
    }

    // Construction is matched by structure ID in the catalog, independently of crafting grids.
    @Override public boolean matches(Container input, Level level) { return false; }
    @Override public ItemStack assemble(Container input, RegistryAccess registries) { return ItemStack.EMPTY; }
    @Override public boolean canCraftInDimensions(int width, int height) { return false; }
    @Override public ItemStack getResultItem(RegistryAccess registries) { return ItemStack.EMPTY; }
    @Override public boolean isSpecial() { return true; }
    @Override public RecipeType<StructureRecipe> getType() { return TYPE.get(); }
    @Override public RecipeSerializer<StructureRecipe> getSerializer() { return SERIALIZER.get(); }
}
