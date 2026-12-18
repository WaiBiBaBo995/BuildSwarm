package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.item.ConstructorRayItem;
import com.pureneko.buildswarm.network.Network;
import net.minecraft.client.*;
import net.minecraft.client.renderer.item.ItemProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.settings.*;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid=BuildSwarm.ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ClientBootstrap {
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
        InputConstants.Type.MOUSE,GLFW.GLFW_MOUSE_BUTTON_RIGHT,"key.categories.buildswarm");
    public static final KeyMapping DEVELOPER=key("developer",GLFW.GLFW_KEY_UNKNOWN,false);
    private static KeyMapping key(String name,int code,boolean control) { return new KeyMapping("key.buildswarm."+name,KeyConflictContext.IN_GAME,control?KeyModifier.CONTROL:KeyModifier.NONE,InputConstants.Type.KEYSYM,code,"key.categories.buildswarm"); }
    public static final KeyMapping LOCK=key("lock",GLFW.GLFW_KEY_H,false),MODE=key("mode",GLFW.GLFW_KEY_R,false),DEMOLISH=key("demolish",GLFW.GLFW_KEY_X,true),UNDO=key("undo",GLFW.GLFW_KEY_Z,true),COPY=key("copy",GLFW.GLFW_KEY_C,true),PASTE=key("paste",GLFW.GLFW_KEY_V,true);
    public static final KeyMapping UP=key("up",GLFW.GLFW_KEY_PAGE_UP,false),DOWN=key("down",GLFW.GLFW_KEY_PAGE_DOWN,false),FORWARD=key("forward",GLFW.GLFW_KEY_UP,false),BACK=key("back",GLFW.GLFW_KEY_DOWN,false),LEFT=key("left",GLFW.GLFW_KEY_LEFT,false),RIGHT=key("right",GLFW.GLFW_KEY_RIGHT,false);
    @SubscribeEvent public static void shaders(RegisterShadersEvent event) throws java.io.IOException {
        var shader = new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(), BuildSwarm.id("mode_wheel"),
            com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX);
        event.registerShader(shader, loaded -> ModeWheelRender.shader = loaded);
        var scan=new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(), BuildSwarm.id("scan_beam"),
            com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        event.registerShader(scan, loaded -> ScanBeam.shader=loaded);
    }
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(()->{
            Network.clientReceiver=ClientState::receive;
            ConstructorRayItem.openMenu=()->Minecraft.getInstance().setScreen(new BuildScreen());
            // The hotbar and hand render the same stack. Identical spare tools must keep the build model.
            ItemProperties.register(BuildSwarm.RAY.get(),BuildSwarm.id("demolish"),(stack,level,entity,seed)->
                RaySwitch.redModel(entity,stack)?1.0F:0.0F);
        });
    }
    @SubscribeEvent public static void extensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new RaySwitch(),BuildSwarm.RAY.get());
    }
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) { for(var k:new KeyMapping[]{LOCK,MODE,DEMOLISH,UNDO,COPY,PASTE,CANCEL,UP,DOWN,FORWARD,BACK,LEFT,RIGHT,DEVELOPER}) event.register(k); }
    @SubscribeEvent public static void hud(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.AIR_LEVEL,BuildSwarm.id("tool_status"),ClientGui::status);
        event.registerAboveAll(BuildSwarm.id("controls"),ClientGui::render);
    }
}
