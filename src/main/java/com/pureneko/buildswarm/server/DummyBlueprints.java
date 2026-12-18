package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.data.Assembly;
import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.ModernState;
import java.util.*;
import java.util.function.Function;
import lombok.var;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;

/** Recover item-built machines only from a complete footprint inside a single blueprint part. */
public final class DummyBlueprints {
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    public static class Prepared {
        List<Cell> cells;
        List<Assembly> assemblies;
        boolean inferred;
    }
    private DummyBlueprints() {}

    static boolean supported(IBlockState state) {
        return IEDummyAdapter.isDummy(state);
    }

    // Voxels also reads vanilla structures, whose decoder may default a missing block to air
    // or discard an unknown property. Do not lose a machine part before checking the footprint.
    public static void checkPalette(NBTTagCompound source) {
        for(var entry:source.getTagList("palette",10)) {
            var tag=(NBTTagCompound)entry;
            var id=Legacy.id(tag.getString("Name"));
            if(!IEDummyAdapter.knownDevice(id)) continue;
            if(!IEDummyAdapter.isDummy(id)) throw Assemblies.invalid();
            var state=ModernState.read(tag);
            if(!tag.equals(ModernState.write(state))) throw Assemblies.invalid();
        }
    }

    // During resource loading no level is available. Index native template ingredients
    // before user overrides so an IE bottling machine's pump stays part of that machine.
    public static Function<Assembly,List<BlockPos>> ingredients(List<Definition> presets) {
        var offsets=new HashMap<ResourceLocation,List<BlockPos>>();
        for(var preset:presets) {
            if(preset.assemblies().size()!=1) continue;
            var ref=preset.assemblies().get(0);
            if(!ref.type().getNamespace().equals("immersiveengineering")||IEDummyAdapter.isDummy(ref.type())) continue;
            var relative=preset.cells().stream().filter(c->supported(c.state()))
                .map(c->c.pos().subtract(ref.origin())).collect(java.util.stream.Collectors.toList());
            if(!relative.isEmpty()) offsets.put(ref.type(),relative);
        }
        return a->{
            var positions=offsets.get(a.type());
            if(positions==null) return Collections.emptyList();
            final Rotation rotation; switch(a.facing()) {
                case NORTH: rotation=Rotation.NONE; break;
                case EAST: rotation=Rotation.CLOCKWISE_90; break;
                case SOUTH: rotation=Rotation.CLOCKWISE_180; break;
                case WEST: rotation=Rotation.COUNTERCLOCKWISE_90; break;
                default: throw Assemblies.invalid();
            };
            return positions.stream().map(pos->a.mirrored()?new BlockPos(-pos.getX(),pos.getY(),pos.getZ()):pos)
                .map(pos->a.origin().add(pos.rotate(rotation))).collect(java.util.stream.Collectors.toList());
        };
    }

    public static Prepared prepare(List<Cell> cells,List<Assembly> refs,Function<Assembly,List<BlockPos>> ingredients) {
        var declared=refs.stream().filter(a->IEDummyAdapter.isDummy(a.type())).collect(java.util.stream.Collectors.toList());
        if(declared.isEmpty()&&cells.stream().noneMatch(c->supported(c.state())))
            return new Prepared(cells,refs,false);

        var states=new LinkedHashMap<BlockPos,IBlockState>();
        for(var cell:cells) if(supported(cell.state())) {
            if(states.put(cell.pos(),cell.state())!=null) throw Assemblies.invalid();
        }
        for(var ref:refs) {
            if(!ref.type().getNamespace().equals("immersiveengineering")||IEDummyAdapter.isDummy(ref.type())) continue;
            for(var pos:ingredients.apply(ref)) states.remove(pos);
        }
        if(states.isEmpty()&&declared.isEmpty()) return new Prepared(cells,refs,false);
        var found=new LinkedHashSet<Assembly>();
        var replacements=new HashMap<BlockPos,Cell>();
        for(var entry:states.entrySet()) {
            if(replacements.containsKey(entry.getKey())) continue;
            var assembly=IEDummyAdapter.identify(entry.getKey(),entry.getValue(),states);
            if(assembly==null||!found.add(assembly)) throw Assemblies.invalid();
            Assemblies.adapter(assembly.type());
            for(var expected:IEDummyAdapter.preview(assembly)) {
                var actual=states.get(expected.pos());
                if(actual==null||actual.getBlock()!=expected.state().getBlock()
                    ||replacements.put(expected.pos(),expected)!=null) throw Assemblies.invalid();
            }
        }
        if(replacements.size()!=states.size()) throw Assemblies.invalid();

        // New references are authoritative only after validation. Never fix an inconsistent
        // explicit reference by silently replacing it with the geometry we just inferred.
        if(!declared.isEmpty()) {
            if(declared.size()!=found.size()||!new HashSet<>(declared).equals(found)) throw Assemblies.invalid();
            for(var cell:cells) {
                var expected=replacements.get(cell.pos());
                if(expected!=null&&!cell.equals(expected)) throw Assemblies.invalid();
            }
            return new Prepared(cells,refs,false);
        }
        // Old captures may include sanitized block-entity tags. Discard even their dummy
        // numbers; the local adapter will initialize every machine from scratch.
        var normalized=new ArrayList<Cell>(cells.size());
        for(var cell:cells) {
            var replacement=replacements.get(cell.pos());
            if(replacement!=null&&!supported(cell.state())) throw Assemblies.invalid();
            normalized.add(replacement==null?cell:replacement);
        }
        var assemblies=new ArrayList<>(refs);
        assemblies.addAll(found);
        return new Prepared(com.google.common.collect.ImmutableList.copyOf(normalized),com.google.common.collect.ImmutableList.copyOf(assemblies),true);
    }
}
