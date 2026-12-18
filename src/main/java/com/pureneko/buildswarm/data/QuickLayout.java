package com.pureneko.buildswarm.data;

import lombok.var;
import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;

/** Slot addresses are absolute. A missing definition keeps its place until the player edits it. */
public final class QuickLayout {
    public static final int SLOTS=8, PAGES=4, SIZE=SLOTS*PAGES;
    private final ResourceLocation[] slots=new ResourceLocation[SIZE];
    private int page;

    public int page() { return page; }
    public void page(int next) { page=com.google.common.base.Preconditions.checkElementIndex(next,PAGES); }
    public int index(int sector) { return page*SLOTS+com.google.common.base.Preconditions.checkElementIndex(sector,SLOTS); }
    public ResourceLocation get(int slot) { return slots[slot]; }
    public void set(int slot,ResourceLocation value) { slots[slot]=value; }
    public void swap(int first,int second) {
        var old=slots[first];
        slots[first]=slots[second];
        slots[second]=old;
    }
    public void clearPage(int page) {
        int start=com.google.common.base.Preconditions.checkElementIndex(page,PAGES)*SLOTS;
        Arrays.fill(slots,start,start+SLOTS,null);
    }
    public int firstFree() {
        for(int i=0;i<SLOTS;i++) if(slots[index(i)]==null) return index(i);
        return -1;
    }
    public int step(int sector,int direction,Predicate<ResourceLocation> available) {
        int start=sector<0&&direction<0?0:sector;
        for(int i=1;i<=SLOTS;i++) {
            int next=Math.floorMod(start+i*direction,SLOTS);
            var id=slots[index(next)];
            if(id!=null&&available.test(id)) return next;
        }
        return -1;
    }

    public NBTTagCompound save(NBTTagCompound out) {
        var values=new NBTTagList();
        for(var id:slots) values.appendTag(new NBTTagString(id==null?"":id.toString()));
        out.setTag("slots",values);
        out.setInteger("page",page);
        return out;
    }
    public static QuickLayout load(NBTTagCompound data) {
        var result=new QuickLayout();
        var values=data.getTagList("slots",net.minecraftforge.common.util.Constants.NBT.TAG_STRING);
        for(int i=0;i<Math.min(values.tagCount(),SIZE);i++) {
            String id=values.getStringTagAt(i);
            if(!id.isEmpty()&&id.length()<=512) result.slots[i]=com.pureneko.buildswarm.BuildSwarm.parse(id);
        }
        result.page=net.minecraft.util.math.MathHelper.clamp(data.getInteger("page"),0,PAGES-1);
        return result;
    }
}
