package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import com.pureneko.buildswarm.data.BlockMask;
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

    // Permit native assembly writes only at the reserved, rechecked positions.
    // In particular, an IE excavator may also try to assemble a neighboring wheel.
    private record Scope(ServerLevel level,Set<BlockPos> positions) {}
    private static Scope assemblyScope;
    public static boolean assemble(ServerLevel level,List<Cell> cells,java.util.function.BooleanSupplier action) {
        if(assemblyScope!=null) return false;
        var positions=new HashSet<BlockPos>();
        for(var cell:cells) positions.add(cell.pos());
        assemblyScope=new Scope(level,positions);
        try { return action.getAsBoolean(); }
        finally { assemblyScope=null; }
    }
    public static boolean assembling(ServerLevel level) { return assemblyScope!=null&&assemblyScope.level()==level; }
    public static boolean reservedWrite(BlockPos pos) { return assemblyScope.positions().contains(pos); }

    private static final Map<ServerLevel,BlockMask> CLEARED=new WeakHashMap<>();
    public static boolean recentlyCleared(ServerLevel level,BlockPos pos) { var set=CLEARED.get(level); return set!=null&&set.contains(pos); }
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
    /** Before payment the destination is untouched. The loader's default place event reads
     * its proposed block from the world, which at this point is usually air. Keep the original
     * snapshot for protection rules, and expose the proposed state through both event getters. */
    public static final class PlannedPlaceEvent extends BlockEvent.EntityPlaceEvent {
        private final BlockState proposed;
        private PlannedPlaceEvent(ServerPlayer player,ServerLevel level,Cell cell) {
            super(BlockSnapshot.create(level.dimension(),level,cell.pos()),level.getBlockState(cell.pos().below()),player);
            proposed=cell.state();
        }
        @Override public BlockState getPlacedBlock() { return proposed==null?super.getPlacedBlock():proposed; }
        @Override public BlockState getState() { return proposed==null?super.getState():proposed; }
    }
    public static boolean placeAllowed(ServerPlayer p,ServerLevel level,Cell cell) {
        if(!level.mayInteract(p,cell.pos()) || !p.mayBuild()) return false;
        boolean before = internal; internal = true;
        try { return !NeoForge.EVENT_BUS.post(new PlannedPlaceEvent(p,level,cell)).isCanceled(); }
        finally { internal = before; }
    }
    public static boolean breakAllowed(ServerPlayer p,ServerLevel level,BlockPos pos) {
        if(!level.mayInteract(p,pos) || !p.mayBuild()) return false;
        boolean before = internal; internal = true;
        try { return !NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.block.BreakBlockEvent(level,pos,level.getBlockState(pos),p)).isCanceled(); }
        finally { internal = before; }
    }
    public static boolean hasContents(ServerLevel level,BlockPos pos) {
        return hasContents(level,pos,level.getBlockState(pos));
    }
    private static boolean hasContents(ServerLevel level,BlockPos pos,BlockState state) {
        var be = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        if(be instanceof Container c && !c.isEmpty()) return true;
        if(be!=null) {
            var adapter=com.pureneko.buildswarm.compat.Assemblies.owner(be.getBlockState());
            if(adapter!=null && adapter.hasContents(level,pos)) return true;
        }
        var items = level.getCapability(Capabilities.Item.BLOCK,pos,state,be,null);
        if(items != null) for(int i=0;i<items.size();i++) if(items.getAmountAsLong(i) > 0) return true;
        var energy = level.getCapability(Capabilities.Energy.BLOCK,pos,state,be,null);
        if(energy != null && energy.getAmountAsLong() > 0) return true;
        var fluid = level.getCapability(Capabilities.Fluid.BLOCK,pos,state,be,null);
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
    static boolean machinesIntact(ServerLevel level,StructureRecord r) {
        if(r.complete && r.formed!=r.assemblies.size()) return false;
        if(r.formed>0) {
            var plans=r.plans(level);
            for(int i=0;i<r.formed;i++) if(!plans.get(i).formed(level)) return false;
        }
        return true;
    }
    public static boolean intact(ServerLevel level,StructureRecord r,boolean checkContents) {
        if(!machinesIntact(level,r)) return false;
        if(r.placed==r.cells.size()) {
            for(var sample:r.chunkSamples) if(!level.hasChunkAt(sample)) return false;
        }
        for(int i=0;i<r.placed;i++) {
            var c = r.cells.get(i);
            if(r.placed!=r.cells.size() && !level.hasChunkAt(c.pos())) return false;
            if(r.deferred(level,c.pos())) continue;
            var state=level.getBlockState(c.pos());
            if(checkContents&&hasContents(level,c.pos(),state)) return false;
            if(r.isFormedCell(level,c.pos())) continue;
            if(!state.equals(c.state())) return false;
            if(c.nbt()==null) continue;
            var be = level.getBlockEntity(c.pos());
            if(be != null && !sanitize(be.saveWithFullMetadata(level.registryAccess()),false).equals(sanitize(c.nbt(),false))) return false;
        } return true;
    }
    // Only for a verified plain block. Do not advance the saved undo cursor on a veto.
    static boolean clearPlain(ServerLevel level,BlockPos pos) {
        boolean before=internal;
        internal=true;
        try {
            if(!level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)
                || !level.getBlockState(pos).isAir()) return false;
            CLEARED.computeIfAbsent(level,key->new BlockMask()).add(pos);
            return true;
        } finally { internal=before; }
    }
    public static void erase(ServerLevel level,StructureRecord r,boolean dropContents) {
        boolean before = internal; internal = true;
        try {
            Set<BlockPos> handled=new HashSet<>();
            if(r.formed>0) {
                var plans=r.plans(level);
                for(int i=0;i<r.formed;i++) {
                    var plan=plans.get(i);
                    if(dropContents && plan.adapter().collectDrops(level,plan.assembly(),plan.cells(),
                            stack->{ if(!stack.isEmpty()) drop(level,plan.cells().get(0).pos(),stack); })) {
                        for(var cell:plan.cells()) handled.add(cell.pos());
                    }
                    plan.adapter().prepareRemoval(level,plan.assembly(),plan.cells());
                }
            }
            var cleared=CLEARED.computeIfAbsent(level,key->new BlockMask());
            // Plain blocks have no teardown order dependencies. Clearing bottom first
            // lets heightmaps retain the old top until the last change to each column.
            for(int n=0;n<r.placed;n++) {
                var c=r.cells.get(r.simpleBlocks ? n : r.placed-1-n);
                if(r.deferred(level,c.pos())) continue;
                cleared.add(c.pos());
                if(dropContents&&!handled.contains(c.pos())) spill(level,c.pos());
                // A native machine must see its original, marked block entity in onRemove.
                // Removing that entity early can make the mod recreate its raw materials.
                if(!r.isFormedCell(level,c.pos()) &&
                    (dropContents ? level.getBlockState(c.pos()) : c.state()).hasBlockEntity()) level.removeBlockEntity(c.pos());
                level.setBlock(c.pos(),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        } finally { internal = before; }
    }
}
