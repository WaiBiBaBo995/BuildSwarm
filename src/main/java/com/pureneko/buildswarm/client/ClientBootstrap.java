package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.item.ConstructorRayItem;
import com.pureneko.buildswarm.network.Network;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.Item;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.client.settings.*;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.input.Keyboard;

@Mod.EventBusSubscriber(modid=BuildSwarm.ID,value=Side.CLIENT)
public final class ClientBootstrap {
    // Forge increments a binding's pending press count even if nothing polls it that tick.
    // Ignore Ray shortcuts outside their context so an old Ctrl+Z cannot trigger on equip.
    private static final IKeyConflictContext HOLDING_RAY=new IKeyConflictContext() {
        public boolean isActive() { return KeyConflictContext.IN_GAME.isActive()&&ClientInput.holding(); }
        public boolean conflicts(IKeyConflictContext other) { return other==this||KeyConflictContext.IN_GAME.conflicts(other); }
    };
    public static final KeyBinding DEVELOPER=new KeyBinding("key.buildswarm.developer",KeyConflictContext.IN_GAME,
        Keyboard.KEY_NONE,"key.categories.buildswarm");
    private static KeyBinding key(String name,int code,boolean control) {
        return new KeyBinding("key.buildswarm."+name,HOLDING_RAY,control?KeyModifier.CONTROL:KeyModifier.NONE,code,"key.categories.buildswarm");
    }
    public static final KeyBinding CANCEL=new KeyBinding("key.buildswarm.cancel",HOLDING_RAY,-99,"key.categories.buildswarm") {
        // Forge dispatches a press to just one active binding. MouseEvent handles
        // our clicks first, so leave unhandled ones to vanilla (including use item).
        @Override public boolean isActiveAndMatches(int code) {
            return code>0&&super.isActiveAndMatches(code);
        }
    };
    public static final KeyBinding LOCK=key("lock",Keyboard.KEY_H,false),MODE=key("mode",Keyboard.KEY_R,false),DEMOLISH=key("demolish",Keyboard.KEY_X,true),UNDO=key("undo",Keyboard.KEY_Z,true),COPY=key("copy",Keyboard.KEY_C,true),PASTE=key("paste",Keyboard.KEY_V,true);
    public static final KeyBinding UP=key("up",Keyboard.KEY_PRIOR,false),DOWN=key("down",Keyboard.KEY_NEXT,false),FORWARD=key("forward",Keyboard.KEY_UP,false),BACK=key("back",Keyboard.KEY_DOWN,false),LEFT=key("left",Keyboard.KEY_LEFT,false),RIGHT=key("right",Keyboard.KEY_RIGHT,false);
    @SubscribeEvent public static void models(ModelRegistryEvent event) {
        for(Item item:new Item[]{BuildSwarm.RAY.get(),BuildSwarm.DRONE.get()})
            ModelLoader.setCustomModelResourceLocation(item,0,new ModelResourceLocation(item.getRegistryName(),"inventory"));
        BuildSwarm.RAY.get().addPropertyOverride(BuildSwarm.id("demolish"),
            (stack,world,entity)->RaySwitch.redModel(entity,stack)?1F:0F);
    }

    public static void init() {
        Network.clientReceiver=ClientState::receive;
        ConstructorRayItem.openMenu=()->Minecraft.getMinecraft().displayGuiScreen(new BuildScreen());
        for(KeyBinding binding:new KeyBinding[]{LOCK,MODE,DEMOLISH,UNDO,COPY,PASTE,CANCEL,UP,DOWN,FORWARD,BACK,LEFT,RIGHT,DEVELOPER})
            ClientRegistry.registerKeyBinding(binding);
    }
}
