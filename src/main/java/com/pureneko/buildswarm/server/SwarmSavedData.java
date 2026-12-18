package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import java.util.*;
import lombok.var;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldSavedData;

/** One authoritative ledger per dimension. Reserved cells are indexed before construction starts. */
public final class SwarmSavedData extends WorldSavedData {
    public SwarmSavedData(String key) { super(key); }
    private static final Map<WorldServer,SwarmSavedData> LOADED=Collections.synchronizedMap(new WeakHashMap<>());
    public final Map<UUID,StructureRecord> structures = new LinkedHashMap<>();
    private final ReservationIndex positions = new ReservationIndex();
    final Set<StructureRecord> undoing=new LinkedHashSet<>();
    public final List<BuildJob> jobs = new ArrayList<>();
    public final Map<UUID,List<UUID>> undo = new HashMap<>();
    public final Map<UUID,List<ItemStack>> pending = new HashMap<>();
    public final Map<UUID,Integer> pendingDrones = new HashMap<>();
    public long revision;
    public static SwarmSavedData get(WorldServer level) {
        SwarmSavedData cached=LOADED.get(level);
        if(cached!=null) return cached;
        SwarmSavedData data=Legacy.stored(level.getPerWorldStorage(),"buildswarm",SwarmSavedData.class,SwarmSavedData::new);
        LOADED.put(level,data);
        return data;
    }
    public static SwarmSavedData peek(WorldServer level) { return LOADED.get(level); }
    public void changed() { revision++; markDirty(); }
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
    @Override public NBTTagCompound writeToNBT(NBTTagCompound t) {
        var records = new NBTTagList(); for(var r : structures.values()) records.appendTag(r.save()); t.setTag("Structures",records);
        var tasks = new NBTTagList(); for(var j : jobs) tasks.appendTag(j.save()); t.setTag("Jobs",tasks);
        var history = new NBTTagList(); undo.forEach((player,ids) -> { var row = new NBTTagCompound(); row.setUniqueId("Player",player); var list = new NBTTagList(); for(var id : ids) list.appendTag(NBTUtil.createUUIDTag(id)); row.setTag("Ids",list); history.appendTag(row); }); t.setTag("Undo",history);
        var debts = new NBTTagList(); var players = new HashSet<>(pending.keySet()); players.addAll(pendingDrones.keySet());
        for(var player : players) { var row = new NBTTagCompound(); row.setUniqueId("Player",player); row.setInteger("Drones",pendingDrones.getOrDefault(player,0)); var stacks = new NBTTagList(); for(var s : pending.getOrDefault(player,Collections.emptyList())) if(!s.isEmpty()) stacks.appendTag(s.writeToNBT(new NBTTagCompound())); row.setTag("Items",stacks); debts.appendTag(row); } t.setTag("Pending",debts); return t;
    }
    @Override public void readFromNBT(NBTTagCompound t) {
        for(var entry : t.getTagList("Structures",10)) try { add(StructureRecord.load((NBTTagCompound)entry)); } catch(Exception e) { BuildSwarm.LOG.error("Cannot restore structure",e); }
        for(var entry : t.getTagList("Jobs",10)) jobs.add(BuildJob.load((NBTTagCompound)entry));
        for(var entry : t.getTagList("Undo",10)) { var row = (NBTTagCompound)entry; List<UUID> ids = new ArrayList<>(); for(var id : row.getTagList("Ids",10)) ids.add(NBTUtil.getUUIDFromTag((NBTTagCompound)id)); undo.put(row.getUniqueId("Player"),ids); }
        for(var entry : t.getTagList("Pending",10)) { var row = (NBTTagCompound)entry; var player = row.getUniqueId("Player"); List<ItemStack> stacks = new ArrayList<>(); for(var item : row.getTagList("Items",10)) { var s = new ItemStack((NBTTagCompound)item); if(!s.isEmpty()) stacks.add(s); } pending.put(player,stacks); pendingDrones.put(player,row.getInteger("Drones")); }
    }
}
