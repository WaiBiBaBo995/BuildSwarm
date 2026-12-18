package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.Definition;
import java.util.Arrays;
import lombok.var;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;

import static com.pureneko.buildswarm.client.SwarmUi.*;

/** The selected variant is immutable. The server reconstructs it from the same parameters. */
final class MachineConfigScreen extends SwarmScreen {
    private final BuildScreen parent;
    private final ResourceLocation base;
    private final int[] limits;
    private int[] params;
    private int gap=ClientState.machineGap;
    private Definition variant;
    private PreviewPane pane;
    private int x,y,w,h,left,step;
    private static ITextComponent tr(String key,Object... args) { return new TextComponentTranslation("buildswarm.variant."+key,args); }

    MachineConfigScreen(BuildScreen parent,Definition entry) {
        super(tr("configure"));
        this.parent=parent;
        base=entry.id();
        limits=MachinePresets.limits(base);
        params=MachinePresets.parameters(base).clone();
    }

    private boolean turbine() { return base.getPath().contains("/turbine/"); }
    private int value(int i) { return i==5?gap:params[i]; }
    private int min(int i) { return i<3?limits[i]:i==3?limits[6]:i==4?0:1; }
    private int max(int i) { return i<3?limits[i+3]:i==3?limits[7]:i==4?2:16; }
    private void adjust(int i,int sign) {
        if(i==5) gap+=sign;
        else {
            params[i]+=sign*((i==0||i==2)&&turbine()?2:1);
        }
        rebuildWidgets();
    }
    @Override protected void init() {
        w=Math.min(610,width-14); h=Math.min(384,height-12);
        x=(width-w)/2; y=(height-h)/2;
        left=MathHelper.clamp(w/3,128,192);
        int footer=y+h-28;
        step=Math.min(30,(h-88)/6);
        int slot=(left-6)/4;
        for(int i=0;i<4;i++) {
            int tier=i;
            var id=MachinePresets.preset(base,tier);
            if(id==null) continue;
            var preset=MachinePresets.parameters(id);
            addRenderableWidget(button(x+8+i*(slot+2),y+32,slot,18,tr("tier"+i),Arrays.equals(preset,params),b->{
                params=preset.clone();
                rebuildWidgets();
            }));
        }
        for(int i=0;i<6;i++) {
            int index=i;
            int top=y+55+i*step;
            if(min(i)==max(i)) continue;
            for(int sign:new int[]{-1,1}) {
                var control=addRenderableWidget(button(x+8+(sign<0?0:left-18),top,18,18,new TextComponentString(sign<0?"−":"+"),false,b->adjust(index,sign)));
                control.active=sign<0?value(i)>min(i):value(i)<max(i);
            }
        }
        var old=pane;
        int right=x+left+16;
        pane=new PreviewPane(font,right,y+32,x+w-8-right,footer-y-38);
        var id=MachinePresets.variant(base,params[0],params[1],params[2],params[3],params[4]);
        variant=id==null?null:ClientState.lookup(id);
        if(variant!=null) {
            pane.setMaterials(variant.materials());
            pane.restoreView(old);
        }
        int cancel=Math.min(78,w/4),quick=Math.min(125,(w-cancel)/2);
        addRenderableWidget(button(x+8,footer,cancel,20,new TextComponentTranslation("gui.back"),false,b->onClose()));
        addRenderableWidget(button(x+12+cancel,footer,quick,20,tr("favorite"),false,b->QuickWheel.add(variant))).active=variant!=null&&variant.buildable();
        addRenderableWidget(button(x+16+cancel+quick,footer,w-24-cancel-quick,20,new TextComponentTranslation("buildswarm.build"),true,b->{
            ClientState.machineGap=gap;
            ClientState.select(variant);
            minecraft.displayGuiScreen(null);
        })).active=variant!=null&&variant.buildable();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if(ClientConfig.UI_BLUR.get()) renderBlurredBackground(partial);
        g.fill(0,0,width,height,0x63070D13);
        window(g,font,x,y,w,h,variant==null?title:variant.title());
        for(int i=0;i<6;i++) {
            var label=i==3?tr("power."+base.getPath().split("/")[1],params[3]):i==4?tr("ports"+params[4]):tr("row"+i,value(i));
            String text=font.plainSubstrByWidth(label.getUnformattedText(),left-40);
            g.drawString(font,text,x+8+(left-font.width(text))/2,y+60+i*step,i>2?CYAN:TEXT,false);
        }
        if(variant!=null) {
            pane.renderScene(g,Arrays.asList(variant));
            pane.renderTray(g,mx,my,false,variant.buildable());
        } else g.drawWordWrap(font,tr("invalid"),x+left+20,y+42,w-left-32,RED);
        for(var control:renderables) control.render(g,mx,my,partial);
        QuickWheel.notice(g,x+8,y+h-51,w-16);
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        return button==0&&variant!=null&&pane.clickMaterial(x,y)||super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double dy) {
        return pane.scroll(x,y,dy)||super.mouseScrolled(x,y,dy);
    }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy) {
        return pane.drag(x,y,dx,dy,b)||super.mouseDragged(x,y,b,dx,dy);
    }
    @Override public void onClose() { minecraft.displayGuiScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
