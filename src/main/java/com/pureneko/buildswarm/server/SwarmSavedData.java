package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/** One authoritative ledger per dimension. Reserved cells are indexed before construction starts. */
public final class SwarmSavedData extends SavedData {
    private static final Map<ServerLevel,SwarmSavedData> LOADED=Collections.synchronizedMap(new WeakHashMap<>());
    public final Map<UUID,StructureRecord> structures = new LinkedHashMap<>();
    private final ReservationIndex positions = new ReservationIndex();
    final Set<StructureRecord> undoing=new LinkedHashSet<>();
    public final List<BuildJob> jobs = new ArrayList<>();
    public final Map<UUID,List<UUID>> undo = new HashMap<>();
    public final Map<UUID,List<ItemStack>> pending = new HashMap<>();
    public final Map<UUID,Integer> pendingDrones = new HashMap<>();
    public long revision;
    public static SwarmSavedData get(ServerLevel level) {
        var data=level.getDataStorage().computeIfAbsent(new Factory<>(SwarmSavedData::new,SwarmSavedData::load),"buildswarm"); LOADED.put(level,data); return data;
    }
    public static SwarmSavedData peek(ServerLevel level) { return LOADED.get(level); }
    public void changed() { revision++; setDirty(); }
    public void add(StructureRecord record) {
        if(structures.containsKey(record.id)) throw new IllegalArgumentException("Duplicate structure id");
        positions.add(record);
        if(record.undo!=null) undoing.add(record);
        structures.put(record.id,record);
        changed();
    }
    public void remove(StructureRecord record) {
        var current=structures.remove(record.id);
        if(current==null) return;
        positions.remove(current);
        undoing.remove(current);
        changed();
    }
    public StructureRecord at(BlockPos pos) { var id = positions.at(pos); return id == null ? null : structures.get(id); }
    @Override public CompoundTag save(CompoundTag t,HolderLookup.Provider lookup) {
        var records = new ListTag(); for(var r : structures.values()) records.add(r.save(lookup)); t.put("Structures",records);
        var tasks = new ListTag(); for(var j : jobs) tasks.add(j.save()); t.put("Jobs",tasks);
        var history = new ListTag(); undo.forEach((player,ids) -> { var row = new CompoundTag(); row.putUUID("Player",player); var list = new ListTag(); for(var id : ids) list.add(NbtUtils.createUUID(id)); row.put("Ids",list); history.add(row); }); t.put("Undo",history);
        var debts = new ListTag(); var players = new HashSet<>(pending.keySet()); players.addAll(pendingDrones.keySet());
        for(var player : players) { var row = new CompoundTag(); row.putUUID("Player",player); row.putInt("Drones",pendingDrones.getOrDefault(player,0)); var stacks = new ListTag(); for(var s : pending.getOrDefault(player,List.of())) if(!s.isEmpty()) stacks.add(s.save(lookup)); row.put("Items",stacks); debts.add(row); } t.put("Pending",debts); return t;
    }
    static SwarmSavedData load(CompoundTag t,HolderLookup.Provider lookup) {
        var data = new SwarmSavedData();
        for(var entry : t.getList("Structures",Tag.TAG_COMPOUND)) try { data.add(StructureRecord.load((CompoundTag)entry,lookup)); } catch(Exception e) { BuildSwarm.LOG.error("Cannot restore structure",e); }
        for(var entry : t.getList("Jobs",Tag.TAG_COMPOUND)) data.jobs.add(BuildJob.load((CompoundTag)entry));
        for(var entry : t.getList("Undo",Tag.TAG_COMPOUND)) { var row = (CompoundTag)entry; List<UUID> ids = new ArrayList<>(); for(var id : row.getList("Ids",Tag.TAG_INT_ARRAY)) ids.add(NbtUtils.loadUUID(id)); data.undo.put(row.getUUID("Player"),ids); }
        for(var entry : t.getList("Pending",Tag.TAG_COMPOUND)) { var row = (CompoundTag)entry; var player = row.getUUID("Player"); List<ItemStack> stacks = new ArrayList<>(); for(var item : row.getList("Items",Tag.TAG_COMPOUND)) { var s = ItemStack.parseOptional(lookup,(CompoundTag)item); if(!s.isEmpty()) stacks.add(s); } data.pending.put(player,stacks); data.pendingDrones.put(player,row.getInt("Drones")); }
        return data;
    }
}
