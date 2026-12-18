package com.pureneko.buildswarm.network;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.util.UserMessageException;
import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Versioned clipboard envelope. No item stack, owner, inventory, or price is shared. */
public record BlueprintShare(String name, CompoundTag template) {
    public static final int MAX_NAME=48;
    private static final String PREFIX="BuildSwarm:1:";
    private static final int LIMIT=1024*1024, CHUNK=30*1024;
    public static final int MAX_TEXT_LENGTH=PREFIX.length()+4*((LIMIT+2)/3)+128;

    public static String cleanName(String text) {
        String name=text.strip();
        if(name.isBlank()||name.length()>MAX_NAME||name.codePoints().anyMatch(c->Character.isISOControl(c)
            ||c=='§'||Character.getType(c)==Character.FORMAT||Character.getType(c)==Character.SURROGATE))
            throw new UserMessageException("personal.bad_name");
        return name;
    }

    public static final int EXTERNAL_LIMIT=8*1024*1024;

    public byte[] encode() { return encode(LIMIT); }
    private byte[] encode(int limit) {
        var tag=new CompoundTag();
        tag.putInt("version",1);
        tag.putString("name",cleanName(name));
        tag.put("template",template);
        try {
            var buffer=new ByteArrayOutputStream();
            NbtIo.writeCompressed(tag,buffer);
            if(buffer.size()>limit) throw new UserMessageException(limit==LIMIT?"error.blueprint_size":"external.large");
            return buffer.toByteArray();
        } catch(IOException e) { throw new UserMessageException("error.blueprint_save"); }
    }

    public static BlueprintShare decode(byte[] data) { return decode(data,LIMIT); }
    private static BlueprintShare decode(byte[] data,int limit) {
        if(data.length>limit) throw new UserMessageException(limit==LIMIT?"error.blueprint_size":"external.large");
        try {
            var tag=NbtIo.readCompressed(new ByteArrayInputStream(data),NbtAccounter.create((limit==LIMIT?32L:64L)*1024*1024));
            if(tag.getIntOr("version", 0)!=1||!(tag.get("template") instanceof CompoundTag)) throw invalid();
            return new BlueprintShare(cleanName(tag.getStringOr("name", "")),tag.getCompoundOrEmpty("template"));
        } catch(UserMessageException e) { throw e; }
        catch(IOException|RuntimeException e) { throw invalid(); }
    }

    public static String text(byte[] data) {
        if(data.length==0||data.length>LIMIT) throw invalid();
        return PREFIX+Base64.getEncoder().encodeToString(data);
    }

    public static List<CompoundTag> fragments(String clipboard,UUID request) {
        if(clipboard.length()>MAX_TEXT_LENGTH) throw new UserMessageException("error.blueprint_size");
        String text=clipboard.strip();
        if(!text.startsWith(PREFIX)) throw invalid();
        byte[] data;
        try { data=Base64.getDecoder().decode(text.substring(PREFIX.length())); }
        catch(IllegalArgumentException ex) { throw invalid(); }
        if(data.length==0||data.length>LIMIT) throw invalid();
        return split(data,request,"import");
    }

    public List<CompoundTag> externalFragments(UUID request) {
        return split(encode(EXTERNAL_LIMIT),request,"external");
    }

    private static List<CompoundTag> split(byte[] data,UUID request,String action) {
        var result=new ArrayList<CompoundTag>();
        for(int start=0;start<data.length;start+=CHUNK) {
            var part=Network.message("library");
            part.putString("action",action);
            TagIO.putUUID(part,"request",request);
            part.putInt("size",data.length);
            part.putInt("start",start);
            part.putByteArray("data",Arrays.copyOfRange(data,start,Math.min(data.length,start+CHUNK)));
            result.add(part);
        }
        return result;
    }

    private static UserMessageException invalid() { return new UserMessageException("personal.invalid_code"); }

    /** Only one ordered upload per player. No arbitrary nested requests are decoded. */
    public static final class Upload {
        private UUID request;
        private long started;
        private int total;
        private final int limit;
        public Upload() { this(LIMIT); }
        public Upload(int limit) { this.limit=limit; }
        private ByteArrayOutputStream buffer;

        public void expire(long tick) {
            if(buffer!=null&&tick-started>200) buffer=null;
        }

        public Optional<BlueprintShare> accept(CompoundTag part,long tick) {
            int size=part.getIntOr("size", 0),start=part.getIntOr("start", 0);
            var bytes=part.getByteArray("data").orElseGet(() -> new byte[0]);
            expire(tick);
            if(size<1||size>limit||start<0||start>=size||bytes.length!=Math.min(CHUNK,size-start)
                ||!TagIO.hasUUID(part,"request")) throw invalid();
            if(start==0) {
                request=TagIO.getUUID(part,"request");
                total=size;
                started=tick;
                buffer=new ByteArrayOutputStream();
            }
            if(buffer==null||!request.equals(TagIO.getUUID(part,"request"))||total!=size||start!=buffer.size()) throw invalid();
            buffer.writeBytes(bytes);
            if(buffer.size()<total) return Optional.empty();
            var data=buffer.toByteArray();
            buffer=null;
            return Optional.of(decode(data,limit));
        }
    }
}
