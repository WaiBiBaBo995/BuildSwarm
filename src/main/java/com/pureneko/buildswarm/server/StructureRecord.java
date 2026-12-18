package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.compat.Assemblies;
import net.minecraft.server.level.ServerLevel;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

public final class StructureRecord {
    public UUID id = UUID.randomUUID(), owner;
    public ResourceLocation source;
    public final List<Cell> cells;
    public final List<Assembly> assemblies;
    List<GlueBox> glue=List.of();
    final List<UUID> glueIds=new ArrayList<>();
    int formed;
    private List<Assemblies.Plan> plans;
    private Map<BlockPos,Integer> machineAt=Map.of();

    List<Assemblies.Plan> plans(ServerLevel level) {
        if(plans==null) {
            var resolved=Assemblies.validate(level,cells,assemblies);
            if(!resolved.isEmpty()) {
                var byPos=new HashMap<BlockPos,Integer>();
                for(int i=0;i<resolved.size();i++) for(var cell:resolved.get(i).cells()) byPos.put(cell.pos(),i);
                machineAt=byPos;
            }
            plans=resolved;
        }
        return plans;
    }

    boolean deferred(ServerLevel level,BlockPos pos) {
        if(assemblies.isEmpty()) return false;
        var list=plans(level);
        var index=machineAt.get(pos);
        return index!=null && index>=formed && list.get(index).adapter().deferred();
    }

    boolean isMekCell(ServerLevel level,BlockPos pos) {
        if(assemblies.isEmpty()) return false;
        plans(level);
        var index=machineAt.get(pos);
        return index!=null && com.pureneko.buildswarm.compat.MachinePresets.isMek(plans.get(index).assembly().type());
    }
    boolean isAssemblyCell(ServerLevel level,BlockPos pos) {
        if(assemblies.isEmpty()) return false;
        plans(level);
        return machineAt.containsKey(pos);
    }
    boolean isFormedCell(ServerLevel level,BlockPos pos) {
        if(formed==0) return false;
        plans(level);
        var index=machineAt.get(pos);
        return index!=null && index<formed;
    }
    public List<ItemStack> paid = new ArrayList<>();
    public boolean refundable = true, complete;
    public int placed;
    LargeUndo undo;
    public final AABB bounds;
    // The immutable footprint may contain millions of cells in just a few chunks.
    final List<BlockPos> chunkSamples;
    final BlockMask footprint = new BlockMask();
    final boolean simpleBlocks;
    public StructureRecord(UUID owner,ResourceLocation source,List<Cell> cells) {
        this(owner,source,cells,List.of());
    }
    public StructureRecord(UUID owner,ResourceLocation source,List<Cell> cells,List<Assembly> assemblies) {
        this.assemblies=List.copyOf(assemblies);
        this.owner = owner; this.source = source; this.cells = List.copyOf(cells);
        if(cells.isEmpty()) throw new IllegalArgumentException("Empty structure");
        var seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        var samples = new ArrayList<BlockPos>();
        int x0=Integer.MAX_VALUE,y0=x0,z0=x0,x1=Integer.MIN_VALUE,y1=x1,z1=x1;
        boolean simple=cells.size()>=512 && assemblies.isEmpty();
        for(var cell:cells) {
            if(simple && (cell.nbt()!=null || cell.state().getBlock().getClass()!=net.minecraft.world.level.block.Block.class)) simple=false;
            var pos=cell.pos();
            int x=pos.getX(), y=pos.getY(), z=pos.getZ();
            x0=Math.min(x0,x); x1=Math.max(x1,x);
            y0=Math.min(y0,y); y1=Math.max(y1,y);
            z0=Math.min(z0,z); z1=Math.max(z1,z);
            int sections=footprint.sectionCount();
            if(!footprint.add(pos))
                throw new com.pureneko.buildswarm.util.UserMessageException("error.overlap",pos.toShortString());
            if(sections!=footprint.sectionCount() && seen.add(((long)(x>>4)<<32) | ((z>>4)&0xffffffffL))) samples.add(pos);
        }
        bounds=new AABB(x0,y0,z0,x1+1.0,y1+1.0,z1+1.0);
        chunkSamples=List.copyOf(samples);
        simpleBlocks=simple;
    }
    public CompoundTag save(HolderLookup.Provider lookup) {
        var t = Voxels.writeInternal(cells); t.putUUID("Id",id); t.putUUID("Owner",owner); t.putString("Source",source.toString());
        Assembly.write(t,assemblies);
        GlueBox.write(t,glue);
        if(!glueIds.isEmpty()) {
            var ids=new ListTag();
            for(var value:glueIds) ids.add(NbtUtils.createUUID(value));
            t.put("GlueIds",ids);
        }
        if(!assemblies.isEmpty()) t.putInt("Formed",formed);
        if(undo!=null) t.putInt("UndoCursor",undo.removed());
        t.putBoolean("Refundable",refundable); t.putBoolean("Complete",complete); t.putInt("Placed",placed);
        var list = new ListTag(); for(var stack : paid) if(!stack.isEmpty()) list.add(stack.save(lookup)); t.put("Paid",list); return t;
    }
    public static StructureRecord load(CompoundTag t,HolderLookup.Provider lookup) {
        var r = new StructureRecord(t.getUUID("Owner"),ResourceLocation.parse(t.getString("Source")),Voxels.read(t,lookup),Assembly.read(t));
        r.glue=GlueBox.read(t);
        for(var value:t.getList("GlueIds",Tag.TAG_INT_ARRAY)) r.glueIds.add(NbtUtils.loadUUID(value));
        r.formed=t.getInt("Formed");
        if(r.formed<0||r.formed>r.assemblies.size()) throw Assemblies.invalid();
        r.id = t.getUUID("Id"); r.refundable = t.getBoolean("Refundable"); r.complete = t.getBoolean("Complete"); r.placed = t.getInt("Placed");
        if(r.placed<0 || r.placed>r.cells.size() || (r.complete || r.formed>0) && r.placed!=r.cells.size())
            throw new IllegalArgumentException("Invalid structure progress");
        if(t.contains("UndoCursor")) {
            int cursor=t.contains("UndoCursor",Tag.TAG_INT)?t.getInt("UndoCursor"):-1;
            if(!LargeUndo.eligible(r)||r.complete||!r.refundable||cursor<0||cursor>=r.placed)
                throw new IllegalArgumentException("Invalid undo progress");
            r.undo=new LargeUndo(cursor);
        }
        for(var entry : t.getList("Paid",Tag.TAG_COMPOUND)) { var stack = ItemStack.parseOptional(lookup,(CompoundTag)entry); if(!stack.isEmpty()) r.paid.add(stack); } return r;
    }
    public CompoundTag summary() {
        var t = new CompoundTag(); t.putUUID("Id",id); t.putUUID("Owner",owner);
        t.putIntArray("Min",new int[]{(int)bounds.minX,(int)bounds.minY,(int)bounds.minZ});
        t.putIntArray("Max",new int[]{(int)bounds.maxX,(int)bounds.maxY,(int)bounds.maxZ}); t.putInt("Blocks",cells.size()); t.putBoolean("Complete",complete); return t;
    }
}
