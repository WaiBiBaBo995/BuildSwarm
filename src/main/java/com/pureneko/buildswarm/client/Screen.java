package com.pureneko.buildswarm.client;

import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.text.ITextComponent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Translate 1.12's raw GUI events once for all the terminal dialogs. */
abstract class Screen extends GuiScreen {
    protected final Minecraft minecraft=Minecraft.getMinecraft();
    protected final Font font=Font.DEFAULT;
    protected final ITextComponent title;
    final List<AbstractWidget> renderables=new ArrayList<>();
    private AbstractWidget focused;
    private ITextComponent tooltip;
    private int lastX,lastY;
    Screen(ITextComponent title) { this.title=title; }
    @Override public void initGui() { Keyboard.enableRepeatEvents(true); rebuildWidgets(); }
    protected void init() {}
    final void rebuildWidgets() {
        setFocused(null);
        renderables.clear();
        init();
    }
    final <T extends AbstractWidget> T addRenderableWidget(T control) { renderables.add(control); return control; }
    void setFocused(AbstractWidget widget) {
        if(focused!=null) focused.focus(false);
        focused=widget;
        if(focused!=null) focused.focus(true);
    }
    void setInitialFocus(AbstractWidget widget) { setFocused(widget); }
    AbstractWidget getFocused() { return focused; }
    void setTooltipForNextRenderPass(ITextComponent text) { tooltip=text; }
    @Override public void updateScreen() { tick(); }
    public void tick() {}
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); removed(); }
    public void removed() {}
    public void onClose() { minecraft.displayGuiScreen(null); }
    public boolean isPauseScreen() { return false; }
    @Override public boolean doesGuiPauseGame() { return isPauseScreen(); }
    @Override public void drawScreen(int x,int y,float partial) {
        tooltip=null;
        GuiGraphics g=new GuiGraphics();
        render(g,x,y,partial);
        for(AbstractWidget control:renderables)
            if(control.visible&&control.isMouseOver(x,y)&&control.tooltip!=null) tooltip=control.tooltip;
        g.drawTooltip(tooltip,x,y);
    }
    public void render(GuiGraphics g,int x,int y,float partial) {
        for(AbstractWidget widget:renderables) widget.render(g,x,y,partial);
    }
    @Override public void handleMouseInput() throws IOException {
        int x=Mouse.getEventX()*width/minecraft.displayWidth;
        int y=height-Mouse.getEventY()*height/minecraft.displayHeight-1;
        if(Mouse.getEventDX()!=0||Mouse.getEventDY()!=0) mouseMoved(x,y);
        int delta=Mouse.getEventDWheel();
        if(delta!=0) mouseScrolled(x,y,Math.signum(delta));
        super.handleMouseInput();
    }
    @Override protected void mouseClicked(int x,int y,int button) {
        lastX=x; lastY=y;
        mouseClicked((double)x,y,button);
    }
    @Override protected void mouseClickMove(int x,int y,int button,long millis) {
        mouseDragged(x,y,button,x-lastX,y-lastY);
        lastX=x; lastY=y;
    }
    @Override protected void mouseReleased(int x,int y,int button) { mouseReleased((double)x,y,button); }
    public boolean mouseClicked(double x,double y,int button) {
        if(button!=0) return false;
        for(AbstractWidget widget:renderables) {
            if(!widget.active||!widget.visible||!widget.isMouseOver(x,y)) continue;
            setFocused(widget);
            widget.onClick(x,y);
            return true;
        }
        setFocused(null);
        return false;
    }
    public boolean mouseReleased(double x,double y,int button) { return false; }
    public boolean mouseDragged(double x,double y,int button,double dx,double dy) { return false; }
    public boolean mouseScrolled(double x,double y,double vertical) { return false; }
    public void mouseMoved(double x,double y) {}
    @Override protected void keyTyped(char typed,int key) {
        if(keyPressed(key,0,0)) return;
        if(focused instanceof EditBox&&focused.active&&focused.visible) ((EditBox)focused).type(typed,key);
    }
    public boolean keyPressed(int key,int scan,int modifiers) {
        if(key==Keyboard.KEY_ESCAPE) { onClose(); return true; }
        if(key==Keyboard.KEY_TAB) {
            int i=renderables.indexOf(focused);
            for(int n=0;n<renderables.size();n++) {
                i=Math.floorMod(i+(hasShiftDown()?-1:1),renderables.size());
                AbstractWidget w=renderables.get(i);
                if(w instanceof EditBox&&w.active&&w.visible) { setFocused(w); return true; }
            }
        }
        return false;
    }
    static boolean isPaste(int key) { return isKeyComboCtrlV(key); }
    static boolean hasShiftDown() { return isShiftKeyDown(); }
    static boolean hasAltDown() { return isAltKeyDown(); }
}
