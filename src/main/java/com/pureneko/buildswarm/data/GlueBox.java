package com.pureneko.buildswarm.data;

import lombok.var;
import java.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.AxisAlignedBB;

/** Inclusive endpoints. No foreign entity NBT or UUIDs are accepted. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
public class GlueBox {
    BlockPos min;
    BlockPos max;
    public GlueBox at(BlockPos offset,Rotation rotation) {
        var a=min.rotate(rotation).add(offset);
        var b=max.rotate(rotation).add(offset);
        return new GlueBox(Placement.minimum(a,b),Placement.maximum(a,b));
    }
    public AxisAlignedBB bounds() { return new AxisAlignedBB(min.getX(),min.getY(),min.getZ(),max.getX()+1.0,max.getY()+1.0,max.getZ()+1.0); }
    public static void write(NBTTagCompound root,List<GlueBox> boxes) {
        if(boxes.isEmpty()) return;
        var list=new NBTTagList();
        for(var box:boxes) {
            var a=box.min; var b=box.max;
            list.appendTag(new NBTTagIntArray(new int[]{a.getX(),a.getY(),a.getZ(),b.getX(),b.getY(),b.getZ()}));
        }
        root.setTag("glue",list);
    }
    public static List<GlueBox> read(NBTTagCompound root) {
        if(!root.hasKey("glue")) return com.google.common.collect.ImmutableList.of();
        var list=root.getTagList("glue",net.minecraftforge.common.util.Constants.NBT.TAG_INT_ARRAY);
        if(list.tagCount()>2048) throw new IllegalArgumentException("Too many bonds");
        var boxes=new ArrayList<GlueBox>();
        for(int i=0;i<list.tagCount();i++) {
            var p=list.getIntArrayAt(i);
            if(p.length!=6) throw new IllegalArgumentException("Invalid bond");
            var a=new BlockPos(p[0],p[1],p[2]);
            var b=new BlockPos(p[3],p[4],p[5]);
            boxes.add(new GlueBox(Placement.minimum(a,b),Placement.maximum(a,b)));
        }
        return com.google.common.collect.ImmutableList.copyOf(boxes);
    }
}
