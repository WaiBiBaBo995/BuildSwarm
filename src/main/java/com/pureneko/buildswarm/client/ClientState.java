package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.network.Network;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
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
    public static final Map<ResourceLocation,Definition> catalog=new LinkedHashMap<>();
    public static final List<StructureCategory> categories=new ArrayList<>();
    public static int catalogRevision;
    public static boolean developer;
    public static long serverRevision;
    public static final Map<ResourceLocation,CompoundTag> editorData=new HashMap<>();
    public static BlockPos aimedPos,hoverPos;
    public static UUID hoverId;
    public static final Set<UUID> selection=new HashSet<>();
    public static final List<CompoundTag> structures=new ArrayList<>(),jobs=new ArrayList<>();
    public static final Map<UUID,List<Cell>> upcoming=new HashMap<>();
    public static final Queue<CompoundTag> queued=new ArrayDeque<>();
    public static List<Definition> blueprint=List.of();
    static UUID personalProjection;
    public static ResourceLocation selected;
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
        switch(tag.getString("op")) {
            case "library" -> {
                if(tag.getString("action").equals("projectDraft")&&tag.contains("error")&&tag.hasUUID("token")
                    &&tag.getUUID("token").equals(personalProjection)) clearProjection();
                if(tag.getString("action").equals("project")&&tag.contains("error")&&tag.hasUUID("id")
                    &&tag.getUUID("id").equals(personalProjection)) clearProjection();
                if(mc.screen instanceof ClientLibrary.Host host) host.library().receive(tag,mc.screen);
            }
            case "quick_slots" -> QuickWheel.receive(tag);
            case "external_create" -> ExternalBlueprintScreen.receiveCreate(tag);
            case "ray_mode" -> RaySwitch.receive(tag);
            case "pick_structure" -> ClientInput.picked(tag);
            case "catalog_clear" -> {
                developer=tag.getBoolean("developer");
                serverRevision=tag.getLong("revision");
                custom=null; editorData.clear(); catalog.clear(); categories.clear(); catalogRevision++;
                if(!developer&&mc.screen instanceof StructureEditor) mc.setScreen(null);
            }
            case "catalog_entry" -> {
                var d=Definition.load(tag.getCompound("definition"),mc.level.registryAccess());
                catalog.put(d.id(),d);
                if(developer) {
                    var settings=new CompoundTag();
                    for(var key:List.of("hidden","auto","manual")) if(tag.contains(key)) settings.put(key,tag.get(key));
                    editorData.put(d.id(),settings);
                }
            }
            case "catalog_category" -> categories.add(StructureCategory.load(tag.getCompound("category")));
            case "catalog_done" -> {
                if(selected!=null&&lookup(selected)==null) {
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
                if(aimedPos==null||!tag.getString("Dimension").equals(mc.level.dimension().location().toString())) return;
                hoverPos=tag.contains("pos")?BlockPos.of(tag.getLong("pos")):null;
                hoverId=tag.hasUUID("id")?tag.getUUID("id"):null;
            }
            case "world" -> {
                if(!tag.getString("Dimension").equals(mc.level.dimension().location().toString())) return;
                structures.clear(); jobs.clear(); upcoming.clear();
                for(var e:tag.getList("Structures",Tag.TAG_COMPOUND)) structures.add((CompoundTag)e);
                for(var e:tag.getList("Jobs",Tag.TAG_COMPOUND)) {
                    var job=(CompoundTag)e; jobs.add(job);
                    if(job.contains("Upcoming")) {
                        var cells=Voxels.read(job.getCompound("Upcoming"),mc.level.registryAccess());
                        ScanSurface.groupBySite(cells,job.getInt("Drones"),job.getBoolean("AlongZ"));
                        upcoming.put(job.getUUID("Id"),cells);
                    }
                }
                pendingDrones=tag.getInt("PendingDrones");
            }
            case "ae_status" -> { aeEnabled=tag.getBoolean("enabled"); aeConnected=tag.getBoolean("connected"); }
            case "material_flight" -> HologramRenderer.materials(tag,mc.level);
            case "swarm_sound" -> ClientSound.receive(tag);
            case "corners" -> {
                if(mode!=Mode.COPY) return;
                if(tag.contains("a")) cornerA=BlockPos.of(tag.getLong("a"));
                if(tag.contains("b")) cornerB=BlockPos.of(tag.getLong("b"));
            }
            case "selection" -> { selection.clear(); for(var e:tag.getList("Ids",Tag.TAG_INT_ARRAY)) selection.add(NbtUtils.loadUUID(e)); }
            case "progress" -> {
                progress=tag.getInt("value"); total=tag.getInt("total"); demolitionCount=tag.getInt("count");
                if(progress==0||demolitionCount==0) displayedProgress=0;
                progressReceived=System.nanoTime();
            }
            case "build_result" -> {
                if(pendingBuild!=0 && tag.getInt("request")==pendingBuild) {
                    pendingBuild=0;
                    if(tag.getBoolean("accepted")) {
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
                    var gun=mc.player.getInventory().getItem(tag.getInt("slot"));
                    if(gun.is(com.pureneko.buildswarm.BuildSwarm.RAY)) com.pureneko.buildswarm.item.GunData.droneSlots(gun,tag.getIntArray("slots"));
                    mc.player.containerMenu.setCarried(net.minecraft.world.item.ItemStack.parseOptional(mc.level.registryAccess(),tag.getCompound("cursor")));
                }
            }
            case "confirm_overwrite" -> mc.setScreen(new ConfirmScreen(yes->{ mc.setScreen(null); if(yes) { var out=Network.message("copy"); out.putBoolean("overwrite",true); Network.request(out); } },net.minecraft.network.chat.Component.translatable("buildswarm.overwrite"),net.minecraft.network.chat.Component.translatable("buildswarm.overwrite_detail")));
            case "blueprint" -> {
                if(tag.getBoolean("captured")) finishCopy();
                var parts=new ArrayList<Definition>();
                for(var e:tag.getList("Parts",Tag.TAG_COMPOUND)) parts.add(Definition.load((CompoundTag)e,mc.level.registryAccess()));
                if(tag.getBoolean("paste")) projectBlueprint(null,List.copyOf(parts));
                else mc.setScreen(new BlueprintScreen(List.copyOf(parts),tag.getCompound("skipped")));
            }
            default -> { }
        }
    }
    static int machineGap=1;
    private static Definition custom;
    static int gap() { return Placement.hasMek(parts())?machineGap:0; }
    static BlockPos stride(BlockPos size) { return size.offset(gap(),0,gap()); }
    static Definition lookup(ResourceLocation id) {
        if(id==null) return null;
        var fixed=catalog.get(id);
        if(fixed!=null || !MachinePresets.isMek(id)) return fixed;
        if(custom!=null&&custom.id().equals(id)) return custom;
        return MachinePresets.custom(id);
    }
    public static List<Definition> parts() { if(paste) return blueprint; var d=lookup(selected); return d==null?List.of():List.of(d); }
    public static void select(Definition d) {
        personalProjection=null;
        pendingBuild=0;
        leftHeld=false; Network.request(Network.message("demo_clear"));
        selected=d.id(); custom=catalog.containsKey(selected)?null:d; paste=false; switchMode(Mode.BUILD); origin=locked=batchStart=null; snap=null;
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
        RaySwitch.reset(); QuickWheel.reset(); custom=null; machineGap=1;
        developer=false; serverRevision=0; editorData.clear();
        clearHover();
        mode=Mode.BUILD; catalog.clear(); categories.clear(); catalogRevision++; selection.clear(); structures.clear(); jobs.clear(); upcoming.clear(); queued.clear(); blueprint=List.of(); selected=null; HologramRenderer.reset();
        origin=locked=batchStart=cornerA=cornerB=null; batch=paste=leftHeld=selectionStroke=false; rotation=progress=total=demolitionCount=0;
        pendingBuild=0; aeEnabled=aeConnected=false; snap=null;
    }
}
