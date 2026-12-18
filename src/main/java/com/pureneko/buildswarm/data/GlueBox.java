package com.pureneko.buildswarm.data;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

/** Inclusive endpoints. No foreign entity NBT or UUIDs are accepted. */
public record GlueBox(BlockPos min,BlockPos max) {
    public GlueBox at(BlockPos offset,Rotation rotation) {
        var a=min.rotate(rotation).offset(offset);
        var b=max.rotate(rotation).offset(offset);
        return new GlueBox(BlockPos.min(a,b),BlockPos.max(a,b));
    }
    public AABB bounds() { return AABB.encapsulatingFullBlocks(min,max); }
    public static void write(CompoundTag root,List<GlueBox> boxes) {
        if(boxes.isEmpty()) return;
        var list=new ListTag();
        for(var box:boxes) {
            var a=box.min; var b=box.max;
            list.add(new IntArrayTag(new int[]{a.getX(),a.getY(),a.getZ(),b.getX(),b.getY(),b.getZ()}));
        }
        root.put("glue",list);
    }
    public static List<GlueBox> read(CompoundTag root) {
        if(!root.contains("glue")) return List.of();
        var list=root.getList("glue",Tag.TAG_INT_ARRAY);
        if(list.size()>2048) throw new IllegalArgumentException("Too many bonds");
        var boxes=new ArrayList<GlueBox>();
        for(int i=0;i<list.size();i++) {
            var p=list.getIntArray(i);
            if(p.length!=6) throw new IllegalArgumentException("Invalid bond");
            var a=new BlockPos(p[0],p[1],p[2]);
            var b=new BlockPos(p[3],p[4],p[5]);
            boxes.add(new GlueBox(BlockPos.min(a,b),BlockPos.max(a,b)));
        }
        return List.copyOf(boxes);
    }
}
