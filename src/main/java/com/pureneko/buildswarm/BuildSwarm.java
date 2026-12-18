package com.pureneko.buildswarm;

import com.pureneko.buildswarm.data.StructureCatalog;
import com.pureneko.buildswarm.item.ConstructorRayItem;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.server.ServerEvents;
import java.util.function.Supplier;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.*;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.apache.logging.log4j.*;

@Mod(modid=BuildSwarm.ID, name="BuildSwarm", version="1.1.1", acceptedMinecraftVersions="[1.12.2]", acceptableRemoteVersions="[1.1.1]")
@Mod.EventBusSubscriber(modid=BuildSwarm.ID)
public final class BuildSwarm {
    public static final String ID="buildswarm";
    public static final Logger LOG=LogManager.getLogger(ID);
    private static final CreativeTabs TAB=new CreativeTabs(ID) {
        @Override public ItemStack createIcon() { return new ItemStack(RAY.get()); }
    };
    private static final ConstructorRayItem RAY_ITEM=new ConstructorRayItem();
    private static final Item DRONE_ITEM=new Item();
    public static final Supplier<ConstructorRayItem> RAY=()->RAY_ITEM;
    public static final Supplier<Item> DRONE=()->DRONE_ITEM;

    @SubscribeEvent
    public static void items(RegistryEvent.Register<Item> event) {
        event.getRegistry().registerAll(
            RAY.get().setRegistryName(id("constructor_ray")).setTranslationKey("buildswarm.constructor_ray").setCreativeTab(TAB),
            DRONE.get().setRegistryName(id("swarm_drone")).setTranslationKey("buildswarm.swarm_drone").setCreativeTab(TAB));
    }

    @Mod.EventHandler public void preInit(FMLPreInitializationEvent event) {
        Config.load(event.getSuggestedConfigurationFile());
        if(event.getSide().isClient()) ClientConfig.load(event.getModConfigurationDirectory());
        Network.register();
    }
    @Mod.EventHandler public void init(FMLInitializationEvent event) {
        ServerEvents.init();
        if(event.getSide().isClient()) com.pureneko.buildswarm.client.ClientBootstrap.init();
    }
    @Mod.EventHandler public void starting(FMLServerStartingEvent event) { StructureCatalog.reload(event.getServer()); }

    public static ResourceLocation id(String path) { return new ResourceLocation(ID,path); }
    public static ResourceLocation parse(String value) {
        if(value==null||value.length()>512||!value.matches("(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+")||value.contains("..")) return null;
        int colon=value.indexOf(':');
        return colon<0 ? new ResourceLocation(value) : new ResourceLocation(value.substring(0,colon),value.substring(colon+1));
    }
    public static ResourceLocation requireId(String text) {
        ResourceLocation id=parse(text);
        if(id==null) throw new IllegalArgumentException("Invalid resource ID "+text);
        return id;
    }
}
