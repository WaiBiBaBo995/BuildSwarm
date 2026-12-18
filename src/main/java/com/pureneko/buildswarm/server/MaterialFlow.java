package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.Material;
import java.util.*;
import java.util.HashMap;
import lombok.var;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.MathHelper;

/** Visual samples for an active task, never consulted by inventory or refund code. */
final class MaterialFlow {
    private static final int LIMIT=12, LEAD=6, FLIGHT=10;
    private final NBTTagList palettes;
    private final int[] byPart;
    private final long duration,gap;
    private long elapsed;

    private MaterialFlow(NBTTagList palettes,int[] byPart,long duration,long gap,long elapsed) {
        this.palettes=palettes;
        this.byPart=byPart;
        this.duration=duration;
        this.gap=gap;
        this.elapsed=elapsed;
    }

    static MaterialFlow create(List<List<Material>> costs,InventoryTransaction.Payment payment,
                               int blocks,int speed,int launch) {
        // Repeated buildings share one palette. An empty part of a mixed blueprint stays empty.
        var palettes=new NBTTagList();
        var indices=new HashMap<NBTTagCompound,Integer>();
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
            var icons=new NBTTagList();
            long[] cumulative=new long[samples.size()];
            for(int i=0;i<samples.size();i++) {
                var one=samples.get(i).copy(); one.setCount(1);
                var tag=one.writeToNBT(new NBTTagCompound());
                // Large container components have no place in a recurring visual packet.
                icons.appendTag(Legacy.size(tag)>4096?new ItemStack(one.getItem()).writeToNBT(new NBTTagCompound()):tag);
                cumulative[i]=weights[i]+(i==0?0:cumulative[i-1]);
            }
            units+=cumulative[cumulative.length-1];
            var palette=new NBTTagCompound();
            palette.setTag("Icons",icons);
            int[] weights32=new int[cumulative.length];
            for(int i=0;i<cumulative.length;i++) weights32[i]=(int)Math.min(Integer.MAX_VALUE,cumulative[i]);
            palette.setIntArray("Weights",weights32);
            byPart[part]=indices.computeIfAbsent(palette,key->{ palettes.appendTag(key); return palettes.tagCount()-1; });
        }
        if(units==0) return null;
        long duration=Math.min(LEAD,launch)-Math.floorDiv(-20L*blocks,speed);
        long gap=units==1?duration:Math.max(3,-Math.floorDiv(-window(duration),units-1));
        return new MaterialFlow(palettes,byPart,duration,gap,0);
    }

    private static void add(List<ItemStack> items,long[] weights,ItemStack item,int count) {
        if(item.isEmpty()) return;
        for(int i=0;i<items.size();i++) {
            if(ItemStack.areItemsEqual(items.get(i),item)&&ItemStack.areItemStackTagsEqual(items.get(i),item)) { weights[i]+=count; return; }
        }
        if(items.size()<LIMIT) { weights[items.size()]=count; items.add(item); }
    }

    private static long window(long duration) {
        return Math.max(0,duration-Math.max(3L,Math.min(duration/3,FLIGHT)));
    }

    // Advance only during active ticks. A short task gets a shorter trip, never extra build time.
    void tick(EntityPlayerMP owner,BuildJob job,List<StructureRecord> records,int speed) {
        if(job.launchTicks>LEAD) return;
        long time=elapsed++;
        if(time>window(duration)||time%gap!=0) return;
        int ticks=(int)Math.min(FLIGHT,duration-time);
        int lookAhead=MathHelper.clamp((ticks-job.launchTicks-1)*speed/20,0,599);
        var destination=BuildService.preview(records,lookAhead+1,null,job.sectional);
        if(destination==null) return;
        long sequence=time/gap;
        var icon=sample(destination.order(),sequence);
        if(icon!=null) BuildEffects.material(owner,job.id,Legacy.center(destination.cell().pos()),icon,ticks,sequence);
    }

    NBTTagCompound sample(int part,long sequence) {
        if(part>=byPart.length||byPart[part]<0) return null;
        var palette=palettes.getCompoundTagAt(byPart[part]);
        var weights=palette.getIntArray("Weights");
        if(weights.length==0) return null;
        // An evenly spread sequence avoids long runs of one material in a mixed recipe.
        double phase=0.5+sequence*0.618033988749895;
        double pick=(phase-Math.floor(phase))*weights[weights.length-1];
        int i=0;
        while(i<weights.length-1&&pick>=weights[i]) i++;
        return palette.getTagList("Icons",10).getCompoundTagAt(i);
    }

    NBTTagCompound save() {
        var tag=new NBTTagCompound();
        tag.setTag("Palettes",palettes); tag.setIntArray("ByPart",byPart);
        tag.setLong("Duration",duration); tag.setLong("Gap",gap); tag.setLong("Elapsed",elapsed);
        return tag;
    }

    static MaterialFlow load(NBTTagCompound tag) {
        var palettes=tag.getTagList("Palettes",10);
        if(palettes.isEmpty()||tag.getLong("Duration")<=0||tag.getLong("Gap")<=0) return null;
        return new MaterialFlow(palettes,tag.getIntArray("ByPart"),tag.getLong("Duration"),tag.getLong("Gap"),tag.getLong("Elapsed"));
    }
}
