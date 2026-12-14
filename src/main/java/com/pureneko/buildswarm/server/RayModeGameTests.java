package com.pureneko.buildswarm.server;

import com.mojang.authlib.GameProfile;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.network.Network;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class RayModeGameTests {
    @GameTest(template="empty")
    public static void switchingFollowsOnlyTheEquippedTool(GameTestHelper helper) {
        var player=FakePlayerFactory.get(helper.getLevel(),new GameProfile(UUID.randomUUID(),"ray-test"));
        var inventory=player.getInventory();
        var request=Network.message("ray_mode");
        request.putBoolean("demolish",true);
        request.putBoolean("animate",true);
        try {
            ServerActions.handle(player,request);
            helper.assertTrue(!ServerActions.SESSIONS.containsKey(player.getUUID()),"No visual activation with an empty hand");
            inventory.selected=0;
            inventory.setItem(0,BuildSwarm.RAY.get().getDefaultInstance());
            inventory.setItem(1,BuildSwarm.RAY.get().getDefaultInstance());
            ServerActions.handle(player,request);
            var session=ServerActions.SESSIONS.get(player.getUUID());
            helper.assertTrue(session.rayDemolition&&session.visibleRaySlot==0,"A held tool activates the demolition appearance");
            inventory.selected=1;
            ServerActions.syncRay(player,session,false);
            helper.assertTrue(session.visibleRaySlot==1,"The previous slot must not retain the demolition appearance");
            inventory.selected=2;
            ServerActions.syncRay(player,session,false);
            helper.assertTrue(session.visibleRaySlot==-1,"Putting the tool away clears the observed appearance");
            inventory.selected=0;
            ServerActions.syncRay(player,session,false);
            helper.assertTrue(session.visibleRaySlot==0,"Re-equipping honours the current mode");
            request.putBoolean("demolish",false);
            ServerActions.handle(player,request);
            helper.assertTrue(!session.rayDemolition&&session.visibleRaySlot==-1,"Exiting demolition resets the appearance");
            helper.assertTrue(ItemStack.matches(inventory.getItem(0),BuildSwarm.RAY.get().getDefaultInstance())
                &&ItemStack.matches(inventory.getItem(1),BuildSwarm.RAY.get().getDefaultInstance()),"Mode changes must not rewrite item data");
        } finally {
            ServerActions.SESSIONS.remove(player.getUUID());
            player.discard();
        }
        helper.succeed();
    }
}
