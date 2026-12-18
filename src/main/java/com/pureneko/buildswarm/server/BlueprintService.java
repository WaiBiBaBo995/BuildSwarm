package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.util.UserMessageException;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

public final class BlueprintService {
    public static final ResourceLocation ORDINARY=BuildSwarm.id("copied_blocks");
    public record Preview(List<Definition> parts,Map<String,Integer> skipped) {}

    static BlockPos minimum(List<Cell> cells,Rotation rotation) {
        var min=cells.getFirst().pos().rotate(rotation);
        for(var cell:cells) min=BlockPos.min(min,cell.pos().rotate(rotation));
        return min;
    }

    // Records from old worlds and parts placed inside mixed blueprints have no separate
    // angle field. Match their recorded positions and directional states to the template.
    static int matchingTurns(Definition source,List<Cell> cells,BlockPos min,List<Assembly> assemblies) {
        if(cells.size()!=source.cells().size()||cells.isEmpty()) return -1;
        var captured=new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<BlockState>(cells.size());
        for(var cell:cells) if(captured.put(cell.pos().asLong(),cell.state())!=null) return -1;
        turns: for(int i=0;i<4;i++) {
            var rotation=Placement.rotation(i);
            var offset=min.subtract(minimum(source.cells(),rotation));
            var expectedRefs=Assembly.transform(source.assemblies(),offset,rotation);
            // A rotated old capture can enumerate its machines in a different spatial order.
            if(!expectedRefs.equals(assemblies)&&!(expectedRefs.size()==assemblies.size()
                &&expectedRefs.stream().anyMatch(ref->IEDummyAdapter.isDummy(ref.type()))
                &&new HashSet<>(expectedRefs).equals(new HashSet<>(assemblies)))) continue;
            for(var cell:source.cells()) {
                var state=captured.get(cell.pos().rotate(rotation).offset(offset).asLong());
                var expected=IEDummyAdapter.rotate(cell.state(),rotation);
                // A captured blueprint may have dried a waterlogged template.
                if(state!=expected&&state!=dry(expected)) continue turns;
            }
            return i;
        }
        return -1;
    }

    public static List<Definition> read(ServerPlayer p) {
        return resolve(p).parts();
    }

    // Resolve the current price without rewriting the original blueprint on the tool.
    public static Preview resolve(ServerPlayer p) {
        var blueprint=GunData.blueprint(p.getMainHandItem());
        var entries=blueprint.getList("Parts",Tag.TAG_COMPOUND);
        if(entries.isEmpty()) throw new UserMessageException("error.no_blueprint");
        List<Definition> parts=new ArrayList<>();
        Map<String,Integer> skipped=new TreeMap<>();
        var omitted=blueprint.getCompound("Skipped");
        for(var id:omitted.getAllKeys()) skipped.put(id,omitted.getInt(id));
        for(var entry:entries) {
            for(var ref:Assembly.read((CompoundTag)entry)) Assemblies.adapter(ref.type());
            DummyBlueprints.checkPalette((CompoundTag)entry,p.registryAccess());
            var part=Definition.load((CompoundTag)entry,p.registryAccess());
            var prepared=DummyBlueprints.prepare(part.cells(),part.assemblies(),
                ref->Assemblies.resolve(p.serverLevel(),ref).cells().stream().map(Cell::pos).toList());
            if(prepared.inferred()) part=new Definition(part.id(),part.category(),prepared.cells(),
                List.of(),true,false,prepared.assemblies());
            var plans=Assemblies.validate(p.serverLevel(),part.cells(),part.assemblies());
            if(part.id().equals(ORDINARY)) {
                if(prepared.inferred()) {
                    // Before single-item IE machines were recognized they shared the ordinary
                    // part with unrelated blocks. Reprice both portions from their local states.
                    if(plans.stream().anyMatch(plan->!IEDummyAdapter.isDummy(plan.assembly().type())))
                        throw Assemblies.invalid();
                    unpack(part,plans,parts,skipped,false);
                    continue;
                }
                if(!plans.isEmpty()) {
                    if(plans.size()!=1||plans.get(0).cells().size()!=part.cells().size()) throw Assemblies.invalid();
                    part=machine(plans.get(0));
                }
            } else {
                var current=MachinePresets.resolve(part.id());
                boolean hidden=StructureCatalog.hidden(part.id());
                if(current==null || (!hidden&&!current.buildable())) throw new UserMessageException("error.blueprint_source", part.id().toString());
                if(!hidden && (!current.assemblies().isEmpty() || !part.assemblies().isEmpty())
                    && (part.cells().isEmpty() || matchingTurns(current,part.cells(),minimum(part.cells(),Rotation.NONE),part.assemblies())<0))
                    throw new UserMessageException("personal.shape",part.id().toString());
                if(hidden) {
                    unpack(part,plans,parts,skipped,true);
                    continue;
                }
                part=new Definition(part.id(),part.category(),part.cells(),current.materials(),true,current.allowSpecial(),part.assemblies());
            }
            parts.add(part);
        }
        return new Preview(List.copyOf(parts),Map.copyOf(skipped));
    }

