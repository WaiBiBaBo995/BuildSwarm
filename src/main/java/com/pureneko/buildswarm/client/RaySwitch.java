package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.network.Network;
import java.util.*;
import lombok.var;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumHandSide;
import net.minecraftforge.client.event.RenderSpecificHandEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

@Mod.EventBusSubscriber(modid=BuildSwarm.ID,value=Side.CLIENT)
public final class RaySwitch {
    private static final Map<UUID,SwitchMotion> motions=new HashMap<>();
    private static final Map<UUID,EquipMotion> equips=new HashMap<>();
    private static final Set<UUID> remoteRed=new HashSet<>();
    private static int localSlot=-1;

    static void change(boolean red,boolean animate) {
        var player=Minecraft.getMinecraft().player;
        if(player==null) return;
        var id=player.getUniqueID();
        equips.remove(id);
        if(animate&&ClientInput.holding()) {
            localSlot=player.inventory.currentItem;
            motions.put(id,SwitchMotion.begin(System.nanoTime(),red,motions.get(id)));
            ClientSound.switchMode(red);
        } else motions.remove(id);
        var request=Network.message("ray_mode");
        request.setBoolean("demolish",red);
        request.setBoolean("animate",animate);
        Network.request(request);
    }

    static void receive(NBTTagCompound packet) {
        var id=packet.getUniqueId("player");
        var self=Minecraft.getMinecraft().player;
        if(self!=null&&self.getUniqueID().equals(id)) return;
        boolean red=packet.getBoolean("demolish");
        if(red) remoteRed.add(id); else remoteRed.remove(id);
        if(packet.getBoolean("equip")) equips.put(id,new EquipMotion(System.nanoTime()));
        else equips.remove(id);
        if(packet.getBoolean("animate")) motions.put(id,SwitchMotion.begin(System.nanoTime(),red,motions.get(id)));
        else motions.remove(id);
    }

    static void tick(EntityPlayer player) {
        int slot=player.inventory.currentItem;
        if(localSlot!=slot) {
            var id=player.getUniqueID();
            forget(id);
            if(localSlot!=-1&&ClientInput.holding()&&!player.isSpectator()) equips.put(id,new EquipMotion(System.nanoTime()));
            localSlot=slot;
        } else if(!ClientInput.holding()&&(!motions.isEmpty()||!equips.isEmpty())) forget(player.getUniqueID());
        if(!motions.isEmpty()||!equips.isEmpty()) {
            long now=System.nanoTime();
            motions.values().removeIf(motion->motion.done(now));
            equips.values().removeIf(motion->motion.done(now));
        }
    }

    static void forget(UUID id) { remoteRed.remove(id); motions.remove(id); equips.remove(id); }
    static void clearLocal() {
        var player=Minecraft.getMinecraft().player;
        if(player!=null) forget(player.getUniqueID());
        localSlot=-1;
    }
    static void reset() { remoteRed.clear(); motions.clear(); equips.clear(); localSlot=-1; }

    private static SwitchMotion motion(EntityPlayer player) {
        if(player==Minecraft.getMinecraft().player&&localSlot!=player.inventory.currentItem) return null;
        return motions.get(player.getUniqueID());
    }

    static boolean redModel(EntityLivingBase entity,ItemStack stack) {
        if(!(entity instanceof EntityPlayer)||stack!=entity.getHeldItemMainhand()) return false;
        EntityPlayer player=(EntityPlayer)entity;
        var motion=motion(player);
        if(motion!=null) return motion.red(System.nanoTime());
        return player==Minecraft.getMinecraft().player ? ClientState.mode==ClientState.Mode.DEMOLISH : remoteRed.contains(player.getUniqueID());
    }

    @SubscribeEvent public static void hand(RenderSpecificHandEvent event) {
        var mc=Minecraft.getMinecraft();
        var player=mc.player;
        if(event.getHand()!=EnumHand.MAIN_HAND||event.getItemStack().getItem()!=BuildSwarm.RAY.get()
            ||player==null||localSlot!=player.inventory.currentItem) return;
        var equip=equips.get(player.getUniqueID());
        var mode=motion(player);
        if(equip==null&&mode==null) return;
        float side=player.getPrimaryHand()==EnumHandSide.RIGHT?1:-1;
        float x=side*.56f,y=-.52f-event.getEquipProgress()*.6f,z=-.72f;
        event.setCanceled(true);
        GlStateManager.pushMatrix();
        try {
            if(equip!=null) {
                var frame=equip.hand(System.nanoTime());
                GlStateManager.translate(x,-.52f-frame.drop(),z-.225f*frame.lift());
                GlStateManager.rotate(frame.pitch(),1,0,0);
            } else {
                var frame=mode.pose(System.nanoTime());
                GlStateManager.translate(x-side*.095f*frame.lift(),y-.086f*frame.dip(),z+.048f*frame.lift());
                GlStateManager.rotate(32*side*frame.turn(),0,0,1);
                GlStateManager.rotate(12*side*frame.turn(),0,1,0);
                GlStateManager.rotate(-13*frame.dip(),1,0,0);
            }
            GlStateManager.translate(-x,-y,-z);
            mc.getItemRenderer().renderItemInFirstPerson(player,event.getPartialTicks(),event.getInterpolatedPitch(),
                event.getHand(),event.getSwingProgress(),event.getItemStack(),event.getEquipProgress());
        } finally { GlStateManager.popMatrix(); }
    }
}
