package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.network.*;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import lombok.var;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

/** Session state only. Viewing an entry never replaces the active projection or the tool's clipboard. */
final class LibraryActions {
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Draft {
        UUID token;
        NBTTagCompound template;
        long revision;
        int blocks;
        NBTTagCompound icon;
    }
    private final BlueprintShare.Upload upload=new BlueprintShare.Upload();
    private final BlueprintShare.Upload external=new BlueprintShare.Upload(BlueprintShare.EXTERNAL_LIMIT);
    private Draft draft;
    private NBTTagCompound unsaved;
    private UUID active;
    private long activeRevision;
    private long lastImport=-100;
    private long actionTick=-1;
    private int reads;

    void tick(long now) { upload.expire(now); external.expire(now); }
    void clearProjection() { active=null; unsaved=null; }
    boolean projecting() { return active!=null; }
    boolean current() { return activeRevision==StructureCatalog.revision; }
    boolean matches(NBTTagCompound request) {
        return Objects.equals(active,request.hasUniqueId("personal")?request.getUniqueId("personal"):null);
    }

    List<Definition> resolveProjection(EntityPlayerMP p) {
        return PersonalTemplate.resolve(p,unsaved!=null?unsaved:BlueprintLibrary.get(p).find(active).template());
    }

    private static NBTTagCompound response(NBTTagCompound input) {
        var result=Network.message("library");
        result.setUniqueId("request",input.getUniqueId("request"));
        result.setString("action",input.getString("action"));
        if(input.hasUniqueId("token")) result.setUniqueId("token",input.getUniqueId("token"));
        if(input.hasUniqueId("id")) result.setUniqueId("id",input.getUniqueId("id"));
        return result;
    }

    static void failed(EntityPlayerMP p,NBTTagCompound input,Exception error) {
        if(!input.hasUniqueId("request")) return;
        var result=response(input);
        if(!(error instanceof UserMessageException)) BuildSwarm.LOG.debug("Blueprint library operation failed",error);
        var message=error instanceof UserMessageException ? ((UserMessageException)error).component():new TextComponentTranslation("buildswarm.personal.invalid");
        result.setString("error",ITextComponent.Serializer.componentToJson(message));
        if(input.getString("action").startsWith("project")) p.sendStatusMessage(message,true);
        Network.send(p,result);
    }

    void handle(EntityPlayerMP p,ServerActions.Session session,NBTTagCompound input,long now) {
        var result=response(input);
        var library=BlueprintLibrary.get(p);
        String action=input.getString("action");
        if(now!=actionTick) { actionTick=now; reads=0; }
        if(!action.equals("import")&&!action.equals("external")&&!action.equals("project")&&++reads>4)
            throw new UserMessageException("error.wait");
        switch(action) {
            case "list": result.setTag("entries",library.summaries()); break;
            case "external": case "import": case "capture": {
                String name;
                NBTTagCompound template;
                if(!action.equals("capture")) {
                    if(input.getInteger("start")==0) {
                        if(now-lastImport<5) throw new UserMessageException("error.wait");
                        lastImport=now;
                    }
                    var code=(action.equals("external")?external:upload).accept(input,now);
                    if(!code.isPresent()) return;
                    name=code.get().name();
                    template=code.get().template();
                    if(action.equals("external")&&!template.hasKey("External")) throw new UserMessageException("personal.invalid");
                } else {
                    name=input.getString("name");
                    template=PersonalTemplate.capture(p);
                }
                var parts=PersonalTemplate.resolve(p,template);
                var token=UUID.randomUUID();
                draft=new Draft(token,template,StructureCatalog.revision,parts.stream().mapToInt(d->d.cells().size()).sum(),
                    BlueprintLibrary.thumbnail(parts));
                result.setUniqueId("token",token);
                result.setString("name",library.availableName(name,null));
                if(action.equals("external")) {
                    try { BlueprintShare.decode(new BlueprintShare(name,template).encode()); }
                    catch(UserMessageException tooLarge) { result.setBoolean("projectionOnly",true); }
                }
                putParts(p,result,parts);
                break;
            }
            case "save": {
                if(draft==null||!draft.token().equals(input.getUniqueId("token"))||draft.revision()!=StructureCatalog.revision)
                    throw new UserMessageException("editor.preview_changed");
                var entry=library.add(input.getString("name"),draft.template(),draft.blocks(),draft.icon());
                draft=null;
                result.setUniqueId("id",entry.id());
                result.setTag("entries",library.summaries());
                break;
            }
            case "rename": {
                library.rename(input.getUniqueId("id"),input.getString("name"));
                result.setTag("entries",library.summaries());
                break;
            }
            case "remove": {
                library.remove(input.getUniqueId("id"));
                if(Objects.equals(active,input.getUniqueId("id"))) {
                    active=null;
                }
                result.setTag("entries",library.summaries());
                break;
            }
            case "export": result.setByteArray("code",library.find(input.getUniqueId("id")).data()); break;
            case "view": {
                var entry=library.find(input.getUniqueId("id"));
                var parts=PersonalTemplate.resolve(p,entry.template());
                result.setLong("revision",StructureCatalog.revision);
                putParts(p,result,parts);
                break;
            }
            case "projectDraft": {
                if(draft==null||!draft.token().equals(input.getUniqueId("token"))||draft.revision()!=StructureCatalog.revision)
                    throw new UserMessageException("editor.preview_changed");
                active=draft.token();
                activeRevision=draft.revision();
                unsaved=draft.template();
                session.projectedBlueprint=null;
                session.selected=null;
                session.selectedPreview=null;
                return;
            }
            case "project": {
                // Entry geometry is immutable. A rename cannot change what was previewed.
                var entry=library.find(input.getUniqueId("id"));
                if(input.getLong("revision")!=StructureCatalog.revision) throw new UserMessageException("editor.preview_changed");
                unsaved=null;
                active=entry.id();
                activeRevision=StructureCatalog.revision;
                session.projectedBlueprint=null;
                session.selected=null;
                session.selectedPreview=null;
                return;
            }
            default: { return;
            }
        }
        Network.send(p,result);
    }

    private static void putParts(EntityPlayerMP p,NBTTagCompound result,List<Definition> parts) {
        var list=new NBTTagList();
        for(var def:parts) {
            // Geometry is sufficient for preview. One sign must not expand a whole
            // section into per-block NBT over the wire. The server retains all decor.
            if("external".equals(def.category())&&def.cells().stream().anyMatch(c->c.nbt()!=null)) {
                var cells=def.cells().stream().map(c->c.nbt()==null?c:new Cell(c.pos(),c.state(),null)).collect(java.util.stream.Collectors.toList());
                def=new Definition(def.id(),def.category(),cells,def.materials(),true,false,def.assemblies());
            }
            list.appendTag(def.save());
        }
        result.setTag("Parts",list);
    }
}
