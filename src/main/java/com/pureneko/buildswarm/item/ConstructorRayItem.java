package com.pureneko.buildswarm.item;

import com.pureneko.buildswarm.*;
import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

public final class ConstructorRayItem extends Item {
    public static Runnable openMenu = () -> {};
    public ConstructorRayItem(Properties properties) { super(properties); }
    @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
        if(level.isClientSide() && player.isShiftKeyDown()) openMenu.run();
        return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER;
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,TooltipDisplay display,Consumer<Component> tooltip,TooltipFlag flags) {
        tooltip.accept(Component.translatable("buildswarm.drones",GunData.drones(stack),Config.DRONE_SLOTS.get()*64));
        tooltip.accept(Component.translatable("buildswarm.gun_hint"));
    }
    @Override public boolean overrideOtherStackedOnMe(ItemStack gun,ItemStack cursor,Slot slot,ClickAction action,Player player,SlotAccess access) {
        if(!slot.allowModification(player)) return false;
        if(action == ClickAction.PRIMARY && cursor.is(BuildSwarm.DRONE)) {
            int n = Math.min(cursor.getCount(),GunData.freeDroneSlots(gun,Config.DRONE_SLOTS.get()));
            if(n > 0) { GunData.drones(gun,GunData.drones(gun)+n); cursor.shrink(n); } return true;
        }
        return false;
    }
}
