package com.pureneko.buildswarm.client;

import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.text.ITextComponent;

abstract class AbstractWidget {
    boolean active=true,visible=true;
    private boolean focused,hovered;
    private final int x,width,height;
    private int y;
    private ITextComponent message;
    ITextComponent tooltip;
    AbstractWidget(int x,int y,int width,int height,ITextComponent label) {
        this.x=x; this.y=y; this.width=width; this.height=height; message=label;
    }
    int getX() { return x; }
    int getY() { return y; }
    int getWidth() { return width; }
    int getHeight() { return height; }
    void setY(int y) { this.y=y; }
    ITextComponent getMessage() { return message; }
    void setMessage(ITextComponent text) { message=text; }
    void setTooltip(ITextComponent value) { tooltip=value; }
    boolean isMouseOver(double mx,double my) { return mx>=x&&mx<x+width&&my>=y&&my<y+height; }
    void focus(boolean v) { focused=v; }
    boolean isFocused() { return focused; }
    boolean isHovered() { return hovered; }
    boolean isHoveredOrFocused() { return hovered||focused; }
    void render(GuiGraphics g,int mx,int my,float partial) {
        if(!visible) return;
        hovered=isMouseOver(mx,my);
        renderWidget(g,mx,my,partial);
    }
    protected abstract void renderWidget(GuiGraphics g,int mx,int my,float partial);
    public abstract void onClick(double x,double y);
}

abstract class Button extends AbstractWidget {
    interface OnPress { void press(Button button); }
    private final OnPress action;
    Button(int x,int y,int w,int h,ITextComponent label,OnPress action) {
        super(x,y,w,h,label); this.action=action;
    }
    @Override public void onClick(double x,double y) { playDownSound(Minecraft.getMinecraft().getSoundHandler()); action.press(this); }
    public void playDownSound(SoundHandler handler) { ClientSound.click(); }
}

class EditBox extends AbstractWidget {
    private final GuiTextField field;
    private String suggestion;
    private ITextComponent hint;
    private Consumer<String> responder;
    EditBox(Font font,int x,int y,int w,int h,ITextComponent label) {
        super(x,y,w,h,label);
        field=new GuiTextField(0,font.renderer(),x,y,w-8,h);
        field.setMaxStringLength(128);
    }
    void setValue(String text) {
        String old=getValue(); field.setText(text);
        if(responder!=null&&!old.equals(getValue())) responder.accept(getValue());
    }
    String getValue() { return field.getText(); }
    void setEditable(boolean editable) { field.setEnabled(editable); }
    void setFilter(Predicate<String> test) { field.setValidator(test::test); }
    void setTextColor(int color) { field.setTextColor(color); }
    void setTextColorUneditable(int color) { field.setDisabledTextColour(color); }
    void setHint(ITextComponent text) { hint=text; }
    void setSuggestion(String text) { suggestion=text; }
    void setBordered(boolean border) { field.setEnableBackgroundDrawing(border); }
    int getInnerWidth() { return getWidth()-8; }
    void setMaxLength(int length) { field.setMaxStringLength(length); }
    void setResponder(Consumer<String> listener) { responder=listener; }
    void setHighlightPos(int pos) { field.setSelectionPos(pos); }
    void moveCursorToStart() { field.setCursorPositionZero(); }
    @Override void focus(boolean focus) { super.focus(focus); field.setFocused(focus); }
    @Override public void onClick(double x,double y) { field.mouseClicked((int)x,(int)y,0); }
    void type(char typed,int key) {
        String old=getValue();
        if(field.textboxKeyTyped(typed,key)&&responder!=null&&!old.equals(getValue())) responder.accept(getValue());
    }
    void tick() { field.updateCursorCounter(); }
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
        field.drawTextBox();
        if(!isFocused()&&getValue().isEmpty()&&hint!=null)
            g.drawString(Font.DEFAULT,hint,getX(),getY(),0xFF748492,false);
        else if(suggestion!=null&&isFocused())
            g.drawString(Font.DEFAULT,suggestion,getX()+Font.DEFAULT.width(getValue())+1,getY(),0xFF748492,false);
    }
}
