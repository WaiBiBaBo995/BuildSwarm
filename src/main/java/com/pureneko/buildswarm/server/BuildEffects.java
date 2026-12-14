package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.network.Network;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;

final class BuildEffects {
    private BuildEffects() {}
    static void sound(ServerPlayer player,SoundEvent sound,float volume,float pitch) {
        Network.send(player,soundPacket(player.position(),sound,volume,pitch));
    }
    static void sound(ServerLevel level,Vec3 position,SoundEvent sound,float volume,float pitch) {
        nearby(level,position,soundPacket(position,sound,volume,pitch));
    }
    static void material(ServerPlayer owner,UUID job,Vec3 destination,CompoundTag icon,int ticks,long sequence) {
        var items=new ListTag();
        items.add(icon);
        var packet=Network.message("material_flight");
        TagIO.putUUID(packet,"Job",job); TagIO.putUUID(packet,"Owner",owner.getUUID());
        packet.putString("Dimension",owner.level().dimension().identifier().toString());
        packet.putInt("Ticks",ticks); packet.putLong("Sequence",sequence);
        packet.put("Items",items); writePosition(packet,"From",owner.position().add(0,owner.getBbHeight()*0.62,0));
        writePosition(packet,"To",destination);
        for(var player:owner.level().players()) {
            if(player==owner||player.distanceToSqr(destination)<64*64||player.distanceToSqr(owner)<64*64) Network.send(player,packet);
        }
    }
    private static void nearby(ServerLevel level,Vec3 position,CompoundTag packet) {
        for(var player:level.players()) if(player.distanceToSqr(position)<=40*40) Network.send(player,packet);
    }
    private static CompoundTag soundPacket(Vec3 position,SoundEvent sound,float volume,float pitch) {
        var packet=Network.message("swarm_sound");
        writePosition(packet,"At",position); packet.putString("sound",sound.location().toString());
        packet.putFloat("volume",volume); packet.putFloat("pitch",pitch); return packet;
    }
    private static void writePosition(CompoundTag packet,String key,Vec3 pos) {
        packet.putDouble(key+"X",pos.x); packet.putDouble(key+"Y",pos.y); packet.putDouble(key+"Z",pos.z);
    }
}
