package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.server.WorldSafety;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

/** Give protection mods a cancellable event with the actual replaced and resulting states. */
final class PlacementEvents {
    private PlacementEvents() {}

    static boolean item(ServerPlayer player,List<Cell> cells,Direction side,BooleanSupplier create) {
        var level=player.serverLevel();
        if(level.captureBlockSnapshots) return false;
        var snapshots=new ArrayList<BlockSnapshot>(cells.size());
        for(var cell:cells) snapshots.add(BlockSnapshot.create(level.dimension(),level,cell.pos()));
        return WorldSafety.assemble(level,cells,()->create.getAsBoolean() && allowed(player,snapshots,side));
    }

    static boolean template(ServerPlayer player,List<Cell> cells,Direction side,Block formed,BooleanSupplier create) {
        var level=player.serverLevel();
        if(level.captureBlockSnapshots) return false;
        return WorldSafety.assemble(level,cells,()->{
            // Mirror item use: defer block placement callbacks until the multi-place event
            // accepts the change. Never consume snapshots belonging to an enclosing operation.
            int first=level.capturedBlockSnapshots.size();
            List<BlockSnapshot> snapshots;
            boolean created;
            try {
                level.captureBlockSnapshots=true;
                created=create.getAsBoolean();
            } finally {
                level.captureBlockSnapshots=false;
                var added=level.capturedBlockSnapshots.subList(first,level.capturedBlockSnapshots.size());
                snapshots=List.copyOf(added);
                added.clear();
            }
            if(!created || !allowed(player,snapshots,side)) return false;
            for(var snapshot:snapshots) {
                var pos=snapshot.getPos();
                var previous=snapshot.getReplacedBlock();
                var current=level.getBlockState(pos);
                current.onPlace(level,pos,previous,false);
                // IE initializes the master and dummies between its zero-flag write and
                // an explicit markAndNotifyBlock call. Repeating that notification removes
                // the same villager POI twice when the recipe uses cauldrons.
                if(!current.is(formed) || snapshot.getFlag()!=0)
                    level.markAndNotifyBlock(pos,level.getChunkAt(pos),previous,current,snapshot.getFlag(),512);
            }
            return true;
        });
    }

    private static boolean allowed(ServerPlayer player,List<BlockSnapshot> snapshots,Direction side) {
        if(snapshots.isEmpty()) return false;
        return !(snapshots.size()==1 ? ForgeEventFactory.onBlockPlace(player,snapshots.get(0),side)
                                    : ForgeEventFactory.onMultiBlockPlace(player,snapshots,side));
    }
}
