package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.data.StructureCatalog;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.item.FallingBlockEntity;

public final class ServerEvents {
    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            Config.load(server);
            StructureCatalog.reload(server);
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server,manager,success) -> {
            if (!success) return;
            StructureCatalog.reload(server);
            for (var player:server.getPlayerList().getPlayers()) ServerActions.syncCatalog(player);
        });
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            BuildService.tick(level);
            ServerActions.tick(level);
            WorldSafety.endTick(level);
        });
        ServerEntityEvents.ALLOW_LOAD.register((entity,level,reason,loaded) -> {
            if (!(entity instanceof FallingBlockEntity)) return true;
            var data=SwarmSavedData.peek(level);
            var pos=entity.blockPosition();
            return data==null || (data.at(pos)==null && !WorldSafety.recentlyCleared(level,pos));
        });
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server) -> ServerActions.syncCatalog(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server) -> ServerActions.SESSIONS.remove(handler.player.getUUID()));
        EntityTrackingEvents.START_TRACKING.register((entity,observer) -> {
            if(entity instanceof ServerPlayer player) ServerActions.startTrackingRay(observer,player);
        });
        PlayerBlockBreakEvents.BEFORE.register((world,player,pos,state,be) -> {
            if (WorldSafety.internal || !(world instanceof ServerLevel level)) return true;
            var data=SwarmSavedData.get(level);
            var record=data.at(pos);
            if(record==null) return true;
            if(!record.complete||Config.BREAK_POLICY.get()==Config.BreakPolicy.PROTECTED) return false;
            if(Config.BREAK_POLICY.get()==Config.BreakPolicy.WHOLE_REFUND) {
                if(!Config.OWNER_ONLY.get()||record.owner.equals(player.getUUID())||
                    player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                    ServerActions.dismantle(level,record,player instanceof ServerPlayer p?p:null);
                return false;
            }
            return true;
        });
    }
}
