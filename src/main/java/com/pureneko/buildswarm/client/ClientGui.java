package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.util.TagIO;
import com.mojang.blaze3d.platform.InputConstants;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.client.ControlHints.Hint;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

import static com.pureneko.buildswarm.client.SwarmUi.*;

@EventBusSubscriber(modid=BuildSwarm.ID,value=Dist.CLIENT)
public final class ClientGui {
    private static final Identifier SLOT_TEXTURE=Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final Identifier SLOT_BACKGROUND=Identifier.withDefaultNamespace("popup/background");
    private static final int SLOT_PITCH=20,SLOT_SIZE=18,PADDING=2;
    private static final Map<Integer,Screen> capturedClicks=new HashMap<>();
    private static Slot expanded;
    private static AbstractContainerScreen<?> expandedScreen;
    private static int slotX,slotY,slotWidth,slotHeight;
    private record Context(ClientState.Mode mode,boolean projecting,boolean locked,boolean batch,boolean started,int slot) {}
    private static Context lastContext;
    private static int statusWidth;
    private static final ControlHints timing=new ControlHints();

    static void operated() { timing.used(System.nanoTime()); }
    static void resetHints() { lastContext=null; }

    private static String label(String name,Object... args) {
        return Component.translatable("buildswarm.hud."+name,args).getString();
    }
    private static void binding(List<Hint> hints,KeyMapping binding,String action) {
        if(!binding.isUnbound()) hints.add(new Hint(binding.getTranslatedKeyMessage().getString().replace(" + ","+"),label(action)));
    }
    private static int cancelButton() {
        var binding=ClientBootstrap.CANCEL;
        return binding.getKeyModifier()==KeyModifier.NONE&&binding.getKey().getType()==InputConstants.Type.MOUSE
            ? binding.getKey().getValue() : -1;
    }
    private static void cancelHint(List<Hint> hints,int button) {
        String mouse=switch(button) {
            case GLFW.GLFW_MOUSE_BUTTON_LEFT -> "left";
            case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> "right";
            case GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> "middle";
            default -> null;
        };
        if(mouse!=null) hints.add(new Hint(label(mouse),label("cancel")));
        else binding(hints,ClientBootstrap.CANCEL,"cancel");
    }
    private static String keys(KeyMapping... mappings) {
        var result=new java.util.StringJoiner(" ");
        for(var mapping:mappings) if(!mapping.isUnbound()) {
            String name=mapping.getTranslatedKeyMessage().getString();
            if(mapping.isDefault()) name=switch(mapping.getKey().getValue()) {
                case GLFW.GLFW_KEY_LEFT -> "←";
                case GLFW.GLFW_KEY_RIGHT -> "→";
                case GLFW.GLFW_KEY_UP -> "↑";
                case GLFW.GLFW_KEY_DOWN -> "↓";
                case GLFW.GLFW_KEY_PAGE_UP -> "PgUp";
                case GLFW.GLFW_KEY_PAGE_DOWN -> "PgDn";
                default -> name;
            };
            result.add(name);
        }
        return result.toString();
    }
    private static List<Hint> controls(boolean projecting,boolean expanded) {
        var hints=new ArrayList<Hint>();
        String left=label("left"),right=label("right");
        int cancel=cancelButton();
        boolean cancelLeft=cancel==GLFW.GLFW_MOUSE_BUTTON_LEFT;
        switch(ClientState.mode) {
            case BUILD -> {
                if(projecting) {
                    boolean starting=ClientState.batch&&ClientState.batchStart==null;
                    if(!cancelLeft) hints.add(new Hint(left,label(starting?"start":"build")));
                    if(cancelLeft||(expanded&&!starting)) hints.add(new Hint("Alt+"+left,label(starting?"start":"repeat")));
                    cancelHint(hints,cancel);
                    boolean locked=ClientState.locked!=null;
                    if(!locked||expanded) hints.add(new Hint(label("wheel"),label("rotate")));
                    if(!expanded&&!locked) break;
                    binding(hints,ClientBootstrap.LOCK,locked?"unlock":"lock");
                    if(!expanded) break;
                    if(locked) {
                        String move=keys(ClientBootstrap.LEFT,ClientBootstrap.FORWARD,ClientBootstrap.BACK,ClientBootstrap.RIGHT);
                        String height=keys(ClientBootstrap.UP,ClientBootstrap.DOWN);
                        if(!move.isEmpty()) hints.add(new Hint(move,label("move")));
                        if(!height.isEmpty()) hints.add(new Hint(height,label("height")));
                    } else if(ClientState.batchStart==null) hints.add(new Hint("Ctrl",label("snap")));
                    hints.add(new Hint("Shift+"+right,label("menu")));
                } else {
                    hints.add(new Hint(expanded?"Shift+"+right:right,label("menu")));
                }
                if(expanded&&(!projecting||cancel!=GLFW.GLFW_MOUSE_BUTTON_MIDDLE)) hints.add(new Hint(label("middle"),label("pick")));
                if(expanded) hints.add(new Hint("Alt+"+label("wheel"),label("quick")));
            }
            case DEMOLISH -> {
                int count=ClientState.selection.size();
                if(!cancelLeft) hints.add(new Hint(left,count==0?label("hold"):label("group",count)));
                if(expanded||cancelLeft) hints.add(new Hint(Component.translatable("key.keyboard.left.control").getString()+"+"+left,label("select")));
                cancelHint(hints,cancel);
                if(expanded) hints.add(new Hint("Shift+"+right,label("menu")));
            }
            case COPY -> {
                hints.add(new Hint("Shift+"+left,label("corner_a")));
                hints.add(new Hint("Shift+"+right,label("corner_b")));
                binding(hints,ClientBootstrap.COPY,"save");
                cancelHint(hints,cancel);
            }
        }
        if(expanded) {
            if(ClientState.mode!=ClientState.Mode.COPY) binding(hints,ClientBootstrap.COPY,"copy");
            binding(hints,ClientBootstrap.PASTE,"paste");
            binding(hints,ClientBootstrap.UNDO,"undo");
        }
        if(ClientState.mode==ClientState.Mode.BUILD&&(expanded||!projecting)) {
            binding(hints,ClientBootstrap.DEMOLISH,"demo");
            binding(hints,ClientBootstrap.MODE,"mode");
        }
        return hints;
    }

