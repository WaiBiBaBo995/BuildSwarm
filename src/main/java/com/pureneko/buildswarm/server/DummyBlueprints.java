package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.data.Assembly;
import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.data.Definition;
import java.util.*;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/** Recover item-built machines only from a complete footprint inside a single blueprint part. */
public final class DummyBlueprints {
    public record Prepared(List<Cell> cells,List<Assembly> assemblies,boolean inferred) {}
    private DummyBlueprints() {}

    static boolean supported(BlockState state) {
        return IEDummyAdapter.isDummy(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    // Voxels also reads vanilla structures, whose decoder may default a missing block to air
    // or discard an unknown property. Do not lose a machine part before checking the footprint.
    public static void checkPalette(CompoundTag source,HolderLookup.Provider lookup) {
        for(var entry:source.getList("palette",Tag.TAG_COMPOUND)) {
            var tag=(CompoundTag)entry;
            var id=ResourceLocation.tryParse(tag.getString("Name"));
            if(!IEDummyAdapter.knownDevice(id)) continue;
            if(!IEDummyAdapter.isDummy(id)) throw Assemblies.invalid();
            var state=NbtUtils.readBlockState(lookup.lookupOrThrow(Registries.BLOCK),tag);
            if(!tag.equals(NbtUtils.writeBlockState(state))) throw Assemblies.invalid();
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
            var relative=preset.cells().stream().filter(c->supported(c.state())).map(Cell::pos).toList();
            if(!relative.isEmpty()) offsets.put(ref.type(),relative);
        }
        return a->{
            var positions=offsets.get(a.type());
            if(positions==null) return List.of();
            var rotation=switch(a.facing()) {
                case NORTH -> Rotation.NONE;
                case EAST -> Rotation.CLOCKWISE_90;
                case SOUTH -> Rotation.CLOCKWISE_180;
                case WEST -> Rotation.COUNTERCLOCKWISE_90;
                default -> throw Assemblies.invalid();
            };
            return positions.stream().map(pos->a.mirrored()?new BlockPos(-pos.getX(),pos.getY(),pos.getZ()):pos)
                .map(pos->a.origin().offset(pos.rotate(rotation))).toList();
        };
    }

    public static Prepared prepare(List<Cell> cells,List<Assembly> refs,Function<Assembly,List<BlockPos>> ingredients) {
        var declared=refs.stream().filter(a->IEDummyAdapter.isDummy(a.type())).toList();
        if(declared.isEmpty()&&cells.stream().noneMatch(c->supported(c.state())))
            return new Prepared(cells,refs,false);

        var states=new LinkedHashMap<BlockPos,BlockState>();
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
        return new Prepared(List.copyOf(normalized),List.copyOf(assemblies),true);
    }
}
