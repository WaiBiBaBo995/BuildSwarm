package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.network.BlueprintShare;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import lombok.var;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.storage.WorldSavedData;

/** Each player's library lives in the overworld, independently of tools, dimensions and death. */
public final class BlueprintLibrary extends WorldSavedData {
    public BlueprintLibrary(String key) { super(key); }
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    static class Entry {
        UUID id;
        String name;
        int blocks;
        byte[] data;
        NBTTagCompound icon;

        NBTTagCompound summary() {
            var tag=new NBTTagCompound();
            tag.setUniqueId("id",id);
            tag.setString("name",name);
            tag.setInteger("blocks",blocks);
            tag.setTag("icon",icon);
            return tag;
        }
        NBTTagCompound template() { return BlueprintShare.decode(data).template(); }
    }

    private final Map<UUID,Entry> entries=new LinkedHashMap<>();

    static BlueprintLibrary get(EntityPlayerMP p) {
        return Legacy.stored(p.getServerWorld().getMapStorage(),"buildswarm_blueprints_"+p.getUniqueID(),BlueprintLibrary.class,BlueprintLibrary::new);
    }

    @Override public void readFromNBT(NBTTagCompound root) {
        for(var item:root.getTagList("entries",10)) {
            var tag=(NBTTagCompound)item;
            UUID id=tag.getUniqueId("id");
            entries.put(id,new Entry(id,tag.getString("name"),tag.getInteger("blocks"),tag.getByteArray("code"),tag.getCompoundTag("icon")));
        }
    }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound root) {
        var list=new NBTTagList();
        for(var entry:entries.values()) {
            var tag=entry.summary();
            tag.setByteArray("code",entry.data());
            list.appendTag(tag);
        }
        root.setTag("entries",list);
        return root;
    }

    NBTTagList summaries() {
        var list=new NBTTagList();
        entries.values().forEach(e->list.appendTag(e.summary()));
        return list;
    }

    Entry find(UUID id) {
        var result=entries.get(id);
        if(result==null) throw new UserMessageException("personal.missing");
        return result;
    }

    String availableName(String desired,UUID except) {
        var names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(var entry:entries.values()) if(!entry.id().equals(except)) names.add(entry.name());
        String base=BlueprintShare.cleanName(desired),result=base;
        for(int i=2;names.contains(result);i++) {
            String suffix=" ("+i+")";
            int end=Math.min(base.length(),BlueprintShare.MAX_NAME-suffix.length());
            if(Character.isHighSurrogate(base.charAt(end-1))) end--;
            result=base.substring(0,end).trim()+suffix;
        }
        return result;
    }

    // Keep the index small even when all entries are large. Full geometry is fetched on selection.
    static NBTTagCompound thumbnail(List<Definition> parts) {
        var size=Placement.size(parts,0);
        var anchor=Placement.anchor(parts);
        int span=Math.max(size.getX(),Math.max(size.getY(),size.getZ()));
        for(int edge=7;edge>=1;edge--) {
            int step=Math.max(1,(span + edge - 1) / edge);
            var icon=Voxels.write(Placement.iconCells(parts,anchor,step));
            if(step==1) {
                var assemblies=parts.stream().flatMap(part->part.assemblies().stream()).collect(java.util.stream.Collectors.toList());
                Assembly.write(icon,Assembly.transform(assemblies,BlockPos.ORIGIN.subtract(anchor),Rotation.NONE));
            }
            if(Legacy.size(icon)<=20*1024) return icon;
        }
        return new NBTTagCompound();
    }

    Entry add(String desired,NBTTagCompound template,int blocks,NBTTagCompound icon) {
        if(entries.size()>=256) throw new UserMessageException("personal.full");
        return store(UUID.randomUUID(),desired,template,blocks,icon);
    }

    Entry rename(UUID id,String desired) {
        var prev=find(id);
        return store(id,desired,prev.template(),prev.blocks(),prev.icon());
    }

    private Entry store(UUID id,String desired,NBTTagCompound template,int blocks,NBTTagCompound icon) {
        String name=availableName(desired,id);
        var bytes=new BlueprintShare(name,template).encode();
        // A large external source can project directly but must remain decodable as a personal entry.
        if(template.hasKey("External")) BlueprintShare.decode(bytes);
        long total=bytes.length;
        for(var entry:entries.values()) if(!entry.id().equals(id)) total+=entry.data().length;
        if(total>16*1024*1024) throw new UserMessageException("personal.full");
        var entry=new Entry(id,name,blocks,bytes,icon);
        entries.put(id,entry);
        markDirty();
        return entry;
    }

    void remove(UUID id) {
        find(id);
        entries.remove(id);
        markDirty();
    }
}
