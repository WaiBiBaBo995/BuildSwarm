package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.QuickLayout;
import com.pureneko.buildswarm.network.Network;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraftforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class QuickSlotsGameTests {
    private static QuickLayout saved(ServerPlayer player) {
        return QuickLayout.load(QuickSlots.get(player).save(new CompoundTag()));
    }
    @GameTest(template="empty")
    public static void bookmarksArePrivateAndDoNotReplaceTheProjection(GameTestHelper h) {
        var alice=SwarmGameTests.survival(h);
        var bob=SwarmGameTests.survival(h);
        var library=BlueprintLibrary.get(alice);
        var entry=library.add("Home",new CompoundTag(),1,new CompoundTag());
        try {
            alice.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
            bob.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
            var platform=BuildSwarm.id("platform");
            var select=Network.message("select");
            select.putString("id",platform.toString());
            ServerActions.handle(alice,select);
            var personal=new ResourceLocation("buildswarm_personal",entry.id().toString());
            var edit=Network.message("quick_slots");
            edit.putString("action","set");
            edit.putString("id",personal.toString());
            edit.putInt("slot",31);
            ServerActions.handle(alice,edit);
            ServerActions.handle(bob,edit);
            h.assertTrue(saved(bob).get(31)==null,"Another player cannot bookmark this private ID");
            edit.putString("id",platform.toString());
            edit.putInt("slot",30);
            ServerActions.handle(alice,edit);
            edit.putString("action","swap");
            edit.putInt("other",31);
            ServerActions.handle(alice,edit);
            edit.putString("action","page");
            edit.putInt("page",3);
            ServerActions.handle(alice,edit);
            alice.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
            var wheel=saved(alice);
            h.assertTrue(wheel.page()==3&&personal.equals(wheel.get(30))&&platform.equals(wheel.get(31)),
                "The page and swapped IDs must survive a tool change and save/load");
            h.assertTrue(platform.equals(ServerActions.SESSIONS.get(alice.getUUID()).selected),
                "Editing the wheel must preserve the active projection");
            edit.putString("action","clear_page");
            ServerActions.handle(alice,edit);
            h.assertTrue(saved(alice).get(30)==null&&library.find(entry.id())==entry,
                "Clearing a page must leave the blueprint intact");
        } finally {
            library.remove(entry.id());
            for(var player:new ServerPlayer[]{alice,bob}) {
                ServerActions.SESSIONS.remove(player.getUUID());
                player.discard();
            }
        }
        h.succeed();
    }
}
