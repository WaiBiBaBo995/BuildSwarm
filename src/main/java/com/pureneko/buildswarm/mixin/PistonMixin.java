package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.server.SwarmSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PistonBaseBlock.class)
abstract class PistonMixin {
    // Reject the entire push before vanilla creates any moving block entities or drops.
    @Inject(method="moveBlocks",at=@At("HEAD"),cancellable=true)
    private void buildswarm$guard(Level world, BlockPos pos, Direction facing, boolean extend,
                                  CallbackInfoReturnable<Boolean> result) {
        if (!(world instanceof ServerLevel level)) return;
        var data=SwarmSavedData.peek(level);
        if (data==null || data.structures.isEmpty()) return;
        var plan=new PistonStructureResolver(level,pos,facing,extend);
        if (!plan.resolve()) return;
        for (var block:plan.getToPush()) {
            if (data.at(block)!=null || data.at(block.relative(plan.getPushDirection()))!=null) {
                result.setReturnValue(false);
                return;
            }
        }
        if (plan.getToDestroy().stream().anyMatch(block -> data.at(block)!=null))
            result.setReturnValue(false);
    }
}
