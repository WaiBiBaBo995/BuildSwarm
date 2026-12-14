package com.pureneko.buildswarm.compat;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.core.definitions.AEItems;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.parts.encoding.EncodingMode;
import com.pureneko.buildswarm.data.Material;
import com.pureneko.buildswarm.data.StructureCatalog;
import com.pureneko.buildswarm.server.InventoryTransaction;
import com.pureneko.buildswarm.server.ServerActions;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

public final class Ae2Integration {
    private Ae2Integration() {}

    public static InventoryTransaction.ExternalMaterials materials(ServerPlayer player) {
        var host = findTerminal(player);
        return host == null ? null : new MeMaterials(host, player);
    }

    private static WirelessTerminalMenuHost findTerminal(ServerPlayer player) {
        var host = connected(player, player.getOffhandItem());
        if (host != null) return host;
        for (var stack : player.getInventory().items) {
            host = connected(player, stack);
            if (host != null) return host;
        }
        return ModList.get().isLoaded("curios") ? Curios.find(player) : null;
    }

    // Keep the optional API off the class path until Curios is present. Use the live
    // stack so AE2 charges the terminal that is actually equipped.
    private static final class Curios {
        static WirelessTerminalMenuHost find(ServerPlayer player) {
            var inventory = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).orElse(null);
            if (inventory == null) return null;
            for (var result : inventory.findCurios(stack -> stack.getItem() instanceof WirelessTerminalItem)) {
                var host = connected(player, result.stack());
                if (host != null) return host;
            }
            return null;
        }
    }

    private static WirelessTerminalMenuHost connected(ServerPlayer player, ItemStack stack) {
        var item = stack.getItem();
        if (item != AEItems.WIRELESS_TERMINAL.asItem() && item != AEItems.WIRELESS_CRAFTING_TERMINAL.asItem()) return null;
        var terminal = (WirelessTerminalItem)item;
        if (terminal.getAECurrentPower(stack) < 1) return null;
        if (terminal.getLinkedGrid(stack, player.level(), null) == null) return null;
        // This host never opens a menu and need not occupy a player inventory slot.
        var host = new WirelessTerminalMenuHost(player, null, stack, (owner, menu) -> {});
        return host.getActionableNode() != null ? host : null;
    }

    private static final class MeMaterials implements InventoryTransaction.ExternalMaterials {
        private final WirelessTerminalMenuHost host;
        private final MEStorage storage;
        private final IActionSource source;

        private MeMaterials(WirelessTerminalMenuHost host, ServerPlayer player) {
            this.host = host;
            storage = host.getActionableNode().getGrid().getStorageService().getInventory();
            source = IActionSource.ofPlayer(player, host);
        }

        @Override public int limit() {
            return (int)Math.min(Integer.MAX_VALUE, Math.floor(host.extractAEPower(Integer.MAX_VALUE, Actionable.SIMULATE, PowerMultiplier.CONFIG)));
        }

        @Override public List<InventoryTransaction.Stock> find(List<Material> requirements) {
            int budget = limit();
            List<InventoryTransaction.Stock> matching = new ArrayList<>();
            for (var entry : storage.getAvailableStacks()) {
                if (!(entry.getKey() instanceof AEItemKey item) || entry.getLongValue() <= 0) continue;
                ItemStack stack = item.toStack();
                if (requirements.stream().noneMatch(requirement -> requirement.matches(stack))) continue;
                long amount = StorageHelper.poweredExtraction(host, storage, item, Math.min(budget, entry.getLongValue()), source, Actionable.SIMULATE);
                if (amount > 0) matching.add(new InventoryTransaction.Stock(stack, (int)amount));
            }
            matching.sort(Comparator.comparing(stock -> BuiltInRegistries.ITEM.getKey(stock.item().getItem())));
            return matching;
        }

        @Override public int extract(InventoryTransaction.Stock stock, int amount) {
            return (int)StorageHelper.poweredExtraction(host, storage, AEItemKey.of(stock.item()), amount, source);
        }

        @Override public int putBack(InventoryTransaction.Stock stock, int amount) {
            return (int)storage.insert(AEItemKey.of(stock.item()), amount, Actionable.MODULATE, source);
        }
    }

    public static void transfer(ServerPlayer player, CompoundTag request) {
        if (!(player.containerMenu instanceof PatternEncodingTermMenu menu)
                || player.isSpectator() || menu.containerId != request.getInt("menu") || !menu.stillValid(player)
                || !(menu.getHost() instanceof IPatternTerminalMenuHost host)) {
            throw new UserMessageException("ae.transfer_invalid");
        }
        var recipeId = ResourceLocation.tryParse(request.getString("structure"));
        var definition = recipeId == null ? null : StructureCatalog.ALL.get(recipeId);
        if (definition == null || !definition.buildable() || !ServerActions.canView(player, recipeId)) {
            throw new UserMessageException("ae.transfer_invalid");
        }
        var logic = host.getLogic();
        var slots = logic.getEncodedInputInv();
        var storage = host.getInventory();
        var inventory = storage == null ? new KeyCounter() : storage.getAvailableStacks();
        var inputs = new LinkedHashMap<AEItemKey, Long>();
        for (var material : definition.materials()) {
            var key = concreteItem(material, inventory);
            if (key == null) throw new UserMessageException("ae.transfer_cannot_resolve", material.displayName());
            inputs.merge(key, (long)material.count(), Long::sum);
        }
        if (inputs.size() > slots.size()) throw new UserMessageException("ae.transfer_full", slots.size());
        var encoded = inputs.entrySet().stream().map(input -> new GenericStack(input.getKey(), input.getValue())).toList();
        for (int i = 0; i < encoded.size(); i++) {
            if (!slots.isAllowed(encoded.get(i))) throw new UserMessageException("ae.transfer_invalid");
        }

        slots.beginBatch();
        try {
            // The other modes clamp input quantities to one in the change listener.
            if (logic.getMode() != EncodingMode.PROCESSING) logic.setMode(EncodingMode.PROCESSING);
            for (int i = 0; i < slots.size(); i++) {
                slots.setStack(i, i < encoded.size() ? encoded.get(i) : null);
            }
        } finally {
            slots.endBatch();
        }
        if (menu.getMode() != EncodingMode.PROCESSING) menu.setMode(EncodingMode.PROCESSING);
        menu.broadcastChanges();
    }

    private static AEItemKey concreteItem(Material material, KeyCounter inventory) {
        AEItemKey best = null;
        long stored = 0;
        for (var entry : inventory) {
            if (!(entry.getKey() instanceof AEItemKey item) || !material.matches(item.toStack())) continue;
            long amount = entry.getLongValue();
            if (amount > stored || amount == stored && best != null && item.getId().compareTo(best.getId()) < 0) {
                best = item;
                stored = amount;
            }
        }
        if (best != null) return best;
        return material.alternatives().stream().filter(material::matches)
            .min(Comparator.comparing(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem())))
            .map(AEItemKey::of).orElse(null);
    }
}
