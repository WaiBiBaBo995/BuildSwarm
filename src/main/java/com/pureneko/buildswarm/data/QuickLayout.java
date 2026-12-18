package com.pureneko.buildswarm.data;

import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;

/** Slot addresses are absolute. A missing definition keeps its place until the player edits it. */
public final class QuickLayout {
    public static final int SLOTS=8, PAGES=4, SIZE=SLOTS*PAGES;
    private final ResourceLocation[] slots=new ResourceLocation[SIZE];
    private int page;

    public int page() { return page; }
    public void page(int next) { page=java.util.Objects.checkIndex(next,PAGES); }
    public int index(int sector) { return page*SLOTS+java.util.Objects.checkIndex(sector,SLOTS); }
    public ResourceLocation get(int slot) { return slots[slot]; }
    public void set(int slot,ResourceLocation value) { slots[slot]=value; }
    public void swap(int first,int second) {
        var old=slots[first];
        slots[first]=slots[second];
        slots[second]=old;
    }
    public void clearPage(int page) {
        int start=java.util.Objects.checkIndex(page,PAGES)*SLOTS;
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

    public CompoundTag save(CompoundTag out) {
        var values=new ListTag();
        for(var id:slots) values.add(StringTag.valueOf(id==null?"":id.toString()));
        out.put("slots",values);
        out.putInt("page",page);
        return out;
    }
    public static QuickLayout load(CompoundTag data) {
        var result=new QuickLayout();
        var values=data.getList("slots",Tag.TAG_STRING);
        for(int i=0;i<Math.min(values.size(),SIZE);i++) {
            String id=values.getString(i);
            if(!id.isEmpty()&&id.length()<=512) result.slots[i]=ResourceLocation.tryParse(id);
        }
        result.page=net.minecraft.util.Mth.clamp(data.getInt("page"),0,PAGES-1);
        return result;
    }
}
