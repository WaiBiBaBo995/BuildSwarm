package com.pureneko.buildswarm;

import com.pureneko.buildswarm.item.ConstructorRayItem;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.server.ServerEvents;
import com.pureneko.buildswarm.data.StructureCatalog;
import com.pureneko.buildswarm.data.StructureRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredItem;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

@Mod(BuildSwarm.ID)
public final class BuildSwarm {
    public static final String ID = "buildswarm";
    public static final Logger LOG = LogUtils.getLogger();
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredItem<Item> DRONE = ITEMS.registerSimpleItem("swarm_drone");
    public static final DeferredItem<ConstructorRayItem> RAY = ITEMS.register("constructor_ray", () -> new ConstructorRayItem(new Item.Properties().stacksTo(1).fireResistant()));
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    static {
        TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("buildswarm.creative_tab"))
            .icon(() -> RAY.toStack()).displayItems((p, out) -> { out.accept(RAY); out.accept(DRONE); }).build());
    }
    public BuildSwarm(IEventBus bus, ModContainer container) {
        ITEMS.register(bus); TABS.register(bus);
        StructureRecipe.register(bus);
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        bus.addListener(Network::register);
        NeoForge.EVENT_BUS.register(ServerEvents.class);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.AddReloadListenerEvent e) -> StructureCatalog.reload(e));
    }
    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }
}