    private static void unpack(Definition source,List<Assemblies.Plan> plans,List<Definition> parts,
                               Map<String,Integer> skipped,boolean hidden) {
        var used=new HashSet<BlockPos>();
        for(var plan:plans) {
            parts.add(machine(plan));
            for(var cell:plan.cells()) used.add(cell.pos());
        }
        var cells=new ArrayList<Cell>();
        for(var cell:source.cells()) {
            if(used.contains(cell.pos())) continue;
            if(ordinarySupported(cell.state())) cells.add(cell);
            else if(hidden) skipped.merge(BuiltInRegistries.BLOCK.getKey(cell.state().getBlock()).toString(),1,Integer::sum);
            else throw new UserMessageException("error.unsupported_block");
        }
        if(cells.isEmpty()) return;
        if(!hidden) PersonalTemplate.validatePairs(cells);
        List<Material> costs;
        try { costs=hidden?ordinaryMaterials(cells):StructureMaterials.fromTemplate(cells); }
        catch(IllegalArgumentException ex) { throw new UserMessageException("error.unsupported_block"); }
        parts.add(new Definition(ORDINARY,"blueprint",List.copyOf(cells),costs,true,false));
    }

    private static Definition machine(Assemblies.Plan plan) {
        return new Definition(ORDINARY,"blueprint",plan.cells(),ordinaryMaterials(plan.cells()),true,false,List.of(plan.assembly()));
    }

