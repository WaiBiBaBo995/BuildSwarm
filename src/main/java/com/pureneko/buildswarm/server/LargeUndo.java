package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import lombok.var;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;

/**
 * Time-sliced undo of one oversized plain-block record. Mixed bills, machines and block entities
 * retain the synchronous transaction. An incomplete record keeps the entire footprint reserved.
 */
final class LargeUndo {
    static final int THRESHOLD=32768;
    private static final long SLICE_NANOS=8_000_000L;
    private int checked,removed,retry,age;
    private boolean paused;

    static boolean eligible(StructureRecord record) {
        return record.simpleBlocks && record.placed==record.cells.size() && record.placed>THRESHOLD;
    }

    LargeUndo(int removed) {
        this.removed=removed;
    }

    int removed() { return removed; }

    static void begin(SwarmSavedData data,StructureRecord record,EntityPlayerMP player) {
        if(!record.owner.equals(player.getUniqueID())||!record.refundable||!record.complete)
            throw new UserMessageException("error.undo_invalid");
        if(Legacy.distance(record.bounds,player.getPositionVector())>64*64)
            throw new UserMessageException("error.undo_range");
        for(var pos:record.chunkSamples) if(!player.getServerWorld().isBlockLoaded(pos))
            throw new UserMessageException("error.undo_invalid");
        record.complete=false;
        record.undo=new LargeUndo(0);
        data.undoing.add(record);
        data.changed();
        ServerActions.notice(player,"notice.undo_checking");
    }

    static void tick(WorldServer level,SwarmSavedData data) {
        if(data.undoing.isEmpty()) return;
        for(var record:com.google.common.collect.ImmutableList.copyOf(data.undoing)) {
            var player=level.getMinecraftServer().getPlayerList().getPlayerByUUID(record.owner);
            if(player==null || player.getServerWorld()!=level || record.undo==null) continue;
            record.undo.advance(level,data,record,player);
        }
    }

    private void advance(WorldServer level,SwarmSavedData data,StructureRecord record,EntityPlayerMP player) {
        if(retry>0) { retry--; return; }
        if(player.isSpectator() || Legacy.distance(record.bounds,player.getPositionVector())>64*64) {
            stop(data,record,player,"error.undo_range");
            return;
        }
        for(var pos:record.chunkSamples) if(!level.isBlockLoaded(pos)) {
            stop(data,record,player,"error.undo_invalid");
            return;
        }
        long start=System.nanoTime();
        boolean preflight=checked<record.placed;
        int limit=preflight?32768:8192;
        for(int i=0;i<limit;i++) {
            if(i>0 && (i&255)==0 && System.nanoTime()-start>=SLICE_NANOS) break;
            var cell=record.cells.get(preflight?checked:removed);
            var pos=cell.pos();
            // Recheck the cleared prefix after a restart. Never pay out a second copy
            // if the saved world and the saved cursor disagree.
            if(preflight && checked<removed) {
                if(!level.isAirBlock(pos)) { stop(data,record,player,"error.undo_invalid"); return; }
            } else {
                // Complete the whole permission pass before deleting the first block.
                // Check again on the actual deletion tick in case a claim changed.
                if(!WorldSafety.breakAllowed(player,level,pos)) {
                    stop(data,record,player,"error.undo_denied");
                    return;
                }
                if(level.getBlockState(pos)!=cell.state() || WorldSafety.hasContents(level,pos)) {
                    stop(data,record,player,"error.undo_invalid");
                    return;
                }
            }
            if(preflight) {
                if(++checked==record.placed) break;
            } else {
                if(!WorldSafety.clearPlain(level,pos)) { stop(data,record,player,"error.undo_invalid"); return; }
                if(i==0) data.changed();
                if(++removed==record.placed) {
                    // A new job may have finished in the meantime. Keep its undo history.
                    data.undo.remove(record.owner,Arrays.asList(record.id));
                    data.remove(record);
                    InventoryTransaction.refund(player,record.paid);
                    ServerActions.notice(player,"notice.build_undone");
                    return;
                }
            }
        }
        if(!preflight && (paused || age++%20==0))
            ServerActions.notice(player,"notice.undo_progress",removed,record.placed);
        paused=false;
    }

    private void stop(SwarmSavedData data,StructureRecord record,EntityPlayerMP player,String reason) {
        if(removed==0) {
            // Rejection during validation leaves the entire original record available.
            record.complete=true;
            record.undo=null;
            data.undoing.remove(record);
            data.changed();
            ServerActions.notice(player,reason);
        } else {
            if(!paused) ServerActions.notice(player,"notice.undo_paused",removed,record.placed);
            paused=true;
            retry=19;
        }
    }
}
