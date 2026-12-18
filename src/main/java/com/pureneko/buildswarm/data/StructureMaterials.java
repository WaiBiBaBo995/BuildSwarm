package com.pureneko.buildswarm.data;

import com.pureneko.buildswarm.compat.*;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.*;
import net.minecraft.item.*;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

public final class StructureMaterials {
    public static List<Material> fromTemplate(List<Cell> cells) { return fromTemplate(cells,new BlockMask()); }
    public static List<Material> fromTemplate(List<Cell> cells,BlockMask occupied) {
        Map<BlockPos,IBlockState> paired=new HashMap<>();
        for(Cell cell:cells) {
            IBlockState state=cell.state();
            if(state.getBlock()==Blocks.AIR) continue;
            if(!occupied.add(cell.pos())) throw new IllegalArgumentException("Overlapping blocks at "+cell.pos());
            if(state.getBlock() instanceof BlockDoor || state.getBlock() instanceof BlockDoublePlant || state.getBlock() instanceof BlockBed)
                paired.put(cell.pos(),state);
        }
        paired.forEach((pos,state)->{
            Block block=state.getBlock();
            if(block instanceof BlockBed) {
                EnumFacing facing=state.getValue(BlockBed.FACING);
                IBlockState other=paired.get(pos.offset(upper(state)?facing.getOpposite():facing));
                if(other==null||other.getBlock()!=block||upper(other)==upper(state)||other.getValue(BlockBed.FACING)!=facing)
                    throw new IllegalArgumentException("Incomplete bed at "+pos);
            } else {
                IBlockState other=paired.get(upper(state)?pos.down():pos.up());
                if(other==null||other.getBlock()!=block||upper(other)==upper(state))
                    throw new IllegalArgumentException("Incomplete double block at "+pos);
            }
        });
        return fromBlocks(cells);
    }
    private static boolean upper(IBlockState state) {
        Block block=state.getBlock();
        return block instanceof BlockBed && state.getValue(BlockBed.PART)==BlockBed.EnumPartType.HEAD
            || block instanceof BlockDoor && state.getValue(BlockDoor.HALF)==BlockDoor.EnumDoorHalf.UPPER
            || block instanceof BlockDoublePlant && state.getValue(BlockDoublePlant.HALF)==BlockDoublePlant.EnumBlockHalf.UPPER;
    }
    public static List<Material> fromBlocks(List<Cell> cells) {
        Map<IBlockState,Integer> grouped=new LinkedHashMap<>();
        for(Cell cell:cells) grouped.merge(cell.state(),1,Math::addExact);
        Map<Material,Integer> costs=new LinkedHashMap<>();
        grouped.forEach((state,amount)->{
            Block block=state.getBlock();
            if(block==Blocks.AIR || upper(state)) return;
            AssemblyAdapter adapter=Assemblies.owner(state);
            if(adapter!=null&&!adapter.charge(state)) return;
            ItemStack item=itemFor(state);
            if(item.isEmpty()) throw new IllegalArgumentException("No item for "+state);
            if(IEDummyAdapter.isDummy(state)) {
                int height=IEDummyAdapter.height(state);
                if(amount%height!=0) throw new IllegalArgumentException("Incomplete IE device");
                amount/=height;
            }
            int n=Math.multiplyExact(amount,item.getCount());
            item.setCount(1);
            costs.merge(Material.exact(item),n,Math::addExact);
            if(adapter!=null) {
                ItemStack blade=MachinePresets.rotorBlade(state);
                if(!blade.isEmpty()) costs.merge(Material.exact(blade),Math.multiplyExact(amount,2),Math::addExact);
            }
        });
        List<Material> result=new ArrayList<>();
        costs.forEach((key,n)->result.add(new Material(key.id(),n,key.components())));
        return result;
    }
    private static ItemStack itemFor(IBlockState state) {
        Block b=state.getBlock();
        if(!b.getRegistryName().getNamespace().equals("minecraft")) {
            ItemStack part=MachinePresets.material(state);
            if(!part.isEmpty()) return part;
        }
        if(b instanceof BlockDoor) return new ItemStack(((BlockDoor)b).getItem(null,BlockPos.ORIGIN,state).getItem());
        if(b==Blocks.BED) return new ItemStack(Items.BED,1,14);
        if(b==Blocks.REDSTONE_WIRE) return new ItemStack(Items.REDSTONE);
        if(b==Blocks.STANDING_SIGN || b==Blocks.WALL_SIGN) return new ItemStack(Items.SIGN);
        if(b==Blocks.LIT_FURNACE) return new ItemStack(Blocks.FURNACE);
        if(b==Blocks.LIT_REDSTONE_LAMP) return new ItemStack(Blocks.REDSTONE_LAMP);
        if(b==Blocks.UNLIT_REDSTONE_TORCH) return new ItemStack(Blocks.REDSTONE_TORCH);
        if(b==Blocks.POWERED_REPEATER||b==Blocks.UNPOWERED_REPEATER) return new ItemStack(Items.REPEATER);
        if(b==Blocks.POWERED_COMPARATOR||b==Blocks.UNPOWERED_COMPARATOR) return new ItemStack(Items.COMPARATOR);
        if(b==Blocks.CAULDRON) return new ItemStack(Items.CAULDRON);
        if(b==Blocks.FLOWER_POT) return new ItemStack(Items.FLOWER_POT);
        if(b==Blocks.SNOW_LAYER) return new ItemStack(Blocks.SNOW_LAYER,state.getValue(BlockSnow.LAYERS));
        if(b==Blocks.DOUBLE_STONE_SLAB) return new ItemStack(Blocks.STONE_SLAB,2,b.damageDropped(state));
        if(b==Blocks.DOUBLE_STONE_SLAB2) return new ItemStack(Blocks.STONE_SLAB2,2,b.damageDropped(state));
        if(b==Blocks.DOUBLE_WOODEN_SLAB) return new ItemStack(Blocks.WOODEN_SLAB,2,b.damageDropped(state));
        if(b==Blocks.PURPUR_DOUBLE_SLAB) return new ItemStack(Blocks.PURPUR_SLAB,2);
        Item item=Item.getItemFromBlock(b);
        if(item==Items.AIR) return ItemStack.EMPTY;
        return new ItemStack(item,1,item.getHasSubtypes()?b.damageDropped(state):0);
    }
}
