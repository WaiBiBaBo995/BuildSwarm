package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.network.Network;
import java.util.List;
import java.util.stream.Collectors;
import lombok.var;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;

import static com.pureneko.buildswarm.client.SwarmUi.*;

public final class BlueprintScreen extends SwarmScreen implements ClientLibrary.Host {
    private final ClientLibrary library=new ClientLibrary();
    @Override public ClientLibrary library() { return library; }
    private PreviewPane pane;
    private List<String> skippedIds;
    private int x,y,w,h,detailOffset;
    private boolean details;
    private Button gear;
    private ITextComponent blocks;

    private final List<Definition> parts;
    private final NBTTagCompound skipped;

    BlueprintScreen(List<Definition> parts,NBTTagCompound skipped) {
        super(new TextComponentTranslation("buildswarm.blueprint_saved"));
        this.parts=parts;
        this.skipped=skipped;
    }

    @Override protected void init() {
        w=Math.min(540,width-18); h=Math.min(410,height-14);
        x=(width-w)/2; y=(height-h)/2;
        int footer=y+h-27;
        skippedIds=skipped.getKeySet().stream().sorted().collect(Collectors.toList());
        if(skippedIds.isEmpty()) details=false;
        var previous=pane;
        pane=new PreviewPane(font,x+8,y+31,w-16,footer-y-37-(skippedIds.isEmpty()?0:22));
        pane.setMaterials(ClientLibrary.materials(parts));
        pane.restoreView(previous);
        blocks=new TextComponentTranslation("buildswarm.block_count",parts.stream().mapToInt(d->d.cells().size()).sum());
        detailOffset=Math.min(detailOffset,Math.max(0,skippedIds.size()-detailRows()));
        int doneWidth=Math.min(82,w/5),saveWidth=Math.min(150,w/3);
        var save=addRenderableWidget(button(x+8,footer,saveWidth,20,ClientLibrary.tr("save"),false,b->library.capture()));
        save.active=!parts.isEmpty();
        var paste=addRenderableWidget(button(x+13+saveWidth,footer,w-doneWidth-saveWidth-26,20,new TextComponentTranslation("buildswarm.paste"),true,b->{
            var request=Network.message("paste");
            request.setBoolean("confirm",true);
            Network.request(request);
        }));
        gear=addRenderableWidget(new EditorIcon(x+w-28,y+2,true,b->{
            if(ClientState.developer) minecraft.displayGuiScreen(new StructureEditor(this,null,parts));
        }));
        gear.visible=ClientState.developer;
        gear.active=paste.active=!parts.isEmpty();
        if(!skippedIds.isEmpty()) {
            int count=skippedIds.stream().mapToInt(skipped::getInteger).sum();
            addRenderableWidget(button(x+8,footer-23,w-16,18,details?StructureEditor.tr("back_preview"):
                StructureEditor.tr("skipped",count),false,b->{
                    details=!details;
                    b.setMessage(details?StructureEditor.tr("back_preview"):StructureEditor.tr("skipped",count));
                }));
        }
        addRenderableWidget(button(x+w-8-doneWidth,footer,doneWidth,20,new TextComponentTranslation("gui.done"),false,b->onClose()));
    }

    private int detailRows() { return Math.max(1,(pane.viewHeight()-8)/13); }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if(ClientConfig.UI_BLUR.get()) renderBlurredBackground(partial);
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
                var block=Legacy.block(Legacy.id(id)).orElse(null);
                var count=new TextComponentString("× "+skipped.getInteger(id));
                String name=font.plainSubstrByWidth(block==null?id:block.getLocalizedName(),w-42-font.width(count));
                g.drawString(font,name,x+15,top+6+row*13,TEXT,false);
                right(g,font,count,x+w-15,top+6+row*13,AMBER);
            }
            right(g,font,new TextComponentString((detailOffset+1)+" – "+Math.min(skippedIds.size(),detailOffset+detailRows())
                +" / "+skippedIds.size()),x+w-8,top+pane.viewHeight()+4,MUTED);
        } else if(parts.isEmpty()) {
            viewport(g,x+8,y+31,w-16,pane.viewHeight());
            g.drawCenteredString(font,StructureEditor.tr("empty"),width/2,y+27+pane.viewHeight()/2,AMBER);
        } else pane.renderScene(g,parts);
        if(!parts.isEmpty()) pane.renderTray(g,mx,my,false,true);
        for(var widget:renderables) widget.render(g,mx,my,partial);
        library.renderNotice(g,x+8,y+56,w-16);
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        return button==0&&!parts.isEmpty()&&pane.clickMaterial(mx,my)||super.mouseClicked(mx,my,button);
    }

    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        return !details&&pane.drag(x,y,dx,dy,button)||super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseScrolled(double x,double y,double vertical) {
        if(details&&pane.inView(x,y)) {
            detailOffset=MathHelper.clamp(detailOffset-(int)Math.signum(vertical),0,Math.max(0,skippedIds.size()-detailRows()));
            return true;
        }
        return pane.scroll(x,y,vertical)||super.mouseScrolled(x,y,vertical);
    }
    @Override public boolean isPauseScreen() { return false; }
}