    private static boolean visible(Minecraft mc) {
        return ClientInput.holding()&&!mc.options.hideGui&&mc.screen==null&&!mc.gui.getDebugOverlay().showDebugScreen();
    }

    private static void demolitionProgress(GuiGraphicsExtractor g) {
        var mc=Minecraft.getInstance();
        double betweenPackets=Math.min(2,(System.nanoTime()-ClientState.progressReceived)/50_000_000.0);
        float fraction=Math.max(ClientState.displayedProgress,(float)Math.min(0.99,(ClientState.progress+betweenPackets)/ClientState.total));
        ClientState.displayedProgress=fraction;

        // NeoForge has stacked hearts, armor, mount health and air by this layer.
        int base=Math.max(mc.gui.leftHeight,mc.gui.rightHeight);
        int center=g.guiWidth()/2,y=g.guiHeight()-base-12;
        var text=Component.translatable("buildswarm.demolishing",ClientState.demolitionCount);
        int w=Math.min(g.guiWidth()-16,Math.max(144,mc.font.width(text)+8)),x=center-w/2;
        statusWidth=w+6;
        g.fill(x-3,y-3,x+w+3,y+17,0xB010151B);
        g.centeredText(mc.font,text,center,y,TEXT);
        g.fill(x,y+11,x+w,y+15,LINE);
        g.fill(x,y+11,x+Math.round(w*fraction),y+15,RED);
        // Reserve space for the item name and action bar. Creative moves the name 14px down.
        mc.gui.leftHeight=mc.gui.rightHeight=base+26+(mc.gameMode.canHurtPlayer()?0:14);
    }

