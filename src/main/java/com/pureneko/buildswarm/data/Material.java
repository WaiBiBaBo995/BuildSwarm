package com.pureneko.buildswarm.data;

import com.google.gson.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.codecs.OptionalFieldCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.chat.Component;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.TagParser;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;

public record Material(String id, int count, CompoundTag components) {
    private record Fields(Optional<ResourceLocation> item, Optional<ResourceLocation> tag, int count, CompoundTag components) {}

    // DFU 6's optionalFieldOf silently treats a decoding error as an absent field.
    // Apply this at both levels so a bad NBT predicate cannot relax or remove a recipe cost.
    static class StrictOptionalField<A> extends OptionalFieldCodec<A> {
        private final String key;
        private final Codec<A> codec;

        StrictOptionalField(String key, Codec<A> codec) {
            super(key, codec);
            this.key = key;
            this.codec = codec;
        }

        @Override public <T> DataResult<Optional<A>> decode(DynamicOps<T> ops, MapLike<T> input) {
            T value = input.get(key);
            if (value != null) return codec.parse(ops, value).map(Optional::of);
            // JsonOps.get also returns null for a key whose value is explicitly null.
            if (hasKey(ops, input, key)) return DataResult.error(() -> "Invalid null for " + key);
            return DataResult.success(Optional.empty());
        }
    }

    private static <T> boolean hasKey(DynamicOps<T> ops, MapLike<T> input, String key) {
        T name = ops.createString(key);
        return input.entries().anyMatch(entry -> name.equals(entry.getFirst()));
    }

    // Typed SNBT preserves numeric widths and arrays when exporting JSON for a data pack.
    private static final Codec<CompoundTag> SNBT = Codec.STRING.comapFlatMap(text -> {
        try { return DataResult.success(TagParser.parseTag(text)); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) {
            return DataResult.error(ex::getMessage);
        }
    }, CompoundTag::toString);
    private static final MapCodec<Optional<CompoundTag>> NBT = new StrictOptionalField<>("nbt", SNBT) {
        @Override public <T> DataResult<Optional<CompoundTag>> decode(DynamicOps<T> ops, MapLike<T> input) {
            if (hasKey(ops, input, "components")) {
                return DataResult.error(() -> "Convert 'components' to 1.20.1 SNBT in the 'nbt' string");
            }
            return super.decode(ops, input).mapError(message -> "Expected an SNBT compound string in 'nbt': " + message);
        }
    };
    private static final Codec<Fields> FIELDS = RecordCodecBuilder.create(instance -> instance.group(
        ResourceLocation.CODEC.optionalFieldOf("item").forGetter(Fields::item),
        ResourceLocation.CODEC.optionalFieldOf("tag").forGetter(Fields::tag),
        Codec.intRange(1, 1_000_000).fieldOf("count").forGetter(Fields::count),
        NBT.xmap(value -> value.orElseGet(CompoundTag::new), tag -> tag.isEmpty() ? Optional.empty() : Optional.of(tag))
            .forGetter(Fields::components)
    ).apply(instance, Fields::new));
    public static final Codec<Material> CODEC = FIELDS.comapFlatMap(fields -> {
        if (fields.item().isPresent() == fields.tag().isPresent()) return DataResult.error(() -> "Specify exactly one of item or tag");
        if (fields.item().isPresent() && !BuiltInRegistries.ITEM.containsKey(fields.item().get())) {
            return DataResult.error(() -> "Unknown material: " + fields.item().get());
        }
        String id = fields.item().map(ResourceLocation::toString).orElseGet(() -> "#" + fields.tag().orElseThrow());
        return DataResult.success(new Material(id, fields.count(), fields.components()));
    }, material -> {
        boolean tag = material.id.startsWith("#");
        var id = ResourceLocation.parse(tag ? material.id.substring(1) : material.id);
        return new Fields(tag ? Optional.empty() : Optional.of(id), tag ? Optional.of(id) : Optional.empty(), material.count, material.components);
    });
    private static final Codec<List<Material>> LIST_CODEC = CODEC.listOf();

    public static void writeList(CompoundTag tag, String key, List<Material> materials, HolderLookup.Provider lookup) {
        var ops = NbtOps.INSTANCE;
        tag.put(key, LIST_CODEC.encodeStart(ops, materials).getOrThrow(false, message -> {}));
    }

    public static List<Material> readList(CompoundTag tag, String key, HolderLookup.Provider lookup) {
        // Previously saved blueprints stored one JSON string rather than an NBT list.
        if (tag.contains(key, Tag.TAG_STRING)) {
            var ops = JsonOps.INSTANCE;
            return LIST_CODEC.parse(ops, JsonParser.parseString(tag.getString(key))).getOrThrow(false, message -> {});
        }
        if (!tag.contains(key, Tag.TAG_LIST)) throw new IllegalArgumentException("Missing material list: " + key);
        return LIST_CODEC.parse(NbtOps.INSTANCE, tag.get(key)).getOrThrow(false, message -> {});
    }

    public Component displayName() {
        if (!id.startsWith("#")) return icon().getHoverName();
        var tag = ResourceLocation.parse(id.substring(1));
        return Component.translatableWithFallback("tag.item." + tag.getNamespace() + "." + tag.getPath().replace('/', '.'),
            Definition.readablePath(tag.getPath()));
    }
    public Material {
        if (count <= 0 || count > 1000000) throw new IllegalArgumentException("Material count out of bounds");
    }
    public boolean matches(ItemStack stack) {
        if (stack.isEmpty()) return false;
        boolean item = id.startsWith("#") ? stack.is(TagKey.create(Registries.ITEM, ResourceLocation.parse(id.substring(1)))) : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(id);
        if (!item) return false;
        return components.isEmpty() || net.minecraft.nbt.NbtUtils.compareNbt(components, stack.getTag(), false);
    }
    public ItemStack icon() {
        Item item;
        if (id.startsWith("#")) {
            var values = BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, ResourceLocation.parse(id.substring(1))));
            item = values.flatMap(v -> v.stream().findFirst()).map(Holder::value).orElse(Items.BARRIER);
        } else item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        var stack = new ItemStack(item, Math.min(count, 64)); if (!components.isEmpty()) stack.setTag(components.copy()); return stack;
    }
    public List<ItemStack> alternatives() {
        if(!id.startsWith("#")) return List.of(icon().copyWithCount(count));
        var tag=BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM,ResourceLocation.parse(id.substring(1))));
        if(tag.isEmpty()) return List.of(icon());
        return tag.get().stream().map(holder->{ var stack=new ItemStack(holder.value(),count); if (!components.isEmpty()) stack.setTag(components.copy()); return stack; }).toList();
    }
    public static Material parse(JsonObject obj, HolderLookup.Provider lookup) {
        return CODEC.parse(JsonOps.INSTANCE, obj).getOrThrow(false, message -> {});
    }
    public JsonObject json(HolderLookup.Provider lookup) {
        return CODEC.encodeStart(JsonOps.INSTANCE, this).getOrThrow(false, message -> {}).getAsJsonObject();
    }
    public static Material exact(ItemStack stack) { return new Material(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), stack.hasTag() ? stack.getTag().copy() : new CompoundTag()); }
}
