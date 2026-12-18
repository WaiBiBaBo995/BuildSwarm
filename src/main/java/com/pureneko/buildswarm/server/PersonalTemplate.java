package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.compat.IEDummyAdapter;

import com.google.common.hash.Hashing;
import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.util.UserMessageException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** The same restricted format is used for a personal entry and for sharing it.
 * No inventory, block entity, recipe, permission or owner data crosses this boundary. */
public final class PersonalTemplate {
    private static final int MAX_PARTS=512;

    private PersonalTemplate() {}

    // Each independently refundable part becomes a separate construction record.
    static void checkBatch(int parts,int count) {
        if((long)parts*count>MAX_PARTS) throw new UserMessageException("personal.parts",MAX_PARTS);
    }

    public static CompoundTag capture(ServerPlayer player) {
        var parts=new ListTag();
        var preview=BlueprintService.resolve(player);
        checkBatch(preview.parts().size(),1);
        for(var part:preview.parts()) {
            if(!part.id().equals(BlueprintService.ORDINARY)) parts.add(reference(part));
            else if(part.assemblies().isEmpty()) parts.add(blocks(part.cells()));
            else {
                if(part.assemblies().size()!=1) throw invalid();
                var item=new CompoundTag();
                item.put("machine",part.assemblies().get(0).save());
                item.putByteArray("shape",fingerprint(part));
                parts.add(item);
            }
        }
        var template=new CompoundTag();
        template.put("Parts",parts);
        resolve(player,template);
        return template;
    }

    /** Only canonical fields are accepted, including in every palette entry. */
    public static CompoundTag normalize(ServerPlayer player,CompoundTag template) {
        resolve(player,template);
        return template.copy();
    }

    public static List<Definition> resolve(ServerPlayer player,CompoundTag template) {
        if(template.size()==1&&template.contains("External",Tag.TAG_COMPOUND))
            return ExternalPlan.resolve(player,template.getCompound("External"));
        var entries=template.getList("Parts",Tag.TAG_COMPOUND);
        if(template.size()!=1||entries.isEmpty()) throw invalid();
        checkBatch(entries.size(),1);
        int limit=Config.MAX_BLOCKS.get(),axis=Config.MAX_AXIS.get();
        if(entries.size()>limit) throw tooLarge();
        var occupied=new BlockMask();
        var parts=new ArrayList<Definition>(entries.size());
        var fingerprints=new HashMap<ResourceLocation,byte[]>();
        for(var item:entries) {
            var tag=(CompoundTag)item;
            int remaining=limit-occupied.size();
            if(!tag.contains("machine") && !tag.contains("id")) {
                parts.add(ordinary(player,tag,remaining,axis,occupied));
                continue;
            }
            var part=tag.contains("machine") ? machine(player,tag,remaining) : restore(tag,remaining,fingerprints);
            if(tag.contains("id")) Assemblies.validate(player.serverLevel(),part.cells(),part.assemblies());
            for(var cell:part.cells()) {
                var pos=cell.pos();
                if(pos.getX()<0||pos.getY()<0||pos.getZ()<0||pos.getX()>=axis||pos.getY()>=axis||pos.getZ()>=axis)
                    throw tooLarge();
                if(!occupied.add(pos)) throw invalid();
            }
            parts.add(part);
        }
        return List.copyOf(parts);
    }

    // A machine transmits no block entity, item list or executable action.
    // Resolve its complete footprint and cost from the local adapter before trusting the digest.
    private static Definition machine(ServerPlayer player,CompoundTag tag,int remaining) {
        if(tag.size()!=2) throw invalid();
        var assembly=Assembly.load(tag.getCompound("machine"));
        var cells=Assemblies.resolve(player.serverLevel(),assembly).cells();
        if(cells.size()>remaining) throw tooLarge();
        for(var cell:cells) if(restricted(cell.state())||!cell.state().getBlock().isEnabled(player.serverLevel().enabledFeatures()))
            throw unsupported(BuiltInRegistries.BLOCK.getKey(cell.state().getBlock()));
        List<Material> materials;
        try { materials=StructureMaterials.fromTemplate(cells); }
        catch(IllegalArgumentException ex) { throw invalid(); }
        if(materials.isEmpty()) throw invalid();
        var part=new Definition(BlueprintService.ORDINARY,"blueprint",cells,materials,true,false,List.of(assembly));
        if(!Arrays.equals(tag.getByteArray("shape"),fingerprint(part))) throw mismatch(assembly.type());
        return part;
    }

    // Ordinary parts carry one palette and consecutive (x,y,z,palette index) tuples.
    private static CompoundTag blocks(List<Cell> cells) {
        var palette=new ListTag();
        var indices=new HashMap<BlockState,Integer>();
        int[] positions=new int[cells.size()*4];
        int i=0;
        for(var cell:cells) {
            positions[i++]=cell.pos().getX();
            positions[i++]=cell.pos().getY();
            positions[i++]=cell.pos().getZ();
            positions[i++]=indices.computeIfAbsent(cell.state(),state->{
                palette.add(NbtUtils.writeBlockState(state));
                return palette.size()-1;
            });
        }
        var tag=new CompoundTag();
        tag.put("palette",palette);
        tag.putIntArray("blocks",positions);
        return tag;
    }

