package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.*;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

public final class ServerEvents {
    @SubscribeEvent public static void tick(LevelTickEvent.Post event) { if(event.getLevel() instanceof ServerLevel level) { BuildService.tick(level); ServerActions.tick(level); WorldSafety.endTick(level); } }
    @SubscribeEvent public static void falling(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level)||!(event.getEntity() instanceof net.minecraft.world.entity.item.FallingBlockEntity falling)) return;
        var data=SwarmSavedData.peek(level); if(data==null) return;
        if(data.at(falling.blockPosition())!=null||WorldSafety.recentlyCleared(level,falling.blockPosition())) event.setCanceled(true);
    }
    @SubscribeEvent public static void enderman(net.neoforged.neoforge.event.entity.EntityMobGriefingEvent event) {
        if(!(event.getEntity() instanceof net.minecraft.world.entity.monster.EnderMan)||!(event.getEntity().level() instanceof ServerLevel level)||Config.BREAK_POLICY.get()==Config.BreakPolicy.VANILLA) return;
        var data=SwarmSavedData.peek(level); if(data==null) return;
        if(data.structures.values().stream().anyMatch(r->r.bounds.distanceToSqr(event.getEntity().position())<=16)) event.setCanGrief(false);
    }
    @SubscribeEvent public static void copyPreferences(PlayerEvent.Clone event) {
        if(event.getOriginal().getPersistentData().getBooleanOr(ServerActions.AE_MATERIALS, false)) {
            event.getEntity().getPersistentData().putBoolean(ServerActions.AE_MATERIALS,true);
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { ServerActions.SESSIONS.remove(e.getEntity().getUUID()); }
    @SubscribeEvent public static void track(PlayerEvent.StartTracking event) {
        if(event.getEntity() instanceof ServerPlayer observer&&event.getTarget() instanceof ServerPlayer subject) {
            ServerActions.startTrackingRay(observer,subject);
        }
    }
    @SubscribeEvent public static void sync(OnDatapackSyncEvent e) {
        if(e.getPlayer()!=null) ServerActions.syncCatalog(e.getPlayer());
        else for(var p:e.getPlayerList().getPlayers()) ServerActions.syncCatalog(p);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void broken(net.neoforged.neoforge.event.level.block.BreakBlockEvent event) {
        if(WorldSafety.internal||event.isCanceled()||!(event.getLevel() instanceof ServerLevel level)) return;
        var data=SwarmSavedData.get(level); var r=data.at(event.getPos()); if(r==null) return;
        if(!r.complete||Config.BREAK_POLICY.get()==Config.BreakPolicy.PROTECTED) { event.setNotifyClient(true); event.setCanceled(true); return; }
        if(Config.BREAK_POLICY.get()==Config.BreakPolicy.WHOLE_REFUND) {
            event.setNotifyClient(true);
            if(Config.OWNER_ONLY.get()&&!r.owner.equals(event.getPlayer().getUUID())&&!event.getPlayer().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) { event.setCanceled(true); return; }
            event.setCanceled(true); ServerActions.dismantle(level,r,event.getPlayer() instanceof ServerPlayer p?p:null);
        } else { data.remove(r); }
    }
    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate event) {
        if(!(event.getLevel() instanceof ServerLevel level)) return;
        var data=SwarmSavedData.get(level); Set<StructureRecord> hit=new LinkedHashSet<>();
        for(var pos:event.getAffectedBlocks()) { var r=data.at(pos); if(r!=null) hit.add(r); }
        if(Config.BREAK_POLICY.get()==Config.BreakPolicy.VANILLA) { for(var r:hit) if(r.complete) data.remove(r); event.getAffectedBlocks().removeIf(pos->{var r=data.at(pos);return r!=null&&!r.complete;}); return; }
        event.getAffectedBlocks().removeIf(pos->data.at(pos)!=null);
        if(Config.BREAK_POLICY.get()==Config.BreakPolicy.WHOLE_REFUND&&!Config.OWNER_ONLY.get()) for(var r:hit) if(r.complete) ServerActions.dismantle(level,r,null);
    }
    @SubscribeEvent public static void piston(PistonEvent.Pre event) {
        if(!(event.getLevel() instanceof ServerLevel level)) return;
        var data=SwarmSavedData.get(level); var helper=event.getStructureHelper();
        if(helper!=null) { helper.resolve(); for(var pos:helper.getToPush()) if(data.at(pos)!=null) { event.setCanceled(true); return; } for(var pos:helper.getToDestroy()) if(data.at(pos)!=null) { event.setCanceled(true); return; } }
    }
    @SubscribeEvent public static void fluid(BlockEvent.FluidPlaceBlockEvent event) {
        if(event.getLevel() instanceof ServerLevel level&&SwarmSavedData.get(level).at(event.getPos())!=null) event.setCanceled(true);
    }
}
