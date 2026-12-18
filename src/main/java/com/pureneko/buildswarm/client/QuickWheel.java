package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.QuickLayout;
import com.pureneko.buildswarm.network.Network;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

/** Selection stays local until Alt is released. In particular, hovering a bookmark never replaces a projection. */
public final class QuickWheel extends Screen implements ClientLibrary.Host {
    static QuickLayout layout=new QuickLayout();
    private static ClientLibrary index=new ClientLibrary();
    private static boolean ready;
    private static int sequence;
    private static long retry;
    private final long opened=System.nanoTime();
    private QuickDial dial;
    private int hover=-1;
    private Identifier waiting;
    private long deadline;

    QuickWheel() { super(tr("title")); }
    static Component tr(String key,Object... args) { return Component.translatable("buildswarm.quick."+key,args); }
    @Override public ClientLibrary library() { return index; }

    public static void reset() {
        layout=new QuickLayout();
        index=new ClientLibrary();
        note=null;
        ready=false;
        retry=0;
        sequence++;
    }

    static void prepare() {
        if(!ready&&ClientState.tick>=retry) {
            send("list",-1,-1,null);
            retry=ClientState.tick+60;
        }
    }
    static void menu(ClientLibrary library) {
        index=library;
        prepare();
    }
    /** Carry only thumbnail rows between screens, never an in-flight import/export or a full blueprint. */
    static void releaseIndex(ClientLibrary library) {
        if(index!=library) return;
        var rows=new ClientLibrary();
        rows.entries.putAll(library.entries);
        rows.revision=library.revision;
        index=rows;
    }
    private static void send(String action,int slot,int other,Identifier id) {
        var request=Network.message("quick_slots");
        request.putInt("request",++sequence);
        request.putString("action",action);
        request.putInt("page",layout.page());
        if(slot>=0) request.putInt("slot",slot);
        if(other>=0) request.putInt("other",other);
        if(id!=null) request.putString("id",id.toString());
        Network.request(request);
    }
    public static void receive(CompoundTag tag) {
        if(tag.getIntOr("request",0)!=sequence) return;
        layout=QuickLayout.load(tag);
        ready=true;
    }
    static void page(int target) {
        if(!ready||layout.page()==target) return;
        layout.page(target);
        ClientSound.click();
        send("page",-1,-1,null);
    }
    static void clearPage() {
        if(!ready) return;
        layout.clearPage(layout.page());
        send("clear_page",-1,-1,null);
    }
    static void swap(int first,int second) {
        if(!ready||first==second) return;
        layout.swap(first,second);
        ClientSound.click();
        send("swap",first,second,null);
    }
    static boolean bind(int slot,Definition entry) {
        if(!ready||entry!=null&&!entry.buildable()&&!index.entries.containsKey(entry.id())) return false;
        var id=entry==null?null:entry.id();
        layout.set(slot,id);
        ClientSound.click();
        send(id==null?"clear":"set",slot,-1,id);
        return true;
    }
    public static void add(Definition definition) {
        int slot=layout.firstFree();
        Component message;
        if(!ready) message=ClientLibrary.tr("loading");
        else if(slot<0) message=tr("full",layout.page()+1);
        else if(bind(slot,definition)) message=tr("added",layout.page()+1,slot%QuickLayout.SLOTS+1);
        else message=tr("missing");
        note=message;
        noteUntil=System.currentTimeMillis()+2200;
    }
    private static Component note;
    private static long noteUntil;
    static void notice(GuiGraphicsExtractor g,int x,int y,int width) {
        if(note==null||System.currentTimeMillis()>=noteUntil) return;
        var font=Minecraft.getInstance().font;
        var text=font.plainSubstrByWidth(note.getString(),width-12);
        int w=font.width(text)+12;
        g.pose().pushMatrix();
        g.nextStratum();
        SwarmUi.box(g,x+(width-w)/2,y,w,18,SwarmUi.DEEP,SwarmUi.CYAN);
        g.centeredText(font,text,x+width/2,y+5,SwarmUi.TEXT);
        g.pose().popMatrix();
    }

    static Definition resolve(Identifier id) {
        if(id==null) return null;
        var personal=index.entries.get(id);
        if(personal!=null) return personal.row();
        return ClientState.catalog.get(id);
    }
    static boolean available(Definition row) {
        return row!=null&&(row.buildable()||index.entries.containsKey(row.id()));
    }
    static Component name(Definition row) {
        return row==null?tr("missing"):index.title(row);
    }

    @Override protected void init() {
        if(dial!=null) dial.close();
        dial=QuickDial.overlay(width,height);
        var window=minecraft.getWindow();
        org.lwjgl.sdl.SDLMouse.SDL_WarpMouseInWindow(window.handle(),window.getScreenWidth()/2f,window.getScreenHeight()/2f);
        prepare();
        index.resolve(null);
        index.list();
    }

    @Override public void mouseMoved(double x,double y) {
        if(waiting==null) hover=dial.sector(x,y,false);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(waiting==null&&vertical!=0) hover=layout.step(hover,vertical>0?-1:1,id->available(resolve(id)));
        return true;
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick) {
        double x=event.x(),y=event.y(); int button=ClientInput.buttonIndex(event.button());
        int target=dial.tab(x,y);
        if(waiting==null&&button==0&&target>=0) { page(target); hover=-1; }
        return true;
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key=event.key();
        if(waiting==null&&key>=InputConstants.KEY_1&&key<=InputConstants.KEY_4) {
            page(key-InputConstants.KEY_1);
            hover=-1;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void tick() {
        if(!minecraft.isWindowActive()||!ClientInput.holding()||minecraft.player.isSpectator()
            ||ClientState.mode!=ClientState.Mode.BUILD||ClientState.pendingBuild!=0) { onClose(); return; }
        if(waiting==null) {
            if(minecraft.hasAltDown()) return;
            var id=hover<0?null:layout.get(layout.index(hover));
            var row=resolve(id);
            if(!available(row)) { onClose(); return; }
            if(!index.entries.containsKey(id)) {
                ClientState.select(row);
                ClientSound.click();
                onClose();
                return;
            }
            waiting=id;
            deadline=ClientState.tick+160;
        }
        var row=index.resolve(resolve(waiting));
        if(row!=null&&row.buildable()) {
            index.project(waiting);
            ClientSound.click();
        } else if(row==null||index.viewFailed()||ClientState.tick>deadline) {
            minecraft.gui.hud.setOverlayMessage(index.viewFailed()?index.viewStatus():tr("missing"),false);
            onClose();
        }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        if(com.pureneko.buildswarm.ClientConfig.UI_BLUR.get()) extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        float t=Math.clamp((System.nanoTime()-opened)/180_000_000f,0,1);
        dial.render(g,font,hover,1-(1-t)*(1-t)*(1-t));
        Component hint=waiting!=null||!ready?ClientLibrary.tr("loading"):tr("hint");
        int y=dial.tabBottom()+4;
        if(y+9<=height) g.centeredText(font,hint,width/2,y,SwarmUi.MUTED);
    }
    @Override public void removed() {
        if(dial!=null) dial.close();
        releaseIndex(index);
    }
    @Override public boolean isPauseScreen() { return false; }
}
