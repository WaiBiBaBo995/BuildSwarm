package com.pureneko.buildswarm.data;

import com.google.gson.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.chat.Component;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;

public record Material(String id, int count, DataComponentPatch components) {
    private record Fields(Optional<Identifier> item, Optional<Identifier> tag, int count, DataComponentPatch components) {}
    private static final Codec<Fields> FIELDS = RecordCodecBuilder.create(instance -> instance.group(
        Identifier.CODEC.optionalFieldOf("item").forGetter(Fields::item),
        Identifier.CODEC.optionalFieldOf("tag").forGetter(Fields::tag),
        Codec.intRange(1, 1_000_000).fieldOf("count").forGetter(Fields::count),
        DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(Fields::components)
    ).apply(instance, Fields::new));
    public static final Codec<Material> CODEC = FIELDS.comapFlatMap(fields -> {
        if (fields.item().isPresent() == fields.tag().isPresent()) return DataResult.error(() -> "Specify exactly one of item or tag");
        if (fields.item().isPresent() && !BuiltInRegistries.ITEM.containsKey(fields.item().get())) {
            return DataResult.error(() -> "Unknown material: " + fields.item().get());
        }
        String id = fields.item().map(Identifier::toString).orElseGet(() -> "#" + fields.tag().orElseThrow());
        return DataResult.success(new Material(id, fields.count(), fields.components()));
    }, material -> {
        boolean tag = material.id.startsWith("#");
        var id = Identifier.parse(tag ? material.id.substring(1) : material.id);
        return new Fields(tag ? Optional.empty() : Optional.of(id), tag ? Optional.of(id) : Optional.empty(), material.count, material.components);
    });
    private static final Codec<List<Material>> LIST_CODEC = CODEC.listOf();

    public static void writeList(CompoundTag tag, String key, List<Material> materials, HolderLookup.Provider lookup) {
        var ops = lookup.createSerializationContext(NbtOps.INSTANCE);
        tag.put(key, LIST_CODEC.encodeStart(ops, materials).getOrThrow());
    }

    public static List<Material> readList(CompoundTag tag, String key, HolderLookup.Provider lookup) {
        // Previously saved blueprints stored one JSON string rather than an NBT list.
        if ((tag.get(key) instanceof net.minecraft.nbt.StringTag)) {
            var ops = lookup.createSerializationContext(JsonOps.INSTANCE);
            return LIST_CODEC.parse(ops, JsonParser.parseString(tag.getStringOr(key, ""))).getOrThrow();
        }
        if (!(tag.get(key) instanceof net.minecraft.nbt.ListTag)) throw new IllegalArgumentException("Missing material list: " + key);
        return LIST_CODEC.parse(lookup.createSerializationContext(NbtOps.INSTANCE), tag.get(key)).getOrThrow();
    }

    public Component displayName() {
        if (!id.startsWith("#")) return icon().getHoverName();
        var tag = Identifier.parse(id.substring(1));
        return Component.translatableWithFallback("tag.item." + tag.getNamespace() + "." + tag.getPath().replace('/', '.'),
            Definition.readablePath(tag.getPath()));
    }
    public Material {
        if (count <= 0 || count > 1000000) throw new IllegalArgumentException("Material count out of bounds");
    }
    public boolean matches(ItemStack stack) {
        if (stack.isEmpty()) return false;
        boolean item = id.startsWith("#") ? stack.is(TagKey.create(Registries.ITEM, Identifier.parse(id.substring(1)))) : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(id);
        if (!item) return false;
        var changes = components.split();
        for (var added : changes.added())
            if (!Objects.equals(stack.get(added.type()),added.value())) return false;
        for (var removed : changes.removed()) if (stack.has(removed)) return false;
        return true;
    }
    public ItemStack icon() {
        Item item;
        if (id.startsWith("#")) {
            var values = BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, Identifier.parse(id.substring(1))));
            item = values.flatMap(v -> v.stream().findFirst()).map(Holder::value).orElse(Items.BARRIER);
        } else item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
        var stack = new ItemStack(item, Math.min(count, 64)); stack.applyComponents(components); return stack;
    }
    public List<ItemStack> alternatives() {
        if(!id.startsWith("#")) return List.of(icon().copyWithCount(count));
        var tag=BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM,Identifier.parse(id.substring(1))));
        if(tag.isEmpty()) return List.of(icon());
        return tag.get().stream().map(holder->{ var stack=new ItemStack(holder.value(),count); stack.applyComponents(components); return stack; }).toList();
    }
    public static Material parse(JsonObject obj, HolderLookup.Provider lookup) {
        return CODEC.parse(lookup.createSerializationContext(JsonOps.INSTANCE), obj).getOrThrow();
    }
    public JsonObject json(HolderLookup.Provider lookup) {
        return CODEC.encodeStart(lookup.createSerializationContext(JsonOps.INSTANCE), this).getOrThrow().getAsJsonObject();
    }
    public static Material exact(ItemStack stack) { return new Material(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), stack.getComponentsPatch()); }
}
