package com.pureneko.buildswarm.client;

import com.google.common.collect.ImmutableList;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.network.Network;
import java.util.*;
import lombok.var;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.fml.common.Loader;

public final class ClientState {
    public enum Mode { BUILD, DEMOLISH, COPY }
    public static Mode mode=Mode.BUILD;
    static void switchMode(Mode next) {
        if(mode==next) return;
        var previous=mode;
        mode=next;
        if(previous==Mode.COPY) cornerA=cornerB=null;
        if(previous==Mode.DEMOLISH||next==Mode.DEMOLISH) {
            clearHover();
            leftHeld=selectionStroke=false;
            RaySwitch.change(next==Mode.DEMOLISH,previous!=Mode.COPY&&next!=Mode.COPY);
        }
    }
    public static final Map<ResourceLocation,Definition> catalog=new LinkedHashMap<>();
    public static final List<StructureCategory> categories=new ArrayList<>();
    public static int catalogRevision;
    public static boolean developer;
    public static long serverRevision;
    public static final Map<ResourceLocation,NBTTagCompound> editorData=new HashMap<>();
    public static BlockPos aimedPos,hoverPos;
    public static UUID hoverId;
    public static final Set<UUID> selection=new HashSet<>();
    public static final List<NBTTagCompound> structures=new ArrayList<>(),jobs=new ArrayList<>();
    public static final Map<UUID,List<Cell>> upcoming=new HashMap<>();
    public static final Queue<NBTTagCompound> queued=new ArrayDeque<>();
    public static List<Definition> blueprint=Arrays.asList();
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
    public static void receive(NBTTagCompound tag) {
        var mc=Minecraft.getMinecraft(); if(mc.world==null) { if(queued.size()<2048) queued.add(tag); return; }
        switch(tag.getString("op")) {
            case "library": {
                if(tag.getString("action").equals("projectDraft")&&tag.hasKey("error")&&tag.hasUniqueId("token")
                    &&tag.getUniqueId("token").equals(personalProjection)) clearProjection();
                if(tag.getString("action").equals("project")&&tag.hasKey("error")&&tag.hasUniqueId("id")
                    &&tag.getUniqueId("id").equals(personalProjection)) clearProjection();
                if(mc.currentScreen instanceof ClientLibrary.Host) ((ClientLibrary.Host)mc.currentScreen).library().receive(tag,(Screen)mc.currentScreen);
                break;
            }
            case "quick_slots": QuickWheel.receive(tag); break;

            case "ray_mode": RaySwitch.receive(tag); break;
            case "pick_structure": ClientInput.picked(tag); break;
            case "catalog_clear": {
                developer=tag.getBoolean("developer");
                serverRevision=tag.getLong("revision");
                custom=null; editorData.clear(); catalog.clear(); categories.clear(); catalogRevision++;
                if(!developer&&mc.currentScreen instanceof StructureEditor) mc.displayGuiScreen(null);
                break;
            }
            case "catalog_entry": {
                var d=Definition.load(tag.getCompoundTag("definition"));
                catalog.put(d.id(),d);
                if(developer) {
                    var settings=new NBTTagCompound();
                    for(var key:Arrays.asList("hidden","auto","manual")) if(tag.hasKey(key)) settings.setTag(key,tag.getTag(key));
                    editorData.put(d.id(),settings);
                }
                break;
            }
            case "catalog_category": categories.add(StructureCategory.load(tag.getCompoundTag("category"))); break;
            case "catalog_done": {
                if(selected!=null&&lookup(selected)==null) {
                    selected=null;
                    if(!paste) { origin=locked=batchStart=null; snap=null; }
                }
                catalogRevision++;
                if(Loader.isModLoaded("jei")) com.pureneko.buildswarm.compat.JeiIntegration.refresh();
                break;
            }
            case "editor_result": {
                if(mc.currentScreen instanceof StructureEditor) ((StructureEditor)mc.currentScreen).result(tag);
                break;
            }
            case "review_structure": mc.displayGuiScreen(new BuildScreen()); break;
            case "demo_hover": {
                if(aimedPos==null||!tag.getString("Dimension").equals(String.valueOf(mc.player.dimension))) return;
                hoverPos=tag.hasKey("pos")?BlockPos.fromLong(tag.getLong("pos")):null;
                hoverId=tag.hasUniqueId("id")?tag.getUniqueId("id"):null;
                break;
            }
            case "world": {
                if(!tag.getString("Dimension").equals(String.valueOf(mc.player.dimension))) return;
                structures.clear(); jobs.clear(); upcoming.clear();
                for(var e:tag.getTagList("Structures",NBT.TAG_COMPOUND)) structures.add((NBTTagCompound)e);
                for(var e:tag.getTagList("Jobs",NBT.TAG_COMPOUND)) {
                    var job=(NBTTagCompound)e; jobs.add(job);
                    if(job.hasKey("Upcoming")) {
                        var cells=Voxels.read(job.getCompoundTag("Upcoming"));
                        ScanSurface.groupBySite(cells,job.getInteger("Drones"),job.getBoolean("AlongZ"));
                        upcoming.put(job.getUniqueId("Id"),cells);
                    }
                }
                pendingDrones=tag.getInteger("PendingDrones");
                break;
            }
            case "ae_status": { aeEnabled=tag.getBoolean("enabled"); aeConnected=tag.getBoolean("connected");  break; }
            case "material_flight": HologramRenderer.materials(tag,mc.world); break;
            case "swarm_sound": ClientSound.receive(tag); break;
            case "corners": {
                if(mode!=Mode.COPY) break;
                if(tag.hasKey("a")) cornerA=BlockPos.fromLong(tag.getLong("a"));
                if(tag.hasKey("b")) cornerB=BlockPos.fromLong(tag.getLong("b"));
                break;
            }
            case "selection": { selection.clear(); for(var e:tag.getTagList("Ids",10)) selection.add(NBTUtil.getUUIDFromTag((NBTTagCompound)e));  break; }
            case "progress": {
                progress=tag.getInteger("value"); total=tag.getInteger("total"); demolitionCount=tag.getInteger("count");
                if(progress==0||demolitionCount==0) displayedProgress=0;
                progressReceived=System.nanoTime();
                break;
            }
            case "build_result": {
                if(pendingBuild!=0 && tag.getInteger("request")==pendingBuild) {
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
                break;
            }
            case "drone_inventory": {
                if(mc.player!=null) {
                    var gun=mc.player.inventory.getStackInSlot(tag.getInteger("slot"));
                    if(gun.getItem()==BuildSwarm.RAY.get()) com.pureneko.buildswarm.item.GunData.droneSlots(gun,tag.getIntArray("slots"));
                    mc.player.inventory.setItemStack(new ItemStack(tag.getCompoundTag("cursor")));
                }
                break;
            }
            case "confirm_overwrite": mc.displayGuiScreen(new ConfirmScreen(yes->{ mc.displayGuiScreen(null); if(yes) { var out=Network.message("copy"); out.setBoolean("overwrite",true); Network.request(out); } },new TextComponentTranslation("buildswarm.overwrite"),new TextComponentTranslation("buildswarm.overwrite_detail"))); break;
            case "blueprint": {
                if(tag.getBoolean("captured")&&mode==Mode.COPY) switchMode(Mode.BUILD);
                var parts=new ArrayList<Definition>();
                for(var e:tag.getTagList("Parts",NBT.TAG_COMPOUND)) parts.add(Definition.load((NBTTagCompound)e));
                if(tag.getBoolean("paste")) projectBlueprint(null,ImmutableList.copyOf(parts));
                else mc.displayGuiScreen(new BlueprintScreen(ImmutableList.copyOf(parts),tag.getCompoundTag("skipped")));
                break;
            }
            default: {  break; }
        }
    }
    static int machineGap=1;
    private static Definition custom;
    static int gap() { return Placement.hasMek(parts())?machineGap:0; }
    static BlockPos stride(BlockPos size) { return size.add(gap(),0,gap()); }
    static Definition lookup(ResourceLocation id) {
        if(id==null) return null;
        var fixed=catalog.get(id);
        if(fixed!=null || !MachinePresets.isMek(id)) return fixed;
        if(custom!=null&&custom.id().equals(id)) return custom;
        return MachinePresets.custom(id);
    }
    public static List<Definition> parts() { if(paste) return blueprint; var d=lookup(selected); return d==null?Arrays.asList():Arrays.asList(d); }
    public static void select(Definition d) {
        personalProjection=null;
        pendingBuild=0;
        leftHeld=false; Network.request(Network.message("demo_clear"));
        selected=d.id(); custom=catalog.containsKey(selected)?null:d; paste=false; switchMode(Mode.BUILD); origin=locked=batchStart=null; snap=null;
        var out=Network.message("select"); out.setString("id",d.id().toString()); out.setLong("revision",serverRevision); Network.request(out);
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
        Minecraft.getMinecraft().displayGuiScreen(null);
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
        mode=Mode.BUILD; catalog.clear(); categories.clear(); catalogRevision++; selection.clear(); structures.clear(); jobs.clear(); upcoming.clear(); queued.clear(); blueprint=Arrays.asList(); selected=null; HologramRenderer.reset();
        origin=locked=batchStart=cornerA=cornerB=null; batch=paste=leftHeld=selectionStroke=false; rotation=progress=total=demolitionCount=0;
        pendingBuild=0; aeEnabled=aeConnected=false; snap=null;
    }
}
