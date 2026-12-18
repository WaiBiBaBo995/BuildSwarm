package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.Placement;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import java.util.Arrays;
import lombok.var;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.Loader;

import static com.pureneko.buildswarm.client.SwarmUi.*;

public final class BuildScreen extends SwarmScreen implements ClientLibrary.Host {
    private final ClientLibrary library;
    private ResourceLocation reveal;
    private Button rename,export,remove,capture,configure;
    private final ItemStack drone=new ItemStack(BuildSwarm.DRONE.get());
    private EditBox search;
    private ResourceLocation focusedId;
    private Definition displayed;
    private ITextComponent dimensions;
    private BuildStructureList structureList;
    private PreviewPane pane;
    private Button networkToggle,confirm,edit;
    private int toolbarX,toolbarEnd;
    private int openTicks,x,y,w,h,previewX,previewW,footer;

    public BuildScreen() { this(new ClientLibrary()); }
    BuildScreen(ClientLibrary library) { super(new TextComponentTranslation("buildswarm.menu")); this.library=library; }
    @Override public ClientLibrary library() { return library; }
    void reveal(ResourceLocation id) { reveal=id; }

    @Override protected void init() {
        w=Math.min(680,width-2*MathHelper.clamp(width/36,6,22));
        h=Math.min(430,height-2*MathHelper.clamp(height/28,5,16));
        x=(width-w)/2; y=(height-h)/2;
        int leftWidth=MathHelper.clamp(w/3,100,205),left=x+8,bodyY=y+31;
        footer=y+h-27;
        previewX=left+leftWidth+13;
        previewW=x+w-8-previewX;
        var previousList=structureList;
        var previousPane=pane;
        var previousId=focusedId;
        structureList=new BuildStructureList(left,bodyY+22,leftWidth,footer-bodyY-29);
        structureList.restore(previousList);
        pane=new PreviewPane(font,previewX,bodyY+22,previewW,footer-bodyY-29);
        displayed=null;
        String previousSearch=search==null||reveal!=null?"":search.getValue();
        search=addRenderableWidget(input(font,left,bodyY,leftWidth,18,new TextComponentTranslation("buildswarm.search")));
        search.setValue(previousSearch);
        initToolbar();
        int actionW=MathHelper.clamp((previewW-72)/3,36,58),end=previewX+previewW;
        rename=addRenderableWidget(button(end-actionW*3-6,bodyY,actionW,18,ClientLibrary.tr("rename"),false,b->manage("rename")));
        export=addRenderableWidget(button(end-actionW*2-3,bodyY,actionW,18,ClientLibrary.tr("export"),false,b->library.export(focusedId)));
        export.setTooltip((ClientLibrary.tr("export_hint")));
        remove=addRenderableWidget(button(end-actionW,bodyY,actionW,18,ClientLibrary.tr("remove"),false,b->manage("remove")));
        int configWidth=Math.min(previewW/2,96);
        configure=addRenderableWidget(button(end-configWidth,bodyY,configWidth,18,new TextComponentTranslation("buildswarm.variant.configure"),
            false,b->minecraft.displayGuiScreen(new MachineConfigScreen(this,focused()))));
        boolean hasAe=Loader.isModLoaded("appliedenergistics2");
        addRenderableWidget(button(left,footer,hasAe?leftWidth-26:leftWidth,20,new TextComponentTranslation("buildswarm.tasks"),
            false,b->minecraft.displayGuiScreen(new TaskScreen(this))));
        networkToggle=null;
        if(hasAe) {
            var icon=new ItemStack(Item.REGISTRY.getObject(new ResourceLocation("appliedenergistics2","wireless_terminal")));
            networkToggle=addRenderableWidget(new Button(left+leftWidth-21,footer,21,20,
                new TextComponentTranslation("buildswarm.ae.toggle"),b->toggleNetwork()) {
                @Override protected void renderWidget(GuiGraphics g,int mouseX,int mouseY,float partial) {
                    face(g,getX(),getY(),21,20,false,active,isHoveredOrFocused());
                    g.renderItem(icon,getX()+2,getY()+2);
                    if(ClientState.aeEnabled) g.fill(getX()+14,getY()+3,getX()+18,getY()+7,ClientState.aeConnected?CYAN:AMBER);
                }
            });
            requestNetworkStatus();
        }
        int doneWidth=MathHelper.clamp(previewW/3,45,80);
        confirm=addRenderableWidget(button(previewX,footer,previewW-doneWidth-5,20,new TextComponentTranslation("buildswarm.build"),true,b->{
            var focused=focused();
            if(library.entries.containsKey(focusedId)) library.project(focusedId);
            else if(focused!=null&&focused.buildable()) { ClientState.select(focused); onClose(); }
        }));
        addRenderableWidget(button(x+w-8-doneWidth,footer,doneWidth,20,new TextComponentTranslation("gui.done"),false,b->onClose()));
        if(focusedId==null) focusedId=ClientState.selected;
        edit=addRenderableWidget(new EditorIcon(x+w-28,pane.labelY(),false,b->{
            var entry=focused();
            if(ClientState.developer&&entry!=null) minecraft.displayGuiScreen(new StructureEditor(this,entry));
        }));
        QuickWheel.menu(library);
        library.list();
        if(reveal!=null) {
            focusedId=reveal;
            structureList.update("",library);
            structureList.reveal(reveal);
            reveal=null;
        }
        updateSelection();
        if(java.util.Objects.equals(previousId,focusedId)) pane.restoreView(previousPane);
        Network.request(Network.message("sync"));
    }

