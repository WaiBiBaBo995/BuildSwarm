package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.network.Network;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.neoforged.fml.ModList;

public final class ClientState {
    public enum Mode { BUILD, DEMOLISH, COPY }
    public static Mode mode=Mode.BUILD;
    static void switchMode(Mode next) {
        if(mode==next) return;
        var previous=mode;
        mode=next;
        if(previous==Mode.COPY||next==Mode.COPY) cornerA=cornerB=null;
        if(previous==Mode.DEMOLISH||next==Mode.DEMOLISH) {
            clearHover();
            leftHeld=selectionStroke=false;
            RaySwitch.change(next==Mode.DEMOLISH,previous!=Mode.COPY&&next!=Mode.COPY);
        }
    }
    static void finishCopy() {
        if(mode==Mode.COPY) switchMode(Mode.BUILD);
    }
    public static final Map<Identifier,Definition> catalog=new LinkedHashMap<>();
    public static final List<StructureCategory> categories=new ArrayList<>();
    public static int catalogRevision;
    public static boolean developer;
    public static long serverRevision;
    public static final Map<Identifier,CompoundTag> editorData=new HashMap<>();
    public static BlockPos aimedPos,hoverPos;
    public static UUID hoverId;
    public static final Set<UUID> selection=new HashSet<>();
    public static final List<CompoundTag> structures=new ArrayList<>(),jobs=new ArrayList<>();
    public static final Map<UUID,List<Cell>> upcoming=new HashMap<>();
    public static final Queue<CompoundTag> queued=new ArrayDeque<>();
    public static List<Definition> blueprint=List.of();
    static UUID personalProjection;
    public static Identifier selected;
    public static BlockPos origin,locked,batchStart,cornerA,cornerB;
    static SnapTarget snap;
    public static boolean batch,paste,leftHeld,selectionStroke;
    public static int rotation,progress,total,demolitionCount,pendingDrones;
    public static long tick;
    public static long progressReceived;
    public static float displayedProgress;
    public static int buildRequest, pendingBuild;
    public static boolean continueProjection,aeEnabled,aeConnected;
    public static void receive(CompoundTag tag) {
        var mc=Minecraft.getInstance(); if(mc.level==null) { if(queued.size()<2048) queued.add(tag); return; }
        switch(tag.getStringOr("op","")) {
            case "quick_slots" -> QuickWheel.receive(tag);
            case "library" -> {
                if(tag.getStringOr("action","").equals("projectDraft")&&tag.contains("error")&&TagIO.hasUUID(tag,"token")
                    &&TagIO.getUUID(tag,"token").equals(personalProjection)) clearProjection();
                if(tag.getStringOr("action","").equals("project")&&tag.contains("error")&&TagIO.hasUUID(tag,"id")
                    &&TagIO.getUUID(tag,"id").equals(personalProjection)) clearProjection();
                if(mc.screen instanceof ClientLibrary.Host host) host.library().receive(tag,mc.screen);
            }
            case "ray_mode" -> RaySwitch.receive(tag);
            case "pick_structure" -> ClientInput.picked(tag);
            case "catalog_clear" -> {
                developer=tag.getBooleanOr("developer",false);
                serverRevision=tag.getLongOr("revision",0L);
                editorData.clear(); catalog.clear(); categories.clear(); catalogRevision++;
                if(!developer&&mc.screen instanceof StructureEditor) mc.setScreen(null);
            }
            case "catalog_entry" -> {
                var d=Definition.load(tag.getCompoundOrEmpty("definition"),mc.level.registryAccess());
                catalog.put(d.id(),d);
                if(developer) {
                    var settings=new CompoundTag();
                    for(var key:List.of("hidden","auto","manual")) if(tag.contains(key)) settings.put(key,tag.get(key));
                    editorData.put(d.id(),settings);
                }
            }
            case "catalog_category" -> categories.add(StructureCategory.load(tag.getCompoundOrEmpty("category")));
            case "catalog_done" -> {
                if(selected!=null&&!catalog.containsKey(selected)) {
                    selected=null;
                    if(!paste) { origin=locked=batchStart=null; snap=null; }
                }
                catalogRevision++;
                if(ModList.get().isLoaded("jei")) com.pureneko.buildswarm.compat.JeiIntegration.refresh();
            }
            case "editor_result" -> {
                if(mc.screen instanceof StructureEditor screen) screen.result(tag);
            }
            case "review_structure" -> mc.setScreen(new BuildScreen());
            case "demo_hover" -> {
                if(aimedPos==null||!tag.getStringOr("Dimension","").equals(mc.level.dimension().identifier().toString())) return;
                hoverPos=tag.contains("pos")?BlockPos.of(tag.getLongOr("pos",0L)):null;
                hoverId=TagIO.hasUUID(tag,"id")?TagIO.getUUID(tag,"id"):null;
            }
            case "world" -> {
                if(!tag.getStringOr("Dimension","").equals(mc.level.dimension().identifier().toString())) return;
                structures.clear(); jobs.clear(); upcoming.clear();
                for(var e:tag.getListOrEmpty("Structures")) structures.add((CompoundTag)e);
                for(var e:tag.getListOrEmpty("Jobs")) {
                    var job=(CompoundTag)e; jobs.add(job);
                    if(job.contains("Upcoming")) {
                        var cells=Voxels.read(job.getCompoundOrEmpty("Upcoming"),mc.level.registryAccess());
                        ScanSurface.groupBySite(cells,job.getIntOr("Drones",0),job.getBooleanOr("AlongZ",false));
                        upcoming.put(TagIO.getUUID(job,"Id"),cells);
                    }
                }
                pendingDrones=tag.getIntOr("PendingDrones",0);
            }
            case "ae_status" -> { aeEnabled=tag.getBooleanOr("enabled",false); aeConnected=tag.getBooleanOr("connected",false); }
            case "material_flight" -> HologramRenderer.materials(tag,mc.level);
            case "swarm_sound" -> ClientSound.receive(tag);
            case "corners" -> {
                if(mode!=Mode.COPY) return;
                if(tag.contains("a")) cornerA=BlockPos.of(tag.getLongOr("a",0L));
                if(tag.contains("b")) cornerB=BlockPos.of(tag.getLongOr("b",0L));
            }
            case "selection" -> { selection.clear(); for(var e:tag.getListOrEmpty("Ids")) selection.add(TagIO.loadUUID(e)); }
            case "progress" -> {
                progress=tag.getIntOr("value",0); total=tag.getIntOr("total",0); demolitionCount=tag.getIntOr("count",0);
                if(progress==0||demolitionCount==0) displayedProgress=0;
                progressReceived=System.nanoTime();
            }
            case "build_result" -> {
                if(pendingBuild!=0 && tag.getIntOr("request",0)==pendingBuild) {
                    pendingBuild=0;
                    if(tag.getBooleanOr("accepted",false)) {
                        origin=locked=batchStart=null;
                        snap=null;
                        if(!continueProjection) {
                            selected=null;
                            paste=false;
                            personalProjection=null;
                        }
                    }
                }
            }
            case "drone_inventory" -> {
                if(mc.player!=null) {
                    var gun=mc.player.getInventory().getItem(tag.getIntOr("slot",0));
                    if(gun.is(com.pureneko.buildswarm.BuildSwarm.RAY)) com.pureneko.buildswarm.item.GunData.droneSlots(gun,tag.getIntArray("slots").orElseGet(()->new int[0]));
                    mc.player.containerMenu.setCarried(TagIO.parseOptional(mc.level.registryAccess(),tag.getCompoundOrEmpty("cursor")));
                }
            }
            case "confirm_overwrite" -> mc.setScreen(new ConfirmScreen(yes->{ mc.setScreen(null); if(yes) { var out=Network.message("copy"); out.putBoolean("overwrite",true); Network.request(out); } },net.minecraft.network.chat.Component.translatable("buildswarm.overwrite"),net.minecraft.network.chat.Component.translatable("buildswarm.overwrite_detail")));
            case "blueprint" -> {
                if(tag.getBooleanOr("captured",false)) finishCopy();
                var parts=new ArrayList<Definition>();
                for(var e:tag.getListOrEmpty("Parts")) parts.add(Definition.load((CompoundTag)e,mc.level.registryAccess()));
                if(tag.getBooleanOr("paste",false)) projectBlueprint(null,List.copyOf(parts));
                else mc.setScreen(new BlueprintScreen(List.copyOf(parts),tag.getCompoundOrEmpty("skipped")));
            }
            default -> { }
        }
    }
    public static List<Definition> parts() { if(paste) return blueprint; var d=catalog.get(selected); return d==null?List.of():List.of(d); }
    public static void select(Definition d) {
        personalProjection=null;
        pendingBuild=0;
        leftHeld=false; Network.request(Network.message("demo_clear"));
        selected=d.id(); paste=false; switchMode(Mode.BUILD); origin=locked=batchStart=null; snap=null;
        var out=Network.message("select"); out.putString("id",d.id().toString()); out.putLong("revision",serverRevision); Network.request(out);
    }
    static void projectBlueprint(UUID id,List<Definition> parts) {
        personalProjection=id;
        pendingBuild=0;
        leftHeld=false;
        selected=null;
        blueprint=parts;
        paste=true;
        switchMode(Mode.BUILD);
        origin=locked=batchStart=null;
        snap=null;
        Network.request(Network.message("demo_clear"));
        Minecraft.getInstance().setScreen(null);
    }
    static void previewBlueprint() {
        if(leftHeld) { leftHeld=selectionStroke=false; Network.request(Network.message("demo_stop")); }
        Network.request(Network.message("paste"));
    }
    public static void clearProjection() {
        personalProjection=null;
        pendingBuild=0; origin=locked=batchStart=null; snap=null; selected=null; paste=false;
        Network.request(Network.message("clear_projection"));
    }
    static UUID hoveredStructure() { return aimedPos!=null&&aimedPos.equals(hoverPos)?hoverId:null; }
    static void clearHover() { aimedPos=hoverPos=null; hoverId=null; }
    public static void reset() {
        personalProjection=null;
        RaySwitch.reset(); QuickWheel.reset();
        developer=false; serverRevision=0; editorData.clear();
        clearHover();
        mode=Mode.BUILD; catalog.clear(); categories.clear(); catalogRevision++; selection.clear(); structures.clear(); jobs.clear(); upcoming.clear(); queued.clear(); blueprint=List.of(); selected=null; HologramRenderer.reset();
        origin=locked=batchStart=cornerA=cornerB=null; batch=paste=leftHeld=selectionStroke=false; rotation=progress=total=demolitionCount=0;
        pendingBuild=0; aeEnabled=aeConnected=false; snap=null;
    }
}
