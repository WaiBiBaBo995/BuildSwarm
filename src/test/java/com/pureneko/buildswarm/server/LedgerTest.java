package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LedgerTest {
    @Test void activeJobPreservesPhysicalAndVirtualDrones() {
        BuildJob job=new BuildJob();
        job.owner=UUID.randomUUID();
        job.gun=UUID.randomUUID();
        job.drones=7;
        job.virtualDrones=13;
        job.budget=19;
        job.launchTicks=6;
        job.updatePart=2;
        job.updateCell=192;
        job.sectional=true;
        job.parts.add(UUID.randomUUID());
        job.parts.add(UUID.randomUUID());
        BuildJob restored=BuildJob.load(job.save());
        assertEquals(7,restored.drones);
        assertEquals(20,restored.activeDrones());
        assertEquals(job.parts,restored.parts);
        assertEquals(job.save(),restored.save());
    }

    @Test void undoAndPendingDronesRoundTripIndependently() {
        SwarmSavedData data=new SwarmSavedData("test");
        UUID owner=UUID.randomUUID();
        data.undo.put(owner,Arrays.asList(UUID.randomUUID(),UUID.randomUUID()));
        data.pendingDrones.put(owner,6);
        SwarmSavedData loaded=new SwarmSavedData("test");
        loaded.readFromNBT(data.writeToNBT(new NBTTagCompound()));
        assertEquals(data.undo,loaded.undo);
        assertEquals(data.pendingDrones,loaded.pendingDrones);
        assertTrue(loaded.pending.get(owner).isEmpty());
    }

    private static StructureRecord footprint(BlockPos... positions) {
        List<Cell> cells=new ArrayList<>();
        for(BlockPos pos:positions) cells.add(new Cell(pos,null,null));
        return new StructureRecord(UUID.randomUUID(),new ResourceLocation("buildswarm:test"),cells);
    }

    @Test void failedOverlapDoesNotLeaveOrphanReservations() {
        SwarmSavedData data=new SwarmSavedData("test");
        BlockPos a=new BlockPos(-1,64,-17),b=new BlockPos(32,127,127);
        StructureRecord first=footprint(a);
        data.add(first);
        assertThrows(IllegalArgumentException.class,()->data.add(footprint(b,a)));
        assertSame(first,data.at(a));
        assertNull(data.at(b));
        data.remove(first);
        assertNull(data.at(a));
    }

    @Test void denseSectionIndexReturnsToSparseRepresentationWithoutLosingOwners() {
        SwarmSavedData data=new SwarmSavedData("test");
        List<StructureRecord> records=new ArrayList<>();
        for(int i=0;i<12;i++) {
            StructureRecord record=footprint(new BlockPos(i,74,9));
            data.add(record);
            records.add(record);
        }
        for(int i=0;i<9;i++) data.remove(records.get(i));
        for(int i=0;i<12;i++) assertSame(i<9?null:records.get(i),data.at(new BlockPos(i,74,9)));
    }

    @Test void personalNamesAreUniqueAndRenameDoesNotRewriteTemplate() {
        BlueprintLibrary library=new BlueprintLibrary("test");
        NBTTagCompound template=new NBTTagCompound();
        template.setString("test","hello");
        BlueprintLibrary.Entry a=library.add("Home",template,1,new NBTTagCompound());
        BlueprintLibrary.Entry b=library.add("home",template,1,new NBTTagCompound());
        assertEquals("home (2)",b.name());
        library.rename(a.id(),"Garden");
        BlueprintLibrary loaded=new BlueprintLibrary("test");
        loaded.readFromNBT(library.writeToNBT(new NBTTagCompound()));
        assertEquals("Garden",loaded.find(a.id()).name());
        assertEquals(template,loaded.find(a.id()).template());
        assertEquals(2,loaded.summaries().tagCount());
    }
}
