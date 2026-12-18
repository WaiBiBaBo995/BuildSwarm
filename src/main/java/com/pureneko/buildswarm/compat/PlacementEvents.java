package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.server.WorldSafety;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.*;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

/** BuildService owns rollback if either IE or a protection mod vetoes formation. */
final class PlacementEvents {
    private PlacementEvents() {}
    static boolean place(EntityPlayerMP player,List<Cell> cells,EnumFacing face,BooleanSupplier create) {
        WorldServer world=player.getServerWorld();
        if(world.captureBlockSnapshots || cells.isEmpty()) return false;
        List<BlockSnapshot> snapshots=new ArrayList<>(cells.size());
        for(Cell cell:cells) snapshots.add(BlockSnapshot.getBlockSnapshot(world,cell.pos()));
        return WorldSafety.assemble(world,cells,()->create.getAsBoolean() &&
            !ForgeEventFactory.onPlayerMultiBlockPlace(player,snapshots,face,EnumHand.MAIN_HAND).isCanceled());
    }
}
