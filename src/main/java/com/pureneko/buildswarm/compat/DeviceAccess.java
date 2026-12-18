package com.pureneko.buildswarm.compat;

import blusunrize.immersiveengineering.api.IEProperties;
import blusunrize.immersiveengineering.common.IEContent;
import blusunrize.immersiveengineering.common.blocks.IEBlockInterfaces.*;
import blusunrize.immersiveengineering.common.blocks.metal.*;
import blusunrize.immersiveengineering.common.util.inventory.IIEInventory;
import com.pureneko.buildswarm.data.Assembly;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

/** Keep optional class references behind the IE loader check. */
final class DeviceAccess {
    private static final Map<ResourceLocation,IBlockState> STATES=new LinkedHashMap<>();
    static {
        register("cloche",BlockTypes_MetalDevice1.BELLJAR);
        register("sample_drill",BlockTypes_MetalDevice1.SAMPLE_DRILL);
        register("blastfurnace_preheater",BlockTypes_MetalDevice1.BLAST_FURNACE_PREHEATER);
        register("turret_gun",BlockTypes_MetalDevice1.TURRET_GUN);
        register("turret_chem",BlockTypes_MetalDevice1.TURRET_CHEM);
        STATES.put(new ResourceLocation("immersiveengineering:fluid_pump"),IEContent.blockMetalDevice0.getStateFromMeta(BlockTypes_MetalDevice0.FLUID_PUMP.getMeta()));
    }
    private static void register(String name,BlockTypes_MetalDevice1 value) {
        STATES.put(new ResourceLocation("immersiveengineering",name),IEContent.blockMetalDevice1.getStateFromMeta(value.getMeta()));
    }
    static ResourceLocation type(IBlockState state) {
        if(state==null) return null;
        if(state.getBlock()!=IEContent.blockMetalDevice0 && state.getBlock()!=IEContent.blockMetalDevice1) return null;
        for(Map.Entry<ResourceLocation,IBlockState> pair:STATES.entrySet()) {
            IBlockState match=pair.getValue();
            if(state.getBlock()==match.getBlock()&&state.getBlock().getMetaFromState(state)==match.getBlock().getMetaFromState(match)) return pair.getKey();
        }
        return null;
    }
    static IBlockState state(ResourceLocation type,EnumFacing facing) { return face(STATES.get(type),facing); }
    static IBlockState face(IBlockState state,EnumFacing face) {
        if(state.getPropertyKeys().contains(IEProperties.FACING_ALL)) return state.withProperty(IEProperties.FACING_ALL,face);
        if(state.getPropertyKeys().contains(IEProperties.FACING_HORIZONTAL)) return state.withProperty(IEProperties.FACING_HORIZONTAL,face);
        return state;
    }
    static EnumFacing face(IBlockState state) {
        if(state.getPropertyKeys().contains(IEProperties.FACING_ALL)) {
            EnumFacing facing=state.getValue(IEProperties.FACING_ALL);
            return facing.getAxis().isHorizontal()?facing:EnumFacing.NORTH;
        }
        if(state.getPropertyKeys().contains(IEProperties.FACING_HORIZONTAL)) return state.getValue(IEProperties.FACING_HORIZONTAL);
        return EnumFacing.NORTH;
    }
    static Assembly locate(WorldServer world,BlockPos pos,IBlockState state) {
        ResourceLocation id=type(state);
        if(id==null) return null;
        for(int y=0;y<IEDummyAdapter.height(id);y++) {
            BlockPos base=pos.down(y);
            if(!id.equals(type(world.getBlockState(base)))) return null;
            TileEntity tile=world.getTileEntity(base);
            if(!(tile instanceof IHasDummyBlocks)) return null;
            if(((IHasDummyBlocks)tile).isDummy()) continue;
            EnumFacing face=tile instanceof IDirectionalTile?((IDirectionalTile)tile).getFacing():EnumFacing.NORTH;
            return new Assembly(id,base,face,false,Optional.empty());
        }
        return null;
    }
    static boolean form(WorldServer world,Assembly a) {
        IBlockState state=state(a.type(),a.facing());
        if(!world.setBlockState(a.origin(),state,2)) return false;
        TileEntity base=world.getTileEntity(a.origin());
        if(!(base instanceof IHasDummyBlocks)) return false;
        if(base instanceof IDirectionalTile) ((IDirectionalTile)base).setFacing(a.facing());
        ((IHasDummyBlocks)base).placeDummies(a.origin(),state,EnumFacing.UP,0.5F,1F,0.5F);
        for(int i=0;i<IEDummyAdapter.height(a.type());i++) {
            TileEntity part=world.getTileEntity(a.origin().up(i));
            if(part==null) return false;
            part.markDirty(); world.notifyBlockUpdate(part.getPos(),state,state,3);
        }
        return true;
    }
    static boolean hasInventory(TileEntity tile) {
        if(tile instanceof TileEntityBelljar) {
            TileEntityBelljar jar=(TileEntityBelljar)tile;
            if(jar.energyStorage.getEnergyStored()>0 || jar.tank.getFluidAmount()>0) return true;
        }
        if(!(tile instanceof IIEInventory)) return false;
        List<ItemStack> slots=((IIEInventory)tile).getInventory();
        return slots!=null && slots.stream().anyMatch(s->!s.isEmpty());
    }
    static boolean empty(TileEntity tile,Consumer<ItemStack> drop) {
        if(!(tile instanceof IIEInventory)) return false;
        List<ItemStack> inventory=((IIEInventory)tile).getInventory();
        if(inventory==null) return false;
        for(int i=0;i<inventory.size();i++) {
            ItemStack stack=inventory.set(i,ItemStack.EMPTY);
            if(!stack.isEmpty()) drop.accept(stack);
        }
        tile.markDirty();
        return true;
    }
}
