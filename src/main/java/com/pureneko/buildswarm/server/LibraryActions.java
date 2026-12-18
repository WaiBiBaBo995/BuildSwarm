package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.network.*;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Session state only. Viewing an entry never replaces the active projection or the tool's clipboard. */
final class LibraryActions {
    private record Draft(UUID token,CompoundTag template,long revision,int blocks,CompoundTag icon) {}
    private final BlueprintShare.Upload upload=new BlueprintShare.Upload();
    private final BlueprintShare.Upload external=new BlueprintShare.Upload(BlueprintShare.EXTERNAL_LIMIT);
    private Draft draft;
    private CompoundTag unsaved;
    private UUID active;
    private long activeRevision;
    private long lastImport=-100;
    private long actionTick=-1;
    private int reads;

    void tick(long now) { upload.expire(now); external.expire(now); }
    void clearProjection() { active=null; unsaved=null; }
    boolean projecting() { return active!=null; }
    boolean current() { return activeRevision==StructureCatalog.revision; }
    boolean matches(CompoundTag request) {
        return Objects.equals(active,request.hasUUID("personal")?request.getUUID("personal"):null);
    }

    List<Definition> resolveProjection(ServerPlayer p) {
        return PersonalTemplate.resolve(p,unsaved!=null?unsaved:BlueprintLibrary.get(p).find(active).template());
    }

    private static CompoundTag response(CompoundTag input) {
        var result=Network.message("library");
        result.putUUID("request",input.getUUID("request"));
        result.putString("action",input.getString("action"));
        if(input.hasUUID("token")) result.putUUID("token",input.getUUID("token"));
        if(input.hasUUID("id")) result.putUUID("id",input.getUUID("id"));
        return result;
    }

    static void failed(ServerPlayer p,CompoundTag input,Exception error) {
        if(!input.hasUUID("request")) return;
        var result=response(input);
        if(!(error instanceof UserMessageException)) BuildSwarm.LOG.debug("Blueprint library operation failed",error);
        var message=error instanceof UserMessageException known?known.component():Component.translatable("buildswarm.personal.invalid");
        result.putString("error",Component.Serializer.toJson(message,p.registryAccess()));
        if(input.getString("action").startsWith("project")) p.displayClientMessage(message,true);
        Network.send(p,result);
    }

    void handle(ServerPlayer p,ServerActions.Session session,CompoundTag input,long now) {
        var result=response(input);
        var library=BlueprintLibrary.get(p);
        String action=input.getString("action");
        if(now!=actionTick) { actionTick=now; reads=0; }
        if(!action.equals("import")&&!action.equals("external")&&!action.equals("project")&&++reads>4)
            throw new UserMessageException("error.wait");
        switch(action) {
            case "list" -> result.put("entries",library.summaries());
            case "external","import","capture" -> {
                String name;
                CompoundTag template;
                if(!action.equals("capture")) {
                    if(input.getInt("start")==0) {
                        if(now-lastImport<5) throw new UserMessageException("error.wait");
                        lastImport=now;
                    }
                    var code=(action.equals("external")?external:upload).accept(input,now);
                    if(code.isEmpty()) return;
                    name=code.get().name();
                    template=code.get().template();
                    if(action.equals("external")&&!template.contains("External")) throw new UserMessageException("personal.invalid");
                } else {
                    name=input.getString("name");
                    template=PersonalTemplate.capture(p);
                }
                var parts=PersonalTemplate.resolve(p,template);
                var token=UUID.randomUUID();
                draft=new Draft(token,template,StructureCatalog.revision,parts.stream().mapToInt(d->d.cells().size()).sum(),
                    BlueprintLibrary.thumbnail(parts));
                result.putUUID("token",token);
                result.putString("name",library.availableName(name,null));
                if(action.equals("external")) {
                    try { BlueprintShare.decode(new BlueprintShare(name,template).encode()); }
                    catch(UserMessageException tooLarge) { result.putBoolean("projectionOnly",true); }
                }
                putParts(p,result,parts);
            }
            case "save" -> {
                if(draft==null||!draft.token().equals(input.getUUID("token"))||draft.revision()!=StructureCatalog.revision)
                    throw new UserMessageException("editor.preview_changed");
                var entry=library.add(input.getString("name"),draft.template(),draft.blocks(),draft.icon());
                draft=null;
                result.putUUID("id",entry.id());
                result.put("entries",library.summaries());
            }
            case "rename" -> {
                library.rename(input.getUUID("id"),input.getString("name"));
                result.put("entries",library.summaries());
            }
            case "remove" -> {
                library.remove(input.getUUID("id"));
                if(Objects.equals(active,input.getUUID("id"))) {
                    active=null;
                }
                result.put("entries",library.summaries());
            }
            case "export" -> result.putByteArray("code",library.find(input.getUUID("id")).data());
            case "view" -> {
                var entry=library.find(input.getUUID("id"));
                var parts=PersonalTemplate.resolve(p,entry.template());
                result.putLong("revision",StructureCatalog.revision);
                putParts(p,result,parts);
            }
            case "projectDraft" -> {
                if(draft==null||!draft.token().equals(input.getUUID("token"))||draft.revision()!=StructureCatalog.revision)
                    throw new UserMessageException("editor.preview_changed");
                active=draft.token();
                activeRevision=draft.revision();
                unsaved=draft.template();
                session.projectedBlueprint=null;
                session.selected=null;
                session.selectedPreview=null;
                return;
            }
            case "project" -> {
                // Entry geometry is immutable. A rename cannot change what was previewed.
                var entry=library.find(input.getUUID("id"));
                if(input.getLong("revision")!=StructureCatalog.revision) throw new UserMessageException("editor.preview_changed");
                unsaved=null;
                active=entry.id();
                activeRevision=StructureCatalog.revision;
                session.projectedBlueprint=null;
                session.selected=null;
                session.selectedPreview=null;
                return;
            }
            default -> { return; }
        }
        Network.send(p,result);
    }

    private static void putParts(ServerPlayer p,CompoundTag result,List<Definition> parts) {
        var list=new ListTag();
        for(var def:parts) {
            // Geometry is sufficient for preview. One sign must not expand a whole
            // section into per-block NBT over the wire. The server retains all decor.
            if("external".equals(def.category())&&def.cells().stream().anyMatch(c->c.nbt()!=null)) {
                var cells=def.cells().stream().map(c->c.nbt()==null?c:new Cell(c.pos(),c.state(),null)).toList();
                def=new Definition(def.id(),def.category(),cells,def.materials(),true,false,def.assemblies(),def.glue());
            }
            list.add(def.save(p.registryAccess()));
        }
        result.put("Parts",list);
    }
}
