package com.pureneko.buildswarm.client;

import com.google.common.collect.ImmutableList;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.network.*;
import java.util.*;
import java.util.stream.Collectors;
import lombok.var;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.common.util.Constants.NBT;

import static com.pureneko.buildswarm.client.SwarmUi.*;

/** Per-menu metadata and a single resolved preview. Never part of the public recipe catalog. */
final class ClientLibrary {
    interface Host { ClientLibrary library(); }
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    static class Entry {
        UUID uuid;
        String name;
        int blocks;
        Definition row;
    }
    static final ResourceLocation GROUP=BuildSwarm.id("private/blueprints");
    final Map<ResourceLocation,Entry> entries=new LinkedHashMap<>();
    int revision;
    private final Map<String,UUID> pending=new HashMap<>();
    private ResourceLocation requested;
    private Definition preview;
    private List<Definition> previewParts=Arrays.asList();
    private long priceRevision;
    private ITextComponent message,viewFailure;
    private long until;
    private boolean error;

    static ITextComponent tr(String key,Object... args) { return new TextComponentTranslation("buildswarm.personal."+key,args); }
    private static ResourceLocation key(UUID id) { return new ResourceLocation("buildswarm_personal",id.toString()); }

    ITextComponent title(Definition entry) {
        var personal=entries.get(entry.id());
        return personal==null?entry.title():new TextComponentString(personal.name());
    }

    private NBTTagCompound request(String action,ResourceLocation key) {
        if(!action.equals("list")&&!action.equals("view")) message=null;
        var tag=Network.message("library");
        var request=UUID.randomUUID();
        pending.put(action,request);
        tag.setUniqueId("request",request);
        tag.setString("action",action);
        if(key!=null) tag.setUniqueId("id",entries.get(key).uuid());
        return tag;
    }

    void list() {
        if(revision==0) Network.request(request("list",null));
        if(preview==null) requested=null;
    }
    void capture() {
        var tag=request("capture",null);
        tag.setString("name",tr("default_name").getUnformattedText());
        Network.request(tag);
    }

    void beginImport() {
        // A late reply to "Save blueprint" must not replace an open import dialog.
        pending.remove("capture");
        message=null;
    }

    java.util.List<NBTTagCompound> external(String name,NBTTagCompound source) {
        var token=UUID.randomUUID();
        var template=new NBTTagCompound();
        template.setTag("External",source);
        var packets=new BlueprintShare(name,template).externalFragments(token);
        pending.put("external",token);
        return packets;
    }

    void projectDraft(UUID token,List<Definition> parts) {
        var packet=request("projectDraft",null);
        packet.setUniqueId("token",token);
        Network.request(packet);
        ClientState.projectBlueprint(token,parts);
    }

    void importCode(String text) {
        var id=UUID.randomUUID();
        var fragments=BlueprintShare.fragments(text,id);
        pending.put("import",id);
        message=null;
        for(var fragment:fragments) Network.request(fragment);
    }

    // Ignore replies from a dismissed dialog, even if the player reopened it.
    void cancelImport() { pending.remove("import"); }
    void cancelExternal() { pending.remove("external"); }

    void export(ResourceLocation key) { Network.request(request("export",key)); }
    void commit(String action,ResourceLocation key,UUID token,String name) {
        var t=request(action,key);
        if(token!=null) t.setUniqueId("token",token);
        t.setString("name",name);
        Network.request(t);
    }
    void project(ResourceLocation key) {
        if(preview==null||!preview.id().equals(key)||priceRevision!=ClientState.serverRevision) return;
        var t=request("project",key);
        t.setLong("revision",priceRevision);
        Network.request(t);
        ClientState.projectBlueprint(entries.get(key).uuid(),previewParts);
    }

    Definition resolve(Definition row) {
        var key=row==null?null:row.id();
        if(!entries.containsKey(key)) {
            requested=null;
            return row;
        }
        if(!key.equals(requested)||(preview!=null&&priceRevision!=ClientState.serverRevision)) {
            requested=key;
            preview=null;
            viewFailure=null;
            Network.request(request("view",key));
        }
        return preview==null?row:preview;
    }
    boolean viewFailed() { return viewFailure!=null; }
    ITextComponent viewStatus() { return viewFailure==null?tr("loading"):viewFailure; }

    private void notice(ITextComponent text,boolean failed) {
        message=text;
        error=failed;
        until=System.currentTimeMillis()+(failed?6500:3000);
    }

    void renderNotice(GuiGraphics g,int x,int y,int width) {
        if(message==null||until<System.currentTimeMillis()) return;
        var font=Font.DEFAULT;
        var lines=font.split(message,width-14);
        int top=y-lines.size()*11-8;
        g.pose().pushPose();
        g.pose().translate(0,0,450);
        box(g,x,top,width,y-top,DEEP,error?RED:CYAN);
        for(int i=0;i<lines.size();i++) g.drawString(font,lines.get(i),x+7,top+5+i*11,error?RED:CYAN,false);
        g.pose().popPose();
    }

