package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.*;
import mekanism.generators.common.GeneratorsItems;
import mekanism.generators.common.tile.reactor.TileEntityReactorController;
import mekanism.generators.common.tile.turbine.TileEntityTurbineRotor;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

/** Optional native machine checks. Keep these types out of the core-only smoke class. */
final class GeneratorSmoke {
    static void verify(WorldServer world,StructureRecord record,Definition preset) {
        int rotors=0,controllers=0;
        for(Cell c:record.cells) {
            TileEntity tile=world.getTileEntity(c.pos());
            if(tile instanceof TileEntityTurbineRotor) {
                TileEntityTurbineRotor rotor=(TileEntityTurbineRotor)tile;
                if(rotor.getHousedBlades()!=2) throw new AssertionError("Missing turbine blades");
                rotors++;
            } else if(tile instanceof TileEntityReactorController) {
                TileEntityReactorController controller=(TileEntityReactorController)tile;
                if(!controller.isFormed()||controller.isBurning()||WorldSafety.hasContents(world,c.pos()))
                    throw new AssertionError("Reactor was not formed empty");
                controller.waterTank.setFluid(new FluidStack(FluidRegistry.WATER,1));
                try {
                    if(WorldSafety.intact(world,record,true)) throw new AssertionError("Loaded reactor can be refunded");
                } finally {
                    controller.waterTank.setFluid(null);
                }
                controllers++;
            }
        }
        if(preset.id().getPath().startsWith("mekanism/turbine/")) {
            int charged=preset.materials().stream().filter(m->m.matches(new ItemStack(GeneratorsItems.TurbineBlade)))
                .mapToInt(Material::count).sum();
            if(rotors<1||charged!=rotors*2) throw new AssertionError("Turbine blade bill does not match layout");
        } else if(controllers!=1) throw new AssertionError("Missing fusion controller");
    }
    static void verifyRefund(WorldServer world,StructureRecord record) {
        for(Cell c:record.cells) {
            if(!world.getEntitiesWithinAABB(EntityItem.class,new AxisAlignedBB(c.pos()),
                    e->e!=null&&e.getItem().getItem()==GeneratorsItems.TurbineBlade).isEmpty())
                throw new AssertionError("Turbine blades dropped twice");
        }
    }
}
