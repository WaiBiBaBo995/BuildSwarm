package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.network.Network;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.var;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import org.lwjgl.input.Keyboard;

import static com.pureneko.buildswarm.client.SwarmUi.*;

public final class TaskScreen extends SwarmScreen {
    private static final int ROW_HEIGHT=46;
    private final Screen parent;
    private int left,top,panelWidth,panelHeight,rows,offset;
    private Button[] cancel;
    private UUID[] displayed;

    public TaskScreen(Screen parent) { super(new TextComponentTranslation("buildswarm.tasks")); this.parent=parent; }
    @Override protected void init() {
        panelWidth=Math.min(422,width-20);
        int capacity=MathHelper.clamp((height-108)/ROW_HEIGHT,1,8);
        rows=Math.min(capacity,Math.max(3,ownJobs().size()));
        panelHeight=88+rows*ROW_HEIGHT;
        left=(width-panelWidth)/2;
        top=(height-panelHeight)/2;
        int bottom=top+panelHeight-28;
        addRenderableWidget(button(left+8,bottom,Math.min(170,panelWidth-108),20,new TextComponentTranslation("buildswarm.claim"),true,
            b->Network.request(Network.message("claim"))));
        addRenderableWidget(button(left+panelWidth-86,bottom,78,20,new TextComponentTranslation("gui.back"),false,b->onClose()));
        cancel=new Button[rows];
        displayed=new UUID[rows];
        for(int i=0;i<rows;i++) {
            int row=i;
            cancel[i]=addRenderableWidget(button(left+panelWidth-85,top+43+i*ROW_HEIGHT,63,18,
                new TextComponentTranslation("gui.cancel"),false,b->cancelJob(displayed[row])));
            cancel[i].visible=false;
        }
    }

    private List<NBTTagCompound> ownJobs() {
        var owner=minecraft.player.getUniqueID();
        return ClientState.jobs.stream().filter(job->owner.equals(job.getUniqueId("Owner"))).collect(Collectors.toList());
    }

    // Resolve the actual row the player saw, even if a completed task just left the list.
    private void cancelJob(UUID id) {
        if(id==null||ownJobs().stream().noneMatch(job->id.equals(job.getUniqueId("Id")))) return;
        var out=Network.message("cancel_job");
        out.setUniqueId("id",id);
        Network.request(out);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if(ClientConfig.UI_BLUR.get()) renderBlurredBackground(partial);
        g.fill(0,0,width,height,0x5A070D13);
        window(g,font,left,top,panelWidth,panelHeight,title);
        var jobs=ownJobs();
        offset=MathHelper.clamp(offset,0,Math.max(0,jobs.size()-rows));
        int right=left+panelWidth-8, listTop=top+31, listHeight=rows*ROW_HEIGHT;
        g.fill(left+8,listTop,right,listTop+listHeight,DEEP);
        if(jobs.isEmpty()) {
            g.drawCenteredString(font,new TextComponentTranslation("buildswarm.tasks_empty"),width/2,listTop+listHeight/2-4,MUTED);
        } else {
            String range=(offset+1)+"–"+Math.min(offset+rows,jobs.size())+" / "+jobs.size();
            g.drawString(font,range,right-font.width(range),top+8,CYAN,false);
        }
        for(int i=0;i<rows;i++) {
            var job=offset+i<jobs.size()?jobs.get(offset+i):null;
            var id=job==null?null:job.getUniqueId("Id");
            // A keyboard selection must not transfer to a different task after the list moves.
            if(getFocused()==cancel[i]&&!java.util.Objects.equals(displayed[i],id)) setFocused(null);
            cancel[i].visible=cancel[i].active=job!=null;
            displayed[i]=id;
            if(job==null) continue;
            int y=listTop+i*ROW_HEIGHT;
            boolean paused=job.getBoolean("Paused");
            int placed=job.getInteger("Placed"),total=job.getInteger("Total");
            float fraction=MathHelper.clamp(placed/(float)Math.max(1,total),0,1);
            int accent=paused?AMBER:CYAN;
            g.fill(left+8,y,right-8,y+42,ROW);
            g.fill(left+8,y,left+10,y+42,accent);
            int start=left+16,end=right-84;
            String percent=Math.round(fraction*100)+"%";
            var source=ClientState.catalog.get(Legacy.id(job.getString("Source")));
            String label=(source==null?new TextComponentTranslation("buildswarm.ui.task"):source.title()).getUnformattedText();
            String coords=(int)Math.floor(job.getDouble("X"))+"  "+(int)Math.floor(job.getDouble("Y"))+"  "+(int)Math.floor(job.getDouble("Z"));
            int nameWidth=end-start;
            if(nameWidth>font.width(coords)+60) {
                g.drawString(font,coords,end-font.width(coords),y+5,MUTED,false);
                nameWidth-=font.width(coords)+8;
            }
            g.drawString(font,font.plainSubstrByWidth(label,nameWidth),start,y+5,TEXT,false);
            var text=new TextComponentTranslation(paused?"buildswarm.task_paused":"buildswarm.task_progress",placed,total,job.getInteger("Drones"));
            int available=end-start-font.width(percent)-6;
            g.drawString(font,font.plainSubstrByWidth(text.getUnformattedText(),available),start,y+18,paused?AMBER:MUTED,false);
            g.drawString(font,percent,end-font.width(percent),y+18,accent,false);
            g.fill(start,y+32,end,y+36,DEEP);
            g.fill(start,y+32,start+Math.round((end-start)*fraction),y+36,accent);
            if(mx>=start&&mx<end&&my>=y&&my<y+42&&(font.width(text)>available||font.width(label)>nameWidth))
                setTooltipForNextRenderPass(new TextComponentString(label+"\n").appendSibling(text));
        }
        if(jobs.size()>rows) {
            int thumb=Math.max(10,listHeight*rows/jobs.size());
            int y=listTop+offset*(listHeight-thumb)/(jobs.size()-rows);
            g.fill(right-5,listTop,right,listTop+listHeight,LINE);
            g.fill(right-5,y,right,y+thumb,AMBER);
        }
        g.drawString(font,new TextComponentTranslation("buildswarm.pending",ClientState.pendingDrones),
            left+8,top+panelHeight-43,ClientState.pendingDrones>0?CYAN:MUTED,false);
        for(var widget:renderables) widget.render(g,mx,my,partial);
    }

    private void scroll(int delta) {
        offset=MathHelper.clamp(offset+delta,0,Math.max(0,ownJobs().size()-rows));
    }

    @Override public boolean mouseScrolled(double mx,double my,double dy) {
        if(mx>=left+8&&mx<left+panelWidth-8&&my>=top+31&&my<top+31+rows*ROW_HEIGHT) {
            scroll(-(int)Math.signum(dy));
            return true;
        }
        return super.mouseScrolled(mx,my,dy);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if(key==Keyboard.KEY_PRIOR||key==Keyboard.KEY_NEXT) {
            scroll(key==Keyboard.KEY_PRIOR?-rows:rows);
            return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public void onClose() { minecraft.displayGuiScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
