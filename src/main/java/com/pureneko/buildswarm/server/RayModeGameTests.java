package com.pureneko.buildswarm.server;

import com.mojang.authlib.GameProfile;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.network.Network;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.entity.FakePlayer;

public final class RayModeGameTests {
    public static void switchingFollowsOnlyTheEquippedTool(GameTestHelper helper) {
        var player=FakePlayer.get(helper.getLevel(),new GameProfile(UUID.randomUUID(),"ray-test"));
        var inventory=player.getInventory();
        var request=Network.message("ray_mode");
        request.putBoolean("demolish",true);
        request.putBoolean("animate",true);
        try {
            ServerActions.handle(player,request);
            helper.assertTrue(!ServerActions.SESSIONS.containsKey(player.getUUID()),"No visual activation with an empty hand");
            inventory.setSelectedSlot(0);
            inventory.setItem(0,new net.minecraft.world.item.ItemStack(BuildSwarm.RAY));
            inventory.setItem(1,new net.minecraft.world.item.ItemStack(BuildSwarm.RAY));
            ServerActions.handle(player,request);
            var session=ServerActions.SESSIONS.get(player.getUUID());
            helper.assertTrue(session.rayDemolition&&session.visibleRaySlot==0,"A held tool activates the demolition appearance");
            inventory.setSelectedSlot(1);
            ServerActions.syncRay(player,session,false);
            helper.assertTrue(session.visibleRaySlot==1,"The previous slot must not retain the demolition appearance");
            inventory.setSelectedSlot(2);
            ServerActions.syncRay(player,session,false);
            helper.assertTrue(session.visibleRaySlot==-1,"Putting the tool away clears the observed appearance");
            inventory.setSelectedSlot(0);
            ServerActions.syncRay(player,session,false);
            helper.assertTrue(session.visibleRaySlot==0,"Re-equipping honours the current mode");
            request.putBoolean("demolish",false);
            ServerActions.handle(player,request);
            helper.assertTrue(!session.rayDemolition&&session.visibleRaySlot==-1,"Exiting demolition resets the appearance");
            helper.assertTrue(ItemStack.matches(inventory.getItem(0),new net.minecraft.world.item.ItemStack(BuildSwarm.RAY))
                &&ItemStack.matches(inventory.getItem(1),new net.minecraft.world.item.ItemStack(BuildSwarm.RAY)),"Mode changes must not rewrite item data");
        } finally {
            ServerActions.SESSIONS.remove(player.getUUID());
            player.discard();
        }
        helper.succeed();
    }
}
