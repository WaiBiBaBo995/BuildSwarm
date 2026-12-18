package com.pureneko.buildswarm.item;

import lombok.var;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.UUID;
import java.util.Arrays;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.item.ItemStack;

public final class GunData {
    public static NBTTagCompound read(ItemStack stack) { return stack.hasTagCompound() ? stack.getTagCompound().copy() : new NBTTagCompound(); }
    public static void write(ItemStack stack, NBTTagCompound tag) { stack.setTagCompound(tag.copy()); }
    public static UUID id(ItemStack stack) {
        var tag = read(stack); if(!tag.hasUniqueId("GunId")) { tag.setUniqueId("GunId",UUID.randomUUID()); write(stack,tag); } return tag.getUniqueId("GunId");
    }
    public static int[] droneSlots(ItemStack stack) {
        var tag=read(stack);
        if(tag.hasKey("DroneSlots")) return Arrays.copyOf(tag.getIntArray("DroneSlots"),16);
        int[] slots=new int[16];
        int remaining=net.minecraft.util.math.MathHelper.clamp(tag.getInteger("Drones"),0,16*64);
        for(int i=0;i<slots.length&&remaining>0;i++) { slots[i]=Math.min(64,remaining); remaining-=slots[i]; }
        return slots;
    }
    public static void droneSlots(ItemStack stack,int[] slots) {
        var tag=read(stack); tag.removeTag("Drones"); tag.setIntArray("DroneSlots",slots); write(stack,tag);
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
    public static boolean hasBlueprint(ItemStack stack) { var t=read(stack); return t.hasKey("BlueprintCompressed")||t.hasKey("Blueprint"); }
    public static NBTTagCompound blueprint(ItemStack stack) {
        var t=read(stack); if(!t.hasKey("BlueprintCompressed")) return t.getCompoundTag("Blueprint");
        try { return com.pureneko.buildswarm.util.LimitedNbt.read(new java.io.ByteArrayInputStream(t.getByteArray("BlueprintCompressed")),64L*1024*1024); }
        catch(java.io.IOException e) { var error=new UserMessageException("error.blueprint_invalid"); error.initCause(e); throw error; }
    }
    public static void blueprint(ItemStack stack,NBTTagCompound blueprint) {
        try {
            var bytes=new java.io.ByteArrayOutputStream(); CompressedStreamTools.writeCompressed(blueprint,bytes);
            if(bytes.size()>1024*1024) throw new UserMessageException("error.blueprint_size");
            var t=read(stack); t.removeTag("Blueprint"); t.setByteArray("BlueprintCompressed",bytes.toByteArray()); write(stack,t);
        } catch(java.io.IOException e) { var error=new UserMessageException("error.blueprint_save"); error.initCause(e); throw error; }
    }
}
