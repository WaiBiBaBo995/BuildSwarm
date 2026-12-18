package com.pureneko.buildswarm.data;

import com.google.gson.*;
import java.util.*;
import net.minecraft.init.Items;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.*;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

/** Keep the legacy item subtype in the material identity, including when the editor changes quantities. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
public class Material {
    String id;
    int count;
    NBTTagCompound components;

    public Material(String id,int count,NBTTagCompound components) {
        if(count<1 || count>1000000) throw new IllegalArgumentException("Invalid material count");
        this.id=id; this.count=count; this.components=Objects.requireNonNull(components);
    }
    private String itemId() { return id.split("@",2)[0]; }
    private int meta() { return id.contains("@") ? Integer.parseInt(id.substring(id.indexOf('@')+1)) : 0; }
    private String ore() { return id.equals("#minecraft:planks") ? "plankWood" : id.substring(1); }
    public static Material exact(ItemStack stack) {
        if(stack.isEmpty()) throw new IllegalArgumentException("Empty material");
        String key=stack.getItem().getRegistryName().toString();
        if(stack.getItemDamage()!=0) key+="@"+stack.getItemDamage();
        return new Material(key,stack.getCount(),stack.hasTagCompound()?stack.getTagCompound().copy():new NBTTagCompound());
    }
    public boolean matches(ItemStack stack) {
        if(stack.isEmpty()) return false;
        if(id.startsWith("#")) {
            if(OreDictionary.getOres(ore(),false).stream().noneMatch(ore->OreDictionary.itemMatches(ore,stack,false))) return false;
        } else if(!itemId().equals(stack.getItem().getRegistryName().toString()) || stack.getItemDamage()!=meta()) return false;
        return components.isEmpty() || NBTUtil.areNBTEquals(components,stack.getTagCompound(),false);
    }
    public ITextComponent displayName() {
        return id.startsWith("#") ? new TextComponentString(ore()) : icon().getTextComponent();
    }
    private ItemStack decorate(ItemStack source) {
        ItemStack stack=source.copy(); stack.setCount(count);
        if(stack.getMetadata()==OreDictionary.WILDCARD_VALUE) stack.setItemDamage(0);
        if(!components.isEmpty()) stack.setTagCompound(components.copy());
        return stack;
    }
    public List<ItemStack> alternatives() {
        if(!id.startsWith("#")) {
            Item item=ForgeRegistries.ITEMS.getValue(com.pureneko.buildswarm.BuildSwarm.requireId(itemId()));
            return Collections.singletonList(decorate(new ItemStack(item==null?Item.getItemFromBlock(net.minecraft.init.Blocks.BARRIER):item,1,meta())));
        }
        List<ItemStack> choices=new ArrayList<>();
        for(ItemStack stack:OreDictionary.getOres(ore(),false)) choices.add(decorate(stack));
        return choices;
    }
    public ItemStack icon() {
        List<ItemStack> choices=alternatives();
        if(choices.isEmpty()) return new ItemStack(Item.getItemFromBlock(net.minecraft.init.Blocks.BARRIER));
        ItemStack result=choices.get(0);
        result.setCount(Math.min(count,64));
        return result;
    }
    public static Material parse(JsonObject obj) {
        if(obj.has("item")==obj.has("tag") || obj.has("components")) throw new IllegalArgumentException("Expected one item or ore tag");
        String key;
        if(obj.has("item")) {
            ResourceLocation id=com.pureneko.buildswarm.BuildSwarm.requireId(obj.get("item").getAsString());
            if(!ForgeRegistries.ITEMS.containsKey(id)||ForgeRegistries.ITEMS.getValue(id)==Items.AIR) throw new IllegalArgumentException("Missing item "+id);
            int damage=obj.has("data")?obj.get("data").getAsInt():0;
            if(damage<0 || damage>=OreDictionary.WILDCARD_VALUE) throw new IllegalArgumentException("Invalid metadata");
            key=id.toString()+(damage>0?"@"+damage:"");
        } else key="#"+obj.get("tag").getAsString();
        try {
            NBTTagCompound nbt=obj.has("nbt")?JsonToNBT.getTagFromJson(obj.get("nbt").getAsString()):new NBTTagCompound();
            return new Material(key,obj.get("count").getAsInt(),nbt);
        } catch(NBTException e) { throw new IllegalArgumentException("Invalid material NBT",e); }
    }
    public JsonObject json() {
        JsonObject obj=new JsonObject();
        if(id.startsWith("#")) obj.addProperty("tag",id.substring(1));
        else { obj.addProperty("item",itemId()); if(meta()!=0) obj.addProperty("data",meta()); }
        obj.addProperty("count",count);
        if(!components.isEmpty()) obj.addProperty("nbt",components.toString());
        return obj;
    }
    public static void writeList(NBTTagCompound tag,String key,List<Material> materials) {
        NBTTagList list=new NBTTagList();
        for(Material material:materials) {
            NBTTagCompound t=new NBTTagCompound();
            t.setString("id",material.id); t.setInteger("count",material.count);
            if(!material.components.isEmpty()) t.setTag("nbt",material.components.copy());
            list.appendTag(t);
        }
        tag.setTag(key,list);
    }
    public static List<Material> readList(NBTTagCompound tag,String key) {
        if(!tag.hasKey(key,9)) throw new IllegalArgumentException("Missing material list");
        List<Material> result=new ArrayList<>();
        for(NBTBase entry:tag.getTagList(key,10)) {
            NBTTagCompound t=(NBTTagCompound)entry;
            result.add(new Material(t.getString("id"),t.getInteger("count"),t.getCompoundTag("nbt")));
        }
        return result;
    }
}
