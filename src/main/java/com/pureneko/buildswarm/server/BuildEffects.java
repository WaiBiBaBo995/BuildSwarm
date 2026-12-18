package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.network.Network;
import java.util.*;
import lombok.var;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;

final class BuildEffects {
    private BuildEffects() {}
    static void sound(EntityPlayerMP player,SoundEvent sound,float volume,float pitch) {
        Network.send(player,soundPacket(player.getPositionVector(),sound,volume,pitch));
    }
    static void sound(WorldServer level,Vec3d position,SoundEvent sound,float volume,float pitch) {
        nearby(level,position,soundPacket(position,sound,volume,pitch));
    }
    static void material(EntityPlayerMP owner,UUID job,Vec3d destination,NBTTagCompound icon,int ticks,long sequence) {
        var items=new NBTTagList();
        items.appendTag(icon);
        var packet=Network.message("material_flight");
        packet.setUniqueId("Job",job); packet.setUniqueId("Owner",owner.getUniqueID());
        packet.setString("Dimension",String.valueOf(owner.dimension));
        packet.setInteger("Ticks",ticks); packet.setLong("Sequence",sequence);
        packet.setTag("Items",items); writePosition(packet,"From",owner.getPositionVector().add(0,owner.height*0.62,0));
        writePosition(packet,"To",destination);
        for(var player:Legacy.players(owner.getServerWorld())) {
            if(player==owner||player.getPositionVector().squareDistanceTo(destination)<64*64||player.getDistanceSq(owner)<64*64) Network.send(player,packet);
        }
    }
    private static void nearby(WorldServer level,Vec3d position,NBTTagCompound packet) {
        for(var player:Legacy.players(level)) if(player.getPositionVector().squareDistanceTo(position)<=40*40) Network.send(player,packet);
    }
    private static NBTTagCompound soundPacket(Vec3d position,SoundEvent sound,float volume,float pitch) {
        var packet=Network.message("swarm_sound");
        writePosition(packet,"At",position); packet.setString("sound",sound.getRegistryName().toString());
        packet.setFloat("volume",volume); packet.setFloat("pitch",pitch); return packet;
    }
    private static void writePosition(NBTTagCompound packet,String key,Vec3d pos) {
        packet.setDouble(key+"X",pos.x); packet.setDouble(key+"Y",pos.y); packet.setDouble(key+"Z",pos.z);
    }
}