    static void status(GuiGraphicsExtractor g,DeltaTracker delta) {
        var mc=Minecraft.getInstance();
        if(!visible(mc)) return;
        if(ClientState.mode==ClientState.Mode.DEMOLISH&&ClientState.demolitionCount>0&&ClientState.total>0) {
            demolitionProgress(g);
            return;
        }
        String title=switch(ClientState.mode) {
            case BUILD -> Component.translatable(ClientState.batch?"buildswarm.batch":"buildswarm.single").getString();
            case DEMOLISH -> label("demo");
            case COPY -> label("copy");
        };
        String detail="";
        var parts=ClientState.parts();
        if(ClientState.mode==ClientState.Mode.BUILD&&!parts.isEmpty()) {
            int count=ClientInput.batchLayout()[2],blocks=0;
            for(var part:parts) blocks+=part.cells().size()*count;
            int drones=com.pureneko.buildswarm.util.Rules.drones(com.pureneko.buildswarm.data.Placement.droneWork(parts,blocks),Config.FREE_BLOCKS.get(),Config.BLOCKS_PER_DRONE.get());
            String locked=ClientState.locked==null?"":"  "+label("locked");
            detail=Component.translatable(mc.player.isCreative()?"buildswarm.preview_creative":"buildswarm.preview_status",count,blocks,drones,locked).getString();
        } else if(ClientState.developer) detail=Component.translatable("key.buildswarm.developer").getString();

        int base=Math.max(mc.gui.leftHeight,mc.gui.rightHeight);
        int width=mc.font.width(title)+(detail.isEmpty()?0:8+mc.font.width(detail));
        float scale=Math.min(1,(g.guiWidth()-16f)/width);
        statusWidth=Math.round(width*scale);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(Math.round((g.guiWidth()-width*scale)/2),g.guiHeight()-base);
        pose.scale(scale,scale);
        g.text(mc.font,title,0,0,ClientState.mode==ClientState.Mode.DEMOLISH?RED:CYAN);
        if(!detail.isEmpty()) g.text(mc.font,detail,mc.font.width(title)+8,0,0xFFFFFFFF);
        pose.popMatrix();
        // Reserve a row before vanilla draws the selected item name and action-bar message.
        mc.gui.leftHeight=mc.gui.rightHeight=base+12+(mc.gameMode.canHurtPlayer()?0:14);
    }

