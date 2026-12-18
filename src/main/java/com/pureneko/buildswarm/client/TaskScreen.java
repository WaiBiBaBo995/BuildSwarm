package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.network.Network;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

import static com.pureneko.buildswarm.client.SwarmUi.*;

public final class TaskScreen extends Screen {
    private static final int ROW_HEIGHT=46;
    private final Screen parent;
    private int left,top,panelWidth,panelHeight,rows,offset;
    private Button[] cancel;
    private UUID[] displayed;

    public TaskScreen(Screen parent) { super(Component.translatable("buildswarm.tasks")); this.parent=parent; }
    @Override protected void init() {
        panelWidth=Math.min(422,width-20);
        int capacity=Math.clamp((height-108)/ROW_HEIGHT,1,8);
        rows=Math.min(capacity,Math.max(3,ownJobs().size()));
        panelHeight=88+rows*ROW_HEIGHT;
        left=(width-panelWidth)/2;
        top=(height-panelHeight)/2;
        int bottom=top+panelHeight-28;
        addRenderableWidget(button(left+8,bottom,Math.min(170,panelWidth-108),20,Component.translatable("buildswarm.claim"),true,
            b->Network.request(Network.message("claim"))));
        addRenderableWidget(button(left+panelWidth-86,bottom,78,20,Component.translatable("gui.back"),false,b->onClose()));
        cancel=new Button[rows];
        displayed=new UUID[rows];
        for(int i=0;i<rows;i++) {
            int row=i;
            cancel[i]=addRenderableWidget(button(left+panelWidth-85,top+43+i*ROW_HEIGHT,63,18,
                Component.translatable("gui.cancel"),false,b->cancelJob(displayed[row])));
            cancel[i].visible=false;
        }
    }

    private List<CompoundTag> ownJobs() {
        var owner=minecraft.player.getUUID();
        return ClientState.jobs.stream().filter(job->owner.equals(TagIO.getUUID(job,"Owner"))).toList();
    }

    // Resolve the actual row the player saw, even if a completed task just left the list.
    private void cancelJob(UUID id) {
        if(id==null||ownJobs().stream().noneMatch(job->id.equals(TagIO.getUUID(job,"Id")))) return;
        var out=Network.message("cancel_job");
        TagIO.putUUID(out,"id",id);
        Network.request(out);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        if(com.pureneko.buildswarm.ClientConfig.UI_BLUR.get()) extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        g.fill(0,0,width,height,0x5A070D13);
        window(g,font,left,top,panelWidth,panelHeight,title);
        var jobs=ownJobs();
        offset=Math.clamp(offset,0,Math.max(0,jobs.size()-rows));
        int right=left+panelWidth-8, listTop=top+31, listHeight=rows*ROW_HEIGHT;
        g.fill(left+8,listTop,right,listTop+listHeight,DEEP);
        if(jobs.isEmpty()) {
            g.centeredText(font,Component.translatable("buildswarm.tasks_empty"),width/2,listTop+listHeight/2-4,MUTED);
        } else {
            String range=(offset+1)+"–"+Math.min(offset+rows,jobs.size())+" / "+jobs.size();
            g.text(font,range,right-font.width(range),top+8,CYAN,false);
        }
        for(int i=0;i<rows;i++) {
            var job=offset+i<jobs.size()?jobs.get(offset+i):null;
            var id=job==null?null:TagIO.getUUID(job,"Id");
            // A keyboard selection must not transfer to a different task after the list moves.
            if(getFocused()==cancel[i]&&!java.util.Objects.equals(displayed[i],id)) setFocused(null);
            cancel[i].visible=cancel[i].active=job!=null;
            displayed[i]=id;
            if(job==null) continue;
            int y=listTop+i*ROW_HEIGHT;
            boolean paused=job.getBooleanOr("Paused",false);
            int placed=job.getIntOr("Placed",0),total=job.getIntOr("Total",0);
            float fraction=Math.clamp(placed/(float)Math.max(1,total),0,1);
            int accent=paused?AMBER:CYAN;
            g.fill(left+8,y,right-8,y+42,ROW);
            g.fill(left+8,y,left+10,y+42,accent);
            int start=left+16,end=right-84;
            String percent=Math.round(fraction*100)+"%";
            var source=ClientState.catalog.get(Identifier.tryParse(job.getStringOr("Source","")));
            String label=(source==null?Component.translatable("buildswarm.ui.task"):source.title()).getString();
            String coords=(int)Math.floor(job.getDoubleOr("X",0d))+"  "+(int)Math.floor(job.getDoubleOr("Y",0d))+"  "+(int)Math.floor(job.getDoubleOr("Z",0d));
            int nameWidth=end-start;
            if(nameWidth>font.width(coords)+60) {
                g.text(font,coords,end-font.width(coords),y+5,MUTED,false);
                nameWidth-=font.width(coords)+8;
            }
            g.text(font,font.plainSubstrByWidth(label,nameWidth),start,y+5,TEXT,false);
            var text=Component.translatable(paused?"buildswarm.task_paused":"buildswarm.task_progress",placed,total,job.getIntOr("Drones",0));
            int available=end-start-font.width(percent)-6;
            g.text(font,font.plainSubstrByWidth(text.getString(),available),start,y+18,paused?AMBER:MUTED,false);
            g.text(font,percent,end-font.width(percent),y+18,accent,false);
            g.fill(start,y+32,end,y+36,DEEP);
            g.fill(start,y+32,start+Math.round((end-start)*fraction),y+36,accent);
            if(mx>=start&&mx<end&&my>=y&&my<y+42&&(font.width(text)>available||font.width(label)>nameWidth))
                g.setTooltipForNextFrame(Component.literal(label+"\n").append(text),mx,my);
        }
        if(jobs.size()>rows) {
            int thumb=Math.max(10,listHeight*rows/jobs.size());
            int y=listTop+offset*(listHeight-thumb)/(jobs.size()-rows);
            g.fill(right-5,listTop,right,listTop+listHeight,LINE);
            g.fill(right-5,y,right,y+thumb,AMBER);
        }
        g.text(font,Component.translatable("buildswarm.pending",ClientState.pendingDrones),
            left+8,top+panelHeight-43,ClientState.pendingDrones>0?CYAN:MUTED,false);
        super.extractRenderState(g,mx,my,partial);
    }

    private void scroll(int delta) {
        offset=Math.clamp(offset+delta,0,Math.max(0,ownJobs().size()-rows));
    }

    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
        if(mx>=left+8&&mx<left+panelWidth-8&&my>=top+31&&my<top+31+rows*ROW_HEIGHT) {
            scroll(-(int)Math.signum(dy));
            return true;
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key=event.key();
        if(key==InputConstants.KEY_PAGEUP||key==InputConstants.KEY_PAGEDOWN) {
            scroll(key==InputConstants.KEY_PAGEUP?-rows:rows);
            return true;
        }
        return super.keyPressed(event);
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
