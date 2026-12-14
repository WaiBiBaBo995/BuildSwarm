package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.TagIO;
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
    private Draft draft;
    private UUID active;
    private long activeRevision;
    private long lastImport=-100;
    private long actionTick=-1;
    private int reads;

    void tick(long now) { upload.expire(now); }
    void clearProjection() { active=null; }
    boolean projecting() { return active!=null; }
    boolean current() { return activeRevision==StructureCatalog.revision; }
    boolean matches(CompoundTag request) {
        return Objects.equals(active,TagIO.hasUUID(request,"personal")?TagIO.getUUID(request,"personal"):null);
    }

    List<Definition> resolveProjection(ServerPlayer p) {
        return PersonalTemplate.resolve(p,BlueprintLibrary.get(p).find(active).template());
    }

    private static CompoundTag response(CompoundTag input) {
        var result=Network.message("library");
        TagIO.putUUID(result,"request",TagIO.getUUID(input,"request"));
        result.putString("action",input.getStringOr("action", ""));
        if(TagIO.hasUUID(input,"id")) TagIO.putUUID(result,"id",TagIO.getUUID(input,"id"));
        return result;
    }

    static void failed(ServerPlayer p,CompoundTag input,Exception error) {
        if(!TagIO.hasUUID(input,"request")) return;
        var result=response(input);
        if(!(error instanceof UserMessageException)) BuildSwarm.LOG.debug("Blueprint library operation failed",error);
        var message=error instanceof UserMessageException known?known.component():Component.translatable("buildswarm.personal.invalid");
        result.putString("error",TagIO.toJson(message,p.registryAccess()));
        if(input.getStringOr("action", "").equals("project")) p.sendSystemMessage(message,true);
        Network.send(p,result);
    }

    void handle(ServerPlayer p,ServerActions.Session session,CompoundTag input,long now) {
        var result=response(input);
        var library=BlueprintLibrary.get(p);
        String action=input.getStringOr("action", "");
        if(now!=actionTick) { actionTick=now; reads=0; }
        if(!action.equals("import")&&!action.equals("project")&&++reads>4)
            throw new UserMessageException("error.wait");
        switch(action) {
            case "list" -> result.put("entries",library.summaries());
            case "import","capture" -> {
                String name;
                CompoundTag template;
                if(action.equals("import")) {
                    if(input.getIntOr("start", 0)==0) {
                        if(now-lastImport<5) throw new UserMessageException("error.wait");
                        lastImport=now;
                    }
                    var code=upload.accept(input,now);
                    if(code.isEmpty()) return;
                    name=code.get().name();
                    template=PersonalTemplate.normalize(p,code.get().template());
                } else {
                    name=input.getStringOr("name", "");
                    template=PersonalTemplate.capture(p);
                }
                var parts=PersonalTemplate.resolve(p,template);
                var token=UUID.randomUUID();
                draft=new Draft(token,template,StructureCatalog.revision,parts.stream().mapToInt(d->d.cells().size()).sum(),
                    BlueprintLibrary.thumbnail(parts));
                TagIO.putUUID(result,"token",token);
                result.putString("name",library.availableName(name,null));
                putParts(p,result,parts);
            }
            case "save" -> {
                if(draft==null||!draft.token().equals(TagIO.getUUID(input,"token"))||draft.revision()!=StructureCatalog.revision)
                    throw new UserMessageException("editor.preview_changed");
                var entry=library.add(input.getStringOr("name", ""),draft.template(),draft.blocks(),draft.icon());
                draft=null;
                TagIO.putUUID(result,"id",entry.id());
                result.put("entries",library.summaries());
            }
            case "rename" -> {
                library.rename(TagIO.getUUID(input,"id"),input.getStringOr("name", ""));
                result.put("entries",library.summaries());
            }
            case "remove" -> {
                library.remove(TagIO.getUUID(input,"id"));
                if(Objects.equals(active,TagIO.getUUID(input,"id"))) {
                    active=null;
                }
                result.put("entries",library.summaries());
            }
            case "export" -> result.putByteArray("code",library.find(TagIO.getUUID(input,"id")).data());
            case "view" -> {
                var entry=library.find(TagIO.getUUID(input,"id"));
                var parts=PersonalTemplate.resolve(p,entry.template());
                result.putLong("revision",StructureCatalog.revision);
                putParts(p,result,parts);
            }
            case "project" -> {
                // Entry geometry is immutable. A rename cannot change what was previewed.
                var entry=library.find(TagIO.getUUID(input,"id"));
                if(input.getLongOr("revision", 0)!=StructureCatalog.revision) throw new UserMessageException("editor.preview_changed");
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
        for(var def:parts) list.add(def.save(p.registryAccess()));
        result.put("Parts",list);
    }
}