    private static Definition ordinary(ServerPlayer player,CompoundTag tag,int remaining,int axis,BlockMask occupied) {
        int[] positions=tag.getIntArray("blocks");
        var palette=tag.getList("palette",Tag.TAG_COMPOUND);
        if(tag.size()!=2||positions.length==0||positions.length%4!=0||palette.isEmpty()||palette.size()>positions.length/4)
            throw invalid();
        if(positions.length/4>remaining) throw tooLarge();
        var states=new ArrayList<BlockState>(palette.size());
        var distinct=new HashSet<BlockState>();
        for(var item:palette) {
            var state=readState(player,(CompoundTag)item,true);
            if(!distinct.add(state)) throw invalid();
            states.add(state);
        }
        var cells=new ArrayList<Cell>(positions.length/4);
        int used=0;
        for(int i=0;i<positions.length;i+=4) {
            // Bound coordinates before constructing the spatial index.
            if(positions[i]<0||positions[i+1]<0||positions[i+2]<0||
                positions[i]>=axis||positions[i+1]>=axis||positions[i+2]>=axis) throw tooLarge();
            int index=positions[i+3];
            if(index<0||index>=states.size()||index>used) throw invalid();
            if(index==used) used++;
            cells.add(new Cell(new BlockPos(positions[i],positions[i+1],positions[i+2]),states.get(index),null));
        }
        if(used!=states.size()) throw invalid();
        validatePairs(cells);
        var prepared=DummyBlueprints.prepare(cells,List.of(),ignored->List.of());
        if(prepared.inferred())
            Assemblies.validate(player.serverLevel(),prepared.cells(),prepared.assemblies());
        try {
            var materials=StructureMaterials.fromTemplate(prepared.cells(),occupied);
            if(materials.isEmpty()) throw invalid();
            return new Definition(BlueprintService.ORDINARY,"blueprint",List.copyOf(prepared.cells()),
                materials,true,false,prepared.assemblies());
        } catch(IllegalArgumentException ex) {
            throw invalid();
        }
    }

