package com.pureneko.buildswarm.util;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.item.ItemStack;

/** Keep persistent data, item snapshots and network messages on vanilla codecs. */
public final class TagIO {
    private TagIO() {}

    public static boolean hasUUID(CompoundTag tag, String key) {
        return tag.read(key, UUIDUtil.CODEC).isPresent();
    }

    public static UUID getUUID(CompoundTag tag, String key) {
        return tag.read(key, UUIDUtil.CODEC).orElseThrow(() -> new IllegalArgumentException("Missing UUID " + key));
    }

    public static void putUUID(CompoundTag tag, String key, UUID value) {
        tag.store(key, UUIDUtil.CODEC, value);
    }

    public static UUID loadUUID(Tag tag) {
        return UUIDUtil.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
    }

    public static Tag createUUID(UUID value) {
        return UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, value).getOrThrow();
    }

    public static CompoundTag save(ItemStack stack, HolderLookup.Provider lookup) {
        return (CompoundTag) ItemStack.CODEC.encodeStart(lookup.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
    }

    public static ItemStack parseOptional(HolderLookup.Provider lookup, Tag tag) {
        return ItemStack.OPTIONAL_CODEC.parse(lookup.createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(ItemStack.EMPTY);
    }

    public static String toJson(Component component, HolderLookup.Provider lookup) {
        return ComponentSerialization.CODEC.encodeStart(lookup.createSerializationContext(JsonOps.INSTANCE), component).getOrThrow().toString();
    }

    public static Component fromJson(String json, HolderLookup.Provider lookup) {
        return ComponentSerialization.CODEC.parse(lookup.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json)).getOrThrow();
    }
}
