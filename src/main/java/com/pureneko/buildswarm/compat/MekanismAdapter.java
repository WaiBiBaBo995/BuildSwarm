package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.*;
import java.util.*;
import mekanism.common.lib.multiblock.IMultiblock;
import mekanism.common.lib.multiblock.MultiblockData;
import mekanism.common.tile.prefab.TileEntityMultiblock;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;

/** Mekanism forms a network of existing blocks, so leave its own block entities and caches in control. */
final class MekanismAdapter implements AssemblyAdapter {
    private static final boolean GENERATORS=ModList.get().isLoaded("mekanismgenerators");
    private static final ResourceLocation ROTOR=new ResourceLocation("mekanismgenerators:turbine_rotor");

    @Override public boolean accepts(ResourceLocation type) { return MachinePresets.available(type); }
    // Other components can also be built by themselves. A rotor has additional paid parts.
    @Override public boolean owns(BlockState state) { return GENERATORS&&BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(ROTOR); }

    @Override public Assembly locate(ServerLevel level,BlockPos pos,BlockState state) {
        // No machine identity can be inferred from a single loose rotor.
        return null;
    }

    private static Rotation rotation(Assembly a) {
        if(a.finish().isPresent()||a.mirrored()) throw Assemblies.invalid();
        return switch(a.facing()) {
            case NORTH -> Rotation.NONE;
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> throw Assemblies.invalid();
        };
    }

    @Override public List<Cell> layout(ServerLevel level,Assembly a) {
        var rot=rotation(a);
        return MekanismLayout.cells(a.type()).stream().map(c->new Cell(c.pos().rotate(rot).offset(a.origin()),
            c.state().rotate(rot),null)).toList();
    }

    @Override public boolean matches(ServerLevel level,Assembly a,Cell cell) {
        if(!level.getBlockState(cell.pos()).is(cell.state().getBlock())) return false;
        var be=level.getBlockEntity(cell.pos());
        if(be instanceof IMultiblock<?> mb&&!mb.getMultiblock().isFormed()) return false;
        return !owns(cell.state())||GeneratorParts.full(be);
    }

    @Override public boolean form(ServerPlayer player,Assembly a,List<Cell> cells) {
        return prepare(player.serverLevel(),new Assemblies.Plan(a,this,cells));
    }

    static boolean clearInterior(ServerLevel level,Assemblies.Plan plan) {
        var a=plan.assembly();
        var p=MachinePresets.parameters(a.type());
        var far=a.origin().offset(new BlockPos(p[0]-1,p[1]-1,p[2]-1).rotate(rotation(a)));
        var cells=new HashSet<BlockPos>();
        for(var c:plan.cells()) cells.add(c.pos());
        for(var pos:BlockPos.betweenClosed(a.origin(),far)) {
            if(!cells.contains(pos)&&(!level.hasChunkAt(pos)||!level.getBlockState(pos).isAir())) return false;
        }
        return true;
    }

    static boolean prepare(ServerLevel level,Assemblies.Plan plan) {
        if(!clearInterior(level,plan)) return false;
        TileEntityMultiblock<?> master=null;
        var rotors=new ArrayList<BlockEntity>();
        for(var c:plan.cells()) {
            var be=level.getBlockEntity(c.pos());
            if(be instanceof TileEntityMultiblock<?> part&&master==null) master=part;
            if(plan.adapter().owns(c.state())) {
                if(!GeneratorParts.empty(be)) return false;
                rotors.add(be);
            }
        }
        if(master==null) return false;
        boolean finished=false;
        try {
            for(var rotor:rotors) if(!GeneratorParts.install(rotor)) return false;
            if(!master.getMultiblock().isFormed()) {
                // A fresh network can be discovered this tick but not validated until the next.
                master.getStructure().doImmediateUpdate(master,true);
                if(!master.getMultiblock().isFormed()&&master.getStructure().isValid())
                    master.getStructure().runUpdate(master);
            }
            finished=expectedBounds(plan.assembly(),master.getMultiblock())&&plan.formed(level);
            return finished;
        } finally {
            // Never leave uncommitted blades in the world across a pause, cancellation or retry.
            if(!finished) for(var rotor:rotors) GeneratorParts.clear(rotor);
        }
    }

