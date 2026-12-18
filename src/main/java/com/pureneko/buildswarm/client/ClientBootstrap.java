package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.item.ConstructorRayItem;
import com.pureneko.buildswarm.network.Network;
import net.minecraft.client.*;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

public final class ClientBootstrap implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY=KeyMapping.Category.register(BuildSwarm.id("controls"));
    private record RayContext(boolean control,boolean cancel) implements KeyMappingContext {
        @Override public boolean isActive(Minecraft mc) {
            return mc.gui.screen()==null && ClientInput.holding() && (!control || mc.hasControlDown());
        }
        @Override public boolean conflicts(KeyMappingContext other) {
            // The ray handles its default right click before vanilla's use action.
            if(cancel&&other==KeyMappingContext.IN_GAME&&CANCEL.isDefault()) return false;
            return other instanceof RayContext || other==KeyMappingContext.IN_GAME || other==KeyMappingContext.ALL;
        }
    }
    private static final java.util.Map<KeyMapping,RayContext> contexts=new java.util.LinkedHashMap<>();
    public static final KeyMapping DEVELOPER=key("developer",InputConstants.UNKNOWN.getValue(),false);
    public static final KeyMapping CANCEL=key("cancel",InputConstants.Type.MOUSE,InputConstants.MOUSE_BUTTON_RIGHT,new RayContext(false,true));
    private static KeyMapping key(String name,int code,boolean control) {
        return key(name,InputConstants.Type.KEYBOARD,code,new RayContext(control,false));
    }
    private static KeyMapping key(String name,InputConstants.Type type,int code,RayContext context) {
        var binding = new KeyMapping("key.buildswarm."+name,type,code,CATEGORY);
        contexts.put(binding,context);
        return binding;
    }
    static boolean control(KeyMapping key) { return contexts.get(key).control(); }
    public static final KeyMapping LOCK=key("lock",InputConstants.KEY_H,false),MODE=key("mode",InputConstants.KEY_R,false),DEMOLISH=key("demolish",InputConstants.KEY_X,true),UNDO=key("undo",InputConstants.KEY_Z,true),COPY=key("copy",InputConstants.KEY_C,true),PASTE=key("paste",InputConstants.KEY_V,true);
    public static final KeyMapping UP=key("up",InputConstants.KEY_PAGEUP,false),DOWN=key("down",InputConstants.KEY_PAGEDOWN,false),FORWARD=key("forward",InputConstants.KEY_UP,false),BACK=key("back",InputConstants.KEY_DOWN,false),LEFT=key("left",InputConstants.KEY_LEFT,false),RIGHT=key("right",InputConstants.KEY_RIGHT,false);
    private record Demolishing() implements net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty {
        private static final com.mojang.serialization.MapCodec<Demolishing> CODEC=com.mojang.serialization.MapCodec.unit(new Demolishing());
        @Override public com.mojang.serialization.MapCodec<Demolishing> type() { return CODEC; }
        @Override public boolean get(net.minecraft.world.item.ItemStack stack,net.minecraft.client.multiplayer.ClientLevel level,
                                     net.minecraft.world.entity.LivingEntity owner,int seed,net.minecraft.world.item.ItemDisplayContext context) {
            return RaySwitch.redModel(owner,stack);
        }
    }
    @Override public void onInitializeClient() {
        ClientConfig.load();
        HologramRenderer.registerPipelines();
        Network.clientReceiver=ClientState::receive;
        Network.sender=ClientPlayNetworking::send;
        ClientPlayNetworking.registerGlobalReceiver(Network.Update.TYPE,(packet,ctx)->Network.receive(packet));
        ConstructorRayItem.openMenu=()->Minecraft.getInstance().gui.setScreen(new BuildScreen());
        contexts.forEach((key,context) -> KeyMappingHelper.registerKeyMapping(key,
            key==DEVELOPER ? KeyMappingContext.IN_GAME : context));
        ClientTickEvents.END_CLIENT_TICK.register(mc->ClientInput.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->ClientInput.logout());
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((mc,level)->ClientInput.changedDimension());
        ClientEntityEvents.ENTITY_UNLOAD.register((entity,level)->ClientInput.stopTracking(entity));
        ScreenEvents.AFTER_INIT.register((mc,screen,width,height)->ClientGui.install(screen));
        HudElementRegistry.addLast(BuildSwarm.id("tool_status"),ClientGui::status);
        HudElementRegistry.addLast(BuildSwarm.id("controls"),ClientGui::render);
        PictureInPictureRendererRegistry.register(context -> new ScenePreview.Renderer());
        LevelRenderEvents.COLLECT_SUBMITS.register(HologramRenderer::render);
        net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperties.ID_MAPPER
            .put(BuildSwarm.id("demolish"),Demolishing.CODEC);
    }
}
