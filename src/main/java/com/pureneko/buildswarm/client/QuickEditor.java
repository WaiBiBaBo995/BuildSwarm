package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Definition;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import static com.pureneko.buildswarm.client.SwarmUi.*;
import static com.pureneko.buildswarm.client.QuickWheel.*;

final class QuickEditor extends Screen implements ClientLibrary.Host {
    private final BuildScreen parent;
    private BuildStructureList list;
    private EditBox search;
    private QuickDial dial;
    private Definition selected,dragging;
    private int x,y,w,h,split,from=-1;
    private double grabX,grabY;

    QuickEditor(BuildScreen parent) {
        super(tr("edit"));
        this.parent=parent;
    }
    @Override public ClientLibrary library() { return parent.library(); }
    @Override protected void init() {
        if(dial!=null) dial.close();
        w=Math.min(650,width-16);
        h=Math.min(430,height-12);
        x=(width-w)/2;
        y=(height-h)/2;
        int left=Math.clamp(w*2/5,104,225);
        split=x+left+16;
        int footer=y+h-27,top=y+31;
        dial=QuickDial.editor(split,top,x+w-8,footer);
        var previous=list;
        list=new BuildStructureList(x+8,top+21,left,footer-top-28);
        list.restore(previous);
        String query=search==null?"":search.getValue();
        search=addRenderableWidget(input(font,x+8,top,left,18,Component.translatable("buildswarm.search")));
        search.setValue(query);
        int done=Math.min(70,w/5);
        addRenderableWidget(button(x+w-8-done,footer,done,20,Component.translatable("gui.done"),true,b->onClose()));
        addRenderableWidget(button(x+8,footer,Math.min(110,left),20,tr("clear"),false,b->{
            int page=layout.page();
            minecraft.gui.setScreen(new ConfirmScreen(yes->{
                if(yes&&page==layout.page()) clearPage();
                minecraft.gui.setScreen(this);
            },tr("clear_confirm",page+1),tr("clear_detail")));
        }));
        dragging=null;
        from=-1;
        menu(library());
        library().list();
    }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        if(com.pureneko.buildswarm.ClientConfig.UI_BLUR.get()) extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        g.fill(0,0,width,height,0x5A070D13);
        window(g,font,x,y,w,h,title);
        g.fill(split-4,y+31,split-3,y+h-34,LINE);
        g.fill(x+8,y+h-32,x+w-8,y+h-31,LINE);
        list.update(search.getValue(),library());
        list.render(g,font,selected,mx,my);
        int hover=dial.sector(mx,my,true);
        dial.render(g,font,hover,1);
        int left=x+12+Math.min(110,split-x-16);
        int remaining=x+w-Math.min(70,w/5)-12-left;
        var help=font.split(tr("edit_hint"),remaining);
        for(int i=0;i<Math.min(2,help.size());i++)
            g.text(font,help.get(i),left,y+h-(help.size()==1?21:26)+10*i,MUTED,false);
        super.extractRenderState(g,mx,my,partial);
        if(dragging!=null&&Math.hypot(mx-grabX,my-grabY)>3) {
            g.pose().pushMatrix();
            g.nextStratum();
            box(g,mx-17,my-17,34,34,0xE010151B,AMBER);
            dial.icon(g,dragging,mx,my,32);
            g.pose().popMatrix();
        }
        library().renderNotice(g,x+8,y+h-40,w-16);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick) {
        double mx=event.x(),my=event.y(); int button=ClientInput.buttonIndex(event.button());
        int tab=dial.tab(mx,my);
        if(tab>=0&&button==0) { page(tab); setFocused(null); return true; }
        int sector=dial.sector(mx,my,true);
        if(sector>=0) {
            setFocused(null);
            int slot=layout.index(sector);
            if(button==1) { bind(slot,null); return true; }
            if(button==0) {
                from=layout.get(slot)==null?-1:slot;
                dragging=resolve(layout.get(slot));
                grabX=mx; grabY=my;
                return true;
            }
        }
        if(button==0&&list.click(mx,my,row->{
            selected=row;
            dragging=available(row)?row:null;
            from=-1;
            grabX=mx; grabY=my;
        })) {
            setFocused(null);
            return true;
        }
        return super.mouseClicked(event,doubleClick);
    }
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double mx=event.x(),my=event.y(); int button=ClientInput.buttonIndex(event.button());
        if(button==0) {
            boolean used=list.release();
            int sector=dial.sector(mx,my,true);
            if(sector>=0) {
                int target=layout.index(sector);
                if(from>=0&&from!=target) swap(from,target);
                else if(from<0&&dragging!=null) bind(target,dragging);
                else if(from<0&&selected!=null&&Math.hypot(mx-grabX,my-grabY)<4) bind(target,selected);
                used=true;
            }
            from=-1;
            dragging=null;
            if(used) return true;
        }
        return super.mouseReleased(event);
    }
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy) {
        double mx=event.x(),my=event.y(); int button=ClientInput.buttonIndex(event.button());
        return button==0&&(list.drag(my)||dragging!=null||from>=0)||super.mouseDragged(event,dx,dy);
    }
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical) {
        return list.scroll(mx,my,vertical)||super.mouseScrolled(mx,my,horizontal,vertical);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key=event.key();
        if(!search.isFocused()&&key>=InputConstants.KEY_1&&key<=InputConstants.KEY_4) {
            page(key-InputConstants.KEY_1);
            return true;
        }
        return super.keyPressed(event);
    }
    @Override public void removed() {
        if(dial!=null) dial.close();
        releaseIndex(library());
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