    // The common material counter checks for missing halves. Also reject mutually
    // inconsistent door states and half-chests before constructing without updates.
    static void validatePairs(List<Cell> cells) {
        var linked=new HashMap<BlockPos,BlockState>();
        for(var cell:cells) {
            var state=cell.state();
            if(state.getBlock() instanceof DoorBlock||state.getBlock() instanceof ChestBlock)
                linked.put(cell.pos(),state);
        }
        for(var entry:linked.entrySet()) {
            var state=entry.getValue();
            var pos=entry.getKey();
            if(state.getBlock() instanceof DoorBlock&&state.getValue(DoorBlock.HALF)==DoubleBlockHalf.LOWER
                &&!state.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER).equals(linked.get(pos.above()))) throw invalid();
            if(state.getBlock() instanceof ChestBlock&&state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE) {
                var other=pos.relative(ChestBlock.getConnectedDirection(state));
                var expected=state.setValue(ChestBlock.TYPE,state.getValue(ChestBlock.TYPE).getOpposite());
                if(!expected.equals(linked.get(other))) throw invalid();
            }
        }
    }

    // Vanilla's NBT reader tolerates unknown properties, defaulting them silently.
    // Parse each value strictly so a missing mod or changed state cannot alter the bill.
    static BlockState readState(ServerPlayer player,CompoundTag tag) {
        return readState(player,tag,false);
    }

    private static BlockState readState(ServerPlayer player,CompoundTag tag,boolean legacyPalette) {
        String name=tag.getString("Name");
        var id=ResourceLocation.tryParse(name);
        if(id==null||name.length()>256||!id.toString().equals(name)) throw invalid();
        var block=BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(()->unsupported(id));
        if(!block.isEnabled(player.serverLevel().enabledFeatures())) throw unsupported(id);
        var state=block.defaultBlockState();
        var props=tag.getCompound("Properties");
        for(var property:state.getProperties()) {
            state=withProperty(state,property,props.getString(property.getName()));
        }
        if(!tag.equals(NbtUtils.writeBlockState(state))) throw invalid();
        // Only an old ordinary palette can defer this decision. Every such cell must
        // subsequently be covered by a complete locally reconstructed machine.
        if(legacyPalette&&IEDummyAdapter.isDummy(id)&&!restricted(state)&&state.getFluidState().isEmpty())
            return state;
        if(Assemblies.owner(state)!=null||!com.pureneko.buildswarm.external.ImportableBlock.ordinary(state))
            throw unsupported(id);
        return state;
    }

    private static <T extends Comparable<T>> BlockState withProperty(BlockState state,Property<T> property,String value) {
        return state.setValue(property,property.getValue(value).orElseThrow(PersonalTemplate::invalid));
    }

    private static boolean restricted(BlockState state) {
        var block=state.getBlock();
        return state.isAir()||WorldSafety.special(state)||block instanceof GameMasterBlock||block.defaultDestroyTime()<0
            ||block==Blocks.LIGHT||block==Blocks.STRUCTURE_VOID||block==Blocks.SPAWNER||block==Blocks.TRIAL_SPAWNER
            ||block==Blocks.VAULT||block==Blocks.MOVING_PISTON||block==Blocks.PISTON_HEAD;
    }

    // A catalogue part is encoded solely as a transform of a known server template.
    // Determine the transform from the captured cells, which may be in placement order.
    private static CompoundTag reference(Definition part) {
        var source=source(part.id());
        if(part.cells().isEmpty()) throw invalid();
        var min=BlueprintService.minimum(part.cells(),Rotation.NONE);
        int turns=BlueprintService.matchingTurns(source,part.cells(),min,part.assemblies());
        if(turns<0) throw mismatch(part.id());
        var tag=new CompoundTag();
        tag.putString("id",part.id().toString());
        tag.putIntArray("min",new int[]{min.getX(),min.getY(),min.getZ()});
        tag.putInt("turns",turns);
        tag.putByteArray("shape",fingerprint(source));
        return tag;
    }

    private static Definition restore(CompoundTag tag,int remaining,Map<ResourceLocation,byte[]> fingerprints) {
        var id=ResourceLocation.tryParse(tag.getString("id"));
        int[] pos=tag.getIntArray("min");
        int turns=tag.getInt("turns");
        if(tag.size()!=4||id==null||tag.getString("id").length()>256||!id.toString().equals(tag.getString("id"))||pos.length!=3
            ||!tag.contains("turns",Tag.TAG_INT)||turns<0||turns>3||tag.getByteArray("shape").length!=32)
            throw invalid();
        var source=source(id);
        if(source.cells().size()>remaining) throw tooLarge();
        var shape=tag.getByteArray("shape");
        if(!Arrays.equals(shape,fingerprints.computeIfAbsent(id,key->fingerprint(source)))
            &&!StructureCatalog.matchesLegacyShape(source,shape)) throw mismatch(id);
        var rotation=Placement.rotation(turns);
        var offset=new BlockPos(pos[0],pos[1],pos[2]).subtract(BlueprintService.minimum(source.cells(),rotation));
        var cells=placed(source,offset,rotation);
        return new Definition(id,"blueprint",cells,source.materials(),true,false,Assembly.transform(source.assemblies(),offset,rotation));
    }

    private static Definition source(ResourceLocation id) {
        var source=MachinePresets.resolve(id);
        if(source==null||!source.buildable()||StructureCatalog.hidden(id)||id.equals(BlueprintService.ORDINARY))
            throw new UserMessageException("personal.source",id.toString());
        return source;
    }

    private static List<Cell> placed(Definition source,BlockPos offset,Rotation rotation) {
        var cells=new ArrayList<Cell>(source.cells().size());
        for(var cell:source.cells()) {
            var state=BlueprintService.dry(IEDummyAdapter.rotate(cell.state(),rotation));
            if(restricted(state)) throw unsupported(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            cells.add(new Cell(cell.pos().rotate(rotation).offset(offset),state,null));
        }
        return List.copyOf(cells);
    }

    // Stable across palette reordering and recipe changes. The digest detects mismatches,
    // while trust comes exclusively from reconstructing cells and prices on this server.
    private static byte[] fingerprint(Definition source) {
        return fingerprint(source.cells(),source.assemblies());
    }

    public static byte[] fingerprint(List<Cell> cells,List<Assembly> assemblies) {
        var hash=Hashing.sha256().newHasher();
        var names=new HashMap<BlockState,byte[]>();
        cells.stream().sorted(Comparator.comparing(Cell::pos)).forEach(cell->{
            var pos=cell.pos();
            byte[] name=names.computeIfAbsent(cell.state(),state->NbtUtils.writeBlockState(state).toString().getBytes(StandardCharsets.UTF_8));
            hash.putInt(pos.getX()).putInt(pos.getY()).putInt(pos.getZ()).putInt(name.length).putBytes(name);
        });
        assemblies.stream().sorted(Comparator.comparing(Assembly::origin)
            .thenComparing(a->a.type().toString())).forEach(a->{
            var pos=a.origin();
            hash.putInt(pos.getX()).putInt(pos.getY()).putInt(pos.getZ()).putBoolean(a.mirrored());
            hash.putString(a.type().toString(),StandardCharsets.UTF_8).putByte((byte)0);
            hash.putString(a.facing().getName(),StandardCharsets.UTF_8).putByte((byte)0);
            hash.putString(a.finish().map(Object::toString).orElse(""),StandardCharsets.UTF_8).putByte((byte)0);
        });
        return hash.hash().asBytes();
    }

    private static UserMessageException invalid() { return new UserMessageException("personal.invalid"); }
    private static UserMessageException tooLarge() { return new UserMessageException("error.structure_size"); }
    private static UserMessageException mismatch(ResourceLocation id) { return new UserMessageException("personal.shape",id.toString()); }
    private static UserMessageException unsupported(ResourceLocation id) { return new UserMessageException("personal.block",id.toString()); }
}
