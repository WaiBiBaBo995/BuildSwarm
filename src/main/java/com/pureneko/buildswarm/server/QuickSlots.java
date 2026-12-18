package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.QuickLayout;
import com.pureneko.buildswarm.data.StructureCatalog;
import com.pureneko.buildswarm.network.Network;
import java.util.*;
import lombok.var;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.storage.WorldSavedData;

/** Personal bookmarks live with the world. Never accept block data or costs from a slot edit. */
public final class QuickSlots extends WorldSavedData {
    public QuickSlots(String key) { super(key); }
    private QuickLayout layout=new QuickLayout();

    @Override public void readFromNBT(NBTTagCompound tag) {
        layout=QuickLayout.load(tag);
    }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        return layout.save(tag);
    }

    static QuickSlots get(EntityPlayerMP player) {
        return Legacy.stored(player.getServerWorld().getMapStorage(),"buildswarm_quick_slots_"+player.getUniqueID(),QuickSlots.class,QuickSlots::new);
    }
    static void handle(EntityPlayerMP player,NBTTagCompound input) {
        var data=get(player);
        if(data.edit(player,input)) data.markDirty();
        var result=data.layout.save(Network.message("quick_slots"));
        result.setInteger("request",input.getInteger("request"));
        Network.send(player,result);
    }

    private boolean edit(EntityPlayerMP player,NBTTagCompound input) {
        int page=input.getInteger("page");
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
        int slot=input.getInteger("slot");
        if(!input.hasKey("slot")||slot<0||slot>=QuickLayout.SIZE) return false;
        switch(action) {
            case "clear": layout.set(slot,null); break;
            case "swap": {
                int other=input.getInteger("other");
                if(!input.hasKey("other")||other<0||other>=QuickLayout.SIZE) return false;
                layout.swap(slot,other);
                break;
            }
            case "set": {
                String raw=input.getString("id");
                var id=raw.length()>512?null:Legacy.id(raw);
                if(id==null||!available(player,id)) return false;
                layout.set(slot,id);
                break;
            }
            default: { return false;
            }
        }
        return true;
    }

    private static boolean available(EntityPlayerMP player,ResourceLocation id) {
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
