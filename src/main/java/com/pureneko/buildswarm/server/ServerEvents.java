package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.*;

public final class ServerEvents {
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) { if(event.phase==TickEvent.Phase.END && event.level instanceof ServerLevel level) { BuildService.tick(level); ServerActions.tick(level); WorldSafety.endTick(level); } }
    // 1.20.1 LiquidBlock.pickupBlock lacks the player parameter. Handle the player
    // prediction here, while the mixin also covers dispensers and direct calls.
    @SubscribeEvent public static void bucket(net.minecraftforge.event.entity.player.FillBucketEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !event.getEmptyBucket().is(net.minecraft.world.item.Items.BUCKET)
                || !(event.getTarget() instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                || !(event.getLevel().getBlockState(hit.getBlockPos()).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) return;
        var data = SwarmSavedData.peek(player.serverLevel());
        var record = data == null ? null : data.at(hit.getBlockPos());
        if (record != null && (!record.complete || Config.BREAK_POLICY.get() != Config.BreakPolicy.VANILLA)) {
            event.setCanceled(true);
            if (player.connection != null) player.inventoryMenu.sendAllDataToRemote();
        }
    }
    @SubscribeEvent public static void falling(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level)||!(event.getEntity() instanceof net.minecraft.world.entity.item.FallingBlockEntity falling)) return;
        var data=SwarmSavedData.peek(level); if(data==null) return;
        if(data.at(falling.blockPosition())!=null||WorldSafety.recentlyCleared(level,falling.blockPosition())) event.setCanceled(true);
    }
    @SubscribeEvent public static void enderman(net.minecraftforge.event.entity.EntityMobGriefingEvent event) {
        if(!(event.getEntity() instanceof net.minecraft.world.entity.monster.EnderMan)||!(event.getEntity().level() instanceof ServerLevel level)||Config.BREAK_POLICY.get()==Config.BreakPolicy.VANILLA) return;
        var data=SwarmSavedData.peek(level); if(data==null) return;
        if(data.structures.values().stream().anyMatch(r->r.bounds.distanceToSqr(event.getEntity().position())<=16)) event.setResult(Event.Result.DENY);
    }
    @SubscribeEvent public static void copyPreferences(PlayerEvent.Clone event) {
        if(event.getOriginal().getPersistentData().getBoolean(ServerActions.AE_MATERIALS)) {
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
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void broken(BlockEvent.BreakEvent event) {
        if(WorldSafety.internal||event.isCanceled()||!(event.getLevel() instanceof ServerLevel level)) return;
        var data=SwarmSavedData.get(level); var r=data.at(event.getPos()); if(r==null) return;
        if(!r.complete||Config.BREAK_POLICY.get()==Config.BreakPolicy.PROTECTED) { event.setCanceled(true); return; }
        if(Config.BREAK_POLICY.get()==Config.BreakPolicy.WHOLE_REFUND) {
            if(Config.OWNER_ONLY.get()&&!r.owner.equals(event.getPlayer().getUUID())&&!event.getPlayer().hasPermissions(2)) { event.setCanceled(true); return; }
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
