package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.server.SwarmSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LiquidBlock.class)
public abstract class LiquidBlockMixin {
    // Vanilla returns a full bucket even if level.setBlock was denied. Reject the pickup itself
    // for both players and dispensers while the source still belongs to a refundable structure.
    @Inject(method="pickupBlock",at=@At("HEAD"),cancellable=true)
    private void buildswarm$pickup(LevelAccessor world,BlockPos pos,BlockState state,
                                   CallbackInfoReturnable<ItemStack> result) {
        if(!(world instanceof ServerLevel level)) return;
        var data=SwarmSavedData.peek(level);
        var record=data==null?null:data.at(pos);
        if(record!=null&&(!record.complete||Config.BREAK_POLICY.get()!=Config.BreakPolicy.VANILLA)) {
            result.setReturnValue(ItemStack.EMPTY);
        }
    }
}
