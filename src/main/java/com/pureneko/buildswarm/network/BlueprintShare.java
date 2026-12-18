package com.pureneko.buildswarm.network;

import lombok.var;
import com.pureneko.buildswarm.util.UserMessageException;
import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Versioned clipboard envelope. No item stack, owner, inventory, or price is shared. */
@lombok.Value @lombok.experimental.Accessors(fluent=true)
public class BlueprintShare {
    String name;
    NBTTagCompound template;
    public static final int MAX_NAME=48;
    private static final String PREFIX="BuildSwarm:1:";
    private static final int LIMIT=1024*1024, CHUNK=30*1024;
    public static final int MAX_TEXT_LENGTH=PREFIX.length()+4*((LIMIT+2)/3)+128;

    public static String cleanName(String text) {
        String name=text.replaceAll("(?U)^\\s+|\\s+$","");
        if(name.isEmpty()||name.length()>MAX_NAME||name.codePoints().anyMatch(c->Character.isISOControl(c)
            ||c=='§'||Character.getType(c)==Character.FORMAT||Character.getType(c)==Character.SURROGATE))
            throw new UserMessageException("personal.bad_name");
        return name;
    }

    public static final int EXTERNAL_LIMIT=8*1024*1024;

    public byte[] encode() { return encode(LIMIT); }
    private byte[] encode(int limit) {
        var tag=new NBTTagCompound();
        tag.setInteger("version",1);
        tag.setString("name",cleanName(name));
        tag.setTag("template",template);
        try {
            var buffer=new ByteArrayOutputStream();
            CompressedStreamTools.writeCompressed(tag,buffer);
            if(buffer.size()>limit) throw new UserMessageException(limit==LIMIT?"error.blueprint_size":"external.large");
            return buffer.toByteArray();
        } catch(IOException e) { throw new UserMessageException("error.blueprint_save"); }
    }

    public static BlueprintShare decode(byte[] data) { return decode(data,LIMIT); }
    private static BlueprintShare decode(byte[] data,int limit) {
        if(data.length>limit) throw new UserMessageException(limit==LIMIT?"error.blueprint_size":"external.large");
        try {
            var tag=com.pureneko.buildswarm.util.LimitedNbt.read(new ByteArrayInputStream(data),(limit==LIMIT?32L:64L)*1024*1024);
            if(tag.getInteger("version")!=1||!tag.hasKey("template",net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND)) throw invalid();
            return new BlueprintShare(cleanName(tag.getString("name")),tag.getCompoundTag("template"));
        } catch(UserMessageException e) { throw e; }
        catch(IOException|RuntimeException e) { throw invalid(); }
    }

    public static String text(byte[] data) {
        if(data.length==0||data.length>LIMIT) throw invalid();
        return PREFIX+Base64.getEncoder().encodeToString(data);
    }

    public static List<NBTTagCompound> fragments(String clipboard,UUID request) {
        if(clipboard.length()>MAX_TEXT_LENGTH) throw new UserMessageException("error.blueprint_size");
        String text=clipboard.trim();
        if(!text.startsWith(PREFIX)) throw invalid();
        byte[] data;
        try { data=Base64.getDecoder().decode(text.substring(PREFIX.length())); }
        catch(IllegalArgumentException ex) { throw invalid(); }
        if(data.length==0||data.length>LIMIT) throw invalid();
        return split(data,request,"import");
    }

    public List<NBTTagCompound> externalFragments(UUID request) {
        return split(encode(EXTERNAL_LIMIT),request,"external");
    }

    private static List<NBTTagCompound> split(byte[] data,UUID request,String action) {
        var result=new ArrayList<NBTTagCompound>();
        for(int start=0;start<data.length;start+=CHUNK) {
            var part=Network.message("library");
            part.setString("action",action);
            part.setUniqueId("request",request);
            part.setInteger("size",data.length);
            part.setInteger("start",start);
            part.setByteArray("data",Arrays.copyOfRange(data,start,Math.min(data.length,start+CHUNK)));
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

        public Optional<BlueprintShare> accept(NBTTagCompound part,long tick) {
            int size=part.getInteger("size"),start=part.getInteger("start");
            var bytes=part.getByteArray("data");
            expire(tick);
            if(size<1||size>limit||start<0||start>=size||bytes.length!=Math.min(CHUNK,size-start)
                ||!part.hasUniqueId("request")) throw invalid();
            if(start==0) {
                request=part.getUniqueId("request");
                total=size;
                started=tick;
                buffer=new ByteArrayOutputStream();
            }
            if(buffer==null||!request.equals(part.getUniqueId("request"))||total!=size||start!=buffer.size()) throw invalid();
            buffer.write(bytes,0,bytes.length);
            if(buffer.size()<total) return Optional.empty();
            var data=buffer.toByteArray();
            buffer=null;
            return Optional.of(decode(data,limit));
        }
    }
}
