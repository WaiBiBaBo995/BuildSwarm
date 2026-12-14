package com.pureneko.buildswarm.item;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.UUID;
import java.util.Arrays;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class GunData {
    public static CompoundTag read(ItemStack stack) { return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag(); }
    public static void write(ItemStack stack, CompoundTag tag) { stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag)); }
    public static UUID id(ItemStack stack) {
        var tag = read(stack); if(!TagIO.hasUUID(tag,"GunId")) { TagIO.putUUID(tag,"GunId",UUID.randomUUID()); write(stack,tag); } return TagIO.getUUID(tag,"GunId");
    }
    public static int[] droneSlots(ItemStack stack) {
        var tag=read(stack);
        if(tag.contains("DroneSlots")) return Arrays.copyOf(tag.getIntArray("DroneSlots").orElseGet(() -> new int[0]),16);
        int[] slots=new int[16];
        int remaining=Math.clamp(tag.getIntOr("Drones", 0),0,16*64);
        for(int i=0;i<slots.length&&remaining>0;i++) { slots[i]=Math.min(64,remaining); remaining-=slots[i]; }
        return slots;
    }
    public static void droneSlots(ItemStack stack,int[] slots) {
        var tag=read(stack); tag.remove("Drones"); tag.putIntArray("DroneSlots",slots); write(stack,tag);
    }
    public static int drones(ItemStack stack) { return Arrays.stream(droneSlots(stack)).sum(); }
    public static int freeDroneSlots(ItemStack stack,int activeSlots) {
        int[] slots=droneSlots(stack); int free=0;
        for(int i=0;i<activeSlots;i++) free+=64-slots[i];
        return free;
    }
    public static void drones(ItemStack stack,int count) {
        int[] slots=droneSlots(stack);
        int difference=count-Arrays.stream(slots).sum();
        if(difference>0) for(int i=0;i<com.pureneko.buildswarm.Config.DRONE_SLOTS.get()&&difference>0;i++) {
            int n=Math.min(64-slots[i],difference); slots[i]+=n; difference-=n;
        }
        else for(int i=slots.length-1;i>=0&&difference<0;i--) {
            int n=Math.min(slots[i],-difference); slots[i]-=n; difference+=n;
        }
        droneSlots(stack,slots);
    }
    public static boolean hasBlueprint(ItemStack stack) { var t=read(stack); return t.contains("BlueprintCompressed")||t.contains("Blueprint"); }
    public static CompoundTag blueprint(ItemStack stack) {
        var t=read(stack); if(!t.contains("BlueprintCompressed")) return t.getCompoundOrEmpty("Blueprint");
        try { return NbtIo.readCompressed(new java.io.ByteArrayInputStream(t.getByteArray("BlueprintCompressed").orElseGet(() -> new byte[0])),NbtAccounter.create(64L*1024*1024)); }
        catch(java.io.IOException e) { var error=new UserMessageException("error.blueprint_invalid"); error.initCause(e); throw error; }
    }
    public static void blueprint(ItemStack stack,CompoundTag blueprint) {
        try {
            var bytes=new java.io.ByteArrayOutputStream(); NbtIo.writeCompressed(blueprint,bytes);
            if(bytes.size()>1024*1024) throw new UserMessageException("error.blueprint_size");
            var t=read(stack); t.remove("Blueprint"); t.putByteArray("BlueprintCompressed",bytes.toByteArray()); write(stack,t);
        } catch(java.io.IOException e) { var error=new UserMessageException("error.blueprint_save"); error.initCause(e); throw error; }
    }
}
