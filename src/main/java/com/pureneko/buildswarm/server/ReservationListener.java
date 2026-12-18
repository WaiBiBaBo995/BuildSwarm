package com.pureneko.buildswarm.server;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;

/** Commands and direct mod writes can skip Forge's cancellable break event.
 * Revoke the original bill after a real replacement, including a moved piston block. */
final class ReservationListener implements IWorldEventListener {
    @Override public void notifyBlockUpdate(World world,BlockPos pos,IBlockState before,IBlockState after,int flags) {
        WorldServer level=(WorldServer)world;
        if(WorldSafety.internal||WorldSafety.assembling(level)||Block.isEqualTo(before.getBlock(),after.getBlock())) return;
        SwarmSavedData data=SwarmSavedData.peek(level);
        if(data==null) return;
        StructureRecord record=data.at(pos);
        if(record==null) return;
        if(record.complete) data.remove(record);
        else if(record.refundable&&!before.getMaterial().isReplaceable()) {
            record.refundable=false;
            data.changed();
        }
    }

    @Override public void notifyLightSet(BlockPos p) {}
    @Override public void markBlockRangeForRenderUpdate(int x0,int y0,int z0,int x1,int y1,int z1) {}
    @Override public void playSoundToAllNearExcept(EntityPlayer p,SoundEvent s,SoundCategory c,double x,double y,double z,float v,float h) {}
    @Override public void playRecord(SoundEvent s,BlockPos p) {}
    @Override public void spawnParticle(int id,boolean distance,double x,double y,double z,double dx,double dy,double dz,int... args) {}
    @Override public void spawnParticle(int id,boolean distance,boolean min,double x,double y,double z,double dx,double dy,double dz,int... args) {}
    @Override public void onEntityAdded(Entity entity) {}
    @Override public void onEntityRemoved(Entity entity) {}
    @Override public void broadcastSound(int id,BlockPos p,int data) {}
    @Override public void playEvent(EntityPlayer player,int type,BlockPos p,int data) {}
    @Override public void sendBlockBreakProgress(int id,BlockPos p,int progress) {}
}
