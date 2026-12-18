package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.StructureCategory;
import java.util.Arrays;
import lombok.var;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CategorySuggestionsTest {
    private static Definition recipe(String id,String category) {
        return new Definition(Legacy.id(id),category,Arrays.asList(),Arrays.asList(),true,false);
    }

    @Test void mergesFileAndRecipeIdsWithoutDuplicatesAndUsesTheRecipeNamespace() {
        var buildings=new ResourceLocation("a","buildings");
        var groups=Arrays.asList(new StructureCategory(buildings,10,Arrays.asList()));
        var suggestions=CategorySuggestions.collect(groups,Arrays.asList(
            recipe("a:shed","buildings"),recipe("a:tower","other:castles"),
            recipe("b:shop","buildings"),recipe("b:hut",""),recipe("a:bad","bad group")));
        assertEquals(Arrays.asList(buildings,new ResourceLocation("other:castles"),new ResourceLocation("b","buildings")),
            suggestions.matching(""));
        assertEquals(Arrays.asList(buildings,new ResourceLocation("b","buildings")),suggestions.matching("ILD"));
        assertTrue(suggestions.matching("new_group").isEmpty());
    }

    @Test void tabCompletesOnlyPrefixesAndRespectsTheStructureNamespace() {
        var suggestions=CategorySuggestions.collect(Arrays.asList(),Arrays.asList(recipe("a:hut","buildings")));
        assertEquals("ings",suggestions.suffix("a:house","build"));
        assertEquals("ings",suggestions.suffix("b:house","a:build"));
        assertNull(suggestions.suffix("b:house","build"));
        assertNull(suggestions.suffix("a:house","ings"));
        assertNull(suggestions.suffix("a:house",""));
    }
}
