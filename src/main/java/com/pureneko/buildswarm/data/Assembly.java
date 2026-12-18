package com.pureneko.buildswarm.data;

import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;

/** One assembly reference, in the same coordinate system as its cells. No block entity data. */
public record Assembly(ResourceLocation type, BlockPos origin, Direction facing, boolean mirrored,
                       Optional<ResourceLocation> finish) {
    public static final ResourceLocation WHEEL=ResourceLocation.parse("create:large_water_wheel");
    public static final ResourceLocation WHEEL_PART=ResourceLocation.parse("create:water_wheel_structure");

    public Assembly {
        origin=origin.immutable();
        facing=IEDummyAdapter.canonicalFacing(type,facing);
        if(type.equals(WHEEL)) facing=Direction.fromAxisAndDirection(facing.getAxis(),Direction.AxisDirection.POSITIVE);
    }

    public Assembly at(BlockPos offset,Rotation rotation) {
        return new Assembly(type,origin.rotate(rotation).offset(offset),rotation.rotate(facing),mirrored,finish);
    }

    public static List<Assembly> transform(List<Assembly> input,BlockPos offset,Rotation rotation) {
        if(input.isEmpty()) return List.of();
        return input.stream().map(a->a.at(offset,rotation)).toList();
    }

    public CompoundTag save() {
        var tag=new CompoundTag();
        tag.putString("type",type.toString());
        tag.putIntArray("at",new int[]{origin.getX(),origin.getY(),origin.getZ()});
        tag.putString("facing",facing.getName());
        tag.putBoolean("mirrored",mirrored);
        finish.ifPresent(id->tag.putString("finish",id.toString()));
        return tag;
    }

    private static ResourceLocation id(String name) {
        var value=ResourceLocation.tryParse(name);
        if(value==null||name.length()>256) throw invalid();
        return value;
    }

    public static Assembly load(CompoundTag tag) {
        var pos=tag.getIntArray("at");
        var direction=Direction.byName(tag.getString("facing"));
        if(pos.length!=3||direction==null) throw invalid();
        var result=new Assembly(id(tag.getString("type")),new BlockPos(pos[0],pos[1],pos[2]),direction,
            tag.getBoolean("mirrored"),tag.contains("finish")?Optional.of(id(tag.getString("finish"))):Optional.empty());
        if(!tag.equals(result.save())) throw invalid();
        return result;
    }

    public static void write(CompoundTag tag,List<Assembly> assemblies) {
        if(assemblies.isEmpty()) return;
        var list=new ListTag();
        for(var assembly:assemblies) list.add(assembly.save());
        tag.put("BuildSwarmAssemblies",list);
    }

    public static List<Assembly> read(CompoundTag tag) {
        if(!tag.contains("BuildSwarmAssemblies")) return List.of();
        var list=tag.getList("BuildSwarmAssemblies",Tag.TAG_COMPOUND);
        if(list.isEmpty()) throw invalid();
        var result=new ArrayList<Assembly>(list.size());
        for(var entry:list) {
            if(!(entry instanceof CompoundTag row)) throw invalid();
            result.add(load(row));
        }
        return List.copyOf(result);
    }

    private static UserMessageException invalid() { return new UserMessageException("machine.invalid"); }
}
