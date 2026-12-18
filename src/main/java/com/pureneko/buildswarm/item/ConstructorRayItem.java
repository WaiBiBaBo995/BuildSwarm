package com.pureneko.buildswarm.item;

import com.pureneko.buildswarm.*;
import java.util.List;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.*;
import net.minecraft.util.*;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.*;

public final class ConstructorRayItem extends Item {
    public static Runnable openMenu=()->{};
    public ConstructorRayItem() { setMaxStackSize(1); }
    @Override public ActionResult<ItemStack> onItemRightClick(World world,EntityPlayer player,EnumHand hand) {
        ItemStack ray=player.getHeldItem(hand);
        if(hand==EnumHand.MAIN_HAND && player.getHeldItemOffhand().getItem()==BuildSwarm.DRONE.get()) {
            if(!world.isRemote) install(ray,player.getHeldItemOffhand());
        } else if(world.isRemote && player.isSneaking()) openMenu.run();
        return new ActionResult<>(EnumActionResult.SUCCESS,ray);
    }
    public static void install(ItemStack ray,ItemStack drones) {
        if(ray.getItem()!=BuildSwarm.RAY.get() || drones.getItem()!=BuildSwarm.DRONE.get()) return;
        int n=Math.min(drones.getCount(),GunData.freeDroneSlots(ray,Config.DRONE_SLOTS.get()));
        if(n>0) { GunData.drones(ray,GunData.drones(ray)+n); drones.shrink(n); }
    }
    @Override @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack,World context,List<String> tooltip,ITooltipFlag flags) {
        tooltip.add(new TextComponentTranslation("buildswarm.drones",GunData.drones(stack),Config.DRONE_SLOTS.get()*64).getFormattedText());
        tooltip.add(new TextComponentTranslation("buildswarm.gun_hint").getFormattedText());
        tooltip.add(new TextComponentTranslation("buildswarm.install_offhand").getFormattedText());
    }
}
