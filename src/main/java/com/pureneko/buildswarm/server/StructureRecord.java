package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

public final class StructureRecord {
    public UUID id = UUID.randomUUID(), owner;
    public Identifier source;
    public List<Cell> cells;
    public List<ItemStack> paid = new ArrayList<>();
    public boolean refundable = true, complete;
    public int placed;
    public AABB bounds;
    public StructureRecord(UUID owner,Identifier source,List<Cell> cells) {
        this.owner = owner; this.source = source; this.cells = List.copyOf(cells);
        if(cells.isEmpty()) throw new IllegalArgumentException("Empty structure");
        bounds = new AABB(cells.getFirst().pos()); for(var c : cells) bounds = bounds.minmax(new AABB(c.pos()));
    }
    public CompoundTag save(HolderLookup.Provider lookup) {
        var t = Voxels.write(cells); TagIO.putUUID(t,"Id",id); TagIO.putUUID(t,"Owner",owner); t.putString("Source",source.toString());
        t.putBoolean("Refundable",refundable); t.putBoolean("Complete",complete); t.putInt("Placed",placed);
        var list = new ListTag(); for(var stack : paid) if(!stack.isEmpty()) list.add(TagIO.save(stack,lookup)); t.put("Paid",list); return t;
    }
    public static StructureRecord load(CompoundTag t,HolderLookup.Provider lookup) {
        var r = new StructureRecord(TagIO.getUUID(t,"Owner"),Identifier.parse(t.getStringOr("Source", "")),Voxels.read(t,lookup));
        r.id = TagIO.getUUID(t,"Id"); r.refundable = t.getBooleanOr("Refundable", false); r.complete = t.getBooleanOr("Complete", false); r.placed = t.getIntOr("Placed", 0);
        for(var entry : t.getListOrEmpty("Paid")) { var stack = TagIO.parseOptional(lookup,(CompoundTag)entry); if(!stack.isEmpty()) r.paid.add(stack); } return r;
    }
    public CompoundTag summary() {
        var t = new CompoundTag(); TagIO.putUUID(t,"Id",id); TagIO.putUUID(t,"Owner",owner);
        t.putIntArray("Min",new int[]{(int)bounds.minX,(int)bounds.minY,(int)bounds.minZ});
        t.putIntArray("Max",new int[]{(int)bounds.maxX,(int)bounds.maxY,(int)bounds.maxZ}); t.putInt("Blocks",cells.size()); t.putBoolean("Complete",complete); return t;
    }
}
