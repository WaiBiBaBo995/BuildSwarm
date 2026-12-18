package com.pureneko.buildswarm.server;

import com.google.common.hash.Hashing;
import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.data.ModernState;
import com.pureneko.buildswarm.util.UserMessageException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import lombok.var;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;

/** The same restricted format is used for a personal entry and for sharing it.
 * No inventory, block entity, recipe, permission or owner data crosses this boundary. */
public final class PersonalTemplate {
    private static final int MAX_PARTS=512;

    private PersonalTemplate() {}

    // Each independently refundable part becomes a separate construction record.
    static void checkBatch(int parts,int count) {
        if((long)parts*count>MAX_PARTS) throw new UserMessageException("personal.parts",MAX_PARTS);
    }

    public static NBTTagCompound capture(EntityPlayerMP player) {
        var parts=new NBTTagList();
        var preview=BlueprintService.resolve(player);
        checkBatch(preview.parts().size(),1);
        for(var part:preview.parts()) {
            if(!part.id().equals(BlueprintService.ORDINARY)) parts.appendTag(reference(part));
            else if(part.assemblies().isEmpty()) parts.appendTag(blocks(part.cells()));
            else {
                if(part.assemblies().size()!=1) throw invalid();
                var item=new NBTTagCompound();
                item.setTag("machine",part.assemblies().get(0).save());
                item.setByteArray("shape",fingerprint(part));
                parts.appendTag(item);
            }
        }
        var template=new NBTTagCompound();
        template.setTag("Parts",parts);
        resolve(player,template);
        return template;
    }

    /** Only canonical fields are accepted, including in every palette entry. */
    public static NBTTagCompound normalize(EntityPlayerMP player,NBTTagCompound template) {
        resolve(player,template);
        return template.copy();
    }

    public static List<Definition> resolve(EntityPlayerMP player,NBTTagCompound template) {
        if(template.getSize()==1&&template.hasKey("External",10))
            return ExternalPlan.resolve(player,template.getCompoundTag("External"));
        var entries=template.getTagList("Parts",10);
        if(template.getSize()!=1||entries.isEmpty()) throw invalid();
        checkBatch(entries.tagCount(),1);
        int limit=Config.MAX_BLOCKS.get(),axis=Config.MAX_AXIS.get();
        if(entries.tagCount()>limit) throw tooLarge();
        var occupied=new BlockMask();
        var parts=new ArrayList<Definition>(entries.tagCount());
        var fingerprints=new HashMap<ResourceLocation,byte[]>();
        for(var item:entries) {
            var tag=(NBTTagCompound)item;
            int remaining=limit-occupied.size();
            if(!tag.hasKey("machine") && !tag.hasKey("id")) {
                parts.add(ordinary(player,tag,remaining,axis,occupied));
                continue;
            }
            var part=tag.hasKey("machine") ? machine(player,tag,remaining) : restore(tag,remaining,fingerprints);
            if(tag.hasKey("id")) Assemblies.validate(player.getServerWorld(),part.cells(),part.assemblies());
            for(var cell:part.cells()) {
                var pos=cell.pos();
                if(pos.getX()<0||pos.getY()<0||pos.getZ()<0||pos.getX()>=axis||pos.getY()>=axis||pos.getZ()>=axis)
                    throw tooLarge();
                if(!occupied.add(pos)) throw invalid();
            }
            parts.add(part);
        }
        return com.google.common.collect.ImmutableList.copyOf(parts);
    }

    // A machine transmits no block entity, item list or executable action.
    // Resolve its complete footprint and cost from the local adapter before trusting the digest.
    private static Definition machine(EntityPlayerMP player,NBTTagCompound tag,int remaining) {
        if(tag.getSize()!=2) throw invalid();
        var assembly=Assembly.load(tag.getCompoundTag("machine"));
        var cells=Assemblies.resolve(player.getServerWorld(),assembly).cells();
        if(cells.size()>remaining) throw tooLarge();
        for(var cell:cells) if(restricted(cell.state()))
            throw unsupported(Block.REGISTRY.getNameForObject(cell.state().getBlock()));
        List<Material> materials;
        try { materials=StructureMaterials.fromTemplate(cells); }
        catch(IllegalArgumentException ex) { throw invalid(); }
        if(materials.isEmpty()) throw invalid();
        var part=new Definition(BlueprintService.ORDINARY,"blueprint",cells,materials,true,false,Arrays.asList(assembly));
        if(!Arrays.equals(tag.getByteArray("shape"),fingerprint(part))) throw mismatch(assembly.type());
        return part;
    }

    // Ordinary parts carry one palette and consecutive (x,y,z,palette index) tuples.
    private static NBTTagCompound blocks(List<Cell> cells) {
        var palette=new NBTTagList();
        var indices=new HashMap<IBlockState,Integer>();
        int[] positions=new int[cells.size()*4];
        int i=0;
        for(var cell:cells) {
            positions[i++]=cell.pos().getX();
            positions[i++]=cell.pos().getY();
            positions[i++]=cell.pos().getZ();
            positions[i++]=indices.computeIfAbsent(cell.state(),state->{
                palette.appendTag(ModernState.write(state));
                return palette.tagCount()-1;
            });
        }
        var tag=new NBTTagCompound();
        tag.setTag("palette",palette);
        tag.setIntArray("blocks",positions);
        return tag;
    }

