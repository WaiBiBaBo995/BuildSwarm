package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.network.Network;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import static com.pureneko.buildswarm.client.SwarmUi.*;

public final class BlueprintScreen extends Screen implements ClientLibrary.Host {
    private final ClientLibrary library=new ClientLibrary();
    @Override public ClientLibrary library() { return library; }
    private PreviewPane pane;
    private List<String> skippedIds;
    private int x,y,w,h,detailOffset;
    private boolean details;
    private Button gear;
    private Component blocks;

    private final List<Definition> parts;
    private final CompoundTag skipped;

    BlueprintScreen(List<Definition> parts,CompoundTag skipped) {
        super(Component.translatable("buildswarm.blueprint_saved"));
        this.parts=parts;
        this.skipped=skipped;
    }

    @Override protected void init() {
        w=Math.min(540,width-18); h=Math.min(410,height-14);
        x=(width-w)/2; y=(height-h)/2;
        int footer=y+h-27;
        skippedIds=skipped.keySet().stream().sorted().toList();
        if(skippedIds.isEmpty()) details=false;
        var previous=pane;
        pane=new PreviewPane(font,x+8,y+31,w-16,footer-y-37-(skippedIds.isEmpty()?0:22));
        pane.setMaterials(ClientLibrary.materials(parts));
        pane.restoreView(previous);
        blocks=Component.translatable("buildswarm.block_count",parts.stream().mapToInt(d->d.cells().size()).sum());
        detailOffset=Math.min(detailOffset,Math.max(0,skippedIds.size()-detailRows()));
        int doneWidth=Math.min(82,w/5),saveWidth=Math.min(150,w/3);
        var save=addRenderableWidget(button(x+8,footer,saveWidth,20,ClientLibrary.tr("save"),false,b->library.capture()));
        save.active=!parts.isEmpty();
        var paste=addRenderableWidget(button(x+13+saveWidth,footer,w-doneWidth-saveWidth-26,20,Component.translatable("buildswarm.paste"),true,b->{
            var request=Network.message("paste");
            request.putBoolean("confirm",true);
            Network.request(request);
        }));
        gear=addRenderableWidget(new EditorIcon(x+w-28,y+2,true,b->{
            if(ClientState.developer) minecraft.gui.setScreen(new StructureEditor(this,null,parts));
        }));
        gear.visible=ClientState.developer;
        gear.active=paste.active=!parts.isEmpty();
        if(!skippedIds.isEmpty()) {
            int count=skippedIds.stream().mapToInt(id->skipped.getIntOr(id,0)).sum();
            addRenderableWidget(button(x+8,footer-23,w-16,18,details?StructureEditor.tr("back_preview"):
                StructureEditor.tr("skipped",count),false,b->{
                    details=!details;
                    b.setMessage(details?StructureEditor.tr("back_preview"):StructureEditor.tr("skipped",count));
                }));
        }
        addRenderableWidget(button(x+w-8-doneWidth,footer,doneWidth,20,Component.translatable("gui.done"),false,b->onClose()));
    }

    private int detailRows() { return Math.max(1,(pane.viewHeight()-8)/13); }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        if(com.pureneko.buildswarm.ClientConfig.UI_BLUR.get()) extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        g.fill(0,0,width,height,0x5A070D13);
        window(g,font,x,y,w,h,title);
        gear.visible=ClientState.developer;
        int end=x+w-(gear.visible?35:8);
        if(x+38+font.width(title)+font.width(blocks)<end) right(g,font,blocks,end,y+8,CYAN);
        if(details) {
            int top=y+31;
            box(g,x+8,top,w-16,pane.viewHeight(),DEEP,LINE);
            for(int row=0;row<detailRows()&&detailOffset+row<skippedIds.size();row++) {
                var id=skippedIds.get(detailOffset+row);
                var block=BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
                var count=Component.literal("× "+skipped.getIntOr(id,0));
                String name=font.plainSubstrByWidth(block.getName().getString(),w-42-font.width(count));
                g.text(font,name,x+15,top+6+row*13,TEXT,false);
                right(g,font,count,x+w-15,top+6+row*13,AMBER);
            }
            right(g,font,Component.literal((detailOffset+1)+" – "+Math.min(skippedIds.size(),detailOffset+detailRows())
                +" / "+skippedIds.size()),x+w-8,top+pane.viewHeight()+4,MUTED);
        } else if(parts.isEmpty()) {
            viewport(g,x+8,y+31,w-16,pane.viewHeight());
            g.centeredText(font,StructureEditor.tr("empty"),width/2,y+27+pane.viewHeight()/2,AMBER);
        } else pane.renderScene(g,parts);
        if(!parts.isEmpty()) pane.renderTray(g,mx,my,false,true);
        super.extractRenderState(g,mx,my,partial);
        library.renderNotice(g,x+8,y+56,w-16);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick) {
        double mx=event.x(),my=event.y(); int button=ClientInput.buttonIndex(event.button());
        return button==0&&!parts.isEmpty()&&pane.clickMaterial(mx,my)||super.mouseClicked(event,doubleClick);
    }

    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy) {
        double x=event.x(),y=event.y(); int button=ClientInput.buttonIndex(event.button());
        return !details&&pane.drag(x,y,dx,dy,button)||super.mouseDragged(event,dx,dy);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(details&&pane.inView(x,y)) {
            detailOffset=Math.clamp(detailOffset-(int)Math.signum(vertical),0,Math.max(0,skippedIds.size()-detailRows()));
            return true;
        }
        return pane.scroll(x,y,vertical)||super.mouseScrolled(x,y,horizontal,vertical);
    }
    @Override public boolean isPauseScreen() { return false; }
}
