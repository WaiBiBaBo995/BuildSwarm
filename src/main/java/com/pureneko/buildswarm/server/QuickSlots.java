package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.QuickLayout;
import com.pureneko.buildswarm.data.StructureCatalog;
import com.pureneko.buildswarm.network.Network;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Personal bookmarks live with the world. Never accept block data or costs from a slot edit. */
final class QuickSlots extends SavedData {
    private QuickLayout layout=new QuickLayout();

    private static QuickSlots load(CompoundTag tag) {
        var saved=new QuickSlots();
        saved.layout=QuickLayout.load(tag);
        return saved;
    }

    CompoundTag save() { return layout.save(new CompoundTag()); }

    static QuickSlots get(ServerPlayer player) {
        return player.level().getServer().overworld().getDataStorage().computeIfAbsent(
            new SavedDataType<>(com.pureneko.buildswarm.BuildSwarm.id("quick_slots/"+player.getUUID()),
                QuickSlots::new, CompoundTag.CODEC.xmap(QuickSlots::load,QuickSlots::save),
                net.minecraft.util.datafix.DataFixTypes.SAVED_DATA_COMMAND_STORAGE));
    }
    static void handle(ServerPlayer player,CompoundTag input) {
        var data=get(player);
        if(data.edit(player,input)) data.setDirty();
        var result=data.layout.save(Network.message("quick_slots"));
        result.putInt("request",input.getIntOr("request", 0));
        Network.send(player,result);
    }

    private boolean edit(ServerPlayer player,CompoundTag input) {
        int page=input.getIntOr("page", 0);
        if(page<0||page>=QuickLayout.PAGES) return false;
        String action=input.getStringOr("action", "");
        if(action.equals("page")) {
            if(page==layout.page()) return false;
            layout.page(page);
            return true;
        }
        if(action.equals("clear_page")) {
            layout.clearPage(page);
            return true;
        }
        int slot=input.getIntOr("slot", 0);
        if(!input.contains("slot")||slot<0||slot>=QuickLayout.SIZE) return false;
        switch(action) {
            case "clear" -> layout.set(slot,null);
            case "swap" -> {
                int other=input.getIntOr("other", 0);
                if(!input.contains("other")||other<0||other>=QuickLayout.SIZE) return false;
                layout.swap(slot,other);
            }
            case "set" -> {
                String raw=input.getStringOr("id", "");
                var id=raw.length()>512?null:Identifier.tryParse(raw);
                if(id==null||!available(player,id)) return false;
                layout.set(slot,id);
            }
            default -> { return false; }
        }
        return true;
    }

    private static boolean available(ServerPlayer player,Identifier id) {
        if(id.getNamespace().equals("buildswarm_personal")) {
            try {
                var uuid=UUID.fromString(id.getPath());
                return uuid.toString().equals(id.getPath())&&BlueprintLibrary.get(player).find(uuid)!=null;
            } catch(IllegalArgumentException ignored) {
                return false;
            }
        }
        var def=StructureCatalog.ALL.get(id);
        return def!=null&&def.buildable()&&ServerActions.canView(player,id);
    }
}
