package com.pureneko.buildswarm.compat;

import lombok.var;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.server.WorldSafety;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldServer;
import net.minecraft.block.state.IBlockState;
import net.minecraftforge.fml.common.Loader;

/** Optional adapters are loaded only on installations with the corresponding mod. */
public final class Assemblies {
    private static final List<AssemblyAdapter> ADAPTERS=new java.util.concurrent.CopyOnWriteArrayList<>();

    // Calling register() in another mod's setup must not read a block registry still being populated.
    private static final class Builtins {
        static {
            if(Loader.isModLoaded("mekanism")) {
                try { register(new MekanismAdapter()); }
                catch(LinkageError e) {
                    com.pureneko.buildswarm.BuildSwarm.LOG.warn("Mekanism multiblock API unavailable",e);
                }
            }
            if(Loader.isModLoaded("immersiveengineering")) {
                try { register(new ImmersiveAdapter()); register(new IEDummyAdapter()); }
                catch(LinkageError e) {
                    com.pureneko.buildswarm.BuildSwarm.LOG.warn("Immersive Engineering assembly API unavailable",e);
                }
            }
        }
        static void initialize() {}
    }

    private Assemblies() {}

    public interface Registration extends AutoCloseable {
        @Override void close();
    }

    public static Registration register(AssemblyAdapter adapter) {
        ADAPTERS.add(Objects.requireNonNull(adapter));
        return ()->ADAPTERS.remove(adapter);
    }

    public static AssemblyAdapter owner(IBlockState state) {
        Builtins.initialize();
        if(ADAPTERS.isEmpty()) return null;
        for(var adapter:ADAPTERS) if(adapter.owns(state)) return adapter;
        return null;
    }

    public static AssemblyAdapter adapter(ResourceLocation type) {
        Builtins.initialize();
        for(var adapter:ADAPTERS) if(adapter.accepts(type)) return adapter;
        throw new UserMessageException("machine.unavailable",type.toString());
    }

    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    public static class Plan {
        Assembly assembly;
        AssemblyAdapter adapter;
        List<Cell> cells;
        public boolean formed(WorldServer level) {
            for(var cell:cells)
                if(!level.isBlockLoaded(cell.pos())||!adapter.matches(level,assembly,cell)) return false;
            return true;
        }
    }

    public static Plan resolve(WorldServer level,Assembly assembly) {
        var adapter=adapter(assembly.type());
        var cells=com.google.common.collect.ImmutableList.copyOf(adapter.layout(level,assembly));
        if(cells.isEmpty()) throw invalid();
        var unique=new HashSet<BlockPos>();
        for(var c:cells) if(c.state().getBlock()==net.minecraft.init.Blocks.AIR||WorldSafety.special(c.state())||c.nbt()!=null||!unique.add(c.pos()))
            throw invalid();
        return new Plan(assembly,adapter,cells);
    }

    // Require exact coverage: a raw wheel part or a formed machine cannot masquerade as ordinary blocks.
    public static List<Plan> validate(WorldServer level,List<Cell> cells,List<Assembly> references) {
        Builtins.initialize();
        if(references.isEmpty()) {
            if(!ADAPTERS.isEmpty()) for(var cell:cells) if(owner(cell.state())!=null) throw invalid();
            return com.google.common.collect.ImmutableList.of();
        }
        var plans=new ArrayList<Plan>(references.size());
        var layout=new HashMap<BlockPos,Cell>();
        for(var ref:references) {
            var plan=resolve(level,ref);
            for(var cell:plan.cells()) {
                if(layout.put(cell.pos(),cell)!=null||layout.size()>cells.size()) throw invalid();
            }
            plans.add(plan);
        }
        for(var cell:cells) {
            var expected=layout.remove(cell.pos());
            if(expected==null) {
                if(owner(cell.state())!=null) throw invalid();
            } else if(cell.nbt()!=null || cell.state()!=expected.state() &&
                    !(cell.state().getBlock()==expected.state().getBlock() && isWheelPart(cell.state())))
                throw invalid();
        }
        if(!layout.isEmpty()) throw invalid();
        // Keep a stable order across restores, including multiple machines inside one catalog record.
        plans.sort(Comparator.comparing(p->p.adapter().formsNeighbors(p.assembly())));
        return com.google.common.collect.ImmutableList.copyOf(plans);
    }

    private static boolean isWheelPart(IBlockState state) {
        return Assembly.WHEEL_PART.equals(state.getBlock().getRegistryName());
    }

    public static UserMessageException invalid() { return new UserMessageException("machine.invalid"); }
}
