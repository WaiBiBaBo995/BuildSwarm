package com.pureneko.buildswarm.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface ContainerAccess {
    @Accessor("hoveredSlot") Slot buildswarm$hovered();
    @Accessor("leftPos") int buildswarm$left();
    @Accessor("topPos") int buildswarm$top();
}
