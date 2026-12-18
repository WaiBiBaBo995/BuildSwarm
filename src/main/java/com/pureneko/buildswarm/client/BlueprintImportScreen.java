package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.network.BlueprintShare;
import com.pureneko.buildswarm.util.UserMessageException;
import lombok.var;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import org.lwjgl.input.Keyboard;

import static com.pureneko.buildswarm.client.ClientLibrary.tr;
import static com.pureneko.buildswarm.client.SwarmUi.*;

/** The terminal stays visible underneath, but only the dialog receives input. */
final class BlueprintImportScreen extends SwarmScreen implements ClientLibrary.Host {
    final BuildScreen parent;
    private EditBox code;
    private Button paste,confirm;
    private ITextComponent error;
    private boolean busy;
    private int x,y,w;

    BlueprintImportScreen(BuildScreen parent) {
        super(tr("import_title"));
        this.parent=parent;
        library().beginImport();
    }

    @Override public ClientLibrary library() { return parent.library(); }

    @Override protected void init() {
        if(parent.width!=width||parent.height!=height) parent.onResize(minecraft,width,height);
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
        addRenderableWidget(button(x+10,y+92,cancelWidth,20,new TextComponentTranslation("gui.cancel"),false,b->onClose()));
        confirm=addRenderableWidget(button(x+16+cancelWidth,y+92,w-26-cancelWidth,20,tr("import"),true,b->submit()));
        code.setResponder(value->{ error=null; update(); });
        setInitialFocus(code);
        update();
    }

    private void update() {
        code.setEditable(!busy);
        paste.active=!busy;
        confirm.active=!busy&&!code.getValue().trim().isEmpty();
    }

    private void pasteCode() {
        String text=GuiScreen.getClipboardString();
        if(text.length()>BlueprintShare.MAX_TEXT_LENGTH) {
            retry(new TextComponentTranslation("buildswarm.error.blueprint_size"));
            return;
        }
        if(text.trim().isEmpty()) {
            retry(tr("invalid_code"));
            return;
        }
        code.setValue(text.trim().replace("\r","").replace("\n",""));
        // Show the share format prefix instead of the tail of a long Base64 string.
        code.moveCursorToStart();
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

    void retry(ITextComponent reason) {
        busy=false;
        error=reason;
        update();
        setFocused(code);
    }

    @Override public void removed() {
        library().cancelImport();
        super.removed();
    }

    @Override public void tick() { code.tick(); }
    @Override public void onClose() { minecraft.displayGuiScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        boolean handled=super.mouseClicked(mx,my,button);
        // Screen assigns focus to the clicked button after its callback returns.
        if(handled&&(getFocused()==paste||getFocused()==confirm&&!busy)) setFocused(code);
        return handled;
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if(!busy&&code.isFocused()&&isPaste(key)) { pasteCode(); return true; }
        if(code.isFocused()&&(key==Keyboard.KEY_RETURN||key==Keyboard.KEY_NUMPADENTER)) {
            submit();
            return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if(com.pureneko.buildswarm.ClientConfig.UI_BLUR.get()) renderBlurredBackground(partial);
        parent.setFocused(null);
        parent.renderMenu(g,-1,-1,partial);
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0,0,550);
        g.fill(0,0,width,height,0xAA05090E);
        window(g,font,x,y,w,122,title);
        g.drawString(font,tr("share_code"),x+10,y+32,TEXT,false);
        right(g,font,new TextComponentString("Ctrl + V"),x+w-10,y+32,MUTED);
        var status=error!=null?error:tr(busy?"loading":"import_preview");
        var lines=font.split(status,w-20);
        for(int i=0;i<Math.min(2,lines.size());i++)
            g.drawString(font,lines.get(i),x+10,y+71+i*10,error!=null?RED:MUTED,false);
        for(var widget:renderables) widget.render(g,mx,my,partial);
        g.pose().popPose();
    }
}
