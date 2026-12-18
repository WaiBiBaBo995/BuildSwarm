package com.pureneko.buildswarm.external;

import com.google.gson.JsonParser;
import com.pureneko.buildswarm.util.UserMessageException;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/** External formats remain independent of any client or mod class. Keep unknown IDs until the user resolves them. */
public record ExternalBlueprint(String name,List<Region> regions) {
    public static final int MAX_BYTES=8*1024*1024;
    public static final int MAX_AXIS=512,MAX_BLOCKS=500_000;
    private static final long MAX_NBT=64L*1024*1024;

    @FunctionalInterface public interface Cell { void accept(int x,int y,int z,int palette); }
    @FunctionalInterface public interface Source { void visit(int[] min,int[] max,Cell cell); }
    public record Region(String name,int[] origin,int[] size,ListTag palette,Source source,ListTag decor,ListTag glue,
                         Mirror mirror,Rotation rotation) {
        public boolean swapped() { return rotation==Rotation.CLOCKWISE_90||rotation==Rotation.COUNTERCLOCKWISE_90; }
        public int span(int axis) { return size[swapped()?2-axis:axis]; }
        // The stored anchor is world-specific. Only retain the orientation; the projection gets a fresh anchor.
        public int x(int x,int z) {
            if(mirror==Mirror.FRONT_BACK) x=size[0]-1-x;
            if(mirror==Mirror.LEFT_RIGHT) z=size[2]-1-z;
            return origin[0]+switch(rotation) {
                case NONE->x;
                case CLOCKWISE_90->size[2]-1-z;
                case CLOCKWISE_180->size[0]-1-x;
                case COUNTERCLOCKWISE_90->z;
            };
        }
        public int z(int x,int z) {
            if(mirror==Mirror.FRONT_BACK) x=size[0]-1-x;
            if(mirror==Mirror.LEFT_RIGHT) z=size[2]-1-z;
            return origin[2]+switch(rotation) {
                case NONE->z;
                case CLOCKWISE_90->x;
                case CLOCKWISE_180->size[2]-1-z;
                case COUNTERCLOCKWISE_90->size[0]-1-x;
            };
        }
    }

