package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.*;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;

/** Feed a rotated, flattened layout through external import without privileged assembly references. */
final class ExternalMachineSmoke {
    static void verify(EntityPlayerMP player,Definition preset) {
        Map<IBlockState,Integer> states=new IdentityHashMap<>();
        NBTTagList palette=new NBTTagList();
        int[] blocks=new int[preset.cells().size()*4];
        Rotation rotation=Rotation.CLOCKWISE_90;
        BlockPos min=BlueprintService.minimum(preset.cells(),rotation);
        int i=0;
        for(Cell c:preset.cells()) {
            BlockPos pos=c.pos().rotate(rotation).subtract(min);
            blocks[i++]=pos.getX();
            blocks[i++]=pos.getY();
            blocks[i++]=pos.getZ();
            blocks[i++]=states.computeIfAbsent(c.state(),state->{
                palette.appendTag(ModernState.write(state));
                return palette.tagCount()-1;
            });
        }
        NBTTagCompound source=new NBTTagCompound();
        source.setTag("palette",palette);
        source.setIntArray("blocks",blocks);
        List<Definition> result=ExternalPlan.resolve(player,source);
        if(result.size()!=1||result.get(0).assemblies().size()!=1||result.get(0).cells().size()!=preset.cells().size()
            ||!new HashSet<>(result.get(0).materials()).equals(new HashSet<>(preset.materials())))
            throw new AssertionError("External machine recognition or materials changed for "+preset.id());
        BuildSwarm.LOG.info("BUILDSWARM_IMPORT_OK {}",preset.id());
    }
}
