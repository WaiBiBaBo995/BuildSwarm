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
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

@Mod(BuildSwarm.ID)
public final class BuildSwarm {
    public static final String ID = "buildswarm";
    public static final Logger LOG = LogUtils.getLogger();
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, ID);
    public static final RegistryObject<Item> DRONE = ITEMS.register("swarm_drone", () -> new Item(new Item.Properties()));
    public static final RegistryObject<ConstructorRayItem> RAY = ITEMS.register("constructor_ray", () -> new ConstructorRayItem(new Item.Properties().stacksTo(1).fireResistant()));
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    static {
        TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("buildswarm.creative_tab"))
            .icon(() -> RAY.get().getDefaultInstance()).displayItems((p, out) -> { out.accept(RAY.get()); out.accept(DRONE.get()); }).build());
    }
    public BuildSwarm() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext container = ModLoadingContext.get();
        ITEMS.register(bus); TABS.register(bus);
        StructureRecipe.register(bus);
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        Network.register();
        MinecraftForge.EVENT_BUS.register(ServerEvents.class);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.AddReloadListenerEvent e) -> StructureCatalog.reload(e));
    }
    public static ResourceLocation id(String path) { return new ResourceLocation(ID, path); }
}
