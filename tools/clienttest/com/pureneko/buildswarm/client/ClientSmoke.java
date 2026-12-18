package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.pureneko.buildswarm.BuildSwarm;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Runs in an isolated Fabric test world, never packaged in a normal build. */
public final class ClientSmoke implements FabricClientGameTest {
    @Override public void runTest(ClientGameTestContext test) {
        try (var world = test.worldBuilder().create()) {
            var connection = world.getConnection();
            connection.waitForChunksDownload();
            var origin = world.getServer().computeOnServer(server -> {
                var player = connection.getServerPlayer();
                player.setGameMode(GameType.CREATIVE);
                player.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(BuildSwarm.RAY));
                var pos = player.blockPosition().offset(0,8,0);
                player.teleportTo(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5);
                for(int x=-10;x<=10;x++) for(int z=-3;z<12;z++)
                    player.level().setBlock(pos.offset(x,-1,z),Blocks.STONE.defaultBlockState(),3);
                return pos.offset(0,0,6);
            });
            var input = test.getInput();
            test.waitFor(mc -> ClientInput.holding() && ClientState.catalog.size()>=3 && mc.gui.screen()==null);
            input.lookAt(origin.below());
            input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            test.waitForScreen(BuildScreen.class);
            test.waitTicks(6);
            test.takeScreenshot("terminal");
            if(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jei")) {
                test.waitFor(mc -> com.pureneko.buildswarm.compat.JeiIntegration.available());
                test.runOnClient(mc -> {
                    var material=ClientState.catalog.get(BuildSwarm.id("calibration_station")).materials().getFirst();
                    if(!com.pureneko.buildswarm.compat.JeiIntegration.showRecipes(material))
                        throw new AssertionError("JEI did not open the iron ingot recipe");
                });
                test.waitTicks(4);
                test.takeScreenshot("jei");
            }
            test.runOnClient(mc -> {
                mc.gui.setScreen(null);
                ClientState.select(ClientState.catalog.get(BuildSwarm.id("platform")));
                ClientState.locked=origin;
            });
            test.waitFor(mc -> origin.equals(ClientState.origin));
            test.waitTicks(6);
            test.takeScreenshot("projection");
            input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            world.getServer().waitFor(server -> connection.getServerLevel().getBlockState(origin).is(Blocks.STONE_BRICKS));
            test.waitTicks(20);
            input.pressKey(ClientBootstrap.UNDO);
            test.waitTicks(5);
            world.getServer().runOnServer(server -> {
                if(!connection.getServerLevel().getBlockState(origin).is(Blocks.STONE_BRICKS))
                    throw new AssertionError("A bare Z must not undo a build");
            });
            input.holdControl();
            input.pressKey(ClientBootstrap.UNDO);
            test.waitTicks(2);
            input.releaseControl();
            world.getServer().waitFor(server -> connection.getServerLevel().isEmptyBlock(origin));
            test.waitFor(mc -> ClientState.jobs.isEmpty());
            test.runOnClient(mc -> {
                ClientState.select(ClientState.catalog.get(BuildSwarm.id("platform")));
                ClientState.batch=true;
                ClientState.locked=origin.offset(-5,0,0);
            });
            test.waitFor(mc -> origin.offset(-5,0,0).equals(ClientState.origin));
            input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            test.runOnClient(mc -> ClientState.locked=origin.offset(5,0,0));
            test.waitFor(mc -> ClientInput.batchLayout()[2]==3);
            input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            test.waitFor(mc -> !ClientState.jobs.isEmpty());
            test.waitTicks(26);
            test.takeScreenshot("swarm");
            world.getServer().waitFor(server -> {
                for(int x=-7;x<=7;x++) for(int z=-2;z<=2;z++)
                    if(!connection.getServerLevel().getBlockState(origin.offset(x,0,z)).is(Blocks.STONE_BRICKS)) return false;
                return true;
            });
            test.waitFor(mc -> ClientState.jobs.isEmpty());
            test.runOnClient(mc -> {
                if(!QuickWheel.bind(0,ClientState.catalog.get(BuildSwarm.id("platform"))))
                    throw new AssertionError("Cannot bind a quick slot");
            });
            input.holdAlt();
            input.scroll(1);
            test.waitForScreen(QuickWheel.class);
            test.waitTicks(4);
            input.scroll(-1);
            test.takeScreenshot("quick");
            input.releaseAlt();
            test.waitFor(mc -> mc.gui.screen()==null && !ClientState.parts().isEmpty());
            input.holdKey(ClientBootstrap.MODE);
            test.waitForScreen(ModeScreen.class);
            test.waitTicks(7);
            test.takeScreenshot("mode");
            input.releaseKey(ClientBootstrap.MODE);
            test.waitFor(mc -> mc.gui.screen()==null);
            test.setScreen(() -> new ExternalBlueprintScreen(new BuildScreen()));
            test.waitTicks(3);
            test.takeScreenshot("import");
            test.runOnClient(mc -> mc.gui.setScreen(null));
            BuildSwarm.LOG.info("BuildSwarm client smoke passed");
        }
    }
}
