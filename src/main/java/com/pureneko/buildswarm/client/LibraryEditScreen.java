package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.network.BlueprintShare;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

import static com.pureneko.buildswarm.client.ClientLibrary.tr;
import static com.pureneko.buildswarm.client.SwarmUi.*;

final class LibraryEditScreen extends Screen implements ClientLibrary.Host {
    final Screen parent;
    private final ClientLibrary library;
    private final String action,original;
    private final Identifier id;
    private final UUID token;
    private final List<Definition> parts;
    private PreviewPane pane;
    private EditBox name;
    private Button confirm;
    private boolean busy;
    boolean projectionOnly;
    private int x,y,w,h,footer;

    LibraryEditScreen(Screen parent,ClientLibrary library,String action,Identifier id,UUID token,String original,List<Definition> parts) {
        super(tr(action));
        this.parent=parent;
        this.library=library;
        this.action=action;
        this.id=id;
        this.token=token;
        this.original=original;
        this.parts=parts;
    }

    @Override public ClientLibrary library() { return library; }
    @Override protected void init() {
        w=Math.min(parts.isEmpty()?340:540,width-18);
        h=parts.isEmpty()?96:Math.min(410,height-14);
        x=(width-w)/2; y=(height-h)/2; footer=y+h-27;
        if(!action.equals("remove")) {
            String value=name==null?original:name.getValue();
            int reserved=parts.isEmpty()||!parts.getFirst().category().equals("external")?0:Math.min(w/2,160);
            name=addRenderableWidget(input(font,x+8,y+31,w-16-reserved,18,tr("name")));
            name.setMaxLength(BlueprintShare.MAX_NAME);
            name.setValue(value);
            setInitialFocus(name);
            if(action.equals("save")) name.setHighlightPos(0);
        }
        if(!parts.isEmpty()) {
            var old=pane;
            pane=new PreviewPane(font,x+8,y+55,w-16,footer-y-61);
            pane.setMaterials(ClientLibrary.materials(parts));
            pane.restoreView(old);
        }
        int cancelWidth=Math.min(w/3,96);
        addRenderableWidget(button(x+8,footer,cancelWidth,20,Component.translatable("gui.cancel"),false,b->onClose()));
        int room=w-cancelWidth-21;
        if(!parts.isEmpty()&&token!=null) {
            int projectWidth=room/2;
            addRenderableWidget(button(x+w-projectWidth-8,footer,projectWidth,20,Component.translatable("buildswarm.build"),true,b->{
                if(!busy) library.projectDraft(token,parts);
            }));
            room-=projectWidth+5;
        }
        confirm=addRenderableWidget(button(x+13+cancelWidth,footer,room,20,
            projectionOnly?Component.translatable("buildswarm.transfer.project_only"):title,false,b->submit()));
        update();
    }

    private void update() { confirm.active=!projectionOnly&&!busy&&(name==null||!name.getValue().isBlank()); }
    private void submit() {
        update();
        if(!confirm.active) return;
        busy=true;
        update();
        library.commit(action,id,token,name==null?"":name.getValue());
    }
    void retry() { busy=false; update(); }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        if(com.pureneko.buildswarm.ClientConfig.UI_BLUR.get()) extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        update();
        g.fill(0,0,width,height,0x5A070D13);
        window(g,font,x,y,w,h,title);
        if(name==null) g.textWithWordWrap(font,tr("confirm_remove",original),x+9,y+32,w-18,RED);
        if(pane!=null) {
            if(parts.getFirst().category().equals("external")) right(g,font,Component.translatable("buildswarm.transfer.sections",parts.size()),x+w-8,y+36,CYAN);
            pane.renderScene(g,parts);
            pane.renderTray(g,mx,my,false,true);
        }
        super.extractRenderState(g,mx,my,partial);
        library.renderNotice(g,x+8,pane==null?footer-2:y+80,w-16);
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key=event.key();
        if(name!=null&&(key==InputConstants.KEY_RETURN||key==InputConstants.KEY_NUMPADENTER)) { submit(); return true; }
        return super.keyPressed(event);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick) {
        double mx=event.x(),my=event.y(); int button=ClientInput.buttonIndex(event.button());
        return !busy&&pane!=null&&button==0&&pane.clickMaterial(mx,my)||super.mouseClicked(event,doubleClick);
    }
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical) {
        return pane!=null&&pane.scroll(mx,my,vertical)||super.mouseScrolled(mx,my,horizontal,vertical);
    }
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy) {
        double mx=event.x(),my=event.y(); int button=ClientInput.buttonIndex(event.button());
        return pane!=null&&pane.drag(mx,my,dx,dy,button)||super.mouseDragged(event,dx,dy);
    }
    @Override public boolean isPauseScreen() { return false; }
}
