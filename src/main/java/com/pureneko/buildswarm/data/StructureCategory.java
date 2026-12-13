package com.pureneko.buildswarm.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public record StructureCategory(ResourceLocation id, int order, List<ResourceLocation> structures) {
    public static final Codec<Fields> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Codec.INT.optionalFieldOf("order", 0).forGetter(Fields::order),
        ResourceLocation.CODEC.listOf().fieldOf("structures").forGetter(Fields::structures)
    ).apply(instance, Fields::new));

    public record Fields(int order, List<ResourceLocation> structures) {}

    public Component title() {
        return id == null ? Component.translatable("buildswarm.category.uncategorized")
            : Component.translatableWithFallback("buildswarm.category." + id.toLanguageKey(), Definition.readablePath(id.getPath()));
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putInt("order", order);
        var members = new ListTag();
        for (var member : structures) members.add(StringTag.valueOf(member.toString()));
        tag.put("structures", members);
        return tag;
    }

    public static StructureCategory load(CompoundTag tag) {
        var members = tag.getList("structures", Tag.TAG_STRING).stream()
            .map(value -> ResourceLocation.parse(value.getAsString())).toList();
        return new StructureCategory(ResourceLocation.parse(tag.getString("id")), tag.getInt("order"), members);
    }
}
