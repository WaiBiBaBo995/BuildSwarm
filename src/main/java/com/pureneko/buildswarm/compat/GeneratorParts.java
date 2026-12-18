package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.Assembly;
import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import mekanism.generators.common.GeneratorsItems;
import mekanism.generators.common.block.states.BlockStateGenerator.GeneratorType;
import mekanism.generators.common.block.states.BlockStateReactor.ReactorBlockType;
import mekanism.generators.common.content.turbine.SynchronizedTurbineData;
import mekanism.generators.common.tile.reactor.*;
import mekanism.generators.common.tile.turbine.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

/** Loaded only with Mekanism Generators 9.x. Build from local metadata, never from a saved reactor or rotor inventory. */
final class GeneratorParts {
    private GeneratorParts() {}

    static IBlockState state(String part) {
        String key=part.toUpperCase(Locale.ROOT);
        if(key.startsWith("REACTOR_")||key.equals("LASER_FOCUS_MATRIX")) {
            ReactorBlockType type=ReactorBlockType.valueOf(key);
            return type.blockType.getBlock().getStateFromMeta(type.meta);
        }
        GeneratorType type=GeneratorType.valueOf(key);
        return type.blockType.getBlock().getStateFromMeta(type.meta);
    }

    private static ReactorBlockType reactor(IBlockState state) {
        return ReactorBlockType.get(state.getBlock(),state.getBlock().getMetaFromState(state));
    }

    static String name(IBlockState state) {
        GeneratorType type=GeneratorType.get(state);
        if(type!=null) return type.name().toLowerCase(Locale.ROOT);
        ReactorBlockType reactor=reactor(state);
        if(reactor==null) return "";
        String name=reactor.name().toLowerCase(Locale.ROOT);
        return name.equals("reactor_glass")||name.equals("laser_focus_matrix")?name:"fusion_"+name;
    }

    static ItemStack material(IBlockState state) {
        GeneratorType type=GeneratorType.get(state);
        if(type!=null) return type.getStack();
        ReactorBlockType reactor=reactor(state);
        return reactor==null?ItemStack.EMPTY:reactor.getStack(1);
    }

    static boolean rotor(IBlockState state) { return GeneratorType.get(state)==GeneratorType.TURBINE_ROTOR; }
    static ItemStack blade() { return new ItemStack(GeneratorsItems.TurbineBlade); }

    private static BlockPos controller(Assembly a) {
        return a.origin().offset(a.facing().getOpposite(),2).offset(a.facing().rotateY(),2).up(4);
    }

    static boolean matches(TileEntity tile,Assembly a) {
        if(tile instanceof TileEntityTurbineRotor) return ((TileEntityTurbineRotor)tile).getHousedBlades()==2;
        if(tile instanceof TileEntityReactorBlock) {
            TileEntityReactorBlock part=(TileEntityReactorBlock)tile;
            return part.getReactor()!=null&&part.getReactor().isFormed()&&part.getReactor().controller.getPos().equals(controller(a));
        }
        return true;
    }

    static boolean contents(TileEntity tile) {
        if(tile instanceof TileEntityTurbineCasing) {
            SynchronizedTurbineData turbine=((TileEntityTurbineCasing)tile).structure;
            return turbine!=null&&(turbine.electricityStored>0||turbine.fluidStored!=null&&turbine.fluidStored.amount>0);
        }
        if(!(tile instanceof TileEntityReactorController)) return false;
        TileEntityReactorController c=(TileEntityReactorController)tile;
        return c.isBurning()||c.getEnergy()>0||!c.getStackInSlot(0).isEmpty()
            ||c.waterTank.getFluidAmount()>0||c.steamTank.getFluidAmount()>0
            ||c.fuelTank.getStored()>0||c.tritiumTank.getStored()>0||c.deuteriumTank.getStored()>0;
    }

    static boolean form(WorldServer world,Assemblies.Plan plan,boolean fusion) {
        if(fusion) {
            TileEntity master=world.getTileEntity(controller(plan.assembly()));
            if(!(master instanceof TileEntityReactorController)) return false;
            TileEntityReactorController controller=(TileEntityReactorController)master;
            if(contents(controller)) return false;
            controller.formMultiblock(false);
            return controller.isFormed()&&plan.formed(world);
        }
        TileEntityTurbineCasing master=null;
        List<TileEntityTurbineRotor> rotors=new ArrayList<>();
        for(Cell cell:plan.cells()) {
            TileEntity tile=world.getTileEntity(cell.pos());
            if(master==null&&tile instanceof TileEntityTurbineCasing) master=(TileEntityTurbineCasing)tile;
            if(rotor(cell.state())) {
                if(!(tile instanceof TileEntityTurbineRotor)||((TileEntityTurbineRotor)tile).getHousedBlades()!=0) return false;
                rotors.add((TileEntityTurbineRotor)tile);
            }
        }
        if(master==null||rotors.isEmpty()) return false;
        boolean finished=false;
        try {
            rotors.sort(Comparator.comparingInt(tile->tile.getPos().getY()));
            for(TileEntityTurbineRotor rotor:rotors) {
                rotor.updateRotors();
                if(!rotor.addBlade()||!rotor.addBlade()||rotor.getHousedBlades()!=2) return false;
                rotor.markDirty();
            }
            finished=MekanismAdapter.update(world,plan,master)&&master.structure.blades==2*rotors.size();
            return finished;
        } finally {
            // No free blades if the native multiblock fails to form or is retried.
            if(!finished) clearBlades(world,plan.cells());
        }
    }

    static void clearBlades(WorldServer world,List<Cell> cells) {
        // BlockGenerator.breakBlock would otherwise drop blades on top of the material refund.
        for(Cell cell:cells) if(rotor(cell.state())) {
            TileEntity tile=world.getTileEntity(cell.pos());
            if(tile instanceof TileEntityTurbineRotor) {
                ((TileEntityTurbineRotor)tile).blades=0;
                tile.markDirty();
            }
        }
    }
}