    private void initToolbar() {
        ITextComponent save=ClientLibrary.tr("capture"),code=ClientLibrary.tr("code_action");
        ITextComponent files=QuickWheel.tr("files"),wheel=QuickWheel.tr("title");
        int total=0;
        for(var label:Arrays.asList(save,code,files,wheel)) total+=TerminalAction.width(font.width(label));
        toolbarEnd=x+w-64;
        boolean labelled=toolbarEnd-total-6>=x+font.width(title)+38;
        toolbarX=toolbarEnd-(labelled?total:4*22)-6;
        capture=addRenderableWidget(new TerminalAction(toolbarX,y+3,TerminalAction.Icon.SAVE,save,
            ClientLibrary.tr("capture_hint"),labelled,b->library.capture()));
        capture.active=GunData.hasBlueprint(minecraft.player.getHeldItemMainhand());
        var paste=addRenderableWidget(new TerminalAction(capture.getX()+capture.getWidth()+2,y+3,TerminalAction.Icon.CODE,code,
            ClientLibrary.tr("import_hint"),labelled,b->minecraft.displayGuiScreen(new BlueprintImportScreen(this))));
        var external=addRenderableWidget(new TerminalAction(paste.getX()+paste.getWidth()+2,y+3,TerminalAction.Icon.FILES,files,
            QuickWheel.tr("files_hint"),labelled,b->minecraft.displayGuiScreen(new ExternalBlueprintScreen(this))));
        addRenderableWidget(new TerminalAction(external.getX()+external.getWidth()+2,y+3,TerminalAction.Icon.WHEEL,wheel,
            QuickWheel.tr("menu_hint"),labelled,b->minecraft.displayGuiScreen(new QuickEditor(this))));
    }

    private void manage(String operation) {
        var item=library.entries.get(focusedId);
        if(item!=null) minecraft.displayGuiScreen(new LibraryEditScreen(this,library,operation,focusedId,null,item.name(),Arrays.asList()));
    }

    private Definition focused() { return ClientState.catalog.get(focusedId); }

    private void updateSelection() {
        structureList.update(search.getValue(),library);
        var entry=library.resolve(structureList.visibleOrFirst(focusedId));
        // Browsing the catalog must never activate a projection before confirmation.
        if(entry!=null) focusedId=entry.id();
        if(entry!=displayed) {
            if(entry!=null) {
                var size=Placement.size(Arrays.asList(entry),0);
                dimensions=new TextComponentString(size.getX()+" × "+size.getY()+" × "+size.getZ());
                if(displayed!=null&&displayed.id().equals(entry.id())) pane.refreshMaterials(entry.materials());
                else pane.setMaterials(entry.materials());
                edit.setY(pane.labelY());
            }
            displayed=entry;
        }
        boolean personal=entry!=null&&library.entries.containsKey(entry.id());
        rename.visible=export.visible=remove.visible=personal;
        configure.visible=entry!=null&&!personal&&MachinePresets.isMek(entry.id());
        edit.visible=ClientState.developer&&entry!=null&&!personal;
        confirm.active=entry!=null&&entry.buildable();
    }

    private void toggleNetwork() {
        var request=Network.message("ae_toggle");
        request.setBoolean("enabled",!ClientState.aeEnabled);
        Network.request(request);
    }

    private void requestNetworkStatus() { Network.request(Network.message("ae_status")); }

    @Override public void tick() {
        capture.active=GunData.hasBlueprint(minecraft.player.getHeldItemMainhand());
        if(networkToggle!=null&&++openTicks%20==0) requestNetworkStatus();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if(ClientConfig.UI_BLUR.get()) renderBlurredBackground(partial);
        renderMenu(g,mx,my,partial);
    }