    private static boolean expectedBounds(Assembly a,MultiblockData data) {
        if(!data.isFormed()) return false;
        var p=MachinePresets.parameters(a.type());
        var far=a.origin().offset(new BlockPos(p[0]-1,p[1]-1,p[2]-1).rotate(rotation(a)));
        return data.getMinPos().equals(new BlockPos(Math.min(far.getX(),a.origin().getX()),a.origin().getY(),Math.min(far.getZ(),a.origin().getZ())))
            &&data.getMaxPos().equals(new BlockPos(Math.max(far.getX(),a.origin().getX()),far.getY(),Math.max(far.getZ(),a.origin().getZ())));
    }

    static boolean contents(ServerLevel level,BlockPos pos) {
        if(!(level.getBlockEntity(pos) instanceof IMultiblock<?> tile)) return false;
        var data=tile.getMultiblock();
        if(!data.isFormed()) return false;
        return data.getInventorySlots(null).stream().anyMatch(slot->!slot.isEmpty())
            ||data.getFluidTanks(null).stream().anyMatch(tank->!tank.isEmpty())
            ||data.getGasTanks(null).stream().anyMatch(tank->!tank.isEmpty())
            ||data.getInfusionTanks(null).stream().anyMatch(tank->!tank.isEmpty())
            ||data.getPigmentTanks(null).stream().anyMatch(tank->!tank.isEmpty())
            ||data.getSlurryTanks(null).stream().anyMatch(tank->!tank.isEmpty())
            ||data.getEnergyContainers(null).stream().anyMatch(store->!store.getEnergy().isZero())
            ||data instanceof mekanism.common.content.matrix.MatrixMultiblockData matrix&&!matrix.getEnergy().isZero()
            ||GENERATORS&&GeneratorParts.active(data);
    }

    @Override public void prepareRemoval(ServerLevel level,Assembly a,List<Cell> cells) {
        if(GENERATORS) for(var c:cells) if(owns(c.state())) GeneratorParts.clear(level.getBlockEntity(c.pos()));
    }

    // Keep add-on classes out of the base adapter's linkage on a core-only installation.
    private static final class GeneratorParts {
        static boolean empty(BlockEntity be) {
            return be instanceof mekanism.generators.common.tile.turbine.TileEntityTurbineRotor rotor&&rotor.getHousedBlades()==0;
        }
        static boolean full(BlockEntity be) {
            return be instanceof mekanism.generators.common.tile.turbine.TileEntityTurbineRotor rotor&&rotor.getHousedBlades()==2;
        }
        static boolean install(BlockEntity be) {
            if(!(be instanceof mekanism.generators.common.tile.turbine.TileEntityTurbineRotor rotor)) return false;
            if(full(be)) return true;
            rotor.updateRotors();
            for(int i=rotor.getHousedBlades();i<2;i++) if(!rotor.addBlade(false)) return false;
            rotor.setChanged();
            return full(rotor);
        }
        static void clear(BlockEntity be) {
            if(be instanceof mekanism.generators.common.tile.turbine.TileEntityTurbineRotor rotor) {
                rotor.clearContent();
                rotor.setChanged();
                rotor.sendUpdatePacket();
            }
        }
        static boolean active(MultiblockData data) {
            return data instanceof mekanism.generators.common.content.fission.FissionReactorMultiblockData fission&&(fission.isActive()||fission.isBurning())
                ||data instanceof mekanism.generators.common.content.fusion.FusionReactorMultiblockData fusion&&fusion.isBurning();
        }
    }
}
