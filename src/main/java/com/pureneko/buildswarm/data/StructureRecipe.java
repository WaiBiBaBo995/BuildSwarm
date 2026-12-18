package com.pureneko.buildswarm.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.pureneko.buildswarm.BuildSwarm;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
public record StructureRecipe(Optional<Identifier> structure, Optional<String> category,
                              Optional<List<Material>> materials, boolean allowSpecial,
                              boolean autoMaterials, boolean enabled, boolean hidden) implements Recipe<RecipeInput> {
    private static final MapCodec<StructureRecipe> CODEC = RecordCodecBuilder.<StructureRecipe>mapCodec(instance -> instance.group(
        Identifier.CODEC.optionalFieldOf("structure").forGetter(StructureRecipe::structure),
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
    private static final RecipeType<StructureRecipe> TYPE = new RecipeType<>() {
        @Override public String toString() { return "buildswarm:structure"; }
    };
    private static final RecipeSerializer<StructureRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM_CODEC);

    public static void register() {
        var id = BuildSwarm.id("structure");
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.RECIPE_TYPE,id,TYPE);
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.RECIPE_SERIALIZER,id,SERIALIZER);
    }

    // Construction is matched by structure ID in the catalog, independently of crafting grids.
    @Override public boolean matches(RecipeInput input, Level level) { return false; }
    @Override public ItemStack assemble(RecipeInput input) { return ItemStack.EMPTY; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
    @Override public boolean isSpecial() { return true; }
    @Override public RecipeType<StructureRecipe> getType() { return TYPE; }
    @Override public RecipeSerializer<StructureRecipe> getSerializer() { return SERIALIZER; }
}
