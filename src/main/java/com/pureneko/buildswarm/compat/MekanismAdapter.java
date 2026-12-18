package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.*;
import java.util.*;
import mekanism.common.block.states.BlockStateBasic;
import mekanism.common.block.states.BlockStateBasic.BasicBlockType;
import mekanism.common.content.boiler.SynchronizedBoilerData;
import mekanism.common.content.matrix.SynchronizedMatrixData;
import mekanism.common.content.tank.SynchronizedTankData;
import mekanism.common.multiblock.SynchronizedData;
import mekanism.common.tier.*;
import mekanism.common.tile.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

/** Form the 9.x structures through their native update protocols. No cached tank or energy data is imported. */
final class MekanismAdapter implements AssemblyAdapter {
    @Override public boolean accepts(ResourceLocation type) {
        return MachinePresets.isMek(type)&&MachinePresets.available(type);
    }
    // Loose rotors cannot provide an identity or a trusted blade count.
    @Override public boolean owns(IBlockState state) { return MachinePresets.hasGenerators()&&GeneratorParts.rotor(state); }
    @Override public void prepareRemoval(WorldServer world,Assembly assembly,List<Cell> cells) {
        if(MachinePresets.machine(assembly.type()).equals("turbine")) GeneratorParts.clearBlades(world,cells);
    }
    @Override public Assembly locate(WorldServer world,BlockPos pos,IBlockState state) { return null; }

    private static Rotation rotation(Assembly a) {
        if(a.finish().isPresent()||a.mirrored()) throw Assemblies.invalid();
        switch(a.facing()) {
            case NORTH: return Rotation.NONE;
            case EAST: return Rotation.CLOCKWISE_90;
            case SOUTH: return Rotation.CLOCKWISE_180;
            case WEST: return Rotation.COUNTERCLOCKWISE_90;
            default: throw Assemblies.invalid();
        }
    }

    @Override public List<Cell> layout(WorldServer world,Assembly a) {
        Rotation rotation=rotation(a);
        List<Cell> result=new ArrayList<>();
        for(Cell c:MekanismLayout.cells(a.type())) result.add(c.at(a.origin(),rotation));
        return result;
    }

    @Override public boolean matches(WorldServer world,Assembly a,Cell cell) {
        IBlockState state=world.getBlockState(cell.pos());
        if(!samePart(state,cell.state())) return false;
        TileEntity tile=world.getTileEntity(cell.pos());
        if(MachinePresets.hasGenerators()&&!GeneratorParts.matches(tile,a)) return false;
        if(tile instanceof TileEntityMultiblock) {
            SynchronizedData<?> data=((TileEntityMultiblock<?>)tile).structure;
            return data!=null&&!data.destroyed;
        }
        if(tile instanceof TileEntityThermalEvaporationController) {
            TileEntityThermalEvaporationController controller=(TileEntityThermalEvaporationController)tile;
            return controller.structured&&controller.height==MachinePresets.parameters(a.type())[1]&&controller.facing==a.facing();
        }
        if(tile instanceof TileEntityInductionProvider)
            return ((TileEntityInductionProvider)tile).tier.getBaseTier()==cell.state().getValue(BlockStateBasic.tierProperty);
        if(tile instanceof TileEntityInductionCell)
            return ((TileEntityInductionCell)tile).tier.getBaseTier()==cell.state().getValue(BlockStateBasic.tierProperty);
        return tile!=null;
    }

    @Override public boolean form(EntityPlayerMP player,Assembly a,List<Cell> cells) {
        return prepare(player.getServerWorld(),new Assemblies.Plan(a,this,cells));
    }

    private static BlockPos opposite(Assembly a) {
        int[] size=MachinePresets.parameters(a.type());
        return a.origin().add(new BlockPos(size[0]-1,size[1]-1,size[2]-1).rotate(rotation(a)));
    }

    static boolean clearInterior(WorldServer level,Assemblies.Plan plan) {
        Assembly a=plan.assembly();
        Set<BlockPos> cells=new HashSet<>();
        for(Cell c:plan.cells()) cells.add(c.pos());
        for(BlockPos pos:BlockPos.getAllInBox(a.origin(),opposite(a)))
            if(!cells.contains(pos)&&(!level.isBlockLoaded(pos)||!level.isAirBlock(pos))) return false;
        return true;
    }

