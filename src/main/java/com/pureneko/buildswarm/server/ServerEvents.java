package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.Config;
import java.util.*;
import net.minecraft.block.BlockPistonBase;
import net.minecraft.block.state.BlockPistonStructureHelper;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.item.EntityFallingBlock;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.world.*;
import net.minecraftforge.fml.common.eventhandler.*;
import net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerChangedDimensionEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

public final class ServerEvents {
    public static void init() { MinecraftForge.EVENT_BUS.register(ServerEvents.class); }

    @SubscribeEvent public static void tick(TickEvent.WorldTickEvent event) {
        if(event.phase==TickEvent.Phase.END && event.world instanceof WorldServer) {
            WorldServer level=(WorldServer)event.world;
            BuildService.tick(level);
            ServerActions.tick(level);
            WorldSafety.endTick(level);
        }
    }

    @SubscribeEvent public static void loaded(WorldEvent.Load event) {
        if(event.getWorld() instanceof WorldServer) event.getWorld().addEventListener(new ReservationListener());
    }

    @SubscribeEvent public static void bucket(FillBucketEvent event) {
        RayTraceResult target=event.getTarget();
        if(!(event.getWorld() instanceof WorldServer)||event.getEmptyBucket().getItem()!=Items.BUCKET
            ||target==null||target.typeOfHit!=RayTraceResult.Type.BLOCK) return;
        WorldServer level=(WorldServer)event.getWorld();
        StructureRecord record=SwarmSavedData.get(level).at(target.getBlockPos());
        if(record!=null&&(!record.complete||Config.BREAK_POLICY.get()!=Config.BreakPolicy.VANILLA)) event.setCanceled(true);
    }

    @SubscribeEvent public static void falling(EntityJoinWorldEvent event) {
        if(!(event.getWorld() instanceof WorldServer)||!(event.getEntity() instanceof EntityFallingBlock)) return;
        WorldServer level=(WorldServer)event.getWorld();
        BlockPos pos=event.getEntity().getPosition();
        if(SwarmSavedData.get(level).at(pos)!=null||WorldSafety.recentlyCleared(level,pos)) event.setCanceled(true);
    }