    void renderMenu(GuiGraphics g,int mx,int my,float partial) {
        updateSelection();
        g.fill(0,0,width,height,0x5A070D13);
        window(g,font,x,y,w,h,new TextComponentString(font.plainSubstrByWidth(title.getUnformattedText(),toolbarX-x-33)));
        g.fill(toolbarEnd+3,y+6,toolbarEnd+4,y+18,LINE);
        int end=x+w-8;
        ITextComponent count=new TextComponentString(String.valueOf(GunData.drones(minecraft.player.getHeldItemMainhand())));
        right(g,font,count,end,y+8,CYAN);
        int droneX=end-font.width(count)-19;
        g.renderItem(drone,droneX,y+4);
        var dev=new TextComponentTranslation("key.buildswarm.developer");
        if(ClientState.developer&&toolbarX-font.width(dev)>x+font.width(title)+48)
            right(g,font,dev,toolbarX-9,y+8,AMBER);
        g.fill(x+8,footer-5,end,footer-4,LINE);
        g.fill(previewX-7,y+31,previewX-6,footer-8,LINE);
        structureList.render(g,font,displayed,mx,my);
        if(displayed!=null) {
            String name=library.title(displayed).getUnformattedText();
            var blocks=new TextComponentTranslation("buildswarm.block_count",displayed.cells().size());
            int available=rename.visible?rename.getX()-previewX-4:configure.visible?configure.getX()-previewX-4:previewW-font.width(blocks)-10;
            if(!rename.visible&&!configure.visible) right(g,font,blocks,end,y+36,CYAN);
            if(!rename.visible&&!configure.visible&&available>font.width(name)+font.width(dimensions)+14) {
                right(g,font,dimensions,previewX+available,y+36,MUTED);
                available-=font.width(dimensions)+10;
            }
            g.drawString(font,font.plainSubstrByWidth(name,available),previewX,y+36,TEXT,false);
            if(font.width(name)>available&&mx>=previewX&&mx<previewX+available&&my>=y+31&&my<y+49)
                setTooltipForNextRenderPass(new TextComponentString(name));
            if(rename.visible&&!displayed.buildable()) {
                viewport(g,previewX,y+53,previewW,footer-y-61);
                g.drawWordWrap(font,library.viewStatus(),previewX+10,y+63,previewW-20,MUTED);
            } else {
                pane.renderScene(g,Arrays.asList(displayed));
                pane.renderTray(g,mx,my,edit.visible,displayed.buildable());
            }
        } else {
            viewport(g,previewX,y+53,previewW,footer-y-61);
            g.drawCenteredString(font,new TextComponentTranslation(search.getValue().trim().isEmpty()?
                "buildswarm.select_structure":"buildswarm.ui.no_match"),previewX+previewW/2,(y+53+footer)/2-8,MUTED);
        }
        if(networkToggle!=null) {
            String status=!ClientState.aeEnabled?"buildswarm.ae.off":ClientState.aeConnected?"buildswarm.ae.connected":"buildswarm.ae.no_connection";
            networkToggle.setTooltip((new TextComponentTranslation(status)
                .appendText("\n").appendSibling(new TextComponentTranslation("buildswarm.ae.requires_terminal"))));
        }
        for(var widget:renderables) widget.render(g,mx,my,partial);
        library.renderNotice(g,previewX,y+78,previewW);
        QuickWheel.notice(g,previewX,y+56,previewW);
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(button==1) {
            var row=structureList.entryAt(mx,my);
            if(row!=null) { QuickWheel.add(row); return true; }
        }
        if(button==0) {
            updateSelection();
            if(displayed!=null&&displayed.buildable()&&pane.clickMaterial(mx,my)) return true;
            if(structureList.click(mx,my,entry->{ focusedId=entry.id(); ClientSound.click(); })) {
                setFocused(null);
                updateSelection();
                return true;
            }
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        return button==0&&structureList.drag(my)||displayed!=null&&pane.drag(mx,my,dx,dy,button)
            ||super.mouseDragged(mx,my,button,dx,dy);
    }
    @Override public boolean mouseReleased(double mx,double my,int button) {
        return button==0&&structureList.release()||super.mouseReleased(mx,my,button);
    }
    @Override public boolean mouseScrolled(double mx,double my,double vertical) {
        return structureList.scroll(mx,my,vertical)||displayed!=null&&pane.scroll(mx,my,vertical)
            ||super.mouseScrolled(mx,my,vertical);
    }
    @Override public void removed() { QuickWheel.releaseIndex(library); super.removed(); }
    @Override public boolean isPauseScreen() { return false; }
}
