package com.pureneko.buildswarm.server;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.definitions.*;
import appeng.api.features.IWirelessTermHandler;
import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.channels.IItemStorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.parts.IPartHost;
import appeng.api.util.AEColor;
import appeng.api.util.AEPartLocation;
import appeng.container.implementations.ContainerPatternTerm;
import appeng.parts.reporting.PartPatternTerminal;
import appeng.me.helpers.IGridProxyable;
import appeng.me.helpers.PlayerSource;
import appeng.tile.misc.TileSecurityStation;
import appeng.tile.networking.TileWireless;
import appeng.tile.storage.TileDrive;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.Ae2Integration;
import com.pureneko.buildswarm.data.Definition;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.inventory.Container;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.items.IItemHandler;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.util.UserMessageException;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

/** Real AE2 rv6 security station, 1k cell and wireless terminal in the temporary world. */
final class AeSmoke {
    private static TileSecurityStation station;
    private static TileDrive drive;
    private static TileWireless wireless;
    private static PartPatternTerminal terminal;

    static void setup(EntityPlayerMP player) {
        BlockPos base=player.getPosition().add(-3,1,-3);
        IBlocks blocks=AEApi.instance().definitions().blocks();
        place(player,base,blocks.energyCellCreative());
        station=(TileSecurityStation)place(player,base.east(),blocks.securityStation());
        drive=(TileDrive)place(player,base.west(),blocks.drive());
        wireless=(TileWireless)place(player,base.up(),blocks.wirelessAccessPoint());
        wireless.setOrientation(EnumFacing.UP,EnumFacing.NORTH);
        IParts parts=AEApi.instance().definitions().parts();
        BlockPos bus=base.south();
        WorldServer level=player.getServerWorld();
        check(level.isAirBlock(bus),"Occupied terminal site");
        level.setBlockState(bus,blocks.multiPart().maybeBlock().get().getDefaultState(),2);
        IPartHost host=(IPartHost)level.getTileEntity(bus);
        host.addPart(parts.cableGlass().stack(AEColor.TRANSPARENT,1),AEPartLocation.INTERNAL,player,EnumHand.MAIN_HAND);
        host.addPart(parts.patternTerminal().maybeStack(1).get(),AEPartLocation.SOUTH,player,EnumHand.MAIN_HAND);
        terminal=(PartPatternTerminal)host.getPart(AEPartLocation.SOUTH);
        check(terminal!=null,"ME pattern terminal missing");
        ItemStack cell=AEApi.instance().definitions().items().cell1k().maybeStack(1).get();
        check(drive.getInternalInventory().insertItem(0,cell,false).isEmpty(),"ME rejected cell");
    }

    private static TileEntity place(EntityPlayerMP player,BlockPos pos,IBlockDefinition def) {
        WorldServer level=player.getServerWorld();
        check(level.isAirBlock(pos),"Occupied ME site");
        level.setBlockState(pos,def.maybeBlock().get().getDefaultState(),2);
        TileEntity tile=level.getTileEntity(pos);
        ((IGridProxyable)tile).getProxy().setOwner(player);
        return tile;
    }

    private static void check(boolean ok,String message) { if(!ok) throw new AssertionError(message); }

    static void verify(EntityPlayerMP player,List<Definition> parts,BlockPos base) throws Exception {
        check(station.isSecurityEnabled(),"Offline ME security");
        check(wireless.isActive(),"Offline ME wireless");
        IItemStorageChannel items=AEApi.instance().storage().getStorageChannel(IItemStorageChannel.class);
        IMEMonitor<IAEItemStack> monitor=drive.getProxy().getStorage().getInventory(items);
        IAEItemStack wool=items.createStack(new ItemStack(Blocks.WOOL,8,14));
        PlayerSource src=new PlayerSource(player,drive);
        check(monitor.injectItems(wool.copy(),Actionable.MODULATE,src)==null,"Cannot insert ME stock");
        ItemStack remote=AEApi.instance().definitions().items().wirelessTerminal().maybeStack(1).get();
        IAEItemPowerStorage power=(IAEItemPowerStorage)remote.getItem();
        power.injectAEPower(remote,10000,Actionable.MODULATE);
        player.inventory.setInventorySlotContents(6,remote);
        check(Ae2Integration.materials(player)==null,"Unlinked terminal accepted");
        ((IWirelessTermHandler)remote.getItem()).setEncryptionKey(remote,Long.toString(station.getSecurityKey()),"Smoke");
        check(Ae2Integration.materials(player)!=null,"Linked terminal rejected");
        player.getEntityData().setBoolean(ServerActions.AE_MATERIALS,true);
        double before=power.getAECurrentPower(remote);
        SwarmSavedData data=SwarmSavedData.get(player.getServerWorld());
        BuildService.start(player,parts,base,0,0,0,1);
        IAEItemStack remaining=monitor.extractItems(wool.copy(),Actionable.SIMULATE,src);
        check(remaining!=null&&remaining.getStackSize()==6,"Did not consume two ME items");
        check(power.getAECurrentPower(remote)<before,"Terminal power not consumed");
        BuildService.cancel(player,data.jobs.get(0).id);
        check(data.jobs.isEmpty(),"ME job cancellation failed");
        player.getEntityData().setBoolean(ServerActions.AE_MATERIALS,false);
        BuildSwarm.LOG.info("BUILDSWARM_AE_OK powered wireless withdrawal");
        transfer(player);
    }

    // Exercise the server side of the same recipe transfer sent by Ae2JeiTransfer.
    private static void transfer(EntityPlayerMP player) {
        Container old=player.openContainer;
        ContainerPatternTerm menu=new ContainerPatternTerm(player.inventory,terminal);
        menu.windowId=21;
        player.openContainer=menu;
        try {
            NBTTagCompound request=Network.message("ae_transfer");
            request.setInteger("menu",22);
            request.setString("structure","buildswarm:platform");
            try { Ae2Integration.transfer(player,request); throw new AssertionError("Wrong ME window accepted"); }
            catch(UserMessageException expected) {}
            request.setInteger("menu",menu.windowId);
            ServerActions.handle(player,request);
            IItemHandler slots=terminal.getInventoryByName("crafting");
            ItemStack first=slots.getStackInSlot(0);
            check(!menu.craftingMode&&ItemStack.areItemsEqual(first,new ItemStack(Blocks.COBBLESTONE))&&first.getCount()==25,
                "Bad processing pattern "+first);
            for(int i=1;i<slots.getSlots();i++) check(slots.getStackInSlot(i).isEmpty(),"Unexpected pattern input");
            BuildSwarm.LOG.info("BUILDSWARM_PATTERN_OK processing pattern transferred and invalid window rejected");
        } finally {
            player.openContainer=old;
            menu.onContainerClosed(player);
        }
    }
}
