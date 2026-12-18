package com.pureneko.buildswarm.server;

import java.util.*;
import net.minecraft.nbt.*;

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
    public CompoundTag save() {
        var t=summary();
        if(sectional) t.putBoolean("Sections",true);
        t.putInt("Drones",drones);
        t.putInt("UpdatePart",updatePart);
        t.putInt("UpdateCell",updateCell);
        if(virtualDrones>0) t.putInt("VirtualDrones",virtualDrones);
        if(materials!=null) t.put("MaterialFlow",materials.save());
        return t;
    }
    CompoundTag summary() {
        var t = new CompoundTag(); t.putUUID("Id",id); t.putUUID("Owner",owner); t.putUUID("Gun",gun); t.putInt("Drones",activeDrones()); t.putInt("Budget",budget);
        t.putInt("LaunchTicks",launchTicks); t.putInt("ReturnTicks",returnTicks);
        var a = new ListTag(); for(var id : parts) a.add(NbtUtils.createUUID(id)); t.put("Parts",a); return t;
    }
    public static BuildJob load(CompoundTag t) {
        var j = new BuildJob(); j.id = t.getUUID("Id"); j.owner = t.getUUID("Owner"); j.gun = t.getUUID("Gun"); j.drones = t.getInt("Drones"); j.budget = t.getInt("Budget");
        j.launchTicks=t.getInt("LaunchTicks"); j.returnTicks=t.getInt("ReturnTicks");
        j.sectional=t.getBoolean("Sections");
        j.virtualDrones=t.getInt("VirtualDrones");
        j.updatePart=t.getInt("UpdatePart");
        j.updateCell=t.getInt("UpdateCell");
        if(t.contains("MaterialFlow")) j.materials=MaterialFlow.load(t.getCompound("MaterialFlow"));
        for(var id : t.getList("Parts",Tag.TAG_INT_ARRAY)) j.parts.add(NbtUtils.loadUUID(id)); return j;
    }
}
