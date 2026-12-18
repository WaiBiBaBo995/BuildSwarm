package com.pureneko.buildswarm.client;

import com.google.common.collect.ImmutableList;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.StructureCategory;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import lombok.var;
import net.minecraft.util.ResourceLocation;

/** The editor can reuse both category files and groups declared only by recipes. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
class CategorySuggestions {
    List<ResourceLocation> ids;

    static CategorySuggestions collect(Collection<StructureCategory> groups,Collection<Definition> structures) {
        var ids=new LinkedHashSet<ResourceLocation>();
        for(var group:groups) if(group.id()!=null) ids.add(group.id());
        for(var structure:structures) {
            String category=structure.category();
            if(category.trim().isEmpty()) continue;
            var id=Legacy.id(category.contains(":")?category:structure.id().getNamespace()+":"+category);
            if(id!=null) ids.add(id);
        }
        return new CategorySuggestions(ImmutableList.copyOf(ids));
    }

    List<ResourceLocation> matching(String value) {
        String query=value.trim().toLowerCase(Locale.ROOT);
        return query.isEmpty()?ids:ids.stream().filter(id->id.toString().contains(query)).collect(Collectors.toList());
    }

    String suffix(String structureId,String value) {
        if(value.trim().isEmpty()) return null;
        var structure=Legacy.id(structureId.trim());
        String namespace=structure==null?"minecraft":structure.getNamespace();
        for(var id:ids) {
            String candidate=!value.contains(":")&&id.getNamespace().equals(namespace)?id.getPath():id.toString();
            if(candidate.startsWith(value)&&candidate.length()>value.length()) return candidate.substring(value.length());
        }
        return null;
    }
}
