package com.pureneko.buildswarm.data;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.*;

@lombok.Value @lombok.experimental.Accessors(fluent=true)
public class StructureCategory {
    ResourceLocation id;
    int order;
    List<ResourceLocation> structures;

    public ITextComponent title() {
        return new TextComponentTranslation("buildswarm.category."+(id==null?"uncategorized":id.toString().replace(':','.').replace('/','.')));
    }
    public NBTTagCompound save() {
        NBTTagCompound tag=new NBTTagCompound();
        tag.setString("id",id==null?"":id.toString());
        tag.setInteger("order",order);
        NBTTagList values=new NBTTagList();
        for(ResourceLocation value:structures) values.appendTag(new NBTTagString(value.toString()));
        tag.setTag("structures",values);
        return tag;
    }
    public static StructureCategory load(NBTTagCompound tag) {
        List<ResourceLocation> ids=new ArrayList<>();
        for(NBTBase value:tag.getTagList("structures",8)) ids.add(com.pureneko.buildswarm.BuildSwarm.requireId(((NBTTagString)value).getString()));
        String id=tag.getString("id");
        return new StructureCategory(id.isEmpty()?null:com.pureneko.buildswarm.BuildSwarm.requireId(id),tag.getInteger("order"),ids);
    }
}