    @SubscribeEvent public static void enderman(EntityMobGriefingEvent event) {
        if(!(event.getEntity() instanceof EntityEnderman)||!(event.getEntity().world instanceof WorldServer)
            ||Config.BREAK_POLICY.get()==Config.BreakPolicy.VANILLA) return;
        SwarmSavedData data=SwarmSavedData.get((WorldServer)event.getEntity().world);
        if(data.structures.values().stream().anyMatch(r->Legacy.distance(r.bounds,event.getEntity().getPositionVector())<=16))
            event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent public static void copyPreferences(PlayerEvent.Clone event) {
        if(event.getOriginal().getEntityData().getBoolean(ServerActions.AE_MATERIALS))
            event.getEntityPlayer().getEntityData().setBoolean(ServerActions.AE_MATERIALS,true);
    }

    @SubscribeEvent public static void login(PlayerLoggedInEvent event) {
        if(event.player instanceof EntityPlayerMP) ServerActions.syncCatalog((EntityPlayerMP)event.player);
    }

    @SubscribeEvent public static void logout(PlayerLoggedOutEvent event) {
        ServerActions.SESSIONS.remove(event.player.getUniqueID());
    }

    @SubscribeEvent public static void dimension(PlayerChangedDimensionEvent event) {
        if(!(event.player instanceof EntityPlayerMP)) return;
        ServerActions.SESSIONS.remove(event.player.getUniqueID());
        ServerActions.syncCatalog((EntityPlayerMP)event.player);
    }

    @SubscribeEvent public static void track(PlayerEvent.StartTracking event) {
        if(event.getEntityPlayer() instanceof EntityPlayerMP && event.getTarget() instanceof EntityPlayerMP)
            ServerActions.startTrackingRay((EntityPlayerMP)event.getEntityPlayer(),(EntityPlayerMP)event.getTarget());
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void broken(BlockEvent.BreakEvent event) {
        if(WorldSafety.internal||event.isCanceled()||!(event.getWorld() instanceof WorldServer)) return;
        WorldServer level=(WorldServer)event.getWorld();
        SwarmSavedData data=SwarmSavedData.get(level);
        StructureRecord r=data.at(event.getPos());
        if(r==null||WorldSafety.assembling(level)&&WorldSafety.reservedWrite(event.getPos())) return;
        if(!r.complete||Config.BREAK_POLICY.get()==Config.BreakPolicy.PROTECTED) {
            event.setCanceled(true);
        } else if(Config.BREAK_POLICY.get()==Config.BreakPolicy.WHOLE_REFUND) {
            event.setCanceled(true);
            if(event.getPlayer() instanceof EntityPlayerMP)
                ServerActions.dismantle(level,r,(EntityPlayerMP)event.getPlayer());
        } else data.remove(r);
    }

    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate event) {
        if(!(event.getWorld() instanceof WorldServer)) return;
        WorldServer level=(WorldServer)event.getWorld();
        SwarmSavedData data=SwarmSavedData.get(level);
        Set<StructureRecord> hit=new LinkedHashSet<>();
        Iterator<BlockPos> iter=event.getAffectedBlocks().iterator();
        while(iter.hasNext()) {
            StructureRecord record=data.at(iter.next());
            if(record==null) continue;
            if(!record.complete||Config.BREAK_POLICY.get()!=Config.BreakPolicy.VANILLA) iter.remove();
            if(record.complete) hit.add(record);
        }
        for(StructureRecord record:hit) {
            if(Config.BREAK_POLICY.get()==Config.BreakPolicy.VANILLA) data.remove(record);
            else if(Config.BREAK_POLICY.get()==Config.BreakPolicy.WHOLE_REFUND&&!Config.OWNER_ONLY.get())
                ServerActions.dismantle(level,record,null);
        }
    }

    @SubscribeEvent public static void placed(BlockEvent.EntityPlaceEvent event) {
        if(WorldSafety.internal||!(event.getWorld() instanceof WorldServer)) return;
        WorldServer level=(WorldServer)event.getWorld();
        List<BlockSnapshot> affected;
        if(event instanceof BlockEvent.MultiPlaceEvent)
            affected=((BlockEvent.MultiPlaceEvent)event).getReplacedBlockSnapshots();
        else if(event instanceof BlockEvent.EntityMultiPlaceEvent)
            affected=((BlockEvent.EntityMultiPlaceEvent)event).getReplacedBlockSnapshots();
        else affected=Collections.singletonList(event.getBlockSnapshot());
        SwarmSavedData data=SwarmSavedData.get(level);
        for(BlockSnapshot snapshot:affected) {
            BlockPos pos=snapshot.getPos();
            if(WorldSafety.assembling(level)?!WorldSafety.reservedWrite(pos):data.at(pos)!=null) {
                event.setCanceled(true);
                return;
            }
        }
    }

    // 1.12 has no PistonEvent.Pre. Check the native movement list before forwarding
    // a redstone update. Direct writes are checked independently by ReservationListener.
    @SubscribeEvent(priority=EventPriority.HIGH) public static void piston(BlockEvent.NeighborNotifyEvent event) {
        if(WorldSafety.internal||!(event.getWorld() instanceof WorldServer)) return;
        WorldServer level=(WorldServer)event.getWorld();
        SwarmSavedData data=SwarmSavedData.peek(level);
        if(data==null||data.structures.isEmpty()) return;
        for(EnumFacing side:event.getNotifiedSides()) {
            BlockPos pos=event.getPos().offset(side);
            if(!level.isBlockLoaded(pos)) continue;
            IBlockState state=level.getBlockState(pos);
            if(!(state.getBlock() instanceof BlockPistonBase)) continue;
            boolean extending=!state.getValue(BlockPistonBase.EXTENDED);
            if(!extending&&state.getBlock()!=Blocks.STICKY_PISTON) continue;
            EnumFacing facing=state.getValue(BlockPistonBase.FACING);
            BlockPistonStructureHelper move=new BlockPistonStructureHelper(level,pos,facing,extending);
            if(!move.canMove()) continue;
            EnumFacing motion=extending?facing:facing.getOpposite();
            if(data.at(pos.offset(facing))!=null
                ||move.getBlocksToDestroy().stream().anyMatch(p->data.at(p)!=null)
                ||move.getBlocksToMove().stream().anyMatch(p->data.at(p)!=null||data.at(p.offset(motion))!=null)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent public static void fluid(BlockEvent.FluidPlaceBlockEvent event) {
        if(event.getWorld() instanceof WorldServer && SwarmSavedData.get((WorldServer)event.getWorld()).at(event.getPos())!=null)
            event.setCanceled(true);
    }
}
