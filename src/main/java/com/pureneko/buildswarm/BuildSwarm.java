package com.pureneko.buildswarm;

import com.mojang.logging.LogUtils;
import com.pureneko.buildswarm.data.StructureRecipe;
import com.pureneko.buildswarm.item.ConstructorRayItem;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.server.ServerEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import org.slf4j.Logger;

public final class BuildSwarm implements ModInitializer {
    public static final String ID = "buildswarm";
    public static final Logger LOG = LogUtils.getLogger();
    public static final Item DRONE = new Item(properties("swarm_drone"));
    public static final ConstructorRayItem RAY = new ConstructorRayItem(properties("constructor_ray").stacksTo(1).fireResistant());

    private static Item.Properties properties(String path) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id(path)));
    }
    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    @Override public void onInitialize() {
        Registry.register(BuiltInRegistries.ITEM, id("swarm_drone"), DRONE);
        Registry.register(BuiltInRegistries.ITEM, id("constructor_ray"), RAY);
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,id("main"),FabricCreativeModeTab.builder()
            .title(Component.translatable("buildswarm.creative_tab")).icon(() -> new ItemStack(RAY))
            .displayItems((p,out) -> { out.accept(RAY); out.accept(DRONE); }).build());
        StructureRecipe.register();
        Network.register();
        ServerEvents.register();
    }
}
