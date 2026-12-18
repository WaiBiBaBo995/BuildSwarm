package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.network.BlueprintShare;
import com.pureneko.buildswarm.util.UserMessageException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import static com.pureneko.buildswarm.client.ClientLibrary.tr;
import static com.pureneko.buildswarm.client.SwarmUi.*;

/** The terminal stays visible underneath, but only the dialog receives input. */
final class BlueprintImportScreen extends Screen implements ClientLibrary.Host {
    final BuildScreen parent;
    private EditBox code;
    private Button paste,confirm;
    private Component error;
    private boolean busy;
    private int x,y,w;

    BlueprintImportScreen(BuildScreen parent) {
        super(tr("import_title"));
        this.parent=parent;
        library().beginImport();
    }

    @Override public ClientLibrary library() { return parent.library(); }

    @Override protected void init() {
        if(parent.width!=width||parent.height!=height) parent.resize(width,height);
        w=Math.min(404,width-20);
        x=(width-w)/2;
        y=(height-122)/2;
        String previous=code==null?"":code.getValue();
        code=addRenderableWidget(input(font,x+10,y+46,w-86,20,tr("code_hint")));
        // One extra character ensures overlong pastes fail validation instead of importing a truncated code.
        code.setMaxLength(BlueprintShare.MAX_TEXT_LENGTH+1);
        code.setValue(previous);
        paste=addRenderableWidget(button(x+w-70,y+46,60,20,tr("paste_code"),false,b->pasteCode()));
        int cancelWidth=Math.min(w/3,96);
        addRenderableWidget(button(x+10,y+92,cancelWidth,20,Component.translatable("gui.cancel"),false,b->onClose()));
        confirm=addRenderableWidget(button(x+16+cancelWidth,y+92,w-26-cancelWidth,20,tr("import"),true,b->submit()));
        code.setResponder(value->{ error=null; update(); });
        setInitialFocus(code);
        update();
    }

    private void update() {
        code.setEditable(!busy);
        paste.active=!busy;
        confirm.active=!busy&&!code.getValue().isBlank();
    }

    private void pasteCode() {
        String text=minecraft.keyboardHandler.getClipboard();
        if(text.length()>BlueprintShare.MAX_TEXT_LENGTH) {
            retry(Component.translatable("buildswarm.error.blueprint_size"));
            return;
        }
        if(text.isBlank()) {
            retry(tr("invalid_code"));
            return;
        }
        code.setValue(text.strip().replace("\r","").replace("\n",""));
        // Show the share format prefix instead of the tail of a long Base64 string.
        code.moveCursorToStart(false);
        setFocused(code);
    }

    private void submit() {
        if(!confirm.active) return;
        try {
            library().importCode(code.getValue());
            error=null;
            busy=true;
            update();
        } catch(UserMessageException invalid) {
            retry(invalid.component());
        }
    }

    void retry(Component reason) {
        busy=false;
        error=reason;
        update();
        setFocused(code);
    }

    @Override public void removed() {
        library().cancelImport();
        super.removed();
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void setInitialFocus() { setInitialFocus(code); }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick) {
        boolean handled=super.mouseClicked(event,doubleClick);
        // Screen assigns focus to the clicked button after its callback returns.
        if(handled&&(getFocused()==paste||getFocused()==confirm&&!busy)) setFocused(code);
        return handled;
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key=event.key();
        if(!busy&&code.isFocused()&&event.isPaste()) { pasteCode(); return true; }
        if(code.isFocused()&&(key==InputConstants.KEY_RETURN||key==InputConstants.KEY_NUMPADENTER)) {
            submit();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        parent.extractBackground(g,mx,my,partial);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        parent.setFocused(null);
        parent.extractRenderState(g,-1,-1,partial);
        g.nextStratum();
        g.fill(0,0,width,height,0xAA05090E);
        window(g,font,x,y,w,122,title);
        g.text(font,tr("share_code"),x+10,y+32,TEXT,false);
        right(g,font,Component.literal("Ctrl + V"),x+w-10,y+32,MUTED);
        var status=error!=null?error:tr(busy?"loading":"import_preview");
        var lines=font.split(status,w-20);
        for(int i=0;i<Math.min(2,lines.size());i++)
            g.text(font,lines.get(i),x+10,y+71+i*10,error!=null?RED:MUTED,false);
        super.extractRenderState(g,mx,my,partial);
    }
}
