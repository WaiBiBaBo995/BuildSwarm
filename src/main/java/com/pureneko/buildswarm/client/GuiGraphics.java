package com.pureneko.buildswarm.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.*;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import org.lwjgl.opengl.GL11;

final class Font {
    static final Font DEFAULT=new Font();
    final int lineHeight=9;
    FontRenderer renderer() { return Minecraft.getMinecraft().fontRenderer; }
    int width(Object text) { return renderer().getStringWidth(string(text)); }
    List<String> split(Object text,int width) { return renderer().listFormattedStringToWidth(string(text),Math.max(8,width)); }
    String plainSubstrByWidth(String text,int width) { return renderer().trimStringToWidth(text,Math.max(0,width)); }
    static String string(Object text) { return text instanceof ITextComponent?((ITextComponent)text).getFormattedText():String.valueOf(text); }
}

/** GUI-only drawing facade. Matrix state is scoped by the caller as in vanilla 1.12 GUIs. */
public final class GuiGraphics extends Gui {
    private final Minecraft mc=Minecraft.getMinecraft();
    private final ScaledResolution resolution=new ScaledResolution(mc);
    private final Deque<int[]> clips=new ArrayDeque<>();
    private ITextComponent pending;
    private ItemStack hovered;
    int guiWidth() { return resolution.getScaledWidth(); }
    int guiHeight() { return resolution.getScaledHeight(); }
    GuiGraphics pose() { return this; }
    void pushPose() { GlStateManager.pushMatrix(); }
    void popPose() { GlStateManager.popMatrix(); }
    void translate(double x,double y,double z) { GlStateManager.translate(x,y,z); }
    void scale(double x,double y,double z) { GlStateManager.scale(x,y,z); }
    void drawManaged(Runnable work) { work.run(); }
    void flush() { GlStateManager.color(1,1,1,1); }
    void fill(int x0,int y0,int x1,int y1,int color) { drawRect(x0,y0,x1,y1,color); }
    void fillGradient(int x0,int y0,int x1,int y1,int color,int end) { drawGradientRect(x0,y0,x1,y1,color,end); }
    void renderOutline(int x,int y,int w,int h,int color) {
        fill(x,y,x+w,y+1,color); fill(x,y+h-1,x+w,y+h,color);
        fill(x,y+1,x+1,y+h-1,color); fill(x+w-1,y+1,x+w,y+h-1,color);
    }
    void drawString(Font font,Object text,int x,int y,int color) { drawString(font,text,x,y,color,true); }
    void drawString(Font font,Object text,int x,int y,int color,boolean shadow) {
        font.renderer().drawString(Font.string(text),x,y,color,shadow);
    }
    void drawCenteredString(Font font,Object text,int x,int y,int color) {
        drawString(font,text,x-font.width(text)/2,y,color,true);
    }
    void drawWordWrap(Font font,Object text,int x,int y,int width,int color) {
        font.renderer().drawSplitString(Font.string(text),x,y,width,color);
    }
    void renderItem(ItemStack stack,int x,int y) {
        if(stack.isEmpty()) return;
        GlStateManager.enableDepth();
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(stack,x,y);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.color(1,1,1,1);
        GlStateManager.disableDepth();
    }
    void renderItemDecorations(Font font,ItemStack stack,int x,int y) {
        mc.getRenderItem().renderItemOverlays(font.renderer(),stack,x,y);
        GlStateManager.disableDepth();
    }
    void renderComponentTooltip(Font font,List<ITextComponent> lines,int x,int y) {
        pending=new TextComponentString("");
        for(int i=0;i<lines.size();i++) {
            if(i!=0) pending.appendText("\n");
            pending.appendSibling(lines.get(i));
        }
    }
    void renderTooltip(Font font,ITextComponent text,int x,int y) { pending=text; }
    void renderTooltip(Font font,ItemStack stack,int x,int y) { hovered=stack; }
    void drawTooltip(ITextComponent text,int x,int y) {
        if(text==null&&hovered!=null&&mc.currentScreen!=null)
            mc.currentScreen.drawHoveringText(mc.currentScreen.getItemToolTip(hovered),x,y);
        else if(text!=null||pending!=null)
            mc.currentScreen.drawHoveringText(Font.DEFAULT.split(text!=null?text:pending,Math.min(250,guiWidth()-32)),x,y);
        GlStateManager.enableDepth();
        GlStateManager.color(1,1,1,1);
    }
    void enableScissor(int x,int y,int endX,int endY) {
        if(!clips.isEmpty()) {
            int[] parent=clips.peek();
            x=Math.max(x,parent[0]); y=Math.max(y,parent[1]);
            endX=Math.min(endX,parent[2]); endY=Math.min(endY,parent[3]);
        }
        clips.push(new int[]{x,y,endX,endY});
        applyClip();
    }
    void disableScissor() { clips.pop(); applyClip(); }
    private void applyClip() {
        if(clips.isEmpty()) { GL11.glDisable(GL11.GL_SCISSOR_TEST); return; }
        int[] box=clips.peek();
        int f=resolution.getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(box[0]*f,mc.displayHeight-box[3]*f,Math.max(0,box[2]-box[0])*f,Math.max(0,box[3]-box[1])*f);
    }
}
