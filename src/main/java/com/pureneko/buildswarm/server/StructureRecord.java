package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

public final class StructureRecord {
    public UUID id = UUID.randomUUID(), owner;
    public ResourceLocation source;
    public List<Cell> cells;
    public List<ItemStack> paid = new ArrayList<>();
    public boolean refundable = true, complete;
    public int placed;
    public AABB bounds;
    public StructureRecord(UUID owner,ResourceLocation source,List<Cell> cells) {
        this.owner = owner; this.source = source; this.cells = List.copyOf(cells);
        if(cells.isEmpty()) throw new IllegalArgumentException("Empty structure");
        bounds = new AABB(cells.getFirst().pos()); for(var c : cells) bounds = bounds.minmax(new AABB(c.pos()));
    }
    public CompoundTag save(HolderLookup.Provider lookup) {
        var t = Voxels.write(cells); t.putUUID("Id",id); t.putUUID("Owner",owner); t.putString("Source",source.toString());
        t.putBoolean("Refundable",refundable); t.putBoolean("Complete",complete); t.putInt("Placed",placed);
        var list = new ListTag(); for(var stack : paid) if(!stack.isEmpty()) list.add(stack.save(lookup)); t.put("Paid",list); return t;
    }
    public static StructureRecord load(CompoundTag t,HolderLookup.Provider lookup) {
        var r = new StructureRecord(t.getUUID("Owner"),ResourceLocation.parse(t.getString("Source")),Voxels.read(t,lookup));
        r.id = t.getUUID("Id"); r.refundable = t.getBoolean("Refundable"); r.complete = t.getBoolean("Complete"); r.placed = t.getInt("Placed");
        for(var entry : t.getList("Paid",Tag.TAG_COMPOUND)) { var stack = ItemStack.parseOptional(lookup,(CompoundTag)entry); if(!stack.isEmpty()) r.paid.add(stack); } return r;
    }
    public CompoundTag summary() {
        var t = new CompoundTag(); t.putUUID("Id",id); t.putUUID("Owner",owner);
        t.putIntArray("Min",new int[]{(int)bounds.minX,(int)bounds.minY,(int)bounds.minZ});
        t.putIntArray("Max",new int[]{(int)bounds.maxX,(int)bounds.maxY,(int)bounds.maxZ}); t.putInt("Blocks",cells.size()); t.putBoolean("Complete",complete); return t;
    }
}
