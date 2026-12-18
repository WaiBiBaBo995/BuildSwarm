package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.server.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerExplosion.class)
abstract class ExplosionMixin {
    @Inject(method="interactWithBlocks", at=@At("HEAD"))
    private void buildswarm$filter(List<BlockPos> affected, CallbackInfo ci) {
        var level=((ServerExplosion)(Object)this).level();
        var data=SwarmSavedData.peek(level);
        if(data==null || data.structures.isEmpty()) return;
        var hit=new LinkedHashSet<StructureRecord>();
        var policy=Config.BREAK_POLICY.get();
        affected.removeIf(pos -> {
            var record=data.at(pos);
            if(record==null) return false;
            if(record.complete) hit.add(record);
            return !record.complete || policy!=Config.BreakPolicy.VANILLA;
        });
        if(policy==Config.BreakPolicy.VANILLA) hit.forEach(data::remove);
        if(policy==Config.BreakPolicy.WHOLE_REFUND && !Config.OWNER_ONLY.get())
            hit.forEach(record -> ServerActions.dismantle(level,record,null));
    }
}