    public static boolean supported(Path file) {
        String name=file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".nbt")||name.endsWith(".litematic")||name.endsWith(".json");
    }

    public static ExternalBlueprint read(Path path) throws IOException {
        if(!supported(path)) throw invalid();
        String file=path.getFileName().toString();
        String name=file.substring(0,file.lastIndexOf('.'));
        byte[] data=readFile(path);
        if(file.toLowerCase(Locale.ROOT).endsWith(".json")) return gadgets(new String(data,StandardCharsets.UTF_8),name);
        var tag=compressed(data);
        if(tag.contains("Regions")) return litematica(tag,name);
        return create(structure(tag,name));
    }

    static byte[] readFile(Path path) throws IOException {
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) throw invalid();
        if(Files.size(path)>MAX_BYTES) throw large();
        try(var in=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)) {
            var data=in.readNBytes(MAX_BYTES+1);
            if(data.length>MAX_BYTES) throw large();
            return data;
        }
    }

    static CompoundTag compressed(byte[] data) throws IOException {
        return com.pureneko.buildswarm.util.LimitedNbt.read(new ByteArrayInputStream(data),MAX_NBT);
    }

    /** Vanilla structure format, including Create. Only this normalized representation may leave the server. */
    static CompoundTag structure(CompoundTag input,String name) {
        var result=new CompoundTag();
        int[] size=vector(input,"size");
        for(int i:size) if(i<1||i>32_000_000) throw invalid();
        result.putIntArray("size",size);
        result.putString("name",name);
        var raw=input.getList("palette",Tag.TAG_COMPOUND);
        if(raw.isEmpty()) raw=input.getList("palettes",Tag.TAG_LIST).getList(0);
        var palette=palette(raw);
        result.put("palette",palette);
        var decor=new ListTag();
        var list=input.getList("blocks",Tag.TAG_COMPOUND);
        if(list.isEmpty()) throw invalid();
        int[] blocks=new int[list.size()*4];
        int n=0;
        for(var value:list) {
            var block=(CompoundTag)value;
            int[] pos=vector(block,"pos");
            int state=block.getInt("state");
            if(!block.contains("state",Tag.TAG_INT)||state<0||state>=palette.size()) throw invalid();
            for(int i=0;i<3;i++) {
                if(pos[i]<0||pos[i]>=size[i]) throw invalid();
                blocks[n++]=pos[i];
            }
            blocks[n++]=state;
            if(block.contains("nbt",Tag.TAG_COMPOUND)) {
                var data=ExternalDecoration.read(block.getCompound("nbt"),pos[0],pos[1],pos[2]);
                if(!data.isEmpty()) decor.add(data);
            }
        }
        var glue=new ListTag();
        for(var value:input.getList("entities",Tag.TAG_COMPOUND)) {
            var entity=(CompoundTag)value;
            ExternalDecoration.glue(glue,entity.getCompound("nbt"),entity.getList("pos",Tag.TAG_DOUBLE),0,0,0);
        }
        result.putIntArray("blocks",blocks);
        result.put("decor",decor);
        result.put("glue",glue);
        return result;
    }

    public static ExternalBlueprint create(CompoundTag data) {
        String name=data.getString("name");
        int[] size=data.getIntArray("size"),blocks=data.getIntArray("blocks");
        if(size.length!=3||blocks.length%4!=0||blocks.length==0) throw invalid();
        Source source=(min,max,consumer)->{
            for(int i=0;i<blocks.length;i+=4) consumer.accept(blocks[i],blocks[i+1],blocks[i+2],blocks[i+3]);
        };
        var region=new Region(name,new int[3],size,data.getList("palette",Tag.TAG_COMPOUND),source,
            data.getList("decor",Tag.TAG_COMPOUND),data.getList("glue",Tag.TAG_INT_ARRAY),
            data.contains("mirror")?Mirror.valueOf(data.getString("mirror")):Mirror.NONE,
            data.contains("rotation")?Rotation.valueOf(data.getString("rotation")):Rotation.NONE);
        return new ExternalBlueprint(name,List.of(region));
    }

    static ExternalBlueprint litematica(CompoundTag input,String fallback) {
        int version=input.getInt("Version");
        if(version<4||version>7) throw new UserMessageException("external.version",version);
        var regions=input.getCompound("Regions");
        if(regions.isEmpty()) throw invalid();
        if(regions.size()>4096) throw large();
        var all=new ArrayList<Region>();
        for(var key:new TreeSet<>(regions.getAllKeys())) {
            var tag=regions.getCompound(key);
            int[] origin=xyz(tag.getCompound("Position"),"xyz"),size=xyz(tag.getCompound("Size"),"xyz");
            int[] delta=new int[3];
            for(int i=0;i<3;i++) {
                if(size[i]==0||Math.abs((long)size[i])>32_000_000||Math.abs((long)origin[i])>32_000_000) throw invalid();
                // Negative extents count the origin block itself. Block indices always start at the minimum corner.
                delta[i]=size[i]<0?-size[i]-1:0;
                size[i]=Math.abs(size[i]);
                origin[i]-=delta[i];
            }
            var palette=palette(tag.getList("BlockStatePalette",Tag.TAG_COMPOUND));
            long[] states=tag.getLongArray("BlockStates");
            int bits=Math.max(2,32-Integer.numberOfLeadingZeros(palette.size()-1));
            long volume=volume(size);
            if(states.length!=(volume*bits+63)/64) throw invalid();
            var decor=new ListTag();
            for(var item:tag.getList("TileEntities",Tag.TAG_COMPOUND)) {
                var be=(CompoundTag)item;
                int[] p=xyz(be,"xyz");
                var entry=ExternalDecoration.read(be,p[0],p[1],p[2]);
                if(!entry.isEmpty()) decor.add(entry);
            }
            var glue=new ListTag();
            for(var item:tag.getList("Entities",Tag.TAG_COMPOUND)) {
                var entity=(CompoundTag)item;
                ExternalDecoration.glue(glue,entity,entity.getList("Pos",Tag.TAG_DOUBLE),delta[0],delta[1],delta[2]);
            }
            all.add(new Region(key,origin,size,palette,dense(size,i->packed(states,bits,i),true),decor,glue,Mirror.NONE,Rotation.NONE));
        }
        String name=input.getCompound("Metadata").getString("Name");
        return new ExternalBlueprint(name.isBlank()?fallback:name,List.copyOf(all));
    }

    // Litematica uses a continuous bit stream, including entries that straddle two longs.
    static int packed(long[] data,int bits,int index) {
        long bit=(long)index*bits;
        int word=(int)(bit>>>6),shift=(int)(bit&63);
        long value=data[word]>>>shift;
        if(shift+bits>64) value|=data[word+1]<<(64-shift);
        return (int)(value&((1L<<bits)-1));
    }

    public static ExternalBlueprint gadgets(String json,String fallback) {
        if(json.length()>MAX_BYTES||json.getBytes(StandardCharsets.UTF_8).length>MAX_BYTES) throw large();
        checkDepth(json);
        var obj=JsonParser.parseString(json).getAsJsonObject();
        if(!obj.has("statePosArrayList")) throw new UserMessageException("external.bg_invalid");
        String snbt=obj.get("statePosArrayList").getAsString();
        checkDepth(snbt);
        CompoundTag data;
        try { data=TagParser.parseTag(snbt); }
        catch(com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw invalid(); }
        String name=obj.has("name")?obj.get("name").getAsString():fallback;
        if(name.isBlank()) name=fallback;
        int[] start=xyz(data.getCompound("startpos"),"XYZ"),end=xyz(data.getCompound("endpos"),"XYZ"),size=new int[3];
        for(int i=0;i<3;i++) {
            long span=Math.abs((long)end[i]-start[i])+1;
            if(span>32_000_000) throw large();
            size[i]=(int)span;
        }
        var palette=palette(data.getList("blockstatemap",Tag.TAG_COMPOUND));
        var states=data.getIntArray("statelist");
        if(volume(size)!=states.length) throw invalid();
        var region=new Region(name,new int[3],size,palette,dense(size,i->states[i],false),
            new ListTag(),new ListTag(),Mirror.NONE,Rotation.NONE);
        return new ExternalBlueprint(name,List.of(region));
    }

    private static long volume(int[] size) {
        long layer=(long)size[0]*size[1];
        if(layer>Integer.MAX_VALUE/size[2]) throw large();
        return layer*size[2];
    }

    // BG2 uses BlockPos.betweenClosed (X, Y, Z). Litematica traverses X, Z, Y.
    private static Source dense(int[] size,java.util.function.IntUnaryOperator state,boolean litematica) {
        return (min,max,cell)->{
            for(int y=min[1];y<=max[1];y++) for(int z=min[2];z<=max[2];z++) {
                int offset=size[0]*(litematica?z+size[2]*y:y+size[1]*z);
                for(int x=min[0];x<=max[0];x++) cell.accept(x,y,z,state.applyAsInt(offset+x));
            }
        };
    }

    private static ListTag palette(ListTag input) {
        if(input.isEmpty()||input.size()>65536) throw invalid();
        var result=new ListTag();
        for(var value:input) {
            if(!(value instanceof CompoundTag state)) throw invalid();
            String name=state.getString("Name");
            if(name.isBlank()||name.length()>256) throw invalid();
            var clean=new CompoundTag();
            clean.putString("Name",name);
            var props=state.getCompound("Properties");
            if(props.size()>128) throw invalid();
            for(String key:props.getAllKeys())
                if(!props.contains(key,Tag.TAG_STRING)||key.length()>128||props.getString(key).length()>256) throw invalid();
            if(!props.isEmpty()) clean.put("Properties",props);
            result.add(clean);
        }
        return result;
    }

    private static int[] vector(CompoundTag data,String key) {
        int[] a=data.getIntArray(key);
        if(a.length==3) return a;
        var list=data.getList(key,Tag.TAG_INT);
        if(list.size()!=3) throw invalid();
        return new int[]{list.getInt(0),list.getInt(1),list.getInt(2)};
    }

    private static int[] xyz(CompoundTag data,String keys) {
        int[] a=new int[3];
        for(int i=0;i<3;i++) {
            var key=keys.substring(i,i+1);
            if(!data.contains(key,Tag.TAG_INT)) throw invalid();
            a[i]=data.getInt(key);
        }
        return a;
    }

    private static void checkDepth(String text) {
        int depth=0;
        char quote=0;
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if(quote!=0) {
                if(c=='\\') i++;
                else if(c==quote) quote=0;
            } else if(c=='"'||c=='\'') quote=c;
            else if(c=='{'||c=='[') { if(++depth>64) throw invalid(); }
            else if(c=='}'||c==']') { if(--depth<0) throw invalid(); }
        }
        if(depth!=0||quote!=0) throw invalid();
    }

    static UserMessageException large() { return new UserMessageException("external.large"); }
    static UserMessageException invalid() { return new UserMessageException("external.invalid"); }
}
