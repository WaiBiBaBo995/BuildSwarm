package com.pureneko.buildswarm.compat;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.config.SecurityPermissions;
import appeng.api.features.IWirelessTermHandler;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.channels.IItemStorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.container.implementations.ContainerPatternTerm;
import appeng.helpers.WirelessTerminalGuiObject;
import appeng.me.helpers.PlayerSource;
import appeng.parts.reporting.PartPatternTerminal;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.server.InventoryTransaction;
import com.pureneko.buildswarm.server.ServerActions;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/** Only loaded when Applied Energistics 2 is present. */
public final class Ae2Integration {
    private Ae2Integration() {}

    private static IItemStorageChannel items() {
        return AEApi.instance().storage().getStorageChannel(IItemStorageChannel.class);
    }

    public static InventoryTransaction.ExternalMaterials materials(EntityPlayerMP player) {
        for(int i=-1;i<36;i++) {
            int slot=i<0?40:i;
            ItemStack stack=player.inventory.getStackInSlot(slot);
            if(stack.isEmpty()||!(stack.getItem() instanceof IWirelessTermHandler)) continue;
            IWirelessTermHandler term=(IWirelessTermHandler)stack.getItem();
            if(!term.canHandle(stack)||!term.hasPower(player,1,stack)) continue;
            WirelessTerminalGuiObject host=new WirelessTerminalGuiObject(term,stack,player,player.world,slot,0,0);
            IGridNode node=host.getActionableNode();
            if(node==null||!node.isActive()||node.getGrid()==null||host.getInventory(items())==null) continue;
            ISecurityGrid security=node.getGrid().getCache(ISecurityGrid.class);
            if(security!=null&&security.hasPermission(player,SecurityPermissions.EXTRACT)) return new MeMaterials(host,player);
        }
        return null;
    }

    private static final class MeMaterials implements InventoryTransaction.ExternalMaterials {
        private final WirelessTerminalGuiObject host;
        private final IMEMonitor<IAEItemStack> storage;
        private final PlayerSource source;

        MeMaterials(WirelessTerminalGuiObject host,EntityPlayerMP player) {
            this.host=host;
            storage=host.getInventory(items());
            source=new PlayerSource(player,host);
        }

        @Override public int limit() {
            // rv6 terminals answer all-or-nothing power simulations.
            int low=0,high=Integer.MAX_VALUE;
            while(low<high) {
                int middle=low+(int)(((long)high-low+1)/2);
                if(host.extractAEPower(middle,Actionable.SIMULATE,PowerMultiplier.CONFIG)>=middle) low=middle;
                else high=middle-1;
            }
            return low;
        }

        @Override public List<InventoryTransaction.Stock> find(List<Material> needs) {
            int budget=limit();
            List<InventoryTransaction.Stock> result=new ArrayList<>();
            if(budget<=0) return result;
            for(IAEItemStack entry:storage.getStorageList()) {
                if(entry.getStackSize()<=0) continue;
                ItemStack stack=entry.getDefinition().copy();
                if(needs.stream().noneMatch(m->m.matches(stack))) continue;
                int count=take(entry.copy().setStackSize(Math.min(entry.getStackSize(),budget)),Actionable.SIMULATE);
                if(count>0) result.add(new InventoryTransaction.Stock(stack,count));
            }
            result.sort(Comparator.comparing(stock->stock.item().getItem().getRegistryName()));
            return result;
        }

        private int take(IAEItemStack stack,Actionable action) {
            IAEItemStack extracted=AEApi.instance().storage().poweredExtraction(host,storage,stack,source,action);
            return extracted==null?0:(int)extracted.getStackSize();
        }

        @Override public int extract(InventoryTransaction.Stock stock,int count) {
            if(!host.rangeCheck()) return 0;
            return take(items().createStack(stock.item()).setStackSize(count),Actionable.MODULATE);
        }

        @Override public int putBack(InventoryTransaction.Stock stock,int count) {
            IAEItemStack left=storage.injectItems(items().createStack(stock.item()).setStackSize(count),Actionable.MODULATE,source);
            return count-(left==null?0:(int)left.getStackSize());
        }
    }

    public static void transfer(EntityPlayerMP player,NBTTagCompound request) {
        if(!(player.openContainer instanceof ContainerPatternTerm)||player.isSpectator()
            ||player.openContainer.windowId!=request.getInteger("menu")||!player.openContainer.canInteractWith(player))
            throw new UserMessageException("ae.transfer_invalid");
        ContainerPatternTerm menu=(ContainerPatternTerm)player.openContainer;
        PartPatternTerminal terminal=menu.getPatternTerminal();
        ResourceLocation id=BuildSwarm.parse(request.getString("structure"));
        Definition definition=id==null?null:StructureCatalog.ALL.get(id);
        if(terminal==null||!menu.isValidContainer()||definition==null||!definition.buildable()||!ServerActions.canView(player,id))
            throw new UserMessageException("ae.transfer_invalid");
        IItemHandler inventory=terminal.getInventoryByName("crafting");
        if(!(inventory instanceof IItemHandlerModifiable)) throw new UserMessageException("ae.transfer_invalid");
        IItemHandlerModifiable slots=(IItemHandlerModifiable)inventory;
        IMEMonitor<IAEItemStack> available=terminal.getInventory(items());
        List<ItemStack> inputs=new ArrayList<>();
        for(Material material:definition.materials()) {
            ItemStack item=concrete(material,available);
            if(item.isEmpty()) throw new UserMessageException("ae.transfer_cannot_resolve",material.displayName());
            int remaining=material.count();
            for(ItemStack previous:inputs) if(ItemStack.areItemsEqual(item,previous)&&ItemStack.areItemStackTagsEqual(item,previous)) {
                int n=Math.min(remaining,64-previous.getCount());
                previous.grow(n);
                remaining-=n;
            }
            while(remaining>0) {
                if(inputs.size()>=slots.getSlots()) throw new UserMessageException("ae.transfer_full",slots.getSlots());
                ItemStack next=item.copy();
                next.setCount(Math.min(remaining,64));
                inputs.add(next);
                remaining-=next.getCount();
            }
        }
        // This is a ghost input grid. Never touch real pattern items or output slots.
        terminal.setCraftingRecipe(false);
        menu.craftingMode=false;
        for(int i=0;i<slots.getSlots();i++) slots.setStackInSlot(i,i<inputs.size()?inputs.get(i):ItemStack.EMPTY);
        menu.saveChanges();
        player.openContainer.detectAndSendChanges();
    }

    private static ItemStack concrete(Material material,IMEMonitor<IAEItemStack> available) {
        long stored=0;
        ItemStack best=ItemStack.EMPTY;
        if(available!=null) for(IAEItemStack entry:available.getStorageList()) {
            if(entry.getStackSize()<=stored||!material.matches(entry.getDefinition())) continue;
            best=entry.getDefinition();
            stored=entry.getStackSize();
        }
        if(!best.isEmpty()) return best;
        return material.alternatives().stream().filter(material::matches).findFirst().orElse(ItemStack.EMPTY);
    }
}
