package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.StructureCategory;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CategorySuggestionsTest {
    private static Definition recipe(String id,String category) {
        return new Definition(ResourceLocation.parse(id),category,List.of(),List.of(),true,false);
    }

    @Test void mergesFileAndRecipeIdsWithoutDuplicatesAndUsesTheRecipeNamespace() {
        var buildings=ResourceLocation.parse("a:buildings");
        var groups=List.of(new StructureCategory(buildings,10,List.of()));
        var suggestions=CategorySuggestions.collect(groups,List.of(
            recipe("a:shed","buildings"),recipe("a:tower","other:castles"),
            recipe("b:shop","buildings"),recipe("b:hut",""),recipe("a:bad","bad group")));
        assertEquals(List.of(buildings,ResourceLocation.parse("other:castles"),ResourceLocation.parse("b:buildings")),
            suggestions.matching(""));
        assertEquals(List.of(buildings,ResourceLocation.parse("b:buildings")),suggestions.matching("ILD"));
        assertTrue(suggestions.matching("new_group").isEmpty());
    }

    @Test void tabCompletesOnlyPrefixesAndRespectsTheStructureNamespace() {
        var suggestions=CategorySuggestions.collect(List.of(),List.of(recipe("a:hut","buildings")));
        assertEquals("ings",suggestions.suffix("a:house","build"));
        assertEquals("ings",suggestions.suffix("b:house","a:build"));
        assertNull(suggestions.suffix("b:house","build"));
        assertNull(suggestions.suffix("a:house","ings"));
        assertNull(suggestions.suffix("a:house",""));
    }
}
