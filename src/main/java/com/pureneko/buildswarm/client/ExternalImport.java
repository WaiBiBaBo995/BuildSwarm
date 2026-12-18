package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.network.BlueprintShare;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.Arrays;
import java.util.List;
import lombok.var;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

/** Keep uploads below the server's per-tick budget, even when the source is large. */
final class ExternalImport extends Screen implements ClientLibrary.Host {
    final BuildScreen parent;
    private List<NBTTagCompound> packets=Arrays.asList();
    private int sent,waiting;
    private ITextComponent error;

    static void submit(BuildScreen parent,NBTTagCompound tag) {
        var screen=new ExternalImport(parent);
        Minecraft.getMinecraft().displayGuiScreen(screen);
        try {
            String name=tag.getString("name").trim().replaceAll("[\\p{Cc}\\p{Cf}§]","");
            if(name.trim().isEmpty()) name=ClientLibrary.tr("default_name").getUnformattedText();
            if(name.length()>BlueprintShare.MAX_NAME) name=name.substring(0,Character.isHighSurrogate(name.charAt(47))?47:48);
            screen.packets=screen.library().external(name,tag);
        } catch(UserMessageException e) { screen.failed(e.component()); }
    }

    private ExternalImport(BuildScreen parent) {
        super(new TextComponentTranslation("buildswarm.transfer.title"));
        this.parent=parent;
    }
    @Override public ClientLibrary library() { return parent.library(); }
    void failed(ITextComponent message) { error=message; }
    @Override protected void init() {
        addRenderableWidget(SwarmUi.button(width/2-60,height/2+42,120,20,new TextComponentTranslation("gui.back"),false,b->onClose()));
    }
    @Override public void tick() {
        if(error!=null) return;
        for(int i=0;i<6&&sent<packets.size();i++) Network.request(packets.get(sent++));
        if(sent==packets.size()&&++waiting>600) failed(new TextComponentTranslation("buildswarm.error.wait"));
    }
    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        g.fill(0,0,width,height,0x99070D13);
        int w=Math.min(width-18,370),x=(width-w)/2,y=height/2-68;
        SwarmUi.window(g,font,x,y,w,140,title);
        if(error!=null) g.drawWordWrap(font,error,x+10,y+35,w-20,SwarmUi.RED);
        else {
            g.fill(x+10,y+63,x+w-10,y+67,SwarmUi.LINE);
            g.fill(x+10,y+63,x+10+(w-20)*sent/Math.max(1,packets.size()),y+67,SwarmUi.CYAN);
        }
        for(var control:renderables) control.render(g,mx,my,delta);
    }
    @Override public void onClose() { library().cancelExternal(); minecraft.displayGuiScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
