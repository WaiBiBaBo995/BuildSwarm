package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.QuickLayout;
import com.pureneko.buildswarm.data.StructureCatalog;
import com.pureneko.buildswarm.network.Network;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/** Personal bookmarks live with the world. Never accept block data or costs from a slot edit. */
final class QuickSlots extends SavedData {
    private QuickLayout layout=new QuickLayout();

    private static QuickSlots load(CompoundTag tag,HolderLookup.Provider lookup) {
        var saved=new QuickSlots();
        saved.layout=QuickLayout.load(tag);
        return saved;
    }

    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup) {
        return layout.save(tag);
    }

    static QuickSlots get(ServerPlayer player) {
        var store=player.serverLevel().getServer().overworld().getDataStorage();
        return store.computeIfAbsent(new Factory<>(QuickSlots::new,QuickSlots::load),
            "buildswarm_quick_slots_"+player.getUUID());
    }
    static void handle(ServerPlayer player,CompoundTag input) {
        var data=get(player);
        if(data.edit(player,input)) data.setDirty();
        var result=data.layout.save(Network.message("quick_slots"));
        result.putInt("request",input.getInt("request"));
        Network.send(player,result);
    }

    private boolean edit(ServerPlayer player,CompoundTag input) {
        int page=input.getInt("page");
        if(page<0||page>=QuickLayout.PAGES) return false;
        String action=input.getString("action");
        if(action.equals("page")) {
            if(page==layout.page()) return false;
            layout.page(page);
            return true;
        }
        if(action.equals("clear_page")) {
            layout.clearPage(page);
            return true;
        }
        int slot=input.getInt("slot");
        if(!input.contains("slot")||slot<0||slot>=QuickLayout.SIZE) return false;
        switch(action) {
            case "clear" -> layout.set(slot,null);
            case "swap" -> {
                int other=input.getInt("other");
                if(!input.contains("other")||other<0||other>=QuickLayout.SIZE) return false;
                layout.swap(slot,other);
            }
            case "set" -> {
                String raw=input.getString("id");
                var id=raw.length()>512?null:ResourceLocation.tryParse(raw);
                if(id==null||!available(player,id)) return false;
                layout.set(slot,id);
            }
            default -> { return false; }
        }
        return true;
    }

    private static boolean available(ServerPlayer player,ResourceLocation id) {
        if(id.getNamespace().equals("buildswarm_personal")) {
            try {
                var uuid=UUID.fromString(id.getPath());
                return uuid.toString().equals(id.getPath())&&BlueprintLibrary.get(player).find(uuid)!=null;
            } catch(IllegalArgumentException ignored) {
                return false;
            }
        }
        var def=StructureCatalog.ALL.get(id);
        if(def==null) def=MachinePresets.resolve(id);
        return def!=null&&def.buildable()&&ServerActions.canView(player,id);
    }
}