    private static Definition ordinary(EntityPlayerMP player,NBTTagCompound tag,int remaining,int axis,BlockMask occupied) {
        int[] positions=tag.getIntArray("blocks");
        var palette=tag.getTagList("palette",10);
        if(tag.getSize()!=2||positions.length==0||positions.length%4!=0||palette.isEmpty()||palette.tagCount()>positions.length/4)
            throw invalid();
        if(positions.length/4>remaining) throw tooLarge();
        var states=new ArrayList<IBlockState>(palette.tagCount());
        var distinct=new HashSet<IBlockState>();
        for(var item:palette) {
            var state=readState(player,(NBTTagCompound)item,true);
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
        var prepared=DummyBlueprints.prepare(cells,Collections.emptyList(),ignored->Collections.emptyList());
        if(prepared.inferred())
            Assemblies.validate(player.getServerWorld(),prepared.cells(),prepared.assemblies());
        try {
            var materials=StructureMaterials.fromTemplate(prepared.cells(),occupied);
            if(materials.isEmpty()) throw invalid();
            return new Definition(BlueprintService.ORDINARY,"blueprint",com.google.common.collect.ImmutableList.copyOf(prepared.cells()),
                materials,true,false,prepared.assemblies());
        } catch(IllegalArgumentException ex) {
            throw invalid();
        }
    }

    static void validatePairs(List<Cell> cells) {
        Map<BlockPos,IBlockState> linked=new HashMap<>();
        for(Cell cell:cells) if(Legacy.partner(cell.pos(),cell.state())!=null) linked.put(cell.pos(),cell.state());
        for(Map.Entry<BlockPos,IBlockState> entry:linked.entrySet()) {
            BlockPos pos=entry.getKey();
            BlockPos other=Legacy.partner(pos,entry.getValue());
            if(!Legacy.pair(pos,entry.getValue(),other,linked.get(other))) throw invalid();
        }
    }

    // Vanilla's NBT reader tolerates unknown properties, defaulting them silently.
    // Parse each value strictly so a missing mod or changed state cannot alter the bill.
    static IBlockState readState(EntityPlayerMP player,NBTTagCompound tag) {
        return readState(player,tag,false);
    }

    private static IBlockState readState(EntityPlayerMP player,NBTTagCompound tag,boolean legacyPalette) {
        String name=tag.getString("Name");
        var id=Legacy.id(name);
        if(id==null||name.length()>256||!id.toString().equals(name)) throw invalid();
        IBlockState state;
        try { state=ModernState.read(tag); }
        catch(IllegalArgumentException e) { throw unsupported(id); }
        if(state==null||restricted(state)) throw unsupported(id);
        // Only an old ordinary palette can defer this decision. Every such cell must
        // subsequently be covered by a complete locally reconstructed machine.
        if(legacyPalette&&IEDummyAdapter.isDummy(state))
            return state;
        if(Assemblies.owner(state)!=null||!com.pureneko.buildswarm.external.ImportableBlock.ordinary(state))
            throw unsupported(id);
        return state;
    }

    private static boolean restricted(IBlockState state) {
        return state.getBlock()==Blocks.AIR || WorldSafety.special(state)
            || state.getMaterial().isLiquid() || state.getBlock()==Blocks.PORTAL || state.getBlock()==Blocks.END_GATEWAY;
    }

    // A catalogue part is encoded solely as a transform of a known server template.
    // Determine the transform from the captured cells, which may be in placement order.
    private static NBTTagCompound reference(Definition part) {
        var source=source(part.id());
        if(part.cells().isEmpty()) throw invalid();
        var min=BlueprintService.minimum(part.cells(),Rotation.NONE);
        int turns=BlueprintService.matchingTurns(source,part.cells(),min,part.assemblies());
        if(turns<0) throw mismatch(part.id());
        var tag=new NBTTagCompound();
        tag.setString("id",part.id().toString());
        tag.setIntArray("min",new int[]{min.getX(),min.getY(),min.getZ()});
        tag.setInteger("turns",turns);
        tag.setByteArray("shape",fingerprint(source));
        return tag;
    }

    private static Definition restore(NBTTagCompound tag,int remaining,Map<ResourceLocation,byte[]> fingerprints) {
        var id=Legacy.id(tag.getString("id"));
        int[] pos=tag.getIntArray("min");
        int turns=tag.getInteger("turns");
        if(tag.getSize()!=4||id==null||tag.getString("id").length()>256||!id.toString().equals(tag.getString("id"))||pos.length!=3
            ||!tag.hasKey("turns",3)||turns<0||turns>3||tag.getByteArray("shape").length!=32)
            throw invalid();
        var source=source(id);
        if(source.cells().size()>remaining) throw tooLarge();
        var shape=tag.getByteArray("shape");
        if(!Arrays.equals(shape,fingerprints.computeIfAbsent(id,key->fingerprint(source)))) throw mismatch(id);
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
            if(restricted(state)) throw unsupported(Block.REGISTRY.getNameForObject(state.getBlock()));
            cells.add(new Cell(cell.pos().rotate(rotation).add(offset),state,null));
        }
        return com.google.common.collect.ImmutableList.copyOf(cells);
    }

    // Stable across palette reordering and recipe changes. The digest detects mismatches,
    // while trust comes exclusively from reconstructing cells and prices on this server.
    private static byte[] fingerprint(Definition source) {
        return fingerprint(source.cells(),source.assemblies());
    }

    public static byte[] fingerprint(List<Cell> cells,List<Assembly> assemblies) {
        var hash=Hashing.sha256().newHasher();
        var names=new HashMap<IBlockState,byte[]>();
        cells.stream().sorted(Comparator.comparing(Cell::pos)).forEach(cell->{
            var pos=cell.pos();
            byte[] name=names.computeIfAbsent(cell.state(),state->Legacy.canonical(ModernState.write(state)).getBytes(StandardCharsets.UTF_8));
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