    private static boolean samePart(IBlockState actual,IBlockState expected) {
        return actual.getBlock()==expected.getBlock()&&actual.getBlock().getMetaFromState(actual)==expected.getBlock().getMetaFromState(expected);
    }

    static boolean prepare(WorldServer world,Assemblies.Plan plan) {
        if(!clearInterior(world,plan)) return false;
        Assembly a=plan.assembly();
        String kind=MachinePresets.machine(a.type());
        if(kind.equals("fusion")||kind.equals("turbine")) {
            for(Cell cell:plan.cells()) if(!samePart(world.getBlockState(cell.pos()),cell.state())) return false;
            return GeneratorParts.form(world,plan,kind.equals("fusion"));
        }
        TileEntityMultiblock<?> master=null;
        TileEntityThermalEvaporationController evaporator=null;
        for(Cell cell:plan.cells()) {
            if(BasicBlockType.get(world.getBlockState(cell.pos()))!=BasicBlockType.get(cell.state())) return false;
            TileEntity tile=world.getTileEntity(cell.pos());
            if(tile instanceof TileEntityMultiblock && master==null) master=(TileEntityMultiblock<?>)tile;
            if(tile instanceof TileEntityThermalEvaporationController) evaporator=(TileEntityThermalEvaporationController)tile;
            if(tile instanceof TileEntityInductionProvider||tile instanceof TileEntityInductionCell) {
                int tier=cell.state().getValue(BlockStateBasic.tierProperty).ordinal();
                if(tier>=4) throw Assemblies.invalid();
                if(tile instanceof TileEntityInductionProvider) ((TileEntityInductionProvider)tile).tier=InductionProviderTier.values()[tier];
                else ((TileEntityInductionCell)tile).tier=InductionCellTier.values()[tier];
                tile.markDirty();
            }
        }
        if(evaporator!=null) {
            evaporator.setFacing(a.facing());
            evaporator.onNeighborChange(evaporator.getBlockType());
            return evaporator.structured&&plan.formed(world);
        }
        if(master==null) return false;
        return update(world,plan,master);
    }

    static boolean update(WorldServer world,Assemblies.Plan plan,TileEntityMultiblock<?> master) {
        Assembly a=plan.assembly();
        master.doUpdate();
        SynchronizedData<?> data=master.structure;
        if(data==null||data.destroyed||data.minLocation==null||data.maxLocation==null) return false;
        BlockPos far=opposite(a);
        return data.minLocation.getPos().equals(Placement.minimum(a.origin(),far))
            && data.maxLocation.getPos().equals(Placement.maximum(a.origin(),far))&&plan.formed(world);
    }

    static boolean contents(WorldServer world,BlockPos pos) {
        TileEntity tile=world.getTileEntity(pos);
        if(MachinePresets.hasGenerators()&&GeneratorParts.contents(tile)) return true;
        if(tile instanceof TileEntityInductionCell) return ((TileEntityInductionCell)tile).getEnergy()>0;
        if(tile instanceof TileEntityThermalEvaporationController) {
            TileEntityThermalEvaporationController c=(TileEntityThermalEvaporationController)tile;
            return c.inputTank.getFluidAmount()>0||c.outputTank.getFluidAmount()>0;
        }
        if(!(tile instanceof TileEntityMultiblock)) return false;
        SynchronizedData<?> data=((TileEntityMultiblock<?>)tile).structure;
        if(data==null) return false;
        if(data.getInventory()!=null&&data.getInventory().stream().anyMatch(stack->!stack.isEmpty())) return true;
        if(data instanceof SynchronizedTankData) return ((SynchronizedTankData)data).fluidStored!=null;
        if(data instanceof SynchronizedMatrixData) return ((SynchronizedMatrixData)data).getEnergyPostQueue()>0;
        if(data instanceof SynchronizedBoilerData) {
            SynchronizedBoilerData boiler=(SynchronizedBoilerData)data;
            return boiler.waterStored!=null||boiler.steamStored!=null;
        }
        return false;
    }
}
