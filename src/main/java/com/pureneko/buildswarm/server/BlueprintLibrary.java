package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.network.BlueprintShare;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Each player's library lives in the overworld, independently of tools, dimensions and death. */
final class BlueprintLibrary extends SavedData {
    record Entry(UUID id,String name,int blocks,byte[] data,CompoundTag icon) {
        CompoundTag summary() {
            var tag=new CompoundTag();
            TagIO.putUUID(tag,"id",id);
            tag.putString("name",name);
            tag.putInt("blocks",blocks);
            tag.put("icon",icon);
            return tag;
        }
        CompoundTag template() { return BlueprintShare.decode(data).template(); }
    }

    private final Map<UUID,Entry> entries=new LinkedHashMap<>();

    static BlueprintLibrary get(ServerPlayer p) {
        var level = p.level().getServer().overworld();
        return level.getDataStorage().computeIfAbsent(
            new SavedDataType<>(com.pureneko.buildswarm.BuildSwarm.id("blueprints/" + p.getUUID()),
                BlueprintLibrary::new, CompoundTag.CODEC.xmap(
                    tag -> load(tag, level.registryAccess()), library -> library.save(new CompoundTag(), level.registryAccess())),
                    net.minecraft.util.datafix.DataFixTypes.SAVED_DATA_COMMAND_STORAGE));
    }

    static BlueprintLibrary load(CompoundTag root,HolderLookup.Provider lookup) {
        var library=new BlueprintLibrary();
        for(var item:root.getListOrEmpty("entries")) {
            var tag=(CompoundTag)item;
            UUID id=TagIO.getUUID(tag,"id");
            library.entries.put(id,new Entry(id,tag.getStringOr("name", ""),tag.getIntOr("blocks", 0),tag.getByteArray("code").orElseGet(() -> new byte[0]),tag.getCompoundOrEmpty("icon")));
        }
        return library;
    }

    public CompoundTag save(CompoundTag root,HolderLookup.Provider lookup) {
        var list=new ListTag();
        for(var entry:entries.values()) {
            var tag=entry.summary();
            tag.putByteArray("code",entry.data());
            list.add(tag);
        }
        root.put("entries",list);
        return root;
    }

    ListTag summaries() {
        var list=new ListTag();
        entries.values().forEach(e->list.add(e.summary()));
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
            result=base.substring(0,end).stripTrailing()+suffix;
        }
        return result;
    }

    // Keep the index small even when all entries are large. Full geometry is fetched on selection.
    static CompoundTag thumbnail(List<Definition> parts) {
        var size=Placement.size(parts,0);
        var anchor=Placement.anchor(parts);
        int span=Math.max(size.getX(),Math.max(size.getY(),size.getZ()));
        for(int edge=7;edge>=1;edge--) {
            int step=Math.max(1,Math.ceilDiv(span,edge));
            var icon=Voxels.write(Placement.iconCells(parts,anchor,step));
            if(step==1) {
                var assemblies=parts.stream().flatMap(part->part.assemblies().stream()).toList();
                Assembly.write(icon,Assembly.transform(assemblies,BlockPos.ZERO.subtract(anchor),net.minecraft.world.level.block.Rotation.NONE));
            }
            if(icon.sizeInBytes()<=20*1024) return icon;
        }
        return new CompoundTag();
    }

    Entry add(String desired,CompoundTag template,int blocks,CompoundTag icon) {
        if(entries.size()>=256) throw new UserMessageException("personal.full");
        return store(UUID.randomUUID(),desired,template,blocks,icon);
    }

    Entry rename(UUID id,String desired) {
        var prev=find(id);
        return store(id,desired,prev.template(),prev.blocks(),prev.icon());
    }

    private Entry store(UUID id,String desired,CompoundTag template,int blocks,CompoundTag icon) {
        String name=availableName(desired,id);
        var bytes=new BlueprintShare(name,template).encode();
        // A large external source can project directly but must remain decodable as a personal entry.
        if(template.contains("External")) BlueprintShare.decode(bytes);
        long total=bytes.length;
        for(var entry:entries.values()) if(!entry.id().equals(id)) total+=entry.data().length;
        if(total>16*1024*1024) throw new UserMessageException("personal.full");
        var entry=new Entry(id,name,blocks,bytes,icon);
        entries.put(id,entry);
        setDirty();
        return entry;
    }

    void remove(UUID id) {
        find(id);
        entries.remove(id);
        setDirty();
    }
}
