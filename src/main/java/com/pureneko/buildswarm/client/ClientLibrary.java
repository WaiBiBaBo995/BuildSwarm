package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.network.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import static com.pureneko.buildswarm.client.SwarmUi.*;

/** Per-menu metadata and a single resolved preview. Never part of the public recipe catalog. */
final class ClientLibrary {
    interface Host { ClientLibrary library(); }
    record Entry(UUID uuid,String name,int blocks,Definition row) {}
    static final ResourceLocation GROUP=BuildSwarm.id("private/blueprints");
    final Map<ResourceLocation,Entry> entries=new LinkedHashMap<>();
    int revision;
    private final Map<String,UUID> pending=new HashMap<>();
    private ResourceLocation requested;
    private Definition preview;
    private List<Definition> previewParts=List.of();
    private long priceRevision;
    private Component message,viewFailure;
    private long until;
    private boolean error;

    static Component tr(String key,Object... args) { return Component.translatable("buildswarm.personal."+key,args); }
    private static ResourceLocation key(UUID id) { return ResourceLocation.fromNamespaceAndPath("buildswarm_personal",id.toString()); }

    Component title(Definition entry) {
        var personal=entries.get(entry.id());
        return personal==null?entry.title():Component.literal(personal.name());
    }

    private CompoundTag request(String action,ResourceLocation key) {
        if(!action.equals("list")&&!action.equals("view")) message=null;
        var tag=Network.message("library");
        var request=UUID.randomUUID();
        pending.put(action,request);
        tag.putUUID("request",request);
        tag.putString("action",action);
        if(key!=null) tag.putUUID("id",entries.get(key).uuid());
        return tag;
    }

    void list() {
        if(revision==0) Network.request(request("list",null));
        if(preview==null) requested=null;
    }
    void capture() {
        var tag=request("capture",null);
        tag.putString("name",tr("default_name").getString());
        Network.request(tag);
    }

    void beginImport() {
        // A late reply to "Save blueprint" must not replace an open import dialog.
        pending.remove("capture");
        message=null;
    }

    java.util.List<CompoundTag> external(String name,CompoundTag source) {
        var token=UUID.randomUUID();
        var template=new CompoundTag();
        template.put("External",source);
        var packets=new BlueprintShare(name,template).externalFragments(token);
        pending.put("external",token);
        return packets;
    }

    void projectDraft(UUID token,List<Definition> parts) {
        var packet=request("projectDraft",null);
        packet.putUUID("token",token);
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
        if(token!=null) t.putUUID("token",token);
        t.putString("name",name);
        Network.request(t);
    }
    void project(ResourceLocation key) {
        if(preview==null||!preview.id().equals(key)||priceRevision!=ClientState.serverRevision) return;
        var t=request("project",key);
        t.putLong("revision",priceRevision);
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
    Component viewStatus() { return viewFailure==null?tr("loading"):viewFailure; }

    private void notice(Component text,boolean failed) {
        message=text;
        error=failed;
        until=System.currentTimeMillis()+(failed?6500:3000);
    }

    void renderNotice(GuiGraphics g,int x,int y,int width) {
        if(message==null||until<System.currentTimeMillis()) return;
        var font=Minecraft.getInstance().font;
        var lines=font.split(message,width-14);
        int top=y-lines.size()*11-8;
        g.pose().pushPose();
        g.pose().translate(0,0,450);
        box(g,x,top,width,y-top,DEEP,error?RED:CYAN);
        for(int i=0;i<lines.size();i++) g.drawString(font,lines.get(i),x+7,top+5+i*11,error?RED:CYAN,false);
        g.pose().popPose();
    }

    private void readIndex(CompoundTag tag) {
        entries.clear();
        for(var item:tag.getList("entries",Tag.TAG_COMPOUND)) {
            var entry=(CompoundTag)item;
            var id=entry.getUUID("id");
            var key=key(id);
            var icon=entry.getCompound("icon");
            List<Cell> cells=icon.isEmpty()?List.of():Voxels.read(icon,Minecraft.getInstance().level.registryAccess());
            var row=new Definition(key,"",cells,List.of(),false,false,com.pureneko.buildswarm.data.Assembly.read(icon));
            entries.put(key,new Entry(id,entry.getString("name"),entry.getInt("blocks"),row));
        }
        revision++;
    }

    private static List<Definition> readParts(CompoundTag tag) {
        var lookup=Minecraft.getInstance().level.registryAccess();
        return tag.getList("Parts",Tag.TAG_COMPOUND).stream().map(t->Definition.load((CompoundTag)t,lookup)).toList();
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
        return List.copyOf(rows);
    }

    void receive(CompoundTag t,Screen screen) {
        var mc=Minecraft.getInstance();
        String action=t.getString("action");
        if(!t.hasUUID("request")||!pending.remove(action,t.getUUID("request"))) return;
        var id=t.hasUUID("id")?key(t.getUUID("id")):null;
        if(t.contains("error")) {
            var reason=Component.Serializer.fromJson(t.getString("error"),mc.level.registryAccess());
            if(action.equals("import")&&screen instanceof BlueprintImportScreen dialog) {
                dialog.retry(reason);
                return;
            }
            if(action.equals("external")&&screen instanceof ExternalImport dialog) {
                dialog.failed(reason);
                return;
            }
            if(action.equals("view")) viewFailure=reason;
            if(screen instanceof LibraryEditScreen editor) editor.retry();
            notice(reason,true);
            return;
        }
        if(t.contains("entries")) readIndex(t);
        switch(action) {
            case "view" -> {
                if(!Objects.equals(id,requested)) return;
                var parts=readParts(t);
                previewParts=parts;
                preview=new Definition(id,"",parts.stream().flatMap(d->d.cells().stream()).toList(),materials(parts),true,false,
                    parts.stream().flatMap(d->d.assemblies().stream()).toList());
                priceRevision=t.getLong("revision");
            }
            case "capture","import","external" -> {
                message=null;
                var parent=screen instanceof BlueprintImportScreen dialog?dialog.parent:screen instanceof ExternalImport ext?ext.parent:screen;
                var previewScreen=new LibraryEditScreen(parent,this,"save",null,t.getUUID("token"),t.getString("name"),readParts(t));
                previewScreen.projectionOnly=t.getBoolean("projectionOnly");
                mc.setScreen(previewScreen);
            }
            case "export" -> {
                // Only a response to this screen's explicit export click may write the clipboard.
                mc.keyboardHandler.setClipboard(BlueprintShare.text(t.getByteArray("code")));
                notice(tr("copied"),false);
            }
            case "save","rename","remove" -> {
                if(!(screen instanceof LibraryEditScreen editor)) return;
                if(action.equals("save")) ClientState.finishCopy();
                var menu=editor.parent instanceof BuildScreen old?old:new BuildScreen(this);
                if(!action.equals("remove")) menu.reveal(id);
                else {
                    requested=null;
                    if(t.getUUID("id").equals(ClientState.personalProjection)) ClientState.clearProjection();
                }
                mc.setScreen(menu);
                notice(action.equals("remove")?tr("removed"):tr("saved",entries.get(id).name()),false);
            }
        }
    }
}
