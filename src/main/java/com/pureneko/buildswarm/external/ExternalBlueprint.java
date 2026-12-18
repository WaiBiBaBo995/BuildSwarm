package com.pureneko.buildswarm.external;

import com.google.common.collect.ImmutableList;
import com.google.gson.JsonParser;
import com.pureneko.buildswarm.util.UserMessageException;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import lombok.var;
import net.minecraft.nbt.*;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import net.minecraftforge.common.util.Constants.NBT;

/** External formats remain independent of any client or mod class. Keep unknown IDs until the user resolves them. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
public class ExternalBlueprint {
    String name;
    List<Region> regions;

    public static final int MAX_BYTES=8*1024*1024;
    public static final int MAX_AXIS=512,MAX_BLOCKS=500_000;
    private static final long MAX_NBT=64L*1024*1024;

    @FunctionalInterface public interface Cell { void accept(int x,int y,int z,int palette); }
    @FunctionalInterface public interface Source { void visit(int[] min,int[] max,Cell cell); }
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    public static class Region {
        String name;
        int[] origin;
        int[] size;
        NBTTagList palette;
        Source source;
        NBTTagList decor;
        NBTTagList glue;
        Mirror mirror;
        Rotation rotation;

        public boolean swapped() { return rotation==Rotation.CLOCKWISE_90||rotation==Rotation.COUNTERCLOCKWISE_90; }
        public int span(int axis) { return size[swapped()?2-axis:axis]; }
        // The stored anchor is world-specific. Only retain the orientation; the projection gets a fresh anchor.
        public int x(int x,int z) {
            if(mirror==Mirror.FRONT_BACK) x=size[0]-1-x;
            if(mirror==Mirror.LEFT_RIGHT) z=size[2]-1-z;
            switch(rotation) {
                case NONE: return origin[0]+x;
                case CLOCKWISE_90: return origin[0]+size[2]-1-z;
                case CLOCKWISE_180: return origin[0]+size[0]-1-x;
                case COUNTERCLOCKWISE_90: return origin[0]+z;
                default: throw invalid();
            }
        }
        public int z(int x,int z) {
            if(mirror==Mirror.FRONT_BACK) x=size[0]-1-x;
            if(mirror==Mirror.LEFT_RIGHT) z=size[2]-1-z;
            switch(rotation) {
                case NONE: return origin[2]+z;
                case CLOCKWISE_90: return origin[2]+x;
                case CLOCKWISE_180: return origin[2]+size[2]-1-z;
                case COUNTERCLOCKWISE_90: return origin[2]+size[0]-1-x;
                default: throw invalid();
            }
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
        if(tag.hasKey("Regions")) return litematica(tag,name);
        return create(structure(tag,name));
    }

    static byte[] readFile(Path path) throws IOException {
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) throw invalid();
        if(Files.size(path)>MAX_BYTES) throw large();
        try(InputStream in=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)) {
            byte[] data=com.google.common.io.ByteStreams.toByteArray(com.google.common.io.ByteStreams.limit(in,MAX_BYTES+1L));
            if(data.length>MAX_BYTES) throw large();
            return data;
        }
    }

    static NBTTagCompound compressed(byte[] data) throws IOException {
        return com.pureneko.buildswarm.util.LimitedNbt.read(new ByteArrayInputStream(data),MAX_NBT);
    }

    /** Vanilla structure format, including Create. Only this normalized representation may leave the server. */
    static NBTTagCompound structure(NBTTagCompound input,String name) {
        var result=new NBTTagCompound();
        int[] size=vector(input,"size");
        for(int i:size) if(i<1||i>32_000_000) throw invalid();
        result.setIntArray("size",size);
        result.setString("name",name);
        var raw=input.getTagList("palette",NBT.TAG_COMPOUND);
        if(raw.isEmpty()) raw=(NBTTagList)input.getTagList("palettes",NBT.TAG_LIST).get(0);
        var palette=palette(raw);
        result.setTag("palette",palette);
        var decor=new NBTTagList();
        var list=input.getTagList("blocks",NBT.TAG_COMPOUND);
        if(list.isEmpty()) throw invalid();
        int[] blocks=new int[list.tagCount()*4];
        int n=0;
        for(var value:list) {
            var block=(NBTTagCompound)value;
            int[] pos=vector(block,"pos");
            int state=block.getInteger("state");
            if(!block.hasKey("state",NBT.TAG_INT)||state<0||state>=palette.tagCount()) throw invalid();
            for(int i=0;i<3;i++) {
                if(pos[i]<0||pos[i]>=size[i]) throw invalid();
                blocks[n++]=pos[i];
            }
            blocks[n++]=state;
            if(block.hasKey("nbt",NBT.TAG_COMPOUND)) {
                var data=ExternalDecoration.read(block.getCompoundTag("nbt"),pos[0],pos[1],pos[2]);
                if(!data.isEmpty()) decor.appendTag(data);
            }
        }
        var glue=new NBTTagList();
        for(var value:input.getTagList("entities",NBT.TAG_COMPOUND)) {
            var entity=(NBTTagCompound)value;
            ExternalDecoration.glue(glue,entity.getCompoundTag("nbt"),entity.getTagList("pos",NBT.TAG_DOUBLE),0,0,0);
        }
        result.setIntArray("blocks",blocks);
        result.setTag("decor",decor);
        result.setTag("glue",glue);
        return result;
    }

    public static ExternalBlueprint create(NBTTagCompound data) {
        String name=data.getString("name");
        int[] size=data.getIntArray("size"),blocks=data.getIntArray("blocks");
        if(size.length!=3||blocks.length%4!=0||blocks.length==0) throw invalid();
        Source source=(min,max,consumer)->{
            for(int i=0;i<blocks.length;i+=4) consumer.accept(blocks[i],blocks[i+1],blocks[i+2],blocks[i+3]);
        };
        var region=new Region(name,new int[3],size,data.getTagList("palette",NBT.TAG_COMPOUND),source,
            data.getTagList("decor",NBT.TAG_COMPOUND),data.getTagList("glue",NBT.TAG_INT_ARRAY),
            data.hasKey("mirror")?Mirror.valueOf(data.getString("mirror")):Mirror.NONE,
            data.hasKey("rotation")?Rotation.valueOf(data.getString("rotation")):Rotation.NONE);
        return new ExternalBlueprint(name,Arrays.asList(region));
    }

    static ExternalBlueprint litematica(NBTTagCompound input,String fallback) {
        int version=input.getInteger("Version");
        if(version<4||version>7) throw new UserMessageException("external.version",version);
        var regions=input.getCompoundTag("Regions");
        if(regions.isEmpty()) throw invalid();
        if(regions.getKeySet().size()>4096) throw large();
        var all=new ArrayList<Region>();
        for(var key:new TreeSet<>(regions.getKeySet())) {
            var tag=regions.getCompoundTag(key);
            int[] origin=xyz(tag.getCompoundTag("Position"),"xyz"),size=xyz(tag.getCompoundTag("Size"),"xyz");
            int[] delta=new int[3];
            for(int i=0;i<3;i++) {
                if(size[i]==0||Math.abs((long)size[i])>32_000_000||Math.abs((long)origin[i])>32_000_000) throw invalid();
                // Negative extents count the origin block itself. Block indices always start at the minimum corner.
                delta[i]=size[i]<0?-size[i]-1:0;
                size[i]=Math.abs(size[i]);
                origin[i]-=delta[i];
            }
            var palette=palette(tag.getTagList("BlockStatePalette",NBT.TAG_COMPOUND));
            long[] states=longs(tag.getTag("BlockStates"));
            int bits=Math.max(2,32-Integer.numberOfLeadingZeros(palette.tagCount()-1));
            long volume=volume(size);
            if(states.length!=(volume*bits+63)/64) throw invalid();
            var decor=new NBTTagList();
            for(var item:tag.getTagList("TileEntities",NBT.TAG_COMPOUND)) {
                var be=(NBTTagCompound)item;
                int[] p=xyz(be,"xyz");
                var entry=ExternalDecoration.read(be,p[0],p[1],p[2]);
                if(!entry.isEmpty()) decor.appendTag(entry);
            }
            var glue=new NBTTagList();
            for(var item:tag.getTagList("Entities",NBT.TAG_COMPOUND)) {
                var entity=(NBTTagCompound)item;
                ExternalDecoration.glue(glue,entity,entity.getTagList("Pos",NBT.TAG_DOUBLE),delta[0],delta[1],delta[2]);
            }
            all.add(new Region(key,origin,size,palette,dense(size,i->packed(states,bits,i),true),decor,glue,Mirror.NONE,Rotation.NONE));
        }
        String name=input.getCompoundTag("Metadata").getString("Name");
        return new ExternalBlueprint(name.trim().isEmpty()?fallback:name,ImmutableList.copyOf(all));
    }

    // 1.12 can read the long-array NBT type, but has no public accessor for its contents.
    private static long[] longs(NBTBase tag) {
        if(!(tag instanceof NBTTagLongArray)) throw invalid();
        try {
            NBTTagCompound wrapper=new NBTTagCompound();
            wrapper.setTag("L",tag);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            CompressedStreamTools.write(wrapper,new DataOutputStream(bytes));
            DataInputStream data=new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
            data.readByte(); data.readUTF(); // root compound
            data.readByte(); data.readUTF(); // sole long-array field
            int count=data.readInt();
            if(count<0||count>MAX_NBT/Long.BYTES) throw large();
            long[] result=new long[count];
            for(int i=0;i<count;i++) result[i]=data.readLong();
            return result;
        } catch(IOException broken) { throw invalid(); }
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
        var obj=new JsonParser().parse(json).getAsJsonObject();
        if(!obj.has("statePosArrayList")) throw new UserMessageException("external.bg_invalid");
        String snbt=obj.get("statePosArrayList").getAsString();
        checkDepth(snbt);
        NBTTagCompound data;
        try { data=JsonToNBT.getTagFromJson(snbt); }
        catch(NBTException e) { throw invalid(); }
        String name=obj.has("name")?obj.get("name").getAsString():fallback;
        if(name.trim().isEmpty()) name=fallback;
        int[] start=xyz(data.getCompoundTag("startpos"),"XYZ"),end=xyz(data.getCompoundTag("endpos"),"XYZ"),size=new int[3];
        for(int i=0;i<3;i++) {
            long span=Math.abs((long)end[i]-start[i])+1;
            if(span>32_000_000) throw large();
            size[i]=(int)span;
        }
        var palette=palette(data.getTagList("blockstatemap",NBT.TAG_COMPOUND));
        var states=data.getIntArray("statelist");
        if(volume(size)!=states.length) throw invalid();
        var region=new Region(name,new int[3],size,palette,dense(size,i->states[i],false),
            new NBTTagList(),new NBTTagList(),Mirror.NONE,Rotation.NONE);
        return new ExternalBlueprint(name,Arrays.asList(region));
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

    private static NBTTagList palette(NBTTagList input) {
        if(input.isEmpty()||input.tagCount()>65536) throw invalid();
        var result=new NBTTagList();
        for(var value:input) {
            if(!(value instanceof NBTTagCompound)) throw invalid();
            NBTTagCompound state=(NBTTagCompound)value;
            String name=state.getString("Name");
            if(name.trim().isEmpty()||name.length()>256) throw invalid();
            var clean=new NBTTagCompound();
            clean.setString("Name",name);
            var props=state.getCompoundTag("Properties");
            if(props.getKeySet().size()>128) throw invalid();
            for(String key:props.getKeySet())
                if(!props.hasKey(key,NBT.TAG_STRING)||key.length()>128||props.getString(key).length()>256) throw invalid();
            if(!props.isEmpty()) clean.setTag("Properties",props);
            result.appendTag(clean);
        }
        return result;
    }

    private static int[] vector(NBTTagCompound data,String key) {
        int[] a=data.getIntArray(key);
        if(a.length==3) return a;
        var list=data.getTagList(key,NBT.TAG_INT);
        if(list.tagCount()!=3) throw invalid();
        return new int[]{list.getIntAt(0),list.getIntAt(1),list.getIntAt(2)};
    }

    private static int[] xyz(NBTTagCompound data,String keys) {
        int[] a=new int[3];
        for(int i=0;i<3;i++) {
            var key=keys.substring(i,i+1);
            if(!data.hasKey(key,NBT.TAG_INT)) throw invalid();
            a[i]=data.getInteger(key);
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