    private static boolean ordinarySupported(BlockState state) {
        if(WorldSafety.special(state)) return false;
        if(state.getBlock() instanceof FlowerPotBlock pot && pot.getPotted()!=Blocks.AIR) return pot.getPotted().asItem()!=Items.AIR;
        return state.getBlock().asItem()!=Items.AIR;
    }
    public static CompoundTag capture(ServerPlayer p,BlockPos first,BlockPos second) {
        if(first.distToCenterSqr(p.position())>64*64||second.distToCenterSqr(p.position())>64*64) throw new UserMessageException("error.copy_range");
        var min=new BlockPos(Math.min(first.getX(),second.getX()),Math.min(first.getY(),second.getY()),Math.min(first.getZ(),second.getZ()));
        var max=new BlockPos(Math.max(first.getX(),second.getX()),Math.max(first.getY(),second.getY()),Math.max(first.getZ(),second.getZ()));
        if(max.getX()-min.getX()+1>Config.MAX_AXIS.get() || max.getY()-min.getY()+1>Config.MAX_AXIS.get() || max.getZ()-min.getZ()+1>Config.MAX_AXIS.get()) throw new UserMessageException("error.selection_size");
        var level=p.serverLevel(); var data=SwarmSavedData.get(level); var parts=new ListTag();
        List<Cell> ordinary=new ArrayList<>(); Set<UUID> checked=new HashSet<>(); int total=0;
        var machines=new HashSet<Assembly>();
        var clipped=new TreeMap<String,Integer>();
        var offset=BlockPos.ZERO.subtract(min);
        for(var cursor:BlockPos.betweenClosed(min,max)) {
            var pos=cursor.immutable(); if(!level.hasChunkAt(pos)) throw new UserMessageException("error.copy_unloaded");
            if(!WorldSafety.breakAllowed(p,level,pos)) throw new UserMessageException("error.copy_denied", pos.toShortString());
            var record=data.at(pos);
            boolean firstCell=record!=null&&checked.add(record.id);
            if(firstCell) {
                if(!record.complete) throw new UserMessageException("error.copy_unfinished");
                if(!WorldSafety.intact(level,record,false)) throw new UserMessageException("error.copy_modified");
            }
            // Only a whole, visible record carries its own recipe and refund boundary.
            if(copyWhole(record,min,max)) {
                if(!firstCell) continue;
                List<Cell> cells=new ArrayList<>(); for(var c:record.cells) { var be=record.isFormedCell(level,c.pos())?null:level.getBlockEntity(c.pos()); cells.add(new Cell(c.pos().subtract(min),dry(c.state()),be==null?null:WorldSafety.sanitize(be.saveWithFullMetadata(level.registryAccess()),false))); }
                List<Material> materials;
                if(record.source.equals(ORDINARY)) materials=ordinaryMaterials(cells);
                else { var def=MachinePresets.resolve(record.source); if(def==null || !def.buildable()) throw new UserMessageException("error.blueprint_recipe", record.source.toString()); materials=def.materials(); }
                parts.add(new Definition(record.source,"blueprint",cells,materials,true,false,
                    Assembly.transform(record.assemblies,offset,Rotation.NONE)).save(level.registryAccess())); total+=cells.size();
            } else {
                var state=level.getBlockState(pos); if(state.isAir() || state.getBlock() instanceof LiquidBlock) continue;
                var adapter=Assemblies.owner(state);
                if(adapter!=null) {
                    var ref=adapter.locate(level,pos,state);
                    if(ref!=null&&!machines.add(ref)) continue;
                    var plan=ref==null?null:Assemblies.resolve(level,ref);
                    if(plan==null||plan.cells().stream().anyMatch(c->!inside(c.pos(),min,max)||copyWhole(data.at(c.pos()),min,max))||!plan.formed(level)) {
                        var id=ref!=null&&ref.type().equals(Assembly.WHEEL)?Assembly.WHEEL:BuiltInRegistries.BLOCK.getKey(state.getBlock());
                        clipped.merge(id.toString(),1,Integer::sum);
                        continue;
                    }
                    var relative=Assemblies.resolve(level,ref.at(offset,Rotation.NONE));
                    total+=relative.cells().size();
                    if(total>Config.MAX_BLOCKS.get()) throw new UserMessageException("error.copy_block_count");
                    parts.add(machine(relative).save(level.registryAccess()));
                    continue;
                }
                if(record!=null&&StructureCatalog.hidden(record.source)&&!ordinarySupported(state)) continue;
                if(WorldSafety.special(state)) throw new UserMessageException("error.copy_special", pos.toShortString());
                var item=state.getBlock().asItem(); if(item==Items.AIR&&!(state.getBlock() instanceof FlowerPotBlock)) throw new UserMessageException("error.block_no_item", pos.toShortString());
                if(!completeFixture(level,data,pos,state,min,max)) continue;
                var be=level.getBlockEntity(pos); ordinary.add(new Cell(pos.subtract(min),dry(state),be==null?null:WorldSafety.sanitize(be.saveWithFullMetadata(level.registryAccess()),false))); total++;
            }
            if(total>Config.MAX_BLOCKS.get()) throw new UserMessageException("error.copy_block_count");
        }
        if(!ordinary.isEmpty()) parts.add(new Definition(ORDINARY,"blueprint",ordinary,ordinaryMaterials(ordinary),true,false).save(level.registryAccess()));
        if(parts.isEmpty()&&!clipped.isEmpty()) {
            var names=net.minecraft.network.chat.Component.empty();
            int n=0;
            for(var entry:clipped.entrySet()) {
                if(n++>0) names.append(", ");
                var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(entry.getKey()));
                names.append(block.getName()).append(" × "+entry.getValue());
            }
            throw new UserMessageException("machine.clipped",names);
        }
        if(parts.isEmpty()) throw new UserMessageException("error.copy_empty");
        var result=new CompoundTag(); result.put("Parts",parts); result.putInt("Blocks",total);
        if(!clipped.isEmpty()) {
            var skipped=new CompoundTag();
            clipped.forEach(skipped::putInt);
            result.put("Skipped",skipped);
        }
        return result;
    }
    // Record bounds are the union of unit block boxes, so their upper edges are exclusive.
    private static boolean copyWhole(StructureRecord record,BlockPos min,BlockPos max) {
        if(record==null||StructureCatalog.hidden(record.source)||record.source.equals(ORDINARY)&&!record.assemblies.isEmpty()) return false;
        var box=record.bounds;
        return box.minX>=min.getX()&&box.minY>=min.getY()&&box.minZ>=min.getZ()
            &&box.maxX<=max.getX()+1&&box.maxY<=max.getY()+1&&box.maxZ<=max.getZ()+1;
    }

    private static boolean completeFixture(ServerLevel level,SwarmSavedData data,BlockPos pos,BlockState state,BlockPos min,BlockPos max) {
        BlockPos partner;
        BlockState expected;
        if(state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            boolean upper=state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER;
            partner=upper?pos.below():pos.above();
            expected=state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,upper?DoubleBlockHalf.LOWER:DoubleBlockHalf.UPPER);
        } else if(state.hasProperty(BedBlock.PART)) {
            boolean head=state.getValue(BedBlock.PART)==BedPart.HEAD;
            var facing=state.getValue(BedBlock.FACING);
            partner=pos.relative(head?facing.getOpposite():facing);
            expected=state.setValue(BedBlock.PART,head?BedPart.FOOT:BedPart.HEAD);
        } else if(state.getBlock() instanceof ChestBlock&&state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE) {
            partner=pos.relative(ChestBlock.getConnectedDirection(state));
            expected=state.setValue(ChestBlock.TYPE,state.getValue(ChestBlock.TYPE).getOpposite());
        } else return true;
        // Both halves must land in the same ordinary part, including after a library round trip.
        return inside(partner,min,max)&&level.hasChunkAt(partner)&&!copyWhole(data.at(partner),min,max)
            &&dry(level.getBlockState(partner)).equals(dry(expected));
    }

    private static List<Material> ordinaryMaterials(List<Cell> cells) {
        try {
            return StructureMaterials.fromBlocks(cells);
        } catch (IllegalArgumentException ex) {
            throw new UserMessageException("error.unsupported_block");
        }
    }
    private static boolean inside(BlockPos p,BlockPos min,BlockPos max) { return p.getX()>=min.getX()&&p.getY()>=min.getY()&&p.getZ()>=min.getZ()&&p.getX()<=max.getX()&&p.getY()<=max.getY()&&p.getZ()<=max.getZ(); }
    static BlockState dry(BlockState s) { return s.hasProperty(BlockStateProperties.WATERLOGGED)?s.setValue(BlockStateProperties.WATERLOGGED,false):s; }
}
