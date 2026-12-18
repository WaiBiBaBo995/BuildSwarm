package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.client.ControlHints.Hint;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.var;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.client.GuiIngameForge;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import static com.pureneko.buildswarm.client.SwarmUi.*;

@EventBusSubscriber(modid=BuildSwarm.ID,value=Side.CLIENT)
public final class ClientGui {
    private static final int SLOT_PITCH=20,SLOT_SIZE=18,PADDING=2;
    private static final Map<Integer,GuiScreen> capturedClicks=new HashMap<>();
    private static Slot expanded;
    private static GuiContainer expandedScreen;
    private static int slotX,slotY,slotWidth,slotHeight;
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Context {
        ClientState.Mode mode;
        boolean projecting;
        boolean locked;
        boolean batch;
        boolean started;
        int slot;
    }
    private static Context lastContext;
    private static int statusWidth, statusBottom;
    private static final ControlHints timing=new ControlHints();

    static void operated() { timing.used(System.nanoTime()); }
    static void resetHints() { lastContext=null; }

    private static String label(String name,Object... args) {
        return new TextComponentTranslation("buildswarm.hud."+name,args).getUnformattedText();
    }
    private static void binding(List<Hint> hints,KeyBinding binding,String action) {
        if(binding.getKeyCode()!=0) hints.add(new Hint(binding.getDisplayName().replace(" + ","+"),label(action)));
    }
    private static String keys(KeyBinding... mappings) {
        var result=new java.util.StringJoiner(" ");
        for(var mapping:mappings) if(mapping.getKeyCode()!=0) {
            String name=mapping.getDisplayName();
            if(mapping.getKeyCode()==mapping.getKeyCodeDefault()) switch(mapping.getKeyCode()) {
                case Keyboard.KEY_LEFT: name="←"; break;
                case Keyboard.KEY_RIGHT: name="→"; break;
                case Keyboard.KEY_UP: name="↑"; break;
                case Keyboard.KEY_DOWN: name="↓"; break;
                case Keyboard.KEY_PRIOR: name="PgUp"; break;
                case Keyboard.KEY_NEXT: name="PgDn"; break;
                default: break;
            };
            result.add(name);
        }
        return result.toString();
    }
    private static void cancelHint(List<Hint> hints,int button) {
        if(button>=0&&button<=2) {
            hints.add(new Hint(label(button==0?"left":button==1?"right":"middle"),label("cancel")));
        } else binding(hints,ClientBootstrap.CANCEL,"cancel");
    }
    static List<Hint> controls(boolean projecting,boolean expanded,boolean drone) {
        var hints=new ArrayList<Hint>();
        String left=label("left"),right=label("right");
        var cancel=ClientBootstrap.CANCEL;
        int button=cancel.getKeyCode()<0&&cancel.getKeyModifier()==KeyModifier.NONE?cancel.getKeyCode()+100:-1;
        switch(ClientState.mode) {
            case BUILD: {
                if(projecting) {
                    boolean starting=ClientState.batch&&ClientState.batchStart==null;
                    if(button!=0) hints.add(new Hint(left,label(starting?"start":"build")));
                    if(button==0||expanded&&!starting) hints.add(new Hint("Alt+"+left,label(starting?"start":"repeat")));
                    if(!drone||cancel.getKeyCode()!=-99) cancelHint(hints,button);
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
                if(expanded&&(!projecting||button!=2)) hints.add(new Hint(label("middle"),label("pick")));
                if(expanded) hints.add(new Hint("Alt+"+label("wheel"),label("quick")));
                break;
            }
            case DEMOLISH: {
                int count=ClientState.selection.size();
                if(button!=0) hints.add(new Hint(left,count==0?label("hold"):label("group",count)));
                if(expanded||button==0) hints.add(new Hint("Ctrl+"+left,label("select")));
                cancelHint(hints,button);
                if(expanded) hints.add(new Hint("Shift+"+right,label("menu")));
                break;
            }
            case COPY: {
                hints.add(new Hint("Shift+"+left,label("corner_a")));
                hints.add(new Hint("Shift+"+right,label("corner_b")));
                binding(hints,ClientBootstrap.COPY,"save");
                cancelHint(hints,button);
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
        return ClientInput.holding()&&!mc.gameSettings.hideGUI&&mc.currentScreen==null&&!mc.gameSettings.showDebugInfo;
    }

    // Forge 1.12 draws the item name at height-59 and the action bar at height-72.
    // Post(ALL) runs after both. Keep our text above them even on a single row of hearts.
    private static int hudBase() {
        return Math.max(86, Math.max(GuiIngameForge.left_height,GuiIngameForge.right_height)+10);
    }

    private static void demolitionProgress(GuiGraphics g) {
        double betweenPackets=Math.min(2,(System.nanoTime()-ClientState.progressReceived)/50_000_000.0);
        float fraction=Math.max(ClientState.displayedProgress,(float)Math.min(0.99,(ClientState.progress+betweenPackets)/ClientState.total));
        ClientState.displayedProgress=fraction;

        // MinecraftForge has stacked hearts, armor, mount health and air by this layer.
        int base=hudBase();
        int center=g.guiWidth()/2,y=g.guiHeight()-base-12;
        var text=new TextComponentTranslation("buildswarm.demolishing",ClientState.demolitionCount);
        int w=Math.min(g.guiWidth()-16,Math.max(144,Font.DEFAULT.width(text)+8)),x=center-w/2;
        statusWidth=w+6;
        g.fill(x-3,y-3,x+w+3,y+17,0xB010151B);
        g.drawCenteredString(Font.DEFAULT,text,center,y,TEXT);
        g.fill(x,y+11,x+w,y+15,LINE);
        g.fill(x,y+11,x+Math.round(w*fraction),y+15,RED);
        statusBottom=base+19;
    }

    static void status(GuiGraphics g) {
        var mc=Minecraft.getMinecraft();
        if(!visible(mc)) return;
        if(ClientState.mode==ClientState.Mode.DEMOLISH&&ClientState.demolitionCount>0&&ClientState.total>0) {
            demolitionProgress(g);
            return;
        }
        String title=ClientState.mode==ClientState.Mode.BUILD?
            new TextComponentTranslation(ClientState.batch?"buildswarm.batch":"buildswarm.single").getUnformattedText()
            :label(ClientState.mode==ClientState.Mode.DEMOLISH?"demo":"copy");
        String detail="";
        var parts=ClientState.parts();
        if(ClientState.mode==ClientState.Mode.BUILD&&!parts.isEmpty()) {
            int count=ClientInput.batchLayout()[2],blocks=0;
            for(var part:parts) blocks+=part.cells().size()*count;
            int drones=com.pureneko.buildswarm.util.Rules.drones(com.pureneko.buildswarm.data.Placement.droneWork(parts,blocks),Config.FREE_BLOCKS.get(),Config.BLOCKS_PER_DRONE.get());
            String locked=ClientState.locked==null?"":"  "+label("locked");
            detail=new TextComponentTranslation(mc.player.capabilities.isCreativeMode?"buildswarm.preview_creative":"buildswarm.preview_status",count,blocks,drones,locked).getUnformattedText();
        } else if(ClientState.developer) detail=new TextComponentTranslation("key.buildswarm.developer").getUnformattedText();

        int base=hudBase();
        int width=Font.DEFAULT.width(title)+(detail.isEmpty()?0:8+Font.DEFAULT.width(detail));
        float scale=Math.min(1,(g.guiWidth()-16f)/width);
        statusWidth=Math.round(width*scale);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(Math.round((g.guiWidth()-width*scale)/2),g.guiHeight()-base,0);
        pose.scale(scale,scale,1);
        g.drawString(Font.DEFAULT,title,0,0,ClientState.mode==ClientState.Mode.DEMOLISH?RED:CYAN);
        if(!detail.isEmpty()) g.drawString(Font.DEFAULT,detail,Font.DEFAULT.width(title)+8,0,0xFFFFFFFF);
        pose.popPose();
        statusBottom=base+5;
    }

    public static void render(GuiGraphics g) {
        var mc=Minecraft.getMinecraft();
        if(!visible(mc)) return;
        boolean projecting=ClientState.mode==ClientState.Mode.BUILD&&!ClientState.parts().isEmpty();
        var context=new Context(ClientState.mode,projecting,ClientState.locked!=null,ClientState.batch,
            ClientState.batchStart!=null,mc.player.inventory.currentItem);
        long now=System.nanoTime();
        if(!context.equals(lastContext)) {
            lastContext=context;
            timing.enter(now);
        }
        boolean drone=mc.player.getHeldItemOffhand().getItem()==BuildSwarm.DRONE.get();
        ControlHints.draw(g,Font.DEFAULT,controls(projecting,timing.expanded(now),drone),statusBottom,statusWidth);
    }

    @SubscribeEvent public static void hud(RenderGameOverlayEvent.Post event) {
        if(event.getType()!=RenderGameOverlayEvent.ElementType.ALL) return;
        GuiGraphics g=new GuiGraphics();
        GlStateManager.disableDepth();
        status(g);
        render(g);
        GlStateManager.enableDepth();
        g.flush();
    }

    @SubscribeEvent public static void inventory(GuiScreenEvent.DrawScreenEvent.Post event) {
        if(!(event.getGui() instanceof GuiContainer)) return;
        GuiContainer screen=(GuiContainer)event.getGui();
        if(!overPopup(screen,event.getMouseX(),event.getMouseY())) {
            var hovered=screen.getSlotUnderMouse();
            if(hovered==null||hovered.getStack().getItem()!=BuildSwarm.RAY.get()) { expanded=null; return; }
            expanded=hovered; expandedScreen=screen; int slots=visibleSlots(hovered);
            slotWidth=(Math.min(8,slots)-1)*SLOT_PITCH+SLOT_SIZE;
            slotHeight=((slots-1)/8)*SLOT_PITCH+SLOT_SIZE;
            slotX=Math.max(PADDING,Math.min(screen.width-slotWidth-PADDING,screen.getGuiLeft()+hovered.xPos-1));
            slotY=Math.max(PADDING,screen.getGuiTop()+hovered.yPos-1-slotHeight-2);
        }
        var g=new GuiGraphics(); g.pose().pushPose(); g.pose().translate(0,0,450);
        SwarmUi.box(g,slotX-PADDING,slotY-PADDING,slotWidth+2*PADDING,slotHeight+2*PADDING,SwarmUi.PANEL,SwarmUi.LINE);
        int[] drones=GunData.droneSlots(expanded.getStack());
        for(int i=0;i<visibleSlots(expanded);i++) {
            int x=slotX+i%8*SLOT_PITCH,y=slotY+i/8*SLOT_PITCH;
            SwarmUi.box(g,x,y,SLOT_SIZE,SLOT_SIZE,SwarmUi.DEEP,SwarmUi.LINE);
            if(event.getMouseX()>=x&&event.getMouseX()<x+18&&event.getMouseY()>=y&&event.getMouseY()<y+18) g.fill(x+1,y+1,x+17,y+17,0x60FFFFFF);
            int amount=drones[i]; if(amount>0) { var stack=new ItemStack(BuildSwarm.DRONE.get(),amount); g.renderItem(stack,x+1,y+1); g.renderItemDecorations(Font.DEFAULT,stack,x+1,y+1); }
        }
        var carried=Minecraft.getMinecraft().player.inventory.getItemStack();
        int mouseX=event.getMouseX(),mouseY=event.getMouseY();
        if(!carried.isEmpty()&&mouseX+8>slotX-PADDING&&mouseX-8<slotX+slotWidth+PADDING
                &&mouseY+8>slotY-PADDING&&mouseY-8<slotY+slotHeight+PADDING) {
            // The panel renders above the container, so raise a carried item above the panel too.
            g.pose().translate(0,0,200);
            g.renderItem(carried,mouseX-8,mouseY-8);
            g.renderItemDecorations(Font.DEFAULT,carried,mouseX-8,mouseY-8);
        }
        g.pose().popPose();
    }
    private static int visibleSlots(Slot slot) {
        int[] amounts=GunData.droneSlots(slot.getStack());
        for(int i=amounts.length-1;i>=Config.DRONE_SLOTS.get();i--) if(amounts[i]>0) return i+1;
        return Config.DRONE_SLOTS.get();
    }
    private static boolean overPopup(GuiScreen screen,double x,double y) {
        return expanded!=null&&expandedScreen==screen&&expanded.getStack().getItem()==BuildSwarm.RAY.get()
            &&x>=slotX-PADDING&&x<slotX+slotWidth+PADDING&&y>=slotY-PADDING&&y<slotY+slotHeight+PADDING;
    }
    private static int droneSlotAt(double mouseX,double mouseY) {
        int x=(int)Math.floor(mouseX-slotX),y=(int)Math.floor(mouseY-slotY);
        if(x<0||y<0||x>=slotWidth||y>=slotHeight||x%SLOT_PITCH>=SLOT_SIZE||y%SLOT_PITCH>=SLOT_SIZE) return -1;
        int index=x/SLOT_PITCH+y/SLOT_PITCH*8;
        return index<visibleSlots(expanded)?index:-1;
    }
    @SubscribeEvent public static void inventoryTooltip(RenderTooltipEvent.Pre event) {
        if(overPopup(Minecraft.getMinecraft().currentScreen,event.getX(),event.getY())) event.setCanceled(true);
    }
    @SubscribeEvent public static void inventoryClick(GuiScreenEvent.MouseInputEvent.Pre event) {
        int button=Mouse.getEventButton();
        if(button<0) {
            if(capturedClicks.containsValue(event.getGui())&&Mouse.getEventDWheel()==0) event.setCanceled(true);
            return;
        }
        if(!Mouse.getEventButtonState()) {
            if(capturedClicks.remove(button,event.getGui())) event.setCanceled(true);
            return;
        }
        capturedClicks.remove(button);
        var p=Minecraft.getMinecraft().player;
        if(!(event.getGui() instanceof GuiContainer)||p==null) return;
        GuiContainer screen=(GuiContainer)event.getGui();
        Minecraft mc=Minecraft.getMinecraft();
        int mx=Mouse.getEventX()*screen.width/mc.displayWidth;
        int my=screen.height-Mouse.getEventY()*screen.height/mc.displayHeight-1;
        var cursor=p.inventory.getItemStack();
        boolean popup=overPopup(screen,mx,my);
        var slot=popup?expanded:screen.getSlotUnderMouse();
        if(!popup&&(button!=0||cursor.getItem()!=BuildSwarm.DRONE.get()||slot==null||slot.getStack().getItem()!=BuildSwarm.RAY.get())) return;

        // Vanilla handles release and dragging separately, even when the press was canceled.
        capturedClicks.put(button,screen);
        event.setCanceled(true);
        int droneSlot=popup?droneSlotAt(mx,my):-1;
        if(popup&&(droneSlot<0||(button!=0&&button!=1)
            ||(!cursor.isEmpty()&&cursor.getItem()!=BuildSwarm.DRONE.get()))) return;

        var out=Network.message("drone_click"); out.setInteger("menu",p.openContainer.windowId); out.setInteger("slot",slot.slotNumber); out.setInteger("button",button); out.setBoolean("shift",Screen.hasShiftDown());
        out.setInteger("droneSlot",droneSlot);
        if(screen instanceof GuiContainerCreative) {
            int index=-1; for(int i=0;i<p.inventory.getSizeInventory();i++) if(p.inventory.getStackInSlot(i)==slot.getStack()) { index=i; break; }
            if(index<0) return; out.setInteger("inventorySlot",index); if(!cursor.isEmpty()) out.setTag("creativeCursor",cursor.writeToNBT(new NBTTagCompound()));
        }
        Network.request(out);
    }
    @SubscribeEvent public static void screenOpened(GuiOpenEvent event) {
        capturedClicks.clear();
        expanded=null;
        expandedScreen=null;
    }
}
