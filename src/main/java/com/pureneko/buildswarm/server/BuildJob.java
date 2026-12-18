package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.TagIO;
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
        var t = new CompoundTag(); TagIO.putUUID(t,"Id",id); TagIO.putUUID(t,"Owner",owner); TagIO.putUUID(t,"Gun",gun); t.putInt("Drones",activeDrones()); t.putInt("Budget",budget);
        t.putInt("LaunchTicks",launchTicks); t.putInt("ReturnTicks",returnTicks);
        var a = new ListTag(); for(var id : parts) a.add(TagIO.createUUID(id)); t.put("Parts",a); return t;
    }
    public static BuildJob load(CompoundTag t) {
        var j = new BuildJob(); j.id = TagIO.getUUID(t,"Id"); j.owner = TagIO.getUUID(t,"Owner"); j.gun = TagIO.getUUID(t,"Gun"); j.drones = t.getIntOr("Drones", 0); j.budget = t.getIntOr("Budget", 0);
        j.launchTicks=t.getIntOr("LaunchTicks", 0); j.returnTicks=t.getIntOr("ReturnTicks", 0);
        j.sectional=t.getBooleanOr("Sections",false);
        j.virtualDrones=t.getIntOr("VirtualDrones", 0);
        j.updatePart=t.getIntOr("UpdatePart",0);
        j.updateCell=t.getIntOr("UpdateCell",0);
        if(t.contains("MaterialFlow")) j.materials=MaterialFlow.load(t.getCompoundOrEmpty("MaterialFlow"));
        for(var id : t.getListOrEmpty("Parts")) j.parts.add(TagIO.loadUUID(id)); return j;
    }
}
