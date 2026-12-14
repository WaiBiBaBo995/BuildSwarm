package com.pureneko.buildswarm.compat;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.util.AEColor;
import appeng.blockentity.networking.CableBusBlockEntity;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.parts.encoding.EncodingMode;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.StructureCatalog;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.server.InventoryTransaction;
import com.pureneko.buildswarm.server.ServerActions;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class Ae2GameTest {
    private Ae2GameTest() {}

    public static void test(GameTestHelper helper,ServerPlayer player) {
        var level=helper.getLevel();
        var accessPosition=helper.absolutePos(new BlockPos(3,2,3));
        var drivePosition=accessPosition.west();
        var busPosition=drivePosition.north();
        level.setBlockAndUpdate(accessPosition,AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState()
            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,Direction.EAST));
        level.setBlockAndUpdate(drivePosition,AEBlocks.DRIVE.block().defaultBlockState());
        level.setBlockAndUpdate(drivePosition.west(),AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(busPosition,AEBlocks.CABLE_BUS.block().defaultBlockState());
        var access=(WirelessAccessPointBlockEntity)level.getBlockEntity(accessPosition);
        var drive=(DriveBlockEntity)level.getBlockEntity(drivePosition);
        var bus=(CableBusBlockEntity)level.getBlockEntity(busPosition);
        drive.getInternalInventory().setItemDirect(0,AEItems.ITEM_CELL_1K.stack());
        bus.addPart(AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT),null,player);
        var terminal=bus.addPart(AEParts.PATTERN_ENCODING_TERMINAL.asItem(),Direction.NORTH,player);
        helper.assertTrue(terminal!=null,"The AE2 Pattern Encoding Terminal was attached to the test grid");
        player.getInventory().clearContent();
        player.teleportTo(busPosition.getX()+0.5,busPosition.getY()+1,busPosition.getZ()-2.5);
        var wireless=AEItems.WIRELESS_TERMINAL.stack();
        AEItems.WIRELESS_TERMINAL.asItem().injectAEPower(wireless,10000,Actionable.MODULATE);
        WirelessTerminalItem.LINKABLE_HANDLER.link(wireless,GlobalPos.of(level.dimension(),accessPosition));
        player.getInventory().selected=0;
        player.getInventory().setItem(0,BuildSwarm.RAY.get().getDefaultInstance());
        player.getInventory().setItem(1,new ItemStack(Items.IRON_INGOT,3));

        helper.runAtTickTime(40,()->{
            try {
                helper.assertTrue(access.isActive(),"The real wireless access point is active");
                var inventory=access.getGrid().getStorageService().getInventory();
                var iron=AEItemKey.of(Items.IRON_INGOT);
                var paper=new ItemStack(Items.PAPER);
                paper.setHoverName(Component.literal("Calibration Card"));
                var card=AEItemKey.of(paper);
                helper.assertTrue(inventory.insert(iron,2,Actionable.MODULATE,IActionSource.empty())==2
                    &&inventory.insert(card,1,Actionable.MODULATE,IActionSource.empty())==1,"A real ME cell holds two ingots and the named card");

                var toggle=Network.message("ae_toggle");
                toggle.putBoolean("enabled",true);
                ServerActions.handle(player,toggle);
                helper.assertTrue(player.getPersistentData().getBoolean(ServerActions.AE_MATERIALS)
                    &&Ae2Integration.materials(player)==null,"ME can be enabled with no terminal and an empty offhand");

                player.getInventory().setItem(2,wireless);
                var external=Ae2Integration.materials(player);
                helper.assertTrue(player.getOffhandItem().isEmpty()&&external!=null,
                    "An empty offhand must allow discovery of a linked terminal in the backpack");
                var definition=StructureCatalog.ALL.get(BuildSwarm.id("calibration_station"));
                var terminalItem=AEItems.WIRELESS_TERMINAL.asItem();
                double power=terminalItem.getAECurrentPower(wireless);
                var plan=InventoryTransaction.plan(player,List.of(definition.materials()),external);
                helper.assertTrue(terminalItem.getAECurrentPower(wireless)==power,"Planning only simulates energy use");
                InventoryTransaction.commit(player,plan);
                helper.assertTrue(terminalItem.getAECurrentPower(wireless)<power,"The equipped terminal pays for the real withdrawal");
                helper.assertTrue(inventory.getAvailableStacks().get(iron)==0&&inventory.getAvailableStacks().get(card)==0
                    &&player.getInventory().countItem(Items.IRON_INGOT)==1,
                    "Wireless payment draws exact ME keys first and supplements them from the backpack");

                player.getInventory().setItem(2,ItemStack.EMPTY);
                player.getInventory().offhand.set(0,wireless);
                helper.assertTrue(Ae2Integration.materials(player)!=null,"The linked offhand terminal is still supported");
                if (net.minecraftforge.fml.ModList.get().isLoaded("curios")) {
                    player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    Curios.check(helper, player, wireless, inventory);
                }

                // Embedded test players have no negotiated AE2 packets. Keep the real slots,
                // and suppress menu broadcast to that connection.
                var menu=new PatternEncodingTermMenu(47,player.getInventory(),terminal) {
                    @Override public void broadcastChanges() {}
                };
                player.containerMenu=menu;
                var logic=terminal.getLogic();
                var oldInput=new GenericStack(AEItemKey.of(Items.COBBLESTONE),1);
                var output=new GenericStack(AEItemKey.of(Items.DIAMOND),3);
                var blank=AEItems.BLANK_PATTERN.stack(2);
                var encodedPattern=PatternDetailsHelper.encodeProcessingPattern(new GenericStack[]{oldInput},new GenericStack[]{output});
                logic.getBlankPatternInv().setItemDirect(0,blank);
                logic.getEncodedPatternInv().setItemDirect(0,encodedPattern);
                var packet=Network.message("ae_transfer");
                packet.putInt("menu",menu.containerId);
                packet.putString("structure",definition.id().toString());
                var inputs=logic.getEncodedInputInv();

                for(var mode:EncodingMode.values()) {
                    logic.setMode(mode);
                    menu.setMode(mode);
                    inputs.setStack(0,oldInput);
                    inputs.setStack(inputs.size()-1,oldInput);
                    logic.getEncodedOutputInv().setStack(0,output);
                    Ae2Integration.transfer(player,packet);
                    helper.assertTrue(logic.getMode()==EncodingMode.PROCESSING&&menu.getMode()==EncodingMode.PROCESSING,
                        "Transferring from "+mode+" activates processing mode");
                    helper.assertTrue(new GenericStack(iron,4).equals(inputs.getStack(0))
                        &&new GenericStack(card,1).equals(inputs.getStack(1))&&inputs.getStack(inputs.size()-1)==null,
                        "Transferring from "+mode+" replaces the inputs and preserves counts and custom names");
                    helper.assertTrue(output.equals(logic.getEncodedOutputInv().getStack(0))
                        &&ItemStack.matches(blank,logic.getBlankPatternInv().getStackInSlot(0))
                        &&ItemStack.matches(encodedPattern,logic.getEncodedPatternInv().getStackInSlot(0)),
                        "Transferring from "+mode+" preserves the output and physical patterns");
                }
                helper.succeed();
            } finally {
                player.containerMenu=player.inventoryMenu;
                player.discard();
            }
        });
    }
    // Curios defines slot types, while packs decide which slots players actually have.
    private static final class Curios {
        static void check(GameTestHelper helper, ServerPlayer player, ItemStack wireless, appeng.api.storage.MEStorage me) {
            var inventory = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).orElse(null);
            if (inventory == null) return;
            var slot = inventory.getStacksHandler("curio").orElse(null);
            if (slot == null || slot.getSlots() == 0) return;
            var stacks = slot.getStacks();
            var previous = stacks.getStackInSlot(0);
            try {
                stacks.setStackInSlot(0, wireless);
                var materials = Ae2Integration.materials(player);
                helper.assertTrue(materials != null, "The only linked terminal is in a Curios slot");
                var terminal = AEItems.WIRELESS_TERMINAL.asItem();
                double power = terminal.getAECurrentPower(stacks.getStackInSlot(0));
                var iron = AEItemKey.of(Items.IRON_INGOT);
                var stock = new InventoryTransaction.Stock(new ItemStack(Items.IRON_INGOT), 1);
                helper.assertTrue(me.insert(iron, 1, Actionable.MODULATE, IActionSource.empty()) == 1
                    && materials.extract(stock, 1) == 1 && me.getAvailableStacks().get(iron) == 0,
                    "Curios terminal withdraws from the linked grid");
                helper.assertTrue(terminal.getAECurrentPower(stacks.getStackInSlot(0)) < power,
                    "ME payment must consume power from the actual equipped stack");
                BuildSwarm.LOG.info("Verified ME payment and wireless power use from a Curios slot");
            } finally {
                stacks.setStackInSlot(0, previous);
            }
        }
    }
}
