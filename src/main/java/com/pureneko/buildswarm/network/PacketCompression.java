package com.pureneko.buildswarm.network;

import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Large server catalogs are gzip compressed and split below the custom-payload limit. */
public final class PacketCompression {
    private static final int CHUNK=256*1024,MAX_COMPRESSED=8*1024*1024;
    public static List<CompoundTag> encode(CompoundTag tag) {
        if(tag.sizeInBytes()<256*1024) return List.of(tag);
        try {
            var out=new ByteArrayOutputStream(); NbtIo.writeCompressed(tag,out); var bytes=out.toByteArray();
            if(bytes.length>MAX_COMPRESSED) throw new IllegalArgumentException("BuildSwarm message exceeds compressed limit");
            int count=(bytes.length+CHUNK-1)/CHUNK; var id=UUID.randomUUID(); List<CompoundTag> parts=new ArrayList<>(count);
            for(int i=0;i<count;i++) { var p=Network.message("fragment"); p.putUUID("id",id); p.putInt("index",i); p.putInt("count",count); p.putByteArray("bytes",Arrays.copyOfRange(bytes,i*CHUNK,Math.min(bytes.length,(i+1)*CHUNK))); parts.add(p); } return parts;
        } catch(IOException e) { throw new UncheckedIOException(e); }
    }
    public static final class Reassembler {
        private record Pending(byte[][] parts,long started) {}
        private final Map<UUID,Pending> pending=new HashMap<>();
        public Optional<CompoundTag> accept(CompoundTag tag) {
            if(!tag.getString("op").equals("fragment")) return Optional.of(tag);
            long now=System.nanoTime(); pending.values().removeIf(p->now-p.started()>30_000_000_000L);
            int count=tag.getInt("count"),index=tag.getInt("index"); var bytes=tag.getByteArray("bytes");
            if(count<1||count>MAX_COMPRESSED/CHUNK||index<0||index>=count||bytes.length>CHUNK||!tag.hasUUID("id")) throw new IllegalArgumentException("Invalid fragment");
            var id=tag.getUUID("id"); var part=pending.get(id);
            if(part==null) { if(pending.size()>=4) throw new IllegalArgumentException("Too many fragmented messages"); part=new Pending(new byte[count][],now); pending.put(id,part); }
            if(part.parts().length!=count) throw new IllegalArgumentException("Fragment count changed");
            part.parts()[index]=bytes;
            for(var b:part.parts()) if(b==null) return Optional.empty();
            pending.remove(id);
            try { var out=new ByteArrayOutputStream(); for(var b:part.parts()) out.write(b); return Optional.of(com.pureneko.buildswarm.util.LimitedNbt.read(new ByteArrayInputStream(out.toByteArray()),64L*1024*1024)); }
            catch(IOException e) { throw new UncheckedIOException(e); }
        }
    }
}