    public static void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var mc=Minecraft.getInstance();
        if(!visible(mc)) return;
        boolean projecting=ClientState.mode==ClientState.Mode.BUILD&&!ClientState.parts().isEmpty();
        var context=new Context(ClientState.mode,projecting,ClientState.locked!=null,ClientState.batch,
            ClientState.batchStart!=null,mc.player.getInventory().getSelectedSlot());
        long now=System.nanoTime();
        if(!context.equals(lastContext)) {
            lastContext=context;
            timing.enter(now);
        }
        ControlHints.draw(g,mc.font,controls(projecting,timing.expanded(now)),Math.max(mc.gui.leftHeight,mc.gui.rightHeight),statusWidth);
    }

    @SubscribeEvent public static void inventory(ScreenEvent.Render.Post event) {
        if(!(event.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        if(!overPopup(screen,event.getMouseX(),event.getMouseY())) {
            var hovered=screen.getHoveredSlot();
            if(hovered==null||!hovered.getItem().is(BuildSwarm.RAY)) { expanded=null; return; }
            expanded=hovered; expandedScreen=screen; int slots=visibleSlots(hovered);
            slotWidth=(Math.min(8,slots)-1)*SLOT_PITCH+SLOT_SIZE;
            slotHeight=((slots-1)/8)*SLOT_PITCH+SLOT_SIZE;
            slotX=Math.max(PADDING,Math.min(screen.width-slotWidth-PADDING,screen.getLeftPos()+hovered.x-1));
            slotY=Math.max(PADDING,screen.getTopPos()+hovered.y-1-slotHeight-2);
        }
        var g=event.getGuiGraphics(); g.pose().pushMatrix(); g.nextStratum();
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,SLOT_BACKGROUND,slotX-PADDING,slotY-PADDING,slotWidth+2*PADDING,slotHeight+2*PADDING);
        int[] drones=GunData.droneSlots(expanded.getItem());
        for(int i=0;i<visibleSlots(expanded);i++) {
            int x=slotX+i%8*SLOT_PITCH,y=slotY+i/8*SLOT_PITCH;
            g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,SLOT_TEXTURE,x,y,7,17,SLOT_SIZE,SLOT_SIZE,256,256);
            if(event.getMouseX()>=x&&event.getMouseX()<x+18&&event.getMouseY()>=y&&event.getMouseY()<y+18) g.fill(x+1,y+1,x+17,y+17,0x60FFFFFF);
            int amount=drones[i]; if(amount>0) { var stack=new ItemStack(BuildSwarm.DRONE.get(),amount); g.item(stack,x+1,y+1); g.itemDecorations(Minecraft.getInstance().font,stack,x+1,y+1); }
        }
        var carried=screen.getMenu().getCarried();
        int mouseX=event.getMouseX(),mouseY=event.getMouseY();
        if(!carried.isEmpty()&&mouseX+8>slotX-PADDING&&mouseX-8<slotX+slotWidth+PADDING
                &&mouseY+8>slotY-PADDING&&mouseY-8<slotY+slotHeight+PADDING) {
            // The panel renders above the container, so raise a carried item above the panel too.
            g.nextStratum();
            g.item(carried,mouseX-8,mouseY-8);
            g.itemDecorations(Minecraft.getInstance().font,carried,mouseX-8,mouseY-8);
        }
        g.pose().popMatrix();
    }
    private static int visibleSlots(Slot slot) {
        int[] amounts=GunData.droneSlots(slot.getItem());
        for(int i=amounts.length-1;i>=Config.DRONE_SLOTS.get();i--) if(amounts[i]>0) return i+1;
        return Config.DRONE_SLOTS.get();
    }
    private static boolean overPopup(Screen screen,double x,double y) {
        return expanded!=null&&expandedScreen==screen&&expanded.getItem().is(BuildSwarm.RAY)
            &&x>=slotX-PADDING&&x<slotX+slotWidth+PADDING&&y>=slotY-PADDING&&y<slotY+slotHeight+PADDING;
    }
    private static int droneSlotAt(double mouseX,double mouseY) {
        int x=(int)Math.floor(mouseX-slotX),y=(int)Math.floor(mouseY-slotY);
        if(x<0||y<0||x>=slotWidth||y>=slotHeight||x%SLOT_PITCH>=SLOT_SIZE||y%SLOT_PITCH>=SLOT_SIZE) return -1;
        int index=x/SLOT_PITCH+y/SLOT_PITCH*8;
        return index<visibleSlots(expanded)?index:-1;
    }
    @SubscribeEvent public static void inventoryTooltip(RenderTooltipEvent.Pre event) {
        if(overPopup(Minecraft.getInstance().screen,event.getX(),event.getY())) event.setCanceled(true);
    }
    @SubscribeEvent public static void inventoryClick(ScreenEvent.MouseButtonPressed.Pre event) {
        int button=event.getButton();
        capturedClicks.remove(button);
        var p=Minecraft.getInstance().player;
        if(!(event.getScreen() instanceof AbstractContainerScreen<?> screen)||p==null) return;
        var cursor=screen.getMenu().getCarried();
        boolean popup=overPopup(screen,event.getMouseX(),event.getMouseY());
        var slot=popup?expanded:screen.getHoveredSlot();
        if(!popup&&(button!=GLFW.GLFW_MOUSE_BUTTON_LEFT||!cursor.is(BuildSwarm.DRONE)||slot==null||!slot.getItem().is(BuildSwarm.RAY))) return;

        // Vanilla handles release and dragging separately, even when the press was canceled.
        capturedClicks.put(button,screen);
        event.setCanceled(true);
        int droneSlot=popup?droneSlotAt(event.getMouseX(),event.getMouseY()):-1;
        if(popup&&(droneSlot<0||(button!=GLFW.GLFW_MOUSE_BUTTON_LEFT&&button!=GLFW.GLFW_MOUSE_BUTTON_RIGHT)
            ||(!cursor.isEmpty()&&!cursor.is(BuildSwarm.DRONE)))) return;

        var out=Network.message("drone_click"); out.putInt("menu",p.containerMenu.containerId); out.putInt("slot",slot.index); out.putInt("button",button); out.putBoolean("shift",Minecraft.getInstance().hasShiftDown());
        out.putInt("droneSlot",droneSlot);
        if(screen instanceof CreativeModeInventoryScreen) {
            int index=-1; for(int i=0;i<p.getInventory().getContainerSize();i++) if(p.getInventory().getItem(i)==slot.getItem()) { index=i; break; }
            if(index<0) return; out.putInt("inventorySlot",index); if(!cursor.isEmpty()) out.put("creativeCursor",TagIO.save(cursor,p.registryAccess()));
        }
        Network.request(out);
    }
    @SubscribeEvent public static void inventoryDrag(ScreenEvent.MouseDragged.Pre event) {
        if(capturedClicks.get(event.getMouseButton())==event.getScreen()) event.setCanceled(true);
    }
    @SubscribeEvent public static void inventoryRelease(ScreenEvent.MouseButtonReleased.Pre event) {
        if(capturedClicks.remove(event.getButton(),event.getScreen())) event.setCanceled(true);
    }
    @SubscribeEvent public static void screenClosed(ScreenEvent.Closing event) {
        capturedClicks.values().removeIf(screen->screen==event.getScreen());
        if(expandedScreen==event.getScreen()) { expanded=null; expandedScreen=null; }
    }
}
