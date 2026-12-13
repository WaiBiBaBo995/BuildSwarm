package com.pureneko.buildswarm.server;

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
    static int matchingTurns(Definition source,List<Cell> cells,BlockPos min) {
        if(cells.size()!=source.cells().size()||cells.isEmpty()) return -1;
        var captured=HashMap.<BlockPos,BlockState>newHashMap(cells.size());
        for(var cell:cells) if(captured.put(cell.pos(),cell.state())!=null) return -1;
        turns: for(int i=0;i<4;i++) {
            var rotation=Placement.rotation(i);
            var offset=min.subtract(minimum(source.cells(),rotation));
            for(var cell:source.cells()) {
                var state=captured.get(cell.pos().rotate(rotation).offset(offset));
                var expected=cell.state().rotate(rotation);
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
        for(var entry:entries) {
            var part=Definition.load((CompoundTag)entry,p.registryAccess());
            if(!part.id().equals(ORDINARY)) {
                var current=StructureCatalog.ALL.get(part.id());
                boolean hidden=StructureCatalog.hidden(part.id());
                if(current==null || (!hidden&&!current.buildable())) throw new UserMessageException("error.blueprint_source", part.id().toString());
                if(hidden) {
                    List<Cell> cells=new ArrayList<>();
                    for(var cell:part.cells()) {
                        if(ordinarySupported(cell.state())) cells.add(cell);
                        else skipped.merge(BuiltInRegistries.BLOCK.getKey(cell.state().getBlock()).toString(),1,Integer::sum);
                    }
                    if(!cells.isEmpty()) parts.add(new Definition(ORDINARY,"blueprint",List.copyOf(cells),ordinaryMaterials(cells),true,false));
                    continue;
                }
                part=new Definition(part.id(),part.category(),part.cells(),current.materials(),true,current.allowSpecial());
            }
            parts.add(part);
        }
        return new Preview(List.copyOf(parts),Map.copyOf(skipped));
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
        var level=p.serverLevel(); var data=SwarmSavedData.get(level); var parts=new ListTag(); Set<UUID> included=new HashSet<>();
        List<Cell> ordinary=new ArrayList<>(); Set<UUID> checkedHidden=new HashSet<>(); int total=0;
        for(var cursor:BlockPos.betweenClosed(min,max)) {
            var pos=cursor.immutable(); if(!level.hasChunkAt(pos)) throw new UserMessageException("error.copy_unloaded");
            if(!WorldSafety.breakAllowed(p,level,pos)) throw new UserMessageException("error.copy_denied", pos.toShortString());
            var record=data.at(pos);
            boolean hidden=record!=null&&StructureCatalog.hidden(record.source);
            if(hidden&&checkedHidden.add(record.id)) {
                if(!record.complete) throw new UserMessageException("error.copy_unfinished");
                if(!WorldSafety.intact(level,record,false)) throw new UserMessageException("error.copy_modified");
            }
            if(record!=null&&!hidden) {
                if(included.contains(record.id)) continue;
                if(!record.complete) throw new UserMessageException("error.copy_unfinished");
                boolean contains=record.cells.stream().allMatch(c->inside(c.pos(),min,max));
                if(!contains) continue;
                if(!WorldSafety.intact(level,record,false)) throw new UserMessageException("error.copy_modified");
                included.add(record.id);
                List<Cell> cells=new ArrayList<>(); for(var c:record.cells) { var be=level.getBlockEntity(c.pos()); cells.add(new Cell(c.pos().subtract(min),dry(c.state()),be==null?null:WorldSafety.sanitize(be.saveWithFullMetadata(level.registryAccess()),false))); }
                List<Material> materials;
                if(record.source.equals(ORDINARY)) materials=ordinaryMaterials(cells);
                else { var def=StructureCatalog.ALL.get(record.source); if(def==null || !def.buildable()) throw new UserMessageException("error.blueprint_recipe", record.source.toString()); materials=def.materials(); }
                parts.add(new Definition(record.source,"blueprint",cells,materials,true,false).save(level.registryAccess())); total+=cells.size();
            } else {
                var state=level.getBlockState(pos); if(state.isAir() || state.getBlock() instanceof LiquidBlock) continue;
                if(hidden&&!ordinarySupported(state)) continue;
                if(WorldSafety.special(state)) throw new UserMessageException("error.copy_special", pos.toShortString());
                var item=state.getBlock().asItem(); if(item==Items.AIR&&!(state.getBlock() instanceof FlowerPotBlock)) throw new UserMessageException("error.block_no_item", pos.toShortString());
                BlockPos partner=null;
                if(state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) partner=state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER?pos.below():pos.above();
                if(state.hasProperty(BedBlock.PART)) partner=pos.relative(state.getValue(BedBlock.PART)==BedPart.FOOT?state.getValue(BedBlock.FACING):state.getValue(BedBlock.FACING).getOpposite());
                if(partner!=null&&(!inside(partner,min,max)||level.getBlockState(partner).getBlock()!=state.getBlock())) throw new UserMessageException("error.incomplete_fixture", pos.toShortString());
                var be=level.getBlockEntity(pos); ordinary.add(new Cell(pos.subtract(min),dry(state),be==null?null:WorldSafety.sanitize(be.saveWithFullMetadata(level.registryAccess()),false))); total++;
            }
            if(total>Config.MAX_BLOCKS.get()) throw new UserMessageException("error.copy_block_count");
        }
        if(!ordinary.isEmpty()) parts.add(new Definition(ORDINARY,"blueprint",ordinary,ordinaryMaterials(ordinary),true,false).save(level.registryAccess()));
        if(parts.isEmpty()) throw new UserMessageException("error.copy_empty");
        var result=new CompoundTag(); result.put("Parts",parts); result.putInt("Blocks",total); return result;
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
