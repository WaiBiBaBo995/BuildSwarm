package com.pureneko.buildswarm.mixin;

import com.pureneko.buildswarm.client.ClientGui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
abstract class ContainerTooltipMixin {
    @Inject(method="extractTooltip", at=@At("HEAD"), cancellable=true)
    private void buildswarm$hideUnderlyingTooltip(GuiGraphicsExtractor graphics, int x, int y, CallbackInfo ci) {
        if (ClientGui.overPopup((Screen)(Object)this,x,y)) ci.cancel();
    }
}
