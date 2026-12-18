package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import lombok.var;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

public final class StructureRecord {
    public UUID id = UUID.randomUUID(), owner;
    public ResourceLocation source;
    public final List<Cell> cells;
    public final List<Assembly> assemblies;
    int formed;
    private List<Assemblies.Plan> plans;
    private Map<BlockPos,Integer> machineAt=Collections.emptyMap();

    List<Assemblies.Plan> plans(WorldServer level) {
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

    boolean deferred(WorldServer level,BlockPos pos) {
        if(assemblies.isEmpty()) return false;
        var list=plans(level);
        var index=machineAt.get(pos);
        return index!=null && index>=formed && list.get(index).adapter().deferred();
    }

    boolean isMekCell(WorldServer level,BlockPos pos) {
        if(assemblies.isEmpty()) return false;
        plans(level);
        var index=machineAt.get(pos);
        return index!=null && com.pureneko.buildswarm.compat.MachinePresets.isMek(plans.get(index).assembly().type());
    }
    boolean isAssemblyCell(WorldServer level,BlockPos pos) {
        if(assemblies.isEmpty()) return false;
        plans(level);
        return machineAt.containsKey(pos);
    }
    boolean isFormedCell(WorldServer level,BlockPos pos) {
        if(formed==0) return false;
        plans(level);
        var index=machineAt.get(pos);
        return index!=null && index<formed;
    }
    public List<ItemStack> paid = new ArrayList<>();
    public boolean refundable = true, complete;
    public int placed;
    LargeUndo undo;
    public final AxisAlignedBB bounds;
    // The immutable footprint may contain millions of cells in just a few chunks.
    final List<BlockPos> chunkSamples;
    final BlockMask footprint = new BlockMask();
    final boolean simpleBlocks;
    public StructureRecord(UUID owner,ResourceLocation source,List<Cell> cells) {
        this(owner,source,cells,Collections.emptyList());
    }
    public StructureRecord(UUID owner,ResourceLocation source,List<Cell> cells,List<Assembly> assemblies) {
        this.assemblies=com.google.common.collect.ImmutableList.copyOf(assemblies);
        this.owner = owner; this.source = source; this.cells = com.google.common.collect.ImmutableList.copyOf(cells);
        if(cells.isEmpty()) throw new IllegalArgumentException("Empty structure");
        var seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        var samples = new ArrayList<BlockPos>();
        int x0=Integer.MAX_VALUE,y0=x0,z0=x0,x1=Integer.MIN_VALUE,y1=x1,z1=x1;
        boolean simple=cells.size()>=512 && assemblies.isEmpty();
        for(var cell:cells) {
            if(simple && (cell.nbt()!=null || cell.state().getBlock().getClass()!=Block.class)) simple=false;
            var pos=cell.pos();
            int x=pos.getX(), y=pos.getY(), z=pos.getZ();
            x0=Math.min(x0,x); x1=Math.max(x1,x);
            y0=Math.min(y0,y); y1=Math.max(y1,y);
            z0=Math.min(z0,z); z1=Math.max(z1,z);
            int sections=footprint.sectionCount();
            if(!footprint.add(pos))
                throw new com.pureneko.buildswarm.util.UserMessageException("error.overlap",pos.toString());
            if(sections!=footprint.sectionCount() && seen.add(((long)(x>>4)<<32) | ((z>>4)&0xffffffffL))) samples.add(pos);
        }
        bounds=new AxisAlignedBB(x0,y0,z0,x1+1.0,y1+1.0,z1+1.0);
        chunkSamples=com.google.common.collect.ImmutableList.copyOf(samples);
        simpleBlocks=simple;
    }
    public NBTTagCompound save() {
        var t = Voxels.writeInternal(cells); t.setUniqueId("Id",id); t.setUniqueId("Owner",owner); t.setString("Source",source.toString());
        Assembly.write(t,assemblies);

        if(!assemblies.isEmpty()) t.setInteger("Formed",formed);
        if(undo!=null) t.setInteger("UndoCursor",undo.removed());
        t.setBoolean("Refundable",refundable); t.setBoolean("Complete",complete); t.setInteger("Placed",placed);
        var list = new NBTTagList(); for(var stack : paid) if(!stack.isEmpty()) list.appendTag(stack.writeToNBT(new NBTTagCompound())); t.setTag("Paid",list); return t;
    }
    public static StructureRecord load(NBTTagCompound t) {
        var r = new StructureRecord(t.getUniqueId("Owner"),new ResourceLocation(t.getString("Source")),Voxels.read(t),Assembly.read(t));
        r.formed=t.getInteger("Formed");
        if(r.formed<0||r.formed>r.assemblies.size()) throw Assemblies.invalid();
        r.id = t.getUniqueId("Id"); r.refundable = t.getBoolean("Refundable"); r.complete = t.getBoolean("Complete"); r.placed = t.getInteger("Placed");
        if(r.placed<0 || r.placed>r.cells.size() || (r.complete || r.formed>0) && r.placed!=r.cells.size())
            throw new IllegalArgumentException("Invalid structure progress");
        if(t.hasKey("UndoCursor")) {
            int cursor=t.hasKey("UndoCursor",3)?t.getInteger("UndoCursor"):-1;
            if(!LargeUndo.eligible(r)||r.complete||!r.refundable||cursor<0||cursor>=r.placed)
                throw new IllegalArgumentException("Invalid undo progress");
            r.undo=new LargeUndo(cursor);
        }
        for(var entry : t.getTagList("Paid",10)) { var stack = new ItemStack((NBTTagCompound)entry); if(!stack.isEmpty()) r.paid.add(stack); } return r;
    }
    public NBTTagCompound summary() {
        var t = new NBTTagCompound(); t.setUniqueId("Id",id); t.setUniqueId("Owner",owner);
        t.setIntArray("Min",new int[]{(int)bounds.minX,(int)bounds.minY,(int)bounds.minZ});
        t.setIntArray("Max",new int[]{(int)bounds.maxX,(int)bounds.maxY,(int)bounds.maxZ}); t.setInteger("Blocks",cells.size()); t.setBoolean("Complete",complete); return t;
    }
}
