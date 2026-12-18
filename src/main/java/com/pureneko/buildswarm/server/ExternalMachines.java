package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Match only complete machine footprints. Build exclusively from local, unformed templates. */
final class ExternalMachines {
    private static final Map<String,String> CASINGS=Map.of(
        "dynamic_tank","tank","induction_casing","matrix","boiler_casing","boiler",
        "thermal_evaporation_block","evaporation","sps_casing","sps","turbine_casing","turbine",
        "fission_reactor_casing","fission","fusion_reactor_frame","fusion");
    private static final Set<String> MEK_PARTS=Set.of("dynamic_valve","structural_glass","induction_port",
        "boiler_valve","superheating_element","pressure_disperser","thermal_evaporation_valve","thermal_evaporation_controller",
        "sps_port","supercharged_coil","turbine_rotor","rotational_complex","electromagnetic_coil","saturating_condenser",
        "turbine_vent","turbine_valve","reactor_glass","fission_fuel_assembly","control_rod_assembly","fission_reactor_port",
        "fusion_reactor_controller","laser_focus_matrix","fusion_reactor_port");
    private static boolean isFrameOrInternal(ResourceLocation id) {
        if(!id.getNamespace().equals("mekanism")&&!id.getNamespace().equals("mekanismgenerators")) return false;
        String name=id.getPath();
        return CASINGS.containsKey(name)||MEK_PARTS.contains(name)||name.endsWith("_induction_cell")||name.endsWith("_induction_provider");
    }
    private final ServerLevel level;
    private final Map<BlockPos,BlockState> states;
    private final Set<BlockPos> used=new HashSet<>();
    private final List<Assemblies.Plan> plans=new ArrayList<>();
    private final Set<BlockPos> mek=new HashSet<>();
    private int attempts;
    private ExternalMachines(ServerLevel level,Map<BlockPos,BlockState> states) {
        this.level=level;
        this.states=states;
    }
    private static ResourceLocation id(BlockState state) { return BuiltInRegistries.BLOCK.getKey(state.getBlock()); }

    static List<Assemblies.Plan> match(ServerLevel level,Map<BlockPos,BlockState> states,net.minecraft.nbt.CompoundTag source) {
        var finishes=new HashMap<BlockPos,ResourceLocation>();
        for(var t:source.getList("decor",net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var decor=(net.minecraft.nbt.CompoundTag)t;
            int[] pos=decor.getIntArray("pos");
            var wood=ResourceLocation.tryParse(decor.getString("timber"));
            if(pos.length==3&&wood!=null&&BuiltInRegistries.BLOCK.getOptional(wood)
                .filter(b->b.defaultBlockState().is(net.minecraft.tags.BlockTags.PLANKS)).isPresent())
                finishes.put(new BlockPos(pos[0],pos[1],pos[2]),wood);
        }
        var parser=new ExternalMachines(level,states);
        for(var entry:states.entrySet()) {
            var pos=entry.getKey();
            var state=entry.getValue();
            var block=id(state);
            if(IEDummyAdapter.isDummy(block)) {
                if(parser.used.contains(pos)) continue;
                var ref=IEDummyAdapter.identify(pos,state,states);
                if(ref==null) throw Assemblies.invalid();
                parser.accept(Assemblies.resolve(level,ref));
                continue;
            }
            if(block.equals(Assembly.WHEEL)) {
                var facing=Direction.fromAxisAndDirection(state.getValue(BlockStateProperties.AXIS),Direction.AxisDirection.POSITIVE);
                var a=new Assembly(Assembly.WHEEL,pos,facing,false,Optional.of(finishes.getOrDefault(pos,new ResourceLocation("minecraft:spruce_planks"))));
                var plan=Assemblies.resolve(level,a);
                for(var cell:plan.cells()) {
                    var actual=states.get(cell.pos());
                    if(actual==null||actual.getBlock()!=cell.state().getBlock()) throw Assemblies.invalid();
                }
                parser.accept(plan);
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

    private void immersive(BlockPos seed,BlockState state,ResourceLocation type) {
        var tags=net.minecraft.nbt.NbtUtils.writeBlockState(state).getCompound("Properties");
        var facing=Direction.byName(tags.getString("facing"));
        var directions=new LinkedHashSet<Direction>();
        if(facing!=null&&facing.getAxis().isHorizontal()) directions.add(facing);
        Direction.Plane.HORIZONTAL.forEach(directions::add);
        boolean mirror=Boolean.parseBoolean(tags.getString("mirrored"));
        for(boolean mirrored:new boolean[]{mirror,!mirror}) for(var direction:directions) {
            var ref=new Assembly(type,BlockPos.ZERO,direction,mirrored,Optional.empty());
            List<Cell> cells;
            try { cells=Assemblies.resolve(level,ref).cells(); }
            catch(UserMessageException badMirror) { continue; }
            for(var anchor:cells) {
                if(++attempts>200000) throw Assemblies.invalid();
                var delta=seed.subtract(anchor.pos());
                if(!cells.stream().allMatch(c->{
                    var p=c.pos().offset(delta);
                    var part=states.get(p);
                    return part!=null&&!used.contains(p)&&part.getBlock()==state.getBlock();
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
            for(var direction:Direction.values()) {
                var next=p.relative(direction);
                if(mek.remove(next)) positions.add(next);
            }
        }
        var size=max.subtract(min).offset(1,1,1);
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
                    var actual=states.get(c.pos().rotate(rotation).offset(delta));
                    return actual!=null&&actual.is(c.state().getBlock());
                })) continue;
                accept(Assemblies.resolve(level,new Assembly(id,delta,rotation.rotate(Direction.NORTH),false,Optional.empty())));
                return;
            }
        }
    }
}
