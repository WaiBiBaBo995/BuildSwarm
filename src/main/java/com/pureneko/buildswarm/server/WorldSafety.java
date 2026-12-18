package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.BlockMask;
import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import lombok.var;
import net.minecraft.block.BlockCommandBlock;
import net.minecraft.block.BlockStructure;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

public final class WorldSafety {
    public static boolean internal;

    // Permit native assembly writes only at the reserved, rechecked positions.
    // In particular, an IE excavator may also try to assemble a neighboring wheel.
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Scope {
        WorldServer level;
        Set<BlockPos> positions;
    }
    private static Scope assemblyScope;
    public static boolean assemble(WorldServer level,List<Cell> cells,java.util.function.BooleanSupplier action) {
        if(assemblyScope!=null) return false;
        var positions=new HashSet<BlockPos>();
        for(var cell:cells) positions.add(cell.pos());
        assemblyScope=new Scope(level,positions);
        try { return action.getAsBoolean(); }
        finally { assemblyScope=null; }
    }
    public static boolean assembling(WorldServer level) { return assemblyScope!=null&&assemblyScope.level()==level; }
    public static boolean reservedWrite(BlockPos pos) { return assemblyScope.positions().contains(pos); }

    private static final Map<WorldServer,BlockMask> CLEARED=new WeakHashMap<>();
    public static boolean recentlyCleared(WorldServer level,BlockPos pos) { var set=CLEARED.get(level); return set!=null&&set.contains(pos); }
    public static void endTick(WorldServer level) { CLEARED.remove(level); }
    public static boolean special(IBlockState s) {
        var b = s.getBlock(); return b instanceof BlockCommandBlock || b instanceof BlockStructure || b == Blocks.MOB_SPAWNER || b == Blocks.STRUCTURE_VOID || b == Blocks.PISTON_EXTENSION || b == Blocks.PISTON_HEAD || b == Blocks.BEDROCK || b == Blocks.BARRIER || b == Blocks.END_PORTAL || b == Blocks.END_PORTAL_FRAME;
    }
    public static NBTTagCompound sanitize(NBTTagCompound original,boolean allowSpecial) {
        if(original == null) return null;
        if(allowSpecial) return original.copy();
        var result = new NBTTagCompound();
        for(String key : Arrays.asList("id","CustomName","color","Patterns","patterns","SkullOwner","profile")) if(original.hasKey(key)) result.setTag(key,original.getTag(key).copy());
        return result;
    }
    /** Before payment the destination is untouched. The loader's default place event reads
     * its proposed block from the world, which at this point is usually air. Keep the original
     * snapshot for protection rules, and expose the proposed state through both event getters. */
    public static final class PlannedPlaceEvent extends BlockEvent.PlaceEvent {
        private final IBlockState proposed;
        private PlannedPlaceEvent(EntityPlayerMP player,WorldServer level,Cell cell) {
            super(BlockSnapshot.getBlockSnapshot(level,cell.pos()),level.getBlockState(cell.pos().down()),player,EnumHand.MAIN_HAND);
            proposed=cell.state();
        }
        @Override public IBlockState getPlacedBlock() { return proposed==null?super.getPlacedBlock():proposed; }
        @Override public IBlockState getState() { return proposed==null?super.getState():proposed; }
    }
    public static boolean placeAllowed(EntityPlayerMP p,WorldServer level,Cell cell) {
        if(!level.isBlockModifiable(p,cell.pos()) || !p.capabilities.allowEdit) return false;
        boolean before = internal; internal = true;
        try { return !MinecraftForge.EVENT_BUS.post(new PlannedPlaceEvent(p,level,cell)); }
        finally { internal = before; }
    }
    public static boolean breakAllowed(EntityPlayerMP p,WorldServer level,BlockPos pos) {
        if(!level.isBlockModifiable(p,pos) || !p.capabilities.allowEdit) return false;
        boolean before = internal; internal = true;
        try { return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,pos,level.getBlockState(pos),p)); }
        finally { internal = before; }
    }
    public static boolean hasContents(WorldServer level,BlockPos pos) {
        return hasContents(level,pos,level.getBlockState(pos));
    }
    private static boolean hasContents(WorldServer level,BlockPos pos,IBlockState state) {
        var be = state.getBlock().hasTileEntity(state) ? level.getTileEntity(pos) : null;
        // Mekanism 9.x initially exposes a zero-sized inventory. Its isEmpty() dereferences
        // an uninitialized multiblock inventory until native formation succeeds.
        if(be instanceof IInventory) {
            IInventory inventory=(IInventory)be;
            for(int slot=0;slot<inventory.getSizeInventory();slot++)
                if(!inventory.getStackInSlot(slot).isEmpty()) return true;
        }
        if(be!=null) {
            if(com.pureneko.buildswarm.compat.MachinePresets.hasContents(level,pos)) return true;
            var adapter=com.pureneko.buildswarm.compat.Assemblies.owner(state);
            if(adapter!=null && adapter.hasContents(level,pos)) return true;
        }
        var items = be == null ? null : be.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY,null);
        if(items != null) for(int i=0;i<items.getSlots();i++) if(!items.getStackInSlot(i).isEmpty()) return true;
        var energy = be == null ? null : be.getCapability(CapabilityEnergy.ENERGY,null);
        if(energy != null && energy.getEnergyStored() > 0) return true;
        var fluid = be == null ? null : be.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY,null);
        if(fluid != null) for(var tank:fluid.getTankProperties()) if(tank.getContents()!=null&&tank.getContents().amount>0) return true;
        return false;
    }
    public static void spill(WorldServer level,BlockPos pos) {
        var be = level.getTileEntity(pos);
        if(be instanceof IInventory) {
            IInventory c=(IInventory)be;
            for(int i=0;i<c.getSizeInventory();i++) { var stack = c.removeStackFromSlot(i); if(!stack.isEmpty()) drop(level,pos,stack); }
            c.markDirty();
        } else {
            var items = be == null ? null : be.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY,null);
            if(items != null) for(int i=0;i<items.getSlots();i++) {
                ItemStack stack;
                if(items instanceof IItemHandlerModifiable) { IItemHandlerModifiable modifiable=(IItemHandlerModifiable)items; stack = modifiable.getStackInSlot(i).copy(); modifiable.setStackInSlot(i,ItemStack.EMPTY); }
                else stack = items.extractItem(i, Integer.MAX_VALUE, false);
                if(!stack.isEmpty()) drop(level,pos,stack);
            }
        }
    }
    private static void drop(WorldServer level,BlockPos pos,ItemStack stack) {
        var entity=new net.minecraft.entity.item.EntityItem(level,pos.getX()+0.5,pos.getY()+0.5,pos.getZ()+0.5,stack); entity.setDefaultPickupDelay(); level.spawnEntity(entity);
    }
    public static void place(WorldServer level,Cell cell) {
        boolean before = internal; internal = true;
        try {
            level.setBlockState(cell.pos(),cell.state(),2);
            if(cell.nbt() != null) {
                var be = level.getTileEntity(cell.pos());
                if(be != null) { var tag = cell.nbt().copy(); tag.setInteger("x",cell.pos().getX()); tag.setInteger("y",cell.pos().getY()); tag.setInteger("z",cell.pos().getZ()); be.readFromNBT(tag); be.markDirty(); level.notifyBlockUpdate(cell.pos(),cell.state(),cell.state(),3); }
            }
        } finally { internal = before; }
    }
    static boolean machinesIntact(WorldServer level,StructureRecord r) {
        if(r.complete && r.formed!=r.assemblies.size()) return false;
        if(r.formed>0) {
            var plans=r.plans(level);
            for(int i=0;i<r.formed;i++) if(!plans.get(i).formed(level)) return false;
        }
        return true;
    }
    static boolean canRemoveMachines(WorldServer level,StructureRecord r,boolean direct) {
        if(r.formed==0) return true;
        var plans=r.plans(level);
        for(int i=0;i<r.formed;i++) {
            var plan=plans.get(i);
            if(!plan.adapter().canDismantle(level,plan.assembly())) return false;
            // A normal break or explosion has no second hold to confirm a loaded machine.
            if(direct&&plan.adapter().deferred())
                for(var cell:plan.cells()) if(hasContents(level,cell.pos())) return false;
        }
        return true;
    }

    // Older records may describe standalone cells where native removal would now
    // break an entire machine. Never erase cells outside the verified footprint.
    private static boolean untrackedMachine(WorldServer level,StructureRecord r,Cell cell,IBlockState state) {
        if(!state.getBlock().hasTileEntity(state)) return false;
        var adapter=com.pureneko.buildswarm.compat.Assemblies.owner(state);
        return adapter!=null&&adapter.deferred()&&!r.isAssemblyCell(level,cell.pos());
    }

    static boolean demolitionIntact(WorldServer level,StructureRecord r) {
        for(var cell:r.cells) {
            IBlockState current=level.getBlockState(cell.pos());
            if(untrackedMachine(level,r,cell,current)) return false;
            // A command, piston or another mod may have bypassed Forge's break hook.
            // Never erase its replacement or pay the recipe twice.
            if(!r.isFormedCell(level,cell.pos()) && current.getBlock()!=cell.state().getBlock()) return false;
        }
        return true;
    }
    public static boolean intact(WorldServer level,StructureRecord r,boolean checkContents) {
        if(!machinesIntact(level,r)||checkContents&&!canRemoveMachines(level,r,false)) return false;
        if(r.placed==r.cells.size()) {
            for(var sample:r.chunkSamples) if(!level.isBlockLoaded(sample)) return false;
        }
        for(int i=0;i<r.placed;i++) {
            var c = r.cells.get(i);
            if(r.placed!=r.cells.size() && !level.isBlockLoaded(c.pos())) return false;
            if(r.deferred(level,c.pos())) continue;
            var state=level.getBlockState(c.pos());
            if(checkContents&&(untrackedMachine(level,r,c,state)||hasContents(level,c.pos(),state))) return false;
            if(r.isFormedCell(level,c.pos())) continue;
            if(!state.equals(c.state()) && !(state.getBlock()==c.state().getBlock()&&r.isMekCell(level,c.pos()))) return false;

            if(c.nbt()==null) continue;
            var be = level.getTileEntity(c.pos());
            if(be != null && !sanitize(be.writeToNBT(new NBTTagCompound()),false).equals(sanitize(c.nbt(),false))) return false;
        } return true;
    }
    // Only for a verified plain block. Do not advance the saved undo cursor on a veto.
    static boolean clearPlain(WorldServer level,BlockPos pos) {
        boolean before=internal;
        internal=true;
        try {
            if(!level.setBlockState(pos,Blocks.AIR.getDefaultState(),2)
                || !level.isAirBlock(pos)) return false;
            CLEARED.computeIfAbsent(level,key->new BlockMask()).add(pos);
            return true;
        } finally { internal=before; }
    }
    public static void erase(WorldServer level,StructureRecord r,boolean dropContents) {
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
                    level.getBlockState(c.pos()).getBlock().hasTileEntity(level.getBlockState(c.pos()))) level.removeTileEntity(c.pos());
                level.setBlockState(c.pos(),Blocks.AIR.getDefaultState(),2);
            }
        } finally { internal = before; }
    }
}
