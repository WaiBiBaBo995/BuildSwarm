package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.network.Network;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.opengl.GL11;

/** Only present during the isolated -Psmoke integrated-server test. */
@Mod.EventBusSubscriber(modid=BuildSwarm.ID,value=Side.CLIENT)
public final class ClientSmoke {
    private static BuildScreen menu;
    private static Screen pending;
    private static int step,frames,ticks;
    private static boolean captured,projecting,finished;

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||!Boolean.getBoolean("buildswarm.smoke")||finished||projecting) return;
        Minecraft mc=Minecraft.getMinecraft();
        if(mc.player==null||mc.world==null) return;
        if(menu==null) {
            if(mc.currentScreen!=null||!ClientInput.holding()) return;
            if(!ClientState.catalog.containsKey(BuildSwarm.id("platform"))) {
                if(ticks++%20==0) Network.request(Network.message("sync"));
                return;
            }
            // Legacy Item looks up the base translation key before appending ".name".
            for(ItemStack stack:new ItemStack[]{mc.player.getHeldItemMainhand(),new ItemStack(BuildSwarm.DRONE.get())}) {
                String name=stack.getDisplayName();
                if(name.endsWith(".name")||name.startsWith("item.buildswarm."))
                    throw new AssertionError("Broken translation: "+name);
            }
            menu=new BuildScreen();
            menu.reveal(BuildSwarm.id("platform"));
            show(mc,menu);
        } else if(captured) {
            switch(++step) {
                case 1: show(mc,new QuickEditor(menu)); break;
                case 2: show(mc,new ExternalBlueprintScreen(menu)); break;
                case 3: show(mc,new BlueprintImportScreen(menu)); break;
                default:
                    pending=null;
                    projecting=true;
                    frames=0;
                    mc.displayGuiScreen(null);
                    mc.player.rotationYaw=mc.player.prevRotationYaw=0;
                    mc.player.rotationPitch=mc.player.prevRotationPitch=14;
                    ClientState.select(ClientState.catalog.get(BuildSwarm.id("platform")));
                    ClientState.locked=mc.player.getPosition().south(6);
            }
        }
    }

    private static void show(Minecraft mc,Screen screen) {
        pending=screen;
        frames=0;
        captured=false;
        mc.displayGuiScreen(screen);
    }

    @SubscribeEvent public static void rendered(GuiScreenEvent.DrawScreenEvent.Post e) {
        if(finished||pending==null||captured||e.getGui()!=pending||++frames<2) return;
        Minecraft mc=Minecraft.getMinecraft();
        int glError=GL11.glGetError();
        if(glError!=GL11.GL_NO_ERROR||pending.renderables.isEmpty())
            throw new AssertionError("GUI failed: "+pending.getClass().getSimpleName()+", GL error "+glError);
        capture(mc,pending.getClass().getSimpleName());
        captured=true;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void overlay(RenderGameOverlayEvent.Post event) {
        if(!projecting||finished||event.getType()!=RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc=Minecraft.getMinecraft();
        if(mc.currentScreen!=null||!ClientInput.holding()||ClientState.origin==null||ClientState.parts().isEmpty()) return;
        if(++frames<4) return;
        capture(mc,"Projection");
        // Exercise the Alt-wheel renderer with a local slot without synthesizing a physical Alt press.
        int slot=QuickWheel.layout.index(0);
        net.minecraft.util.ResourceLocation old=QuickWheel.layout.get(slot);
        QuickWheel.layout.set(slot,BuildSwarm.id("platform"));
        try(QuickDial dial=QuickDial.overlay(event.getResolution().getScaledWidth(),event.getResolution().getScaledHeight())) {
            dial.render(new GuiGraphics(),Font.DEFAULT,0,1);
            capture(mc,"QuickWheel");
        } finally {
            QuickWheel.layout.set(slot,old);
        }
        finished=true;
        ClientState.clearProjection();
        BuildSwarm.LOG.info("BUILDSWARM_CLIENT_OK terminal, wheel editor, file picker, code import, projection and quick wheel rendered");
    }

    private static void capture(Minecraft mc,String name) {
        int errorCode=GL11.glGetError();
        if(errorCode!=GL11.GL_NO_ERROR) throw new AssertionError(name+" GL error "+errorCode);
        try {
            File out=new File(mc.gameDir,"smoke-"+name+".png");
            ImageIO.write(ScreenShotHelper.createScreenshot(mc.displayWidth,mc.displayHeight,mc.getFramebuffer()),"png",out);
        } catch(IOException error) { throw new AssertionError(error); }
    }
}
