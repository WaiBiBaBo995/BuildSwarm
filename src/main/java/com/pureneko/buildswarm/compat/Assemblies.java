package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.server.WorldSafety;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Optional adapters are loaded only on installations with the corresponding mod. */
public final class Assemblies {
    private static final List<AssemblyAdapter> ADAPTERS=new java.util.concurrent.CopyOnWriteArrayList<>();

    private Assemblies() {}

    public interface Registration extends AutoCloseable {
        @Override void close();
    }

    public static Registration register(AssemblyAdapter adapter) {
        ADAPTERS.add(Objects.requireNonNull(adapter));
        return ()->ADAPTERS.remove(adapter);
    }

    public static AssemblyAdapter owner(BlockState state) {
        if(ADAPTERS.isEmpty()) return null;
        for(var adapter:ADAPTERS) if(adapter.owns(state)) return adapter;
        return null;
    }

    public static AssemblyAdapter adapter(Identifier type) {
        for(var adapter:ADAPTERS) if(adapter.accepts(type)) return adapter;
        throw new UserMessageException("machine.unavailable",type.toString());
    }

    public record Plan(Assembly assembly,AssemblyAdapter adapter,List<Cell> cells) {
        public boolean formed(ServerLevel level) {
            for(var cell:cells)
                if(!level.hasChunkAt(cell.pos())||!adapter.matches(level,assembly,cell)) return false;
            return true;
        }
    }

    public static Plan resolve(ServerLevel level,Assembly assembly) {
        var adapter=adapter(assembly.type());
        var cells=List.copyOf(adapter.layout(level,assembly));
        if(cells.isEmpty()) throw invalid();
        var unique=new HashSet<BlockPos>();
        for(var c:cells) if(c.state().isAir()||WorldSafety.special(c.state())||c.nbt()!=null||!unique.add(c.pos()))
            throw invalid();
        return new Plan(assembly,adapter,cells);
    }

    // Require exact coverage: a raw wheel part or a formed machine cannot masquerade as ordinary blocks.
    public static List<Plan> validate(ServerLevel level,List<Cell> cells,List<Assembly> references) {
        if(references.isEmpty()) {
            if(!ADAPTERS.isEmpty()) for(var cell:cells) if(owner(cell.state())!=null) throw invalid();
            return List.of();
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
        return List.copyOf(plans);
    }

    private static boolean isWheelPart(BlockState state) {
        return Assembly.WHEEL_PART.equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    public static UserMessageException invalid() { return new UserMessageException("machine.invalid"); }
}
