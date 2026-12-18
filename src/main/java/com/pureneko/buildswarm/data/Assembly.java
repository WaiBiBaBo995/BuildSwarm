package com.pureneko.buildswarm.data;

import lombok.var;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;

/** One assembly reference, in the same coordinate system as its cells. No block entity data. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
public class Assembly {
    ResourceLocation type;
    BlockPos origin;
    EnumFacing facing;
    boolean mirrored;
    Optional<ResourceLocation> finish;
    public static final ResourceLocation WHEEL=new ResourceLocation("create:large_water_wheel");
    public static final ResourceLocation WHEEL_PART=new ResourceLocation("create:water_wheel_structure");

    public Assembly(ResourceLocation type,BlockPos origin,EnumFacing facing,boolean mirrored,Optional<ResourceLocation> finish) {
        origin=origin.toImmutable();
        facing=IEDummyAdapter.canonicalFacing(type,facing);
        if(type.equals(WHEEL)) facing=EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.POSITIVE,facing.getAxis());
        this.type=type; this.origin=origin; this.facing=facing; this.mirrored=mirrored; this.finish=finish;
    }

    public Assembly at(BlockPos offset,Rotation rotation) {
        return new Assembly(type,origin.rotate(rotation).add(offset),rotation.rotate(facing),mirrored,finish);
    }

    public static List<Assembly> transform(List<Assembly> input,BlockPos offset,Rotation rotation) {
        if(input.isEmpty()) return com.google.common.collect.ImmutableList.of();
        return input.stream().map(a->a.at(offset,rotation)).collect(java.util.stream.Collectors.toList());
    }

    public NBTTagCompound save() {
        var tag=new NBTTagCompound();
        tag.setString("type",type.toString());
        tag.setIntArray("at",new int[]{origin.getX(),origin.getY(),origin.getZ()});
        tag.setString("facing",facing.getName());
        tag.setBoolean("mirrored",mirrored);
        finish.ifPresent(id->tag.setString("finish",id.toString()));
        return tag;
    }

    private static ResourceLocation id(String name) {
        var value=com.pureneko.buildswarm.BuildSwarm.parse(name);
        if(value==null||name.length()>256) throw invalid();
        return value;
    }

    public static Assembly load(NBTTagCompound tag) {
        var pos=tag.getIntArray("at");
        var direction=EnumFacing.byName(tag.getString("facing"));
        if(pos.length!=3||direction==null) throw invalid();
        var result=new Assembly(id(tag.getString("type")),new BlockPos(pos[0],pos[1],pos[2]),direction,
            tag.getBoolean("mirrored"),tag.hasKey("finish")?Optional.of(id(tag.getString("finish"))):Optional.empty());
        if(!tag.equals(result.save())) throw invalid();
        return result;
    }

    public static void write(NBTTagCompound tag,List<Assembly> assemblies) {
        if(assemblies.isEmpty()) return;
        var list=new NBTTagList();
        for(var assembly:assemblies) list.appendTag(assembly.save());
        tag.setTag("BuildSwarmAssemblies",list);
    }

    public static List<Assembly> read(NBTTagCompound tag) {
        if(!tag.hasKey("BuildSwarmAssemblies")) return com.google.common.collect.ImmutableList.of();
        var list=tag.getTagList("BuildSwarmAssemblies",net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND);
        if(list.isEmpty()) throw invalid();
        var result=new ArrayList<Assembly>(list.tagCount());
        for(var entry:list) {
            if(!(entry instanceof NBTTagCompound)) throw invalid();
            result.add(load((NBTTagCompound)entry));
        }
        return com.google.common.collect.ImmutableList.copyOf(result);
    }

    private static UserMessageException invalid() { return new UserMessageException("machine.invalid"); }
}
