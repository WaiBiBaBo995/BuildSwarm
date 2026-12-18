package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.data.ModernState;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import lombok.var;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

/** Match only complete machine footprints. Build exclusively from local, unformed templates. */
final class ExternalMachines {
    private static Map<String,String> casings(String... values) {
        Map<String,String> result=new HashMap<>();
        for(int i=0;i<values.length;i+=2) result.put(values[i],values[i+1]);
        return result;
    }
    private static final Map<String,String> CASINGS=casings(
        "dynamic_tank","tank","induction_casing","matrix","boiler_casing","boiler",
        "thermal_evaporation_block","evaporation","turbine_casing","turbine","fusion_reactor_frame","fusion");
    private static final Set<String> MEK_PARTS=com.google.common.collect.ImmutableSet.of("dynamic_valve","structural_glass","induction_port",
        "boiler_valve","superheating_element","pressure_disperser","thermal_evaporation_valve","thermal_evaporation_controller",
        "turbine_rotor","rotational_complex","electromagnetic_coil","saturating_condenser","turbine_vent","turbine_valve",
        "fusion_reactor_controller","laser_focus_matrix","fusion_reactor_port","reactor_glass");
    private static boolean isFrameOrInternal(ResourceLocation id) {
        if(!id.getNamespace().equals("mekanism")&&!id.getNamespace().equals("mekanismgenerators")) return false;
        String name=id.getPath();
        return CASINGS.containsKey(name)||MEK_PARTS.contains(name)||name.endsWith("_induction_cell")||name.endsWith("_induction_provider");
    }
    private final WorldServer level;
    private final Map<BlockPos,IBlockState> states;
    private final Set<BlockPos> used=new HashSet<>();
    private final List<Assemblies.Plan> plans=new ArrayList<>();
    private final Set<BlockPos> mek=new HashSet<>();
    private int attempts;
    private ExternalMachines(WorldServer level,Map<BlockPos,IBlockState> states) {
        this.level=level;
        this.states=states;
    }
    private static ResourceLocation id(IBlockState state) {
        ResourceLocation id=Block.REGISTRY.getNameForObject(state.getBlock());
        String namespace=id.getNamespace();
        if((namespace.equals("mekanism")||namespace.equals("mekanismgenerators"))&&
                net.minecraftforge.fml.common.Loader.isModLoaded(namespace)) {
            String name=MekanismLayout.partName(state);
            if(!name.isEmpty()) return new ResourceLocation(namespace,name);
        }
        return id;
    }

    static List<Assemblies.Plan> match(WorldServer level,Map<BlockPos,IBlockState> states,NBTTagCompound source) {
        var parser=new ExternalMachines(level,states);
        for(var entry:states.entrySet()) {
            var pos=entry.getKey();
            var state=entry.getValue();
            var block=id(state);
            if(IEDummyAdapter.isDummy(state)) {
                if(parser.used.contains(pos)) continue;
                var ref=IEDummyAdapter.identify(pos,state,states);
                if(ref==null) throw Assemblies.invalid();
                parser.accept(Assemblies.resolve(level,ref));
                continue;
            }
            if(isFrameOrInternal(block))
                parser.mek.add(pos);
        }
        for(var entry:states.entrySet()) {
            if(parser.used.contains(entry.getKey())) continue;
            var state=entry.getValue();
            if(Assemblies.owner(state)==null) continue;
            var type=MachinePresets.immersiveType(state);
            if(type!=null) parser.immersive(entry.getKey(),state,type);
        }
        for(var entry:states.entrySet()) {
            var name=CASINGS.get(id(entry.getValue()).getPath());
            if(name!=null&&parser.mek.remove(entry.getKey())) parser.mekanism(entry.getKey(),name);
        }
        if(!parser.plans.isEmpty()) for(var plan:parser.plans)
            for(var cell:plan.cells()) states.put(cell.pos(),cell.state());
        for(var entry:states.entrySet()) {
            if(!parser.used.contains(entry.getKey())&&Assemblies.owner(entry.getValue())!=null) throw Assemblies.invalid();
        }
        return parser.plans;
    }

    private void accept(Assemblies.Plan plan) {
        if(plans.size()>=512) throw new UserMessageException("personal.parts",512);
        for(var c:plan.cells()) if(!used.add(c.pos())) throw Assemblies.invalid();
        plans.add(plan);
    }

    private void immersive(BlockPos seed,IBlockState state,ResourceLocation type) {
        var tags=ModernState.write(state).getCompoundTag("Properties");
        var facing=EnumFacing.byName(tags.getString("facing"));
        var directions=new LinkedHashSet<EnumFacing>();
        if(facing!=null&&facing.getAxis().isHorizontal()) directions.add(facing);
        EnumFacing.Plane.HORIZONTAL.forEach(directions::add);
        boolean mirror=Boolean.parseBoolean(tags.getString("mirrored"));
        for(boolean mirrored:new boolean[]{mirror,!mirror}) for(var direction:directions) {
            var ref=new Assembly(type,BlockPos.ORIGIN,direction,mirrored,Optional.empty());
            List<Cell> cells;
            try { cells=Assemblies.resolve(level,ref).cells(); }
            catch(UserMessageException badMirror) { continue; }
            for(var anchor:cells) {
                if(++attempts>200000) throw Assemblies.invalid();
                var delta=seed.subtract(anchor.pos());
                if(!cells.stream().allMatch(c->{
                    var p=c.pos().add(delta);
                    var part=states.get(p);
                    return part!=null&&!used.contains(p)&&type.equals(MachinePresets.immersiveType(part));
                })) continue;
                accept(Assemblies.resolve(level,ref.at(delta,Rotation.NONE)));
                return;
            }
        }
        throw Assemblies.invalid();
    }

    private void mekanism(BlockPos seed,String name) {
        var positions=new ArrayList<BlockPos>();
        positions.add(seed);
        var min=seed; var max=seed;
        for(int i=0;i<positions.size();i++) {
            var p=positions.get(i);
            min=Placement.minimum(min,p);
            max=Placement.maximum(max,p);
            for(var direction:EnumFacing.values()) {
                var next=p.offset(direction);
                if(mek.remove(next)) positions.add(next);
            }
        }
        var size=max.subtract(min).add(1,1,1);
        var base=BuildSwarm.id("mekanism/"+name);
        var limits=MachinePresets.limits(base);
        if(size.getX()<limits[0]||size.getY()<limits[1]||size.getZ()<limits[2]||
           size.getX()>limits[3]||size.getY()>limits[4]||size.getZ()>limits[5]) return;
        for(var rotation:Rotation.values()) {
            var span=size.rotate(rotation);
            for(int power=1;power<=4;power++) for(int ports=0;ports<3;ports++) {
                if(++attempts>200000) throw Assemblies.invalid();
                var id=MachinePresets.variant(base,Math.abs(span.getX()),span.getY(),Math.abs(span.getZ()),power,ports);
                var source=MachinePresets.resolve(id);
                if(source==null||source.cells().size()!=positions.size()||!source.buildable()||StructureCatalog.hidden(id)) continue;
                var delta=min.subtract(BlueprintService.minimum(source.cells(),rotation));
                if(!source.cells().stream().allMatch(c->{
                    var actual=states.get(c.pos().rotate(rotation).add(delta));
                    return actual!=null&&id(actual).equals(id(c.state()));
                })) continue;
                accept(Assemblies.resolve(level,new Assembly(id,delta,rotation.rotate(EnumFacing.NORTH),false,Optional.empty())));
                return;
            }
        }
    }
}
