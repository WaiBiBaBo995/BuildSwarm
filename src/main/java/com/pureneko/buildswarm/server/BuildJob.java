package com.pureneko.buildswarm.server;

import java.util.*;
import lombok.var;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTUtil;

public final class BuildJob {
    public UUID id = UUID.randomUUID(), owner, gun;
    public final List<UUID> parts = new ArrayList<>();
    // Only drones physically reserved from a tool can ever be returned.
    public int drones, virtualDrones, budget,launchTicks,returnTicks;
    // A job can span more than one tick of final neighbor notifications.
    int updatePart,updateCell,retryTicks;
    MaterialFlow materials;
    public boolean paused;
    boolean sectional;
    public int activeDrones() { return drones+virtualDrones; }
    public NBTTagCompound save() {
        var t=summary();
        if(sectional) t.setBoolean("Sections",true);
        t.setInteger("Drones",drones);
        t.setInteger("UpdatePart",updatePart);
        t.setInteger("UpdateCell",updateCell);
        if(virtualDrones>0) t.setInteger("VirtualDrones",virtualDrones);
        if(materials!=null) t.setTag("MaterialFlow",materials.save());
        return t;
    }
    NBTTagCompound summary() {
        var t = new NBTTagCompound(); t.setUniqueId("Id",id); t.setUniqueId("Owner",owner); t.setUniqueId("Gun",gun); t.setInteger("Drones",activeDrones()); t.setInteger("Budget",budget);
        t.setInteger("LaunchTicks",launchTicks); t.setInteger("ReturnTicks",returnTicks);
        var a = new NBTTagList(); for(var id : parts) a.appendTag(NBTUtil.createUUIDTag(id)); t.setTag("Parts",a); return t;
    }
    public static BuildJob load(NBTTagCompound t) {
        var j = new BuildJob(); j.id = t.getUniqueId("Id"); j.owner = t.getUniqueId("Owner"); j.gun = t.getUniqueId("Gun"); j.drones = t.getInteger("Drones"); j.budget = t.getInteger("Budget");
        j.launchTicks=t.getInteger("LaunchTicks"); j.returnTicks=t.getInteger("ReturnTicks");
        j.sectional=t.getBoolean("Sections");
        j.virtualDrones=t.getInteger("VirtualDrones");
        j.updatePart=t.getInteger("UpdatePart");
        j.updateCell=t.getInteger("UpdateCell");
        if(t.hasKey("MaterialFlow")) j.materials=MaterialFlow.load(t.getCompoundTag("MaterialFlow"));
        for(var id : t.getTagList("Parts",10)) j.parts.add(NBTUtil.getUUIDFromTag((NBTTagCompound)id)); return j;
    }
}
