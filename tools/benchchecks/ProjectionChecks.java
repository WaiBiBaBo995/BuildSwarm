package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;

/** Runs after all timed samples in the isolated, modded client. Never included in the mod jar. */
public final class ProjectionChecks {
    public static void run() {
        var world=Objects.requireNonNull(Minecraft.getInstance().level);
        var cells=new ArrayList<Cell>();
        var hole=new BlockPos(-4,2,-2);
        var inside=new BlockPos(-1,-1,-1);
        for(int x=-11;x<=11;x++) for(int y=-10;y<=10;y++) for(int z=-12;z<=12;z++) {
            var pos=new BlockPos(x,y,z);
            if(!pos.equals(hole)) cells.add(new Cell(pos,Blocks.STONE_BRICKS.defaultBlockState(),null));
        }
        var source=List.of(new Definition(BuildSwarm.id("probe"),"blueprint",List.copyOf(cells),List.of(),true,false));
        for(int angle=0;angle<4;angle++) {
            var projection=Projection.of(source,angle);
            var rotation=Placement.rotation(angle);
            for(int phase=0;phase<16;phase++) {
                var shift=new BlockPos(phase-12,phase-50,-26+((phase*7)&15));
                var origin=shift.offset(projection.offset);
                var air=shift.offset(hole.rotate(rotation));
                var blocked=shift.offset(inside.rotate(rotation));
                var edge=shift.offset(new BlockPos(11,10,-12).rotate(rotation));
                if(!projection.fits(world,origin)||!world.hasChunkAt(edge)||!world.hasChunkAt(air)||!world.hasChunkAt(blocked))
                    throw new AssertionError("Test space is obstructed or unloaded at "+origin);
                for(var pos:List.of(air,blocked,edge)) {
                    var old=world.getBlockState(pos);
                    if(!old.isAir()) throw new AssertionError("Expected clear air at "+pos+" got "+old);
                    try {
                        world.setBlock(pos,Blocks.STONE.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                        if(!world.getBlockState(pos).is(Blocks.STONE) || projection.fits(world,origin)!=pos.equals(air))
                            throw new AssertionError("Wrong collision at "+pos+" angle="+angle+" shift="+shift);
                    } finally {
                        world.setBlock(pos,old,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                    }
                    if(!projection.fits(world,origin)) throw new AssertionError("Stale collision at "+pos);
                }
            }
        }
        Projection.clear();
        System.out.println("[SWARM_BENCH] CLIENT COLLISIONS PASS rotations=4 shifts=16 probes=192");
    }
}
