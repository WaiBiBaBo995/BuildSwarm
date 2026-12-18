package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.client.ClientInput;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Inject(method="onButton",at=@At("HEAD"),cancellable=true)
    private void buildswarm$button(long window,MouseButtonInfo button,int action,CallbackInfo ci) {
        ClientInput.mouse(button.button(),action,button.modifiers(),ci);
    }
    @Inject(method="onScroll",at=@At("HEAD"),cancellable=true)
    private void buildswarm$scroll(long window,double x,double y,CallbackInfo ci) {
        ClientInput.scroll(y,ci);
    }
}
