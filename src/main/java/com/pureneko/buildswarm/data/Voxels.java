package com.pureneko.buildswarm.data;

import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.state.BlockState;

/** Vanilla structure NBT, also used for compact palettes in saved jobs and blueprints. */
public final class Voxels {
    public static List<Cell> read(CompoundTag tag, HolderLookup.Provider lookup) {
        var palette = tag.getListOrEmpty("palette");
        List<BlockState> states = new ArrayList<>();
        for (var entry : palette) states.add(NbtUtils.readBlockState(lookup.lookupOrThrow(Registries.BLOCK), (CompoundTag)entry));
        if (states.isEmpty()) throw new IllegalArgumentException("Missing or empty structure palette");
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
    public static CompoundTag write(List<Cell> cells) {
        var tag = new CompoundTag(); var palette = new ListTag(); var blocks = new ListTag();
        Map<BlockState, Integer> indices = new LinkedHashMap<>();
        for (var cell : cells) {
            int index = indices.computeIfAbsent(cell.state(), state -> { palette.add(NbtUtils.writeBlockState(state)); return indices.size(); });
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
