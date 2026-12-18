package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.client.ClientInput;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardMixin {
    @Inject(method="keyPress",at=@At("HEAD"),cancellable=true)
    private void buildswarm$key(long window,int action,KeyEvent event,CallbackInfo ci) {
        if(ClientInput.key(event.key(),action)) ci.cancel();
    }
}
