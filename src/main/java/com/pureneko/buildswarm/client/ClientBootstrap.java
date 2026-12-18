package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.item.ConstructorRayItem;
import com.pureneko.buildswarm.network.Network;
import net.minecraft.client.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.settings.*;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid=BuildSwarm.ID,value=Dist.CLIENT)
public final class ClientBootstrap {
    private static final KeyMapping.Category CATEGORY=new KeyMapping.Category(BuildSwarm.id("controls"));
    // Never compete with vanilla Use when the ray has nothing to cancel.
    private static final IKeyConflictContext CANCEL_CONTEXT=new IKeyConflictContext() {
        @Override public boolean isActive() {
            return KeyConflictContext.IN_GAME.isActive()&&ClientInput.holding()&&ClientInput.canCancel();
        }
        @Override public boolean conflicts(IKeyConflictContext other) {
            return other==this||KeyConflictContext.IN_GAME.conflicts(other);
        }
    };
    public static final KeyMapping CANCEL=new KeyMapping("key.buildswarm.cancel",CANCEL_CONTEXT,KeyModifier.NONE,
        InputConstants.Type.MOUSE,GLFW.GLFW_MOUSE_BUTTON_RIGHT,CATEGORY);
    public static final KeyMapping DEVELOPER=key("developer",GLFW.GLFW_KEY_UNKNOWN,false);
    private static KeyMapping key(String name,int code,boolean control) { return new KeyMapping("key.buildswarm."+name,KeyConflictContext.IN_GAME,control?KeyModifier.CONTROL:KeyModifier.NONE,InputConstants.Type.KEYSYM,code,CATEGORY); }
    public static final KeyMapping LOCK=key("lock",GLFW.GLFW_KEY_H,false),MODE=key("mode",GLFW.GLFW_KEY_R,false),DEMOLISH=key("demolish",GLFW.GLFW_KEY_X,true),UNDO=key("undo",GLFW.GLFW_KEY_Z,true),COPY=key("copy",GLFW.GLFW_KEY_C,true),PASTE=key("paste",GLFW.GLFW_KEY_V,true);
    public static final KeyMapping UP=key("up",GLFW.GLFW_KEY_PAGE_UP,false),DOWN=key("down",GLFW.GLFW_KEY_PAGE_DOWN,false),FORWARD=key("forward",GLFW.GLFW_KEY_UP,false),BACK=key("back",GLFW.GLFW_KEY_DOWN,false),LEFT=key("left",GLFW.GLFW_KEY_LEFT,false),RIGHT=key("right",GLFW.GLFW_KEY_RIGHT,false);
    private record Demolishing() implements net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty {
        private static final com.mojang.serialization.MapCodec<Demolishing> CODEC=com.mojang.serialization.MapCodec.unit(new Demolishing());
        @Override public com.mojang.serialization.MapCodec<Demolishing> type() { return CODEC; }
        @Override public boolean get(net.minecraft.world.item.ItemStack stack,net.minecraft.client.multiplayer.ClientLevel level,
                                     net.minecraft.world.entity.LivingEntity owner,int seed,net.minecraft.world.item.ItemDisplayContext context) {
            return RaySwitch.redModel(owner,stack);
        }
    }
    @SubscribeEvent public static void properties(RegisterConditionalItemModelPropertyEvent event) {
        event.register(BuildSwarm.id("demolish"),Demolishing.CODEC);
    }
    @SubscribeEvent public static void pipelines(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(ModeWheelRender.PIPELINE);
        event.registerPipeline(ScanBeam.PIPELINE);
        HologramRenderer.registerPipelines(event);
    }
    @SubscribeEvent public static void previews(RegisterPictureInPictureRenderersEvent event) {
        event.register(ScenePreview.Frame.class,ScenePreview.Renderer::new);
    }
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(()->{
            Network.clientReceiver=ClientState::receive;
            ConstructorRayItem.openMenu=()->Minecraft.getInstance().setScreen(new BuildScreen());
        });
    }
    @SubscribeEvent public static void extensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new RaySwitch(),BuildSwarm.RAY.get());
    }
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) { event.registerCategory(CATEGORY); for(var k:new KeyMapping[]{LOCK,MODE,DEMOLISH,UNDO,COPY,PASTE,CANCEL,UP,DOWN,FORWARD,BACK,LEFT,RIGHT,DEVELOPER}) event.register(k); }
    @SubscribeEvent public static void hud(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.AIR_LEVEL,BuildSwarm.id("tool_status"),ClientGui::status);
        event.registerAboveAll(BuildSwarm.id("controls"),ClientGui::render);
    }
}
