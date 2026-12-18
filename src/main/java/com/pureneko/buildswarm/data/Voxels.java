package com.pureneko.buildswarm.data;

import lombok.var;
import java.util.*;
import net.minecraft.util.math.BlockPos;

import net.minecraft.nbt.*;
import net.minecraft.block.state.IBlockState;

/** Vanilla structure NBT, also used for compact palettes in saved jobs and blueprints. */
public final class Voxels {
    public static List<Cell> read(NBTTagCompound tag) {
        var palette = tag.getTagList("palette", net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND);
        List<IBlockState> states = new ArrayList<>();
        for (var entry : palette) states.add(ModernState.read((NBTTagCompound)entry));
        if (states.isEmpty()) throw new IllegalArgumentException("Missing or empty structure palette");
        if (tag.hasKey("BuildSwarmDeltas")) {
            if (tag.hasKey("blocks")) throw new IllegalArgumentException("Ambiguous structure block data");
            int[] data = tag.getIntArray("BuildSwarmDeltas");
            if (data.length==0 || data.length%4!=0 || data.length>4_000_000)
                throw new IllegalArgumentException("Invalid packed structure size");
            var cells = new ArrayList<Cell>(data.length/4);
            int x=0, y=0, z=0;
            for (int i=0; i<data.length; i+=4) {
                x=Math.addExact(x,data[i]);
                y=Math.addExact(y,data[i+1]);
                z=Math.addExact(z,data[i+2]);
                int index=data[i+3];
                if(index<0 || index>=states.size() || states.get(index).getBlock()==net.minecraft.init.Blocks.AIR)
                    throw new IllegalArgumentException("Invalid packed structure palette index");
                cells.add(new Cell(new BlockPos(x,y,z),states.get(index),null));
            }
            return cells;
        }
        List<Cell> cells = new ArrayList<>();
        for (var entry : tag.getTagList("blocks", net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND)) {
            var b = (NBTTagCompound)entry; var p = b.getTagList("pos", net.minecraftforge.common.util.Constants.NBT.TAG_INT);
            int index = b.getInteger("state");
            if (p.tagCount() != 3 || index < 0 || index >= states.size()) throw new IllegalArgumentException("Invalid structure block");
            var state = states.get(index);
            if (state.getBlock()!=net.minecraft.init.Blocks.AIR) cells.add(new Cell(new BlockPos(p.getIntAt(0), p.getIntAt(1), p.getIntAt(2)), state, b.hasKey("nbt") ? b.getCompoundTag("nbt").copy() : null));
        }
        return cells;
    }
    /**
     * Internal representation for large, block-only jobs. A real tuple per cell keeps
     * decoded size bounded by the NBT budget. Successive offsets compress well in placement
     * order and avoid allocating a compound, a list and four tags per cell. Data pack
     * exports and entries with block entities still use the vanilla form below.
     */
    public static NBTTagCompound writeInternal(List<Cell> cells) {
        if(cells.size()<512 || cells.size()>1_000_000 || cells.stream().anyMatch(c->c.nbt()!=null || c.state().getBlock()==net.minecraft.init.Blocks.AIR))
            return write(cells);
        var tag=new NBTTagCompound();
        var palette=new NBTTagList();
        var indices=new IdentityHashMap<IBlockState,Integer>();
        int[] data=new int[cells.size()*4];
        int x=0, y=0, z=0, i=0;
        for(var cell:cells) {
            var pos=cell.pos();
            data[i++]=Math.subtractExact(pos.getX(),x);
            data[i++]=Math.subtractExact(pos.getY(),y);
            data[i++]=Math.subtractExact(pos.getZ(),z);
            x=pos.getX(); y=pos.getY(); z=pos.getZ();
            var index=indices.get(cell.state());
            if(index==null) {
                index=indices.size();
                indices.put(cell.state(),index);
                palette.appendTag(ModernState.write(cell.state()));
            }
            data[i++]=index;
        }
        tag.setTag("palette",palette);
        tag.setIntArray("BuildSwarmDeltas",data);
        return tag;
    }

    public static NBTTagCompound write(List<Cell> cells) {
        var tag = new NBTTagCompound(); var palette = new NBTTagList(); var blocks = new NBTTagList();
        Map<IBlockState, Integer> indices = new LinkedHashMap<>();
        for (var cell : cells) {
            int index = indices.computeIfAbsent(cell.state(), state -> { palette.appendTag(ModernState.write(state)); return indices.size(); });
            var b = new NBTTagCompound(); var pos = new NBTTagList();
            pos.appendTag(new NBTTagInt(cell.pos().getX())); pos.appendTag(new NBTTagInt(cell.pos().getY())); pos.appendTag(new NBTTagInt(cell.pos().getZ()));
            b.setTag("pos", pos); b.setInteger("state", index); if (cell.nbt() != null) b.setTag("nbt", cell.nbt().copy()); blocks.appendTag(b);
        }
        tag.setTag("palette", palette); tag.setTag("blocks", blocks); tag.setInteger("DataVersion", 1343);
        return tag;
    }
    public static BlockPos size(List<Cell> cells) {
        if (cells.isEmpty()) return BlockPos.ORIGIN;
        int minX = Integer.MAX_VALUE, minY = minX, minZ = minX, maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
        for (var c : cells) { var p = c.pos(); minX = Math.min(minX,p.getX()); minY = Math.min(minY,p.getY()); minZ = Math.min(minZ,p.getZ()); maxX = Math.max(maxX,p.getX()); maxY = Math.max(maxY,p.getY()); maxZ = Math.max(maxZ,p.getZ()); }
        return new BlockPos(maxX-minX+1, maxY-minY+1, maxZ-minZ+1);
    }
}
