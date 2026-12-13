package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.StructureCategory;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;

/** The editor can reuse both category files and groups declared only by recipes. */
record CategorySuggestions(List<ResourceLocation> ids) {
    static CategorySuggestions collect(Collection<StructureCategory> groups,Collection<Definition> structures) {
        var ids=new LinkedHashSet<ResourceLocation>();
        for(var group:groups) if(group.id()!=null) ids.add(group.id());
        for(var structure:structures) {
            String category=structure.category();
            if(category.isBlank()) continue;
            var id=ResourceLocation.tryParse(category.contains(":")?category:structure.id().getNamespace()+":"+category);
            if(id!=null) ids.add(id);
        }
        return new CategorySuggestions(List.copyOf(ids));
    }

    List<ResourceLocation> matching(String value) {
        String query=value.strip().toLowerCase(Locale.ROOT);
        return query.isEmpty()?ids:ids.stream().filter(id->id.toString().contains(query)).toList();
    }

    String suffix(String structureId,String value) {
        if(value.isBlank()) return null;
        var structure=ResourceLocation.tryParse(structureId.strip());
        String namespace=structure==null?"minecraft":structure.getNamespace();
        for(var id:ids) {
            String candidate=!value.contains(":")&&id.getNamespace().equals(namespace)?id.getPath():id.toString();
            if(candidate.startsWith(value)&&candidate.length()>value.length()) return candidate.substring(value.length());
        }
        return null;
    }
}