    private void readIndex(NBTTagCompound tag) {
        entries.clear();
        for(var item:tag.getTagList("entries",NBT.TAG_COMPOUND)) {
            var entry=(NBTTagCompound)item;
            var id=entry.getUniqueId("id");
            var key=key(id);
            var icon=entry.getCompoundTag("icon");
            List<Cell> cells=icon.isEmpty()?Arrays.asList():Voxels.read(icon);
            var row=new Definition(key,"",cells,Arrays.asList(),false,false,com.pureneko.buildswarm.data.Assembly.read(icon));
            entries.put(key,new Entry(id,entry.getString("name"),entry.getInteger("blocks"),row));
        }
        revision++;
    }

    private static List<Definition> readParts(NBTTagCompound tag) {

        List<Definition> result=new ArrayList<>();
        for(var part:tag.getTagList("Parts",10)) result.add(Definition.load((NBTTagCompound)part));
        return result;
    }

    static List<Material> materials(List<Definition> parts) {
        var totals=new LinkedHashMap<Material,Long>();
        for(var part:parts) for(var item:part.materials())
            totals.merge(new Material(item.id(),1,item.components()),(long)item.count(),Long::sum);
        var rows=new ArrayList<Material>();
        totals.forEach((item,total)->{
            for(long left=total;left>0;left-=1_000_000)
                rows.add(new Material(item.id(),(int)Math.min(1_000_000,left),item.components()));
        });
        return ImmutableList.copyOf(rows);
    }

    void receive(NBTTagCompound t,Screen screen) {
        var mc=Minecraft.getMinecraft();
        String action=t.getString("action");
        if(!t.hasUniqueId("request")||!pending.remove(action,t.getUniqueId("request"))) return;
        var id=t.hasUniqueId("id")?key(t.getUniqueId("id")):null;
        if(t.hasKey("error")) {
            var reason=ITextComponent.Serializer.jsonToComponent(t.getString("error"));
            if(action.equals("import")&&screen instanceof BlueprintImportScreen) {
                ((BlueprintImportScreen)screen).retry(reason);
                return;
            }
            if(action.equals("external")&&screen instanceof ExternalImport) {
                ((ExternalImport)screen).failed(reason);
                return;
            }
            if(action.equals("view")) viewFailure=reason;
            if(screen instanceof LibraryEditScreen) ((LibraryEditScreen)screen).retry();
            notice(reason,true);
            return;
        }
        if(t.hasKey("entries")) readIndex(t);
        switch(action) {
            case "view": {
                if(!Objects.equals(id,requested)) return;
                var parts=readParts(t);
                previewParts=parts;
                preview=new Definition(id,"",parts.stream().flatMap(d->d.cells().stream()).collect(Collectors.toList()),materials(parts),true,false,
                    parts.stream().flatMap(d->d.assemblies().stream()).collect(Collectors.toList()));
                priceRevision=t.getLong("revision");
                break;
            }
            case "capture": case "import": case "external": {
                message=null;
                var parent=screen instanceof BlueprintImportScreen?((BlueprintImportScreen)screen).parent:screen instanceof ExternalImport?((ExternalImport)screen).parent:screen;
                var previewScreen=new LibraryEditScreen(parent,this,"save",null,t.getUniqueId("token"),t.getString("name"),readParts(t));
                previewScreen.projectionOnly=t.getBoolean("projectionOnly");
                mc.displayGuiScreen(previewScreen);
                break;
            }
            case "export": {
                // Only a response to this screen's explicit export click may write the clipboard.
                GuiScreen.setClipboardString(BlueprintShare.text(t.getByteArray("code")));
                notice(tr("copied"),false);
                break;
            }
            case "save": case "rename": case "remove": {
                if(action.equals("save")&&ClientState.mode==ClientState.Mode.COPY) ClientState.switchMode(ClientState.Mode.BUILD);
                if(!(screen instanceof LibraryEditScreen)) return;
                var editor=(LibraryEditScreen)screen;
                var menu=editor.parent instanceof BuildScreen?(BuildScreen)editor.parent:new BuildScreen(this);
                if(!action.equals("remove")) menu.reveal(id);
                else {
                    requested=null;
                    if(t.getUniqueId("id").equals(ClientState.personalProjection)) ClientState.clearProjection();
                }
                mc.displayGuiScreen(menu);
                notice(action.equals("remove")?tr("removed"):tr("saved",entries.get(id).name()),false);
            }
        }
    }
}
