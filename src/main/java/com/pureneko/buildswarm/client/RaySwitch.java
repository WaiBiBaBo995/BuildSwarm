package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.util.TagIO;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.network.Network;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

public final class RaySwitch implements IClientItemExtensions {
    private static final Map<UUID,SwitchMotion> motions=new HashMap<>();
    private static final Map<UUID,EquipMotion> equips=new HashMap<>();
    private static final Set<UUID> remoteRed=new HashSet<>();
    private static int localSlot=-1;

    static void change(boolean red,boolean animate) {
        var player=Minecraft.getInstance().player;
        if(player==null) return;
        var id=player.getUUID();
        equips.remove(id);
        if(animate&&ClientInput.holding()) {
            localSlot=player.getInventory().getSelectedSlot();
            motions.put(id,SwitchMotion.begin(System.nanoTime(),red,motions.get(id)));
            ClientSound.switchMode(red);
        } else motions.remove(id);
        var request=Network.message("ray_mode");
        request.putBoolean("demolish",red);
        request.putBoolean("animate",animate);
        Network.request(request);
    }

    static void receive(CompoundTag packet) {
        var id=TagIO.getUUID(packet,"player");
        var self=Minecraft.getInstance().player;
        if(self!=null&&self.getUUID().equals(id)) return;
        boolean red=packet.getBooleanOr("demolish",false);
        if(red) remoteRed.add(id); else remoteRed.remove(id);
        if(packet.getBooleanOr("equip",false)) equips.put(id,new EquipMotion(System.nanoTime()));
        else equips.remove(id);
        if(packet.getBooleanOr("animate",false)) motions.put(id,SwitchMotion.begin(System.nanoTime(),red,motions.get(id)));
        else motions.remove(id);
    }

    static void tick(LocalPlayer player) {
        int slot=player.getInventory().getSelectedSlot();
        if(localSlot!=slot) {
            var id=player.getUUID();
            forget(id);
            if(localSlot!=-1&&ClientInput.holding()&&!player.isSpectator()) equips.put(id,new EquipMotion(System.nanoTime()));
            localSlot=slot;
        } else if(!ClientInput.holding()&&(!motions.isEmpty()||!equips.isEmpty())) forget(player.getUUID());
        if(!motions.isEmpty()||!equips.isEmpty()) {
            long now=System.nanoTime();
            motions.values().removeIf(motion->motion.done(now));
            equips.values().removeIf(motion->motion.done(now));
        }
    }

    static void forget(UUID id) { remoteRed.remove(id); motions.remove(id); equips.remove(id); }
    static void clearLocal() {
        var player=Minecraft.getInstance().player;
        if(player!=null) forget(player.getUUID());
        localSlot=-1;
    }
    static void reset() { remoteRed.clear(); motions.clear(); equips.clear(); localSlot=-1; }

    private static SwitchMotion motion(Player player) {
        if(player==Minecraft.getInstance().player&&localSlot!=player.getInventory().getSelectedSlot()) return null;
        return motions.get(player.getUUID());
    }

    static boolean redModel(LivingEntity entity,ItemStack stack) {
        if(!(entity instanceof Player player)||stack!=player.getMainHandItem()) return false;
        var motion=motion(player);
        if(motion!=null) return motion.red(System.nanoTime());
        return player==Minecraft.getInstance().player ? ClientState.mode==ClientState.Mode.DEMOLISH : remoteRed.contains(player.getUUID());
    }

    @Override public boolean applyForgeHandTransform(PoseStack pose,LocalPlayer player,HumanoidArm arm,
                                                     ItemStack stack,float partialTick,float equip,float swing) {
        if(arm!=player.getMainArm()||stack!=player.getMainHandItem()||localSlot!=player.getInventory().getSelectedSlot()) return false;
        float side=arm==HumanoidArm.RIGHT?1:-1;
        // The hook runs before vanilla's hand translation. Rotate around the grip rather than the camera.
        float x=side*0.56f, y=-0.52f-equip*0.6f, z=-0.72f;
        var draw=equips.get(player.getUUID());
        if(draw!=null) {
            var frame=draw.hand(System.nanoTime());
            // Move the grip away from the camera while the emitter faces the player.
            pose.translate(x,-0.52f-frame.drop(),z-0.225f*frame.lift());
            pose.rotateAround(Axis.XP.rotationDegrees(frame.pitch()),0,0.008f,-0.12f);
            pose.translate(-x,-y,-z);
            return false;
        }
        var motion=motion(player);
        if(motion==null) return false;
        var frame=motion.pose(System.nanoTime());
        pose.translate(x-side*0.095f*frame.lift(),y-0.086f*frame.dip(),z+0.048f*frame.lift());
        pose.mulPose(Axis.ZP.rotationDegrees(32*side*frame.turn()));
        pose.mulPose(Axis.YP.rotationDegrees(12*side*frame.turn()));
        pose.mulPose(Axis.XP.rotationDegrees(-13*frame.dip()));
        pose.translate(-x,-y,-z);
        return false;
    }

    /** Hand-local pose immediately before the held model's display transform. */
    public static void heldItem(Player player,ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose) {
        if(stack!=player.getMainHandItem()||left!=(player.getMainArm()==HumanoidArm.LEFT)||!stack.is(BuildSwarm.RAY)) return;
        if(player==Minecraft.getInstance().player&&localSlot!=player.getInventory().getSelectedSlot()) return;
        if(context==ItemDisplayContext.THIRD_PERSON_LEFT_HAND||context==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
            var draw=equips.get(player.getUUID());
            if(draw!=null) {
                var frame=draw.arm(System.nanoTime());
                pose.rotateAround(Axis.XP.rotationDegrees(frame.pitch()),0,0.004f,0.049f);
            }
        } else if(!context.firstPerson()) return;
        if(!ClientState.jobs.isEmpty()) RayEmitter.capture(player,stack,context,left,pose);
    }

    /** Called after the vanilla arm pose and before the player model copies it to the sleeve. */
    public static void poseArm(Player player,ModelPart arm) {
        if((motions.isEmpty()&&equips.isEmpty())||!player.getMainHandItem().is(BuildSwarm.RAY)) return;
        if(player==Minecraft.getInstance().player&&localSlot!=player.getInventory().getSelectedSlot()) return;
        float side=player.getMainArm()==HumanoidArm.RIGHT?1:-1;
        var draw=equips.get(player.getUUID());
        if(draw!=null) {
            var frame=draw.arm(System.nanoTime());
            arm.xRot-=0.85f*frame.lift();
            return;
        }
        var motion=motion(player);
        if(motion==null) return;
        var frame=motion.pose(System.nanoTime());
        arm.xRot+=-0.82f*frame.lift()+0.30f*frame.dip();
        arm.yRot+=side*0.32f*frame.turn();
        arm.zRot+=side*0.27f*frame.turn();
    }
}
