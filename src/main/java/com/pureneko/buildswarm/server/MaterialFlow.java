package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.data.Material;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Visual samples for an active task, never consulted by inventory or refund code. */
final class MaterialFlow {
    private static final int LIMIT=12, LEAD=6, FLIGHT=10;
    private final ListTag palettes;
    private final int[] byPart;
    private final long duration,gap;
    private long elapsed;

    private MaterialFlow(ListTag palettes,int[] byPart,long duration,long gap,long elapsed) {
        this.palettes=palettes;
        this.byPart=byPart;
        this.duration=duration;
        this.gap=gap;
        this.elapsed=elapsed;
    }

    static MaterialFlow create(HolderLookup.Provider lookup,List<List<Material>> costs,InventoryTransaction.Payment payment,
                               int blocks,int speed,int launch) {
        // Repeated buildings share one palette. An empty part of a mixed blueprint stays empty.
        var palettes=new ListTag();
        var indices=new HashMap<CompoundTag,Integer>();
        int[] byPart=new int[costs.size()];
        long units=0;
        for(int part=0;part<costs.size();part++) {
            var samples=new ArrayList<ItemStack>();
            long[] weights=new long[LIMIT];
            if(payment==null) {
                for(var m:costs.get(part)) add(samples,weights,m.icon(),m.count());
            } else {
                for(var item:payment.parts().get(part)) add(samples,weights,item,item.getCount());
            }
            if(samples.isEmpty()) { byPart[part]=-1; continue; }
            var icons=new ListTag();
            long[] cumulative=new long[samples.size()];
            for(int i=0;i<samples.size();i++) {
                var one=samples.get(i).copyWithCount(1);
                var tag=TagIO.save(one,lookup);
                // Large container components have no place in a recurring visual packet.
                icons.add(tag.sizeInBytes()>4096?TagIO.save(new ItemStack(one.getItem()),lookup):tag);
                cumulative[i]=weights[i]+(i==0?0:cumulative[i-1]);
            }
            units+=cumulative[cumulative.length-1];
            var palette=new CompoundTag();
            palette.put("Icons",icons);
            palette.putLongArray("Weights",cumulative);
            byPart[part]=indices.computeIfAbsent(palette,key->{ palettes.add(key); return palettes.size()-1; });
        }
        if(units==0) return null;
        long duration=Math.min(LEAD,launch)+Math.ceilDiv(20L*blocks,speed);
        long gap=units==1?duration:Math.max(3,Math.ceilDiv(window(duration),units-1));
        return new MaterialFlow(palettes,byPart,duration,gap,0);
    }

    private static void add(List<ItemStack> items,long[] weights,ItemStack item,int count) {
        if(item.isEmpty()) return;
        for(int i=0;i<items.size();i++) {
            if(ItemStack.isSameItemSameComponents(items.get(i),item)) { weights[i]+=count; return; }
        }
        if(items.size()<LIMIT) { weights[items.size()]=count; items.add(item); }
    }

    private static long window(long duration) {
        return Math.max(0,duration-Math.clamp(duration/3,3L,FLIGHT));
    }

    // Advance only during active ticks. A short task gets a shorter trip, never extra build time.
    void tick(ServerPlayer owner,BuildJob job,List<StructureRecord> records,int speed) {
        if(job.launchTicks>LEAD) return;
        long time=elapsed++;
        if(time>window(duration)||time%gap!=0) return;
        int ticks=(int)Math.min(FLIGHT,duration-time);
        int lookAhead=Math.clamp((ticks-job.launchTicks-1)*speed/20,0,599);
        var destination=BuildService.preview(records,lookAhead+1,null,job.sectional);
        if(destination==null) return;
        long sequence=time/gap;
        var icon=sample(destination.order(),sequence);
        if(icon!=null) BuildEffects.material(owner,job.id,Vec3.atCenterOf(destination.cell().pos()),icon,ticks,sequence);
    }

    CompoundTag sample(int part,long sequence) {
        if(part>=byPart.length||byPart[part]<0) return null;
        var palette=palettes.getCompoundOrEmpty(byPart[part]);
        var weights=palette.getLongArray("Weights").orElseGet(() -> new long[0]);
        if(weights.length==0) return null;
        // An evenly spread sequence avoids long runs of one material in a mixed recipe.
        double phase=0.5+sequence*0.618033988749895;
        double pick=(phase-Math.floor(phase))*weights[weights.length-1];
        int i=0;
        while(i<weights.length-1&&pick>=weights[i]) i++;
        return palette.getListOrEmpty("Icons").getCompoundOrEmpty(i);
    }

    CompoundTag save() {
        var tag=new CompoundTag();
        tag.put("Palettes",palettes); tag.putIntArray("ByPart",byPart);
        tag.putLong("Duration",duration); tag.putLong("Gap",gap); tag.putLong("Elapsed",elapsed);
        return tag;
    }

    static MaterialFlow load(CompoundTag tag) {
        var palettes=tag.getListOrEmpty("Palettes");
        if(palettes.isEmpty()||tag.getLongOr("Duration", 0)<=0||tag.getLongOr("Gap", 0)<=0) return null;
        return new MaterialFlow(palettes,tag.getIntArray("ByPart").orElseGet(() -> new int[0]),tag.getLongOr("Duration", 0),tag.getLongOr("Gap", 0),tag.getLongOr("Elapsed", 0));
    }
}
