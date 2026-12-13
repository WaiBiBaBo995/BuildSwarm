package com.pureneko.buildswarm.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.pureneko.buildswarm.BuildSwarm;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public record StructureRecipe(Optional<ResourceLocation> structure, Optional<String> category,
                              Optional<List<Material>> materials, boolean allowSpecial,
                              boolean autoMaterials, boolean enabled, boolean hidden) implements Recipe<RecipeInput> {
    private static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, BuildSwarm.ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, BuildSwarm.ID);
    public static final java.util.function.Supplier<RecipeType<StructureRecipe>> TYPE =
        TYPES.register("structure", () -> RecipeType.simple(BuildSwarm.id("structure")));

    private static final MapCodec<StructureRecipe> CODEC = RecordCodecBuilder.<StructureRecipe>mapCodec(instance -> instance.group(
        ResourceLocation.CODEC.optionalFieldOf("structure").forGetter(StructureRecipe::structure),
        Codec.STRING.optionalFieldOf("category").forGetter(StructureRecipe::category),
        Material.CODEC.listOf().optionalFieldOf("materials").forGetter(StructureRecipe::materials),
        Codec.BOOL.optionalFieldOf("allow_special_blocks", false).forGetter(StructureRecipe::allowSpecial),
        Codec.BOOL.optionalFieldOf("auto_materials", false).forGetter(StructureRecipe::autoMaterials),
        Codec.BOOL.optionalFieldOf("enabled", true).forGetter(StructureRecipe::enabled),
        Codec.BOOL.optionalFieldOf("hidden", false).forGetter(StructureRecipe::hidden)
    ).apply(instance, StructureRecipe::new)).validate(recipe -> {
        if (recipe.enabled() && !recipe.autoMaterials() && recipe.materials().isEmpty()) {
            return DataResult.error(() -> "Specify materials or set auto_materials to true for an enabled BuildSwarm recipe");
        }
        return DataResult.success(recipe);
    });
    private static final StreamCodec<RegistryFriendlyByteBuf, StructureRecipe> STREAM_CODEC =
        ByteBufCodecs.fromCodecWithRegistries(CODEC.codec());
    private static final java.util.function.Supplier<RecipeSerializer<StructureRecipe>> SERIALIZER =
        SERIALIZERS.register("structure", () -> new RecipeSerializer<StructureRecipe>() {
            @Override public MapCodec<StructureRecipe> codec() { return CODEC; }
            @Override public StreamCodec<RegistryFriendlyByteBuf, StructureRecipe> streamCodec() { return STREAM_CODEC; }
        });

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        SERIALIZERS.register(bus);
    }

    // Construction is matched by structure ID in the catalog, independently of crafting grids.
    @Override public boolean matches(RecipeInput input, Level level) { return false; }
    @Override public ItemStack assemble(RecipeInput input, HolderLookup.Provider registries) { return ItemStack.EMPTY; }
    @Override public boolean canCraftInDimensions(int width, int height) { return false; }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return ItemStack.EMPTY; }
    @Override public boolean isSpecial() { return true; }
    @Override public RecipeType<StructureRecipe> getType() { return TYPE.get(); }
    @Override public RecipeSerializer<StructureRecipe> getSerializer() { return SERIALIZER.get(); }
}
