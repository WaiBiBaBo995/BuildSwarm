package com.pureneko.buildswarm.data;

import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.state.BlockState;

/** Vanilla structure NBT, also used for compact palettes in saved jobs and blueprints. */
public final class Voxels {
    // The v1 clipboard and bundled templates use the pre-26.3 palette field names.
    public static CompoundTag writeState(BlockState state) {
        var vanilla = NbtUtils.writeBlockState(state);
        var tag = new CompoundTag();
        tag.putString("Name",vanilla.getStringOr("id",""));
        if (vanilla.contains("properties")) tag.put("Properties",vanilla.getCompoundOrEmpty("properties"));
        return tag;
    }

    private static BlockState readState(CompoundTag tag, HolderLookup.Provider lookup) {
        if (tag.contains("Name")) {
            var vanilla = new CompoundTag();
            vanilla.putString("id",tag.getStringOr("Name",""));
            if(tag.contains("Properties")) vanilla.put("properties",tag.getCompoundOrEmpty("Properties"));
            tag=vanilla;
        }
        var state=NbtUtils.readBlockState(lookup.lookupOrThrow(Registries.BLOCK),tag);
        if (state.isAir() && !net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(
                net.minecraft.resources.Identifier.parse(tag.getStringOr("id",""))))
            throw new IllegalArgumentException("Unknown structure block");
        return state;
    }

    public static List<Cell> read(CompoundTag tag, HolderLookup.Provider lookup) {
        var palette = tag.getListOrEmpty("palette");
        List<BlockState> states = new ArrayList<>();
        for (var entry : palette) states.add(readState((CompoundTag)entry,lookup));
        if (states.isEmpty()) throw new IllegalArgumentException("Missing or empty structure palette");
        if (tag.contains("BuildSwarmDeltas")) {
            if (tag.contains("blocks")) throw new IllegalArgumentException("Ambiguous structure block data");
            int[] data = tag.getIntArray("BuildSwarmDeltas").orElseThrow();
            if (data.length==0 || data.length%4!=0 || data.length>4_000_000)
                throw new IllegalArgumentException("Invalid packed structure size");
            var cells = new ArrayList<Cell>(data.length/4);
            int x=0, y=0, z=0;
            for (int i=0; i<data.length; i+=4) {
                x=Math.addExact(x,data[i]);
                y=Math.addExact(y,data[i+1]);
                z=Math.addExact(z,data[i+2]);
                int index=data[i+3];
                if(index<0 || index>=states.size() || states.get(index).isAir())
                    throw new IllegalArgumentException("Invalid packed structure palette index");
                cells.add(new Cell(new BlockPos(x,y,z),states.get(index),null));
            }
            return cells;
        }
        List<Cell> cells = new ArrayList<>();
        for (var entry : tag.getListOrEmpty("blocks")) {
            var b = (CompoundTag)entry; var p = b.getListOrEmpty("pos");
            int index = b.getIntOr("state", 0);
            if (p.size() != 3 || index < 0 || index >= states.size()) throw new IllegalArgumentException("Invalid structure block");
            var state = states.get(index);
            if (!state.isAir()) cells.add(new Cell(new BlockPos(p.getIntOr(0, 0), p.getIntOr(1, 0), p.getIntOr(2, 0)), state, b.contains("nbt") ? b.getCompoundOrEmpty("nbt").copy() : null));
        }
        return cells;
    }
    /**
     * Internal representation for large, block-only jobs. A real tuple per cell keeps
     * decoded size bounded by the NBT budget. Successive offsets compress well in placement
     * order and avoid allocating a compound, a list and four tags per cell. Data pack
     * exports and entries with block entities still use the vanilla form below.
     */
    public static CompoundTag writeInternal(List<Cell> cells) {
        if(cells.size()<512 || cells.size()>1_000_000 || cells.stream().anyMatch(c->c.nbt()!=null || c.state().isAir()))
            return write(cells);
        var tag=new CompoundTag();
        var palette=new ListTag();
        var indices=new IdentityHashMap<BlockState,Integer>();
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
                palette.add(writeState(cell.state()));
            }
            data[i++]=index;
        }
        tag.put("palette",palette);
        tag.putIntArray("BuildSwarmDeltas",data);
        return tag;
    }

    public static CompoundTag write(List<Cell> cells) {
        var tag = new CompoundTag(); var palette = new ListTag(); var blocks = new ListTag();
        Map<BlockState, Integer> indices = new LinkedHashMap<>();
        for (var cell : cells) {
            int index = indices.computeIfAbsent(cell.state(), state -> { palette.add(writeState(state)); return indices.size(); });
            var b = new CompoundTag(); var pos = new ListTag();
            pos.add(IntTag.valueOf(cell.pos().getX())); pos.add(IntTag.valueOf(cell.pos().getY())); pos.add(IntTag.valueOf(cell.pos().getZ()));
            b.put("pos", pos); b.putInt("state", index); if (cell.nbt() != null) b.put("nbt", cell.nbt().copy()); blocks.add(b);
        }
        tag.put("palette", palette); tag.put("blocks", blocks); tag.putInt("DataVersion", SharedConstants.getCurrentVersion().dataVersion().version());
        return tag;
    }
    public static BlockPos size(List<Cell> cells) {
        if (cells.isEmpty()) return BlockPos.ZERO;
        int minX = Integer.MAX_VALUE, minY = minX, minZ = minX, maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
        for (var c : cells) { var p = c.pos(); minX = Math.min(minX,p.getX()); minY = Math.min(minY,p.getY()); minZ = Math.min(minZ,p.getZ()); maxX = Math.max(maxX,p.getX()); maxY = Math.max(maxY,p.getY()); maxZ = Math.max(maxZ,p.getZ()); }
        return new BlockPos(maxX-minX+1, maxY-minY+1, maxZ-minZ+1);
    }
}
