package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.server.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Covers direct world writes (fire, commands, falling blocks and other non-player removal paths). */
@Mixin(Level.class)
public abstract class LevelMixin {
    @Inject(method="setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",at=@At("HEAD"),cancellable=true)
    private void buildswarm$setBlock(BlockPos pos,BlockState state,int flags,int depth,CallbackInfoReturnable<Boolean> cir) {
        if(!((Object)this instanceof ServerLevel level)) return;
        if(WorldSafety.assembling(level)) {
            if(!WorldSafety.reservedWrite(pos)) cir.setReturnValue(false);
            return;
        }
        if(WorldSafety.internal) return;
        var data=SwarmSavedData.peek(level); if(data==null) return;
        var r=data.at(pos); if(r==null||level.getBlockState(pos).getBlock()==state.getBlock()) return;
        // Cells not yet placed are reservations: only the job may fill them.
        if(!r.complete||Config.BREAK_POLICY.get()==Config.BreakPolicy.PROTECTED) { cir.setReturnValue(false); return; }
        if(Config.BREAK_POLICY.get()==Config.BreakPolicy.WHOLE_REFUND) { if(!Config.OWNER_ONLY.get()) ServerActions.dismantle(level,r,null); cir.setReturnValue(false); }
        else data.remove(r);
    }
    @Inject(method="destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",at=@At("HEAD"),cancellable=true)
    private void buildswarm$destroyBlock(BlockPos pos,boolean drop,Entity entity,int depth,CallbackInfoReturnable<Boolean> cir) {
        if(!((Object)this instanceof ServerLevel level)) return;
        if(WorldSafety.assembling(level)) {
            if(!WorldSafety.reservedWrite(pos)) cir.setReturnValue(false);
            return;
        }
        if(WorldSafety.internal) return;
        var data=SwarmSavedData.peek(level); if(data==null) return; var r=data.at(pos); if(r==null) return;
        if(!r.complete||Config.BREAK_POLICY.get()==Config.BreakPolicy.PROTECTED) { cir.setReturnValue(false); return; }
        if(Config.BREAK_POLICY.get()==Config.BreakPolicy.WHOLE_REFUND) {
            if(Config.OWNER_ONLY.get()&&(!(entity instanceof ServerPlayer player)||(!r.owner.equals(player.getUUID())&&!player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))) { cir.setReturnValue(false); return; }
            cir.setReturnValue(ServerActions.dismantle(level,r,entity instanceof ServerPlayer p?p:null));
        }
        else data.remove(r);
    }
}
