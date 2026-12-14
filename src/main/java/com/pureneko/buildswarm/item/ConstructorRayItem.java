package com.pureneko.buildswarm.item;

import com.pureneko.buildswarm.*;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

public final class ConstructorRayItem extends Item {
    public static Runnable openMenu = () -> {};
    public ConstructorRayItem(Properties properties) { super(properties); }
    @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
        consumer.accept(new com.pureneko.buildswarm.client.RaySwitch());
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
        if(level.isClientSide && player.isShiftKeyDown()) openMenu.run();
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack,Level context,List<Component> tooltip,TooltipFlag flags) {
        tooltip.add(Component.translatable("buildswarm.drones",GunData.drones(stack),Config.DRONE_SLOTS.get()*64));
        tooltip.add(Component.translatable("buildswarm.gun_hint"));
    }
    @Override public boolean overrideOtherStackedOnMe(ItemStack gun,ItemStack cursor,Slot slot,ClickAction action,Player player,SlotAccess access) {
        if(!slot.allowModification(player)) return false;
        if(action == ClickAction.PRIMARY && cursor.is(BuildSwarm.DRONE.get())) {
            int n = Math.min(cursor.getCount(),GunData.freeDroneSlots(gun,Config.DRONE_SLOTS.get()));
            if(n > 0) { GunData.drones(gun,GunData.drones(gun)+n); cursor.shrink(n); } return true;
        }
        return false;
    }
}
