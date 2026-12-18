package com.pureneko.buildswarm.server;

import java.util.*;
import java.util.function.Function;
import net.minecraft.block.Block;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockDoublePlant;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.*;

/** Shared 1.12 world, geometry and interchange conversions. */
final class Legacy {
    private Legacy() {}

    static <T extends WorldSavedData> T stored(MapStorage store,String name,Class<T> type,Function<String,T> create) {
        T data=type.cast(store.getOrLoadData(type,name));
        if(data==null) {
            data=create.apply(name);
            store.setData(name,data);
        }
        return data;
    }

    static List<EntityPlayerMP> players(WorldServer world) {
        return world.getPlayers(EntityPlayerMP.class,Objects::nonNull);
    }

    static ResourceLocation id(String value) {
        return com.pureneko.buildswarm.BuildSwarm.parse(value);
    }

    static int size(NBTTagCompound tag) {
        try {
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            CompressedStreamTools.write(tag,new java.io.DataOutputStream(bytes));
            return bytes.size();
        } catch(java.io.IOException error) {
            return Integer.MAX_VALUE;
        }
    }

    static Vec3d center(BlockPos p) { return new Vec3d(p).add(.5,.5,.5); }

    static double distance(AxisAlignedBB box,Vec3d p) {
        double x=Math.max(0,Math.max(box.minX-p.x,p.x-box.maxX));
        double y=Math.max(0,Math.max(box.minY-p.y,p.y-box.maxY));
        double z=Math.max(0,Math.max(box.minZ-p.z,p.z-box.maxZ));
        return x*x+y*y+z*z;
    }

    // Match the modern, sorted SNBT writer for the string-valued block palette.
    static String canonical(NBTTagCompound value) {
        StringJoiner out=new StringJoiner(",","{","}");
        for(String key:new TreeSet<>(value.getKeySet())) {
            String name=key.matches("[A-Za-z0-9._+-]+")?key:new NBTTagString(key).toString();
            NBTBase entry=value.getTag(key);
            out.add(name+":"+(entry instanceof NBTTagCompound?canonical((NBTTagCompound)entry):entry.toString()));
        }
        return out.toString();
    }

    static BlockPos partner(BlockPos pos,IBlockState state) {
        Block block=state.getBlock();
        if(block instanceof BlockDoor)
            return state.getValue(BlockDoor.HALF)==BlockDoor.EnumDoorHalf.LOWER?pos.up():pos.down();
        if(block instanceof BlockDoublePlant)
            return state.getValue(BlockDoublePlant.HALF)==BlockDoublePlant.EnumBlockHalf.LOWER?pos.up():pos.down();
        if(block instanceof BlockBed)
            return pos.offset(state.getValue(BlockBed.PART)==BlockBed.EnumPartType.FOOT?
                state.getValue(BlockBed.FACING):state.getValue(BlockBed.FACING).getOpposite());
        return null;
    }

    static boolean pair(BlockPos pos,IBlockState state,BlockPos other,IBlockState mate) {
        return mate!=null && mate.getBlock()==state.getBlock() && pos.equals(partner(other,mate));
    }
}
