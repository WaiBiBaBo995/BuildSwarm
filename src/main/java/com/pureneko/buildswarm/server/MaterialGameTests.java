package com.pureneko.buildswarm.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.Material;
import com.pureneko.buildswarm.data.StructureRecipe;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class MaterialGameTests {
    @GameTest(template="empty")
    public static void invalidNbtNeverRelaxesMaterialCosts(GameTestHelper h) {
        var lookup = h.getLevel().registryAccess();
        var item = JsonParser.parseString("{\"item\":\"minecraft:paper\",\"count\":2}").getAsJsonObject();
        h.assertTrue(Material.parse(item, lookup).components().isEmpty(), "An absent predicate is valid");
        item.addProperty("nbt", "{flag:1b,values:[I;1,2,3],nested:{text:'a b'}}");
        var material = Material.parse(item, lookup);
        var tag = material.components();
        h.assertTrue(tag.contains("flag", Tag.TAG_BYTE) && tag.contains("values", Tag.TAG_INT_ARRAY)
            && tag.getCompound("nested").getString("text").equals("a b"), "SNBT must preserve typed tags");
        h.assertTrue(Material.parse(material.json(lookup), lookup).equals(material), "JSON round trip");
        var saved = new CompoundTag();
        Material.writeList(saved, "Materials", List.of(material), lookup);
        h.assertTrue(Material.readList(saved, "Materials", lookup).equals(List.of(material)), "NBT round trip");

        for (JsonElement bad : JsonParser.parseString("[\"{broken:\",\"{} trailing\",\"[I;1]\",{},[],1,true,null]").getAsJsonArray()) {
            var invalid = item.deepCopy();
            invalid.add("nbt", bad);
            assertRejected(h, invalid, "SNBT");
        }
        item.add("components", new JsonObject());
        assertRejected(h, item, "components");
        item.remove("nbt");
        assertRejected(h, item, "components");
        h.succeed();
    }

    private static void assertRejected(GameTestHelper h, JsonObject item, String expected) {
        assertError(h, Material.CODEC.parse(JsonOps.INSTANCE, item), expected, item);
        var materials = new JsonArray();
        materials.add(item);
        var recipe = new JsonObject();
        recipe.add("materials", materials);
        for (boolean automatic : new boolean[]{false, true}) {
            recipe.addProperty("auto_materials", automatic);
            assertError(h, StructureRecipe.CODEC.parse(JsonOps.INSTANCE, recipe), expected, recipe);
        }
    }

    private static void assertError(GameTestHelper h, DataResult<?> result, String expected, JsonObject json) {
        h.assertTrue(result.error().map(error -> error.message().contains(expected) && error.message().contains("SNBT"))
            .orElse(false), "Expected an SNBT conversion or parsing error for " + json + ", got " + result);
    }
}
