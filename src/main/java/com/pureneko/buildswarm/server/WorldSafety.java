package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;

public final class WorldSafety {
    public static boolean internal;
    private static final Map<ServerLevel,Set<BlockPos>> CLEARED=new WeakHashMap<>();
    public static boolean recentlyCleared(ServerLevel level,BlockPos pos) { return CLEARED.getOrDefault(level,Set.of()).contains(pos); }
    public static void endTick(ServerLevel level) { CLEARED.remove(level); }
    public static boolean special(BlockState s) {
        var b = s.getBlock(); return b instanceof CommandBlock || b instanceof StructureBlock || b instanceof JigsawBlock || b == Blocks.BEDROCK || b == Blocks.BARRIER || b == Blocks.END_PORTAL || b == Blocks.END_PORTAL_FRAME;
    }
    public static CompoundTag sanitize(CompoundTag original,boolean allowSpecial) {
        if(original == null) return null;
        if(allowSpecial) return original.copy();
        var result = new CompoundTag();
        for(String key : List.of("id","CustomName","color","Patterns","patterns","SkullOwner","profile")) if(original.contains(key)) result.put(key,original.get(key).copy());
        return result;
    }
    public static boolean placeAllowed(ServerPlayer p,ServerLevel level,Cell cell) {
        if(!level.mayInteract(p,cell.pos()) || !p.mayBuild()) return false;
        boolean before = internal; internal = true;
        try { return !NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(),level,cell.pos()),level.getBlockState(cell.pos().below()),p)).isCanceled(); }
        finally { internal = before; }
    }
    public static boolean breakAllowed(ServerPlayer p,ServerLevel level,BlockPos pos) {
        if(!level.mayInteract(p,pos) || !p.mayBuild()) return false;
        boolean before = internal; internal = true;
        try { return !NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.block.BreakBlockEvent(level,pos,level.getBlockState(pos),p)).isCanceled(); }
        finally { internal = before; }
    }
    public static boolean hasContents(ServerLevel level,BlockPos pos) {
        var be = level.getBlockEntity(pos);
        if(be instanceof Container c && !c.isEmpty()) return true;
        var items = level.getCapability(Capabilities.Item.BLOCK,pos,null);
        if(items != null) for(int i=0;i<items.size();i++) if(items.getAmountAsLong(i) > 0) return true;
        var energy = level.getCapability(Capabilities.Energy.BLOCK,pos,null);
        if(energy != null && energy.getAmountAsLong() > 0) return true;
        var fluid = level.getCapability(Capabilities.Fluid.BLOCK,pos,null);
        if(fluid != null) for(int i=0;i<fluid.size();i++) if(fluid.getAmountAsLong(i) > 0) return true;
        return false;
    }
    public static void spill(ServerLevel level,BlockPos pos) {
        var be = level.getBlockEntity(pos);
        if(be instanceof Container c) {
            for(int i=0;i<c.getContainerSize();i++) { var stack = c.removeItemNoUpdate(i); if(!stack.isEmpty()) drop(level,pos,stack); }
            c.setChanged();
        } else {
            var items = level.getCapability(Capabilities.Item.BLOCK,pos,null);
            if(items != null) for(int i=0;i<items.size();i++) {
                var resource = items.getResource(i);
                if (resource.isEmpty()) continue;
                int extracted;
                try (var transaction = Transaction.openRoot()) {
                    extracted = items.extract(i, resource, Integer.MAX_VALUE, transaction);
                    transaction.commit();
                }
                if (extracted > 0) drop(level, pos, resource.toStack(extracted));
            }
        }
    }
    private static void drop(ServerLevel level,BlockPos pos,ItemStack stack) {
        var entity=new net.minecraft.world.entity.item.ItemEntity(level,pos.getX()+0.5,pos.getY()+0.5,pos.getZ()+0.5,stack); entity.setDefaultPickUpDelay(); level.addFreshEntity(entity);
    }
    public static void place(ServerLevel level,Cell cell) {
        boolean before = internal; internal = true;
        try {
            level.setBlock(cell.pos(),cell.state(),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if(cell.nbt() != null) {
                var be = level.getBlockEntity(cell.pos());
                if(be != null) { var tag = cell.nbt().copy(); tag.putInt("x",cell.pos().getX()); tag.putInt("y",cell.pos().getY()); tag.putInt("z",cell.pos().getZ()); be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag)); be.setChanged(); level.sendBlockUpdated(cell.pos(),cell.state(),cell.state(),3); }
            }
        } finally { internal = before; }
    }
    public static boolean intact(ServerLevel level,StructureRecord r,boolean checkContents) {
        for(int i=0;i<r.placed;i++) {
            var c = r.cells.get(i);
            if(!level.hasChunkAt(c.pos()) || !level.getBlockState(c.pos()).equals(c.state()) || (checkContents && hasContents(level,c.pos()))) return false;
            var be = level.getBlockEntity(c.pos());
            if(be != null && c.nbt() != null && !sanitize(be.saveWithFullMetadata(level.registryAccess()),false).equals(sanitize(c.nbt(),false))) return false;
        } return true;
    }
    public static void erase(ServerLevel level,StructureRecord r,boolean dropContents) {
        boolean before = internal; internal = true;
        try {
            for(int i=r.placed-1;i>=0;i--) { var c = r.cells.get(i); CLEARED.computeIfAbsent(level,key->new HashSet<>()).add(c.pos()); if(dropContents) spill(level,c.pos()); level.removeBlockEntity(c.pos()); level.setBlock(c.pos(),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }
        } finally { internal = before; }
    }
}
