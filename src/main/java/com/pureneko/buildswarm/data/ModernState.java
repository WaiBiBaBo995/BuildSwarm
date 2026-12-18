package com.pureneko.buildswarm.data;

import com.pureneko.buildswarm.BuildSwarm;
import java.util.*;
import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;

/** Exact, reversible translations for flattened blocks. Unknown properties never silently fall back to air. */
public final class ModernState {
    private static final Map<String,IBlockState> NAMES=new HashMap<>();
    private static final Map<IBlockState,String> STATES=new IdentityHashMap<>();
    private static final Map<String,IBlockState[]> SLABS=new HashMap<>();
    private static final Map<IBlockState,String> SLAB_NAMES=new IdentityHashMap<>();
    private static final String[] SLAB_TYPES={"bottom","top","double"};
    private static final String[] WOOD={"oak","spruce","birch","jungle","acacia","dark_oak"};
    static {
        aliases(Blocks.STONE,"stone","granite","polished_granite","diorite","polished_diorite","andesite","polished_andesite");
        aliases(Blocks.STONEBRICK,"stone_bricks","mossy_stone_bricks","cracked_stone_bricks","chiseled_stone_bricks");
        aliases(Blocks.PRISMARINE,"prismarine","prismarine_bricks","dark_prismarine");
        aliases(Blocks.SAND,"sand","red_sand");
        aliases(Blocks.DIRT,"dirt","coarse_dirt");
        aliases(Blocks.SANDSTONE,"sandstone","chiseled_sandstone","cut_sandstone");
        aliases(Blocks.RED_SANDSTONE,"red_sandstone","chiseled_red_sandstone","cut_red_sandstone");
        aliases(Blocks.QUARTZ_BLOCK,"quartz_block","chiseled_quartz_block");
        aliases(Blocks.BRICK_BLOCK,"bricks");
        aliases(Blocks.HARDENED_CLAY,"terracotta");
        aliases(Blocks.NETHER_BRICK,"nether_bricks");
        aliases(Blocks.RED_NETHER_BRICK,"red_nether_bricks");
        aliases(Blocks.END_BRICKS,"end_stone_bricks");
        aliases(Blocks.MAGMA,"magma_block");
        aliases(Blocks.SNOW,"snow_block");
        aliases(Blocks.WEB,"cobweb");
        aliases(Blocks.SLIME_BLOCK,"slime_block");
        aliases(Blocks.GRASS_PATH,"dirt_path");
        aliases(Blocks.MELON_BLOCK,"melon");
        alias(Blocks.DOUBLE_STONE_SLAB,8,"smooth_stone");
        String[] stone={"smooth_stone","sandstone","petrified_oak","cobblestone","brick","stone_brick","nether_brick","quartz"};
        for(int i=0;i<stone.length;i++) slab(Blocks.STONE_SLAB,Blocks.DOUBLE_STONE_SLAB,stone[i],i);
        for(int i=0;i<WOOD.length;i++) slab(Blocks.WOODEN_SLAB,Blocks.DOUBLE_WOODEN_SLAB,WOOD[i],i);
        slab(Blocks.STONE_SLAB2,Blocks.DOUBLE_STONE_SLAB2,"red_sandstone",0);
        slab(Blocks.PURPUR_SLAB,Blocks.PURPUR_DOUBLE_SLAB,"purpur",0);
        SLABS.put("minecraft:smooth_quartz_slab",SLABS.get("minecraft:quartz_slab"));
        String[] colors={"white","orange","magenta","light_blue","yellow","lime","pink","gray","light_gray","cyan","purple","blue","brown","green","red","black"};
        for(int i=0;i<colors.length;i++) {
            alias(Blocks.WOOL,i,colors[i]+"_wool");
            alias(Blocks.CARPET,i,colors[i]+"_carpet");
            alias(Blocks.STAINED_HARDENED_CLAY,i,colors[i]+"_terracotta");
            alias(Blocks.STAINED_GLASS,i,colors[i]+"_stained_glass");
            alias(Blocks.CONCRETE,i,colors[i]+"_concrete");
            alias(Blocks.CONCRETE_POWDER,i,colors[i]+"_concrete_powder");
        }
        for(int i=0;i<WOOD.length;i++) alias(Blocks.PLANKS,i,WOOD[i]+"_planks");
    }
    private static void slab(Block single,Block both,String material,int meta) {
        String name="minecraft:"+material+"_slab";
        IBlockState[] variants={single.getStateFromMeta(meta),single.getStateFromMeta(meta|8),both.getStateFromMeta(meta)};
        SLABS.put(name,variants);
        for(IBlockState state:variants) SLAB_NAMES.put(state,name);
    }
    private static void aliases(Block block,String... names) {
        for(int i=0;i<names.length;i++) alias(block,i,names[i]);
    }
    private static void alias(Block block,int meta,String name) {
        IBlockState state=block.getStateFromMeta(meta);
        NAMES.put("minecraft:"+name,state);
        STATES.put(state,"minecraft:"+name);
    }
    private static <T extends Comparable<T>> IBlockState set(IBlockState state,IProperty<T> key,String raw) {
        com.google.common.base.Optional<T> value=key.parseValue(raw);
        if(!value.isPresent()) throw new IllegalArgumentException("Invalid "+key.getName()+"="+raw);
        return state.withProperty(key,value.get());
    }
    public static IBlockState read(NBTTagCompound tag) {
        String name=tag.getString("Name");
        ResourceLocation id=BuildSwarm.parse(name);
        if(id==null || !name.equals(id.toString()) || tag.getSize()!=(tag.hasKey("Properties",10)?2:1))
            throw new IllegalArgumentException("Invalid block state "+name);
        NBTTagCompound props=tag.getCompoundTag("Properties");
        IBlockState mapped=NAMES.get(name);
        if(mapped!=null && props.isEmpty()) return mapped;
        if(name.equals("minecraft:smooth_quartz") && props.isEmpty()) return Blocks.QUARTZ_BLOCK.getDefaultState();
        if(SLABS.containsKey(name) && !props.hasKey("half")) {
            String type=props.hasKey("type")?props.getString("type"):"bottom";
            for(String key:props.getKeySet()) if(!key.equals("type")&&!(key.equals("waterlogged")&&props.getString(key).equals("false")))
                throw new IllegalArgumentException("Invalid slab state");
            for(int i=0;i<SLAB_TYPES.length;i++) if(SLAB_TYPES[i].equals(type)) return SLABS.get(name)[i];
            throw new IllegalArgumentException("Invalid slab type");
        }
        for(int i=0;i<WOOD.length;i++) if(name.equals("minecraft:"+WOOD[i]+"_log")) {
            String axis=props.getString("axis");
            int bits="y".equals(axis)?0:"x".equals(axis)?4:"z".equals(axis)?8:-1;
            if(bits<0 || props.getSize()!=1) throw new IllegalArgumentException("Invalid log axis");
            return (i<4?Blocks.LOG:Blocks.LOG2).getStateFromMeta((i&3)|bits);
        }
        if(!Block.REGISTRY.containsKey(id)) throw new IllegalArgumentException("Unknown block "+name);
        Block block=Block.REGISTRY.getObject(id);
        IBlockState state=block.getDefaultState();
        for(String key:props.getKeySet()) {
            IProperty<?> property=block.getBlockState().getProperty(key);
            if(property==null && key.equals("waterlogged") && props.getString(key).equals("false")) continue;
            if(property==null || !props.hasKey(key,8)) throw new IllegalArgumentException("Invalid property "+key);
            state=set(state,property,props.getString(key));
        }
        return state;
    }
    public static NBTTagCompound write(IBlockState state) {
        NBTTagCompound tag=new NBTTagCompound();
        String name=STATES.get(state);
        if(name!=null) { tag.setString("Name",name); return tag; }
        Block block=state.getBlock();
        if(block==Blocks.LOG||block==Blocks.LOG2) {
            int meta=block.getMetaFromState(state);
            if((meta&12)!=12) {
                tag.setString("Name","minecraft:"+WOOD[(meta&3)+(block==Blocks.LOG?0:4)]+"_log");
                NBTTagCompound properties=new NBTTagCompound();
                properties.setString("axis",(meta&12)==0?"y":(meta&12)==4?"x":"z");
                tag.setTag("Properties",properties);
                return tag;
            }
        }
        if(SLAB_NAMES.containsKey(state)) {
            String slab=SLAB_NAMES.get(state);
            tag.setString("Name",slab);
            NBTTagCompound properties=new NBTTagCompound();
            IBlockState[] variants=SLABS.get(slab);
            properties.setString("type",SLAB_TYPES[variants[0]==state?0:variants[1]==state?1:2]);
            properties.setString("waterlogged","false");
            tag.setTag("Properties",properties);
            return tag;
        }
        NBTUtil.writeBlockState(tag,state);
        if(block instanceof net.minecraft.block.BlockStairs) tag.getCompoundTag("Properties").setString("waterlogged","false");
        return tag;
    }
}
