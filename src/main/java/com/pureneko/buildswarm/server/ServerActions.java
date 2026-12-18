package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.compat.Ae2Integration;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.util.Rules;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import lombok.var;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.WorldServer;

public final class ServerActions {
    public static final String AE_MATERIALS="BuildSwarmUseMeMaterials";
    public static final Map<UUID,Session> SESSIONS=new HashMap<>();
    public static final class Session {
        public BlockPos cornerA,cornerB;
        public ResourceLocation selected;
        public Definition selectedPreview;
        public boolean developer;
        boolean rayDemolition;
        int visibleRaySlot=-1,lastHotbarSlot=-1;
        long lastPick=-1;
        // Inspecting a different blueprint must not authorize a change to the live projection.
        BlueprintService.Preview preview,projectedBlueprint;
        final LibraryActions library=new LibraryActions();
        public final LinkedHashSet<UUID> selection=new LinkedHashSet<>();
        final Set<UUID> stroke=new HashSet<>();
        List<UUID> demolishing=Collections.emptyList(),warned=Collections.emptyList();
        long warningUntil,lastHeartbeat,lastExpensive=-100,lastSync=-100,lastAeStatus=-100,lastAeToggle=-100,packetTick=-1,lastRevision=-1;
        int progress,total,packets;
        boolean requireRelease,confirmedContents,trackingJobs;
    }
    public static void handle(EntityPlayerMP p,NBTTagCompound t) {
        String op=t.getString("op");

        // The tool can leave the hand while an open menu or a paste response exits demolition.
        boolean clearRay=op.equals("ray_mode")&&!t.getBoolean("demolish");
        if(!op.equals("drone_click")&&!clearRay&&(p.isSpectator()||((p.getHeldItemMainhand().getItem()!=BuildSwarm.RAY.get())&&!op.equals("ae_transfer")&&!op.equals("developer")))) {
            if(op.equals("build")) buildResult(p,t,false);
            if(op.equals("editor_save")) WorldStructurePack.failure(p,new UserMessageException("editor.gun"));
            if(op.equals("library")) LibraryActions.failed(p,t,new UserMessageException("editor.gun"));
            return;
        }
        var s=SESSIONS.computeIfAbsent(p.getUniqueID(),id->new Session()); long now=p.getServerWorld().getTotalWorldTime();
        if(s.packetTick!=now) { s.packetTick=now; s.packets=0; }
        if(++s.packets>40) {
            if(op.equals("build")) buildResult(p,t,false);
            if(op.equals("editor_save")) WorldStructurePack.failure(p,new UserMessageException("editor.busy"));
            if(op.equals("library")) LibraryActions.failed(p,t,new UserMessageException("error.wait"));
            return;
        }
        try {
            switch(op) {
                case "drone_click": droneClick(p,t); return;
                case "ray_mode": {
                    boolean next=t.getBoolean("demolish");
                    if(next!=s.rayDemolition) {
                        s.rayDemolition=next;
                        syncRay(p,s,t.getBoolean("animate"));
                    }
                    break;
                }
                case "developer": {
                    if(!p.canUseCommand(2, "buildswarm")) {
                        if(s.developer) { s.developer=false; syncCatalog(p); }
                        notice(p,"editor.denied");
                        return;
                    }
                    s.developer=!s.developer;
                    syncCatalog(p);
                    notice(p,s.developer?"editor.on":"editor.off");
                    break;
                }
                case "editor_save": {
                    if(!s.developer||!p.canUseCommand(2, "buildswarm")) throw new UserMessageException("editor.denied");
                    WorldStructurePack.save(p,s,t);
                    break;
                }
                case "demo_hover": Network.send(p,demolitionHover(p)); break;
                case "ae_status": {
                    if(now-s.lastAeStatus>=10) { s.lastAeStatus=now; sendAeStatus(p); }
                    break;
                }
                case "ae_toggle": {
                    if(net.minecraftforge.fml.common.Loader.isModLoaded("appliedenergistics2")&&now-s.lastAeToggle>=3) {
                        s.lastAeToggle=now;
                        p.getEntityData().setBoolean(AE_MATERIALS,t.getBoolean("enabled"));
                        sendAeStatus(p);
                    } else sendAeStatus(p);
                    break;
                }
                case "ae_transfer": {
                    expensive(s,now);
                    if(net.minecraftforge.fml.common.Loader.isModLoaded("appliedenergistics2")) Ae2Integration.transfer(p,t);
                    break;
                }
                case "sync": { if(now-s.lastSync>=20) { s.lastSync=now; syncCatalog(p); }
                    break;
                }
                case "quick_slots": QuickSlots.handle(p,t); break;
                case "library": s.library.handle(p,s,t,now); break;
                case "pick_structure": {
                    if(s.lastPick==now||s.rayDemolition) return;
                    s.lastPick=now;
                    var result=pickStructure(p,t.getInteger("request"));
                    if(result!=null) Network.send(p,result);
                    break;
                }
                case "select": {
                    s.library.clearProjection();
                    s.selected=new ResourceLocation(t.getString("id")); s.projectedBlueprint=null;
                    s.selectedPreview=t.hasKey("revision")&&t.getLong("revision")!=StructureCatalog.revision
                        ? null : MachinePresets.resolve(s.selected);
                    break;
                }
                case "clear_projection": { s.selected=null; s.selectedPreview=null; s.projectedBlueprint=null; s.library.clearProjection();
                    break;
                }
                case "paste": {
                    var preview=BlueprintService.resolve(p);
                    boolean confirmed=t.getBoolean("confirm")&&preview.equals(s.preview);
                    sendBlueprint(p,s,preview,confirmed&&!preview.parts().isEmpty(),false);
                    break;
                }
                case "build": {
                    expensive(s,now); List<Definition> parts;
                    if(!s.library.matches(t)) throw new UserMessageException("editor.preview_changed");
                    if(s.library.projecting()) {
                        if(!s.library.current()) {
                            Network.send(p,Network.message("review_structure"));
                            throw new UserMessageException("editor.preview_changed");
                        }
                        parts=s.library.resolveProjection(p);
                        PersonalTemplate.checkBatch(parts.size(),t.getInteger("count"));
                    } else if(s.projectedBlueprint!=null) {
                        var preview=BlueprintService.resolve(p);
                        if(!preview.equals(s.projectedBlueprint)||preview.parts().isEmpty()) {
                            sendBlueprint(p,s,preview,false,false);
                            buildResult(p,t,false);
                            notice(p,"editor.preview_changed");
                            return;
                        }
                        parts=preview.parts();
                    } else {
                        var def=s.selected==null?null:MachinePresets.resolve(s.selected);
                        if(def==null||!canView(p,def.id())) throw new UserMessageException("select_structure");
                        if(!def.equals(s.selectedPreview)) {
                            syncCatalog(p);
                            Network.send(p,Network.message("review_structure"));
                            buildResult(p,t,false);
                            notice(p,"editor.preview_changed");
                            return;
                        }
                        parts=Arrays.asList(def);
                    }
                    BuildService.start(p,parts,pos(t,"origin"),Math.floorMod(t.getInteger("rotation"),4),t.getInteger("dx"),t.getInteger("dz"),t.getInteger("count"),t.getInteger("gap"),s.library.projecting());
                    if(!t.getBoolean("continueProjection")) {
                        s.selected=null;
                        s.selectedPreview=null;
                        s.projectedBlueprint=null;
                        s.library.clearProjection();
                    }
                    buildResult(p,t,true);
                    syncWorld(p,s);
                    break;
                }
                case "corner": {
                    var target=aim(p); if(target.typeOfHit!=RayTraceResult.Type.BLOCK) throw new UserMessageException("error.aim_block");
                    if(t.getBoolean("second")) s.cornerB=target.getBlockPos(); else s.cornerA=target.getBlockPos();
                    var out=Network.message("corners"); if(s.cornerA!=null) out.setLong("a",s.cornerA.toLong()); if(s.cornerB!=null) out.setLong("b",s.cornerB.toLong()); Network.send(p,out);
                    break;
                }
                case "copy_begin": { s.cornerA=s.cornerB=null; s.selection.clear(); s.demolishing=Collections.emptyList(); s.warned=Collections.emptyList(); s.requireRelease=false; sendSelection(p,s);
                    break;
                }
                case "copy": {
                    if(s.cornerA==null||s.cornerB==null) throw new UserMessageException("error.corners");
                    if(GunData.hasBlueprint(p.getHeldItemMainhand())&&!t.getBoolean("overwrite")) { Network.send(p,Network.message("confirm_overwrite")); return; }
                    expensive(s,now);
                    var blueprint=BlueprintService.capture(p,s.cornerA,s.cornerB); GunData.blueprint(p.getHeldItemMainhand(),blueprint); p.openContainer.detectAndSendChanges();
                    sendBlueprint(p,s,BlueprintService.resolve(p),false,true);
                    s.cornerA=s.cornerB=null;
                    notice(p,"notice.blueprint_saved");
                    break;
                }
                case "undo": { expensive(s,now); BuildService.undo(p);
                    break;
                }
                case "demo_select": {
                    s.demolishing=Collections.emptyList(); var r=target(p);
                    if(r!=null&&s.stroke.add(r.id)) {
                        if(!s.selection.remove(r.id)) {
                            if(s.selection.size()>=Config.MAX_DEMOLITION.get()) throw new UserMessageException("error.selection_limit");
                            validateDemolition(p,r); s.selection.add(r.id);
                        }
                        s.warned=Collections.emptyList(); s.requireRelease=false; sendSelection(p,s); progress(p,s);
                    }
                    break;
                }
                case "demo_clear": { s.selection.clear(); s.stroke.clear(); s.demolishing=Collections.emptyList(); s.warned=Collections.emptyList(); s.requireRelease=false; sendSelection(p,s); progress(p,s);
                    break;
                }
                case "demo_start": { s.lastHeartbeat=now; if(!s.requireRelease) beginDemolition(p,s);
                    break;
                }
                case "demo_stop": { s.stroke.clear(); s.demolishing=Collections.emptyList(); s.progress=0; s.requireRelease=false; progress(p,s);
                    break;
                }
                case "cancel_job": { expensive(s,now); BuildService.cancel(p,t.getUniqueId("id"));
                    break;
                }
                case "claim": { expensive(s,now); BuildService.claim(p);
                    break;
                }
                default: {
                    break;
                }
            }
        } catch(Exception e) {
            if(op.equals("build")) buildResult(p,t,false);
            if(op.equals("editor_save")) WorldStructurePack.failure(p,e);
            else if(op.equals("library")) LibraryActions.failed(p,t,e);
            else report(p,e);
        }
    }
    static InventoryTransaction.ExternalMaterials meMaterials(EntityPlayerMP player) {
        return net.minecraftforge.fml.common.Loader.isModLoaded("appliedenergistics2")&&player.getEntityData().getBoolean(AE_MATERIALS)
            ? Ae2Integration.materials(player) : null;
    }
    private static void sendAeStatus(EntityPlayerMP player) {
        var status=Network.message("ae_status");
        boolean enabled=net.minecraftforge.fml.common.Loader.isModLoaded("appliedenergistics2")&&player.getEntityData().getBoolean(AE_MATERIALS);
        status.setBoolean("enabled",enabled);
        status.setBoolean("connected",enabled&&meMaterials(player)!=null);
        Network.send(player,status);
    }
    private static void buildResult(EntityPlayerMP p,NBTTagCompound request,boolean accepted) {
        var result=Network.message("build_result"); result.setInteger("request",request.getInteger("request"));
        result.setBoolean("accepted",accepted); Network.send(p,result);
    }
    private static void droneClick(EntityPlayerMP p,NBTTagCompound t) {
        if(p.isSpectator()||t.getInteger("menu")!=p.openContainer.windowId) return;
        ItemStack gun;
        if(t.hasKey("inventorySlot")&&p.isCreative()) {
            int index=t.getInteger("inventorySlot"); if(index<0||index>=p.inventory.getSizeInventory()) return; gun=p.inventory.getStackInSlot(index);
        } else {
            int index=t.getInteger("slot"); if(index<0||index>=p.openContainer.inventorySlots.size()) return;
            var slot=p.openContainer.getSlot(index); if(!slot.canTakeStack(p)||!slot.isItemValid(slot.getStack())) return; gun=slot.getStack();
        }
        if((gun.getItem()!=BuildSwarm.RAY.get())) return;
        int index=t.getInteger("droneSlot"),button=t.getInteger("button");
        if(index < -1 || index >= 16 || button < 0 || button > 1) return;
        boolean creativeInventory=t.hasKey("inventorySlot")&&p.isCreative();
        if(creativeInventory) {
            var supplied=new ItemStack(t.getCompoundTag("creativeCursor"));
            if((!supplied.isEmpty()&&(supplied.getItem()!=BuildSwarm.DRONE.get()))||supplied.getCount()>64) return;
            p.inventory.setItemStack(supplied);
        }
        var cursor=p.inventory.getItemStack(); int current=GunData.drones(gun);
        int[] amounts=GunData.droneSlots(gun);
        if(index==-1) {
            if(button==0&&(cursor.getItem()==BuildSwarm.DRONE.get())) {
                int n=Math.min(cursor.getCount(),GunData.freeDroneSlots(gun,Config.DRONE_SLOTS.get()));
                cursor.shrink(n); GunData.drones(gun,current+n);
            }
        } else if(index<Config.DRONE_SLOTS.get()||amounts[index]>0) {
            int stored=amounts[index];
            if(button==0&&t.getBoolean("shift")&&cursor.isEmpty()) {
                amounts[index]-=insertDrones(p,stored);
            } else if(cursor.isEmpty()&&stored>0) {
                int n=button==0?stored:(stored+1)/2;
                amounts[index]-=n; p.inventory.setItemStack(new ItemStack(BuildSwarm.DRONE.get(),n));
            } else if((cursor.getItem()==BuildSwarm.DRONE.get())&&index<Config.DRONE_SLOTS.get()) {
                int n=Math.min(64-stored,button==0?cursor.getCount():1);
                amounts[index]+=n; cursor.shrink(n);
            }
            GunData.droneSlots(gun,amounts);
        }
        p.openContainer.detectAndSendChanges();
        if(p.connection!=null) p.connection.sendPacket(new net.minecraft.network.play.server.SPacketSetSlot(-1,-1,p.inventory.getItemStack()));
        if(creativeInventory) {
            var out=Network.message("drone_inventory"); out.setInteger("slot",t.getInteger("inventorySlot")); out.setIntArray("slots",GunData.droneSlots(gun)); if(!p.inventory.getItemStack().isEmpty()) out.setTag("cursor",p.inventory.getItemStack().writeToNBT(new NBTTagCompound())); Network.send(p,out);
        }
        if(current!=GunData.drones(gun)) BuildEffects.sound(p,SoundEvents.ENTITY_ITEM_PICKUP,0.45f,1.2f);
    }
    private static int insertDrones(EntityPlayerMP player,int count) {
        var inventory=player.inventory;
        int remaining=count;
        for(int pass=0;pass<2;pass++) for(int i=0;i<36&&remaining>0;i++) {
            var stack=inventory.getStackInSlot(i);
            if(pass==0&&(stack.getItem()==BuildSwarm.DRONE.get())&&!stack.hasTagCompound()) {
                int n=Math.min(remaining,64-stack.getCount()); stack.grow(n); remaining-=n;
            } else if(pass==1&&stack.isEmpty()) {
                inventory.setInventorySlotContents(i,new ItemStack(BuildSwarm.DRONE.get(),remaining)); remaining=0;
            }
        }
        inventory.markDirty(); return count-remaining;
    }
    private static void expensive(Session s,long now) { if(now-s.lastExpensive<5) throw new UserMessageException("error.wait"); s.lastExpensive=now; }
    private static void beginDemolition(EntityPlayerMP p,Session s) {
        var data=SwarmSavedData.get(p.getServerWorld());
        var aimed=s.selection.isEmpty()?target(p):null;
        List<UUID> ids=aimed==null?com.google.common.collect.ImmutableList.copyOf(s.selection):Arrays.asList(aimed.id);
        if(ids.isEmpty()) return;
        if(ids.equals(s.demolishing)) return;
        double seconds=0; boolean contents=false;
        for(var id:ids) { var r=data.structures.get(id); if(r==null) throw new UserMessageException("error.structure_missing"); validateDemolition(p,r); seconds+=Rules.demolitionSeconds(r.cells.size(),Config.DEMOLISH_BASE.get()); contents|=r.cells.stream().anyMatch(c->WorldSafety.hasContents(p.getServerWorld(),c.pos())); }
        long now=p.getServerWorld().getTotalWorldTime();
        if(contents&&(!ids.equals(s.warned)||now>s.warningUntil)) {
            s.warned=ids; s.warningUntil=now+200; s.requireRelease=true;
            boolean device=ids.stream().map(data.structures::get).flatMap(r->r.assemblies.stream())
                .anyMatch(a->IEDummyAdapter.isDummy(a.type()));
            notice(p,device?"notice.demolition_device":"notice.demolition_contents"); return;
        }
        s.confirmedContents=contents; s.demolishing=ids; s.progress=0; s.total=Rules.secondsToTicks(seconds/ids.size()*Config.DEMOLISH_MULTIPLIER.get()); progress(p,s);
    }
    public static void tick(WorldServer level) {
        for(var p:Legacy.players(level)) {
            var s=SESSIONS.get(p.getUniqueID()); if(s==null) continue;
            s.library.tick(level.getTotalWorldTime());
            if(s.rayDemolition||s.visibleRaySlot>=0||s.lastHotbarSlot!=p.inventory.currentItem) syncRay(p,s,false);
            if(s.developer&&(!p.canUseCommand(2, "buildswarm")||p.isSpectator())) { s.developer=false; syncCatalog(p); }
            if(!s.demolishing.isEmpty()) {
                if((p.getHeldItemMainhand().getItem()!=BuildSwarm.RAY.get())||p.isSpectator()||level.getTotalWorldTime()-s.lastHeartbeat>8) { s.demolishing=Collections.emptyList(); s.progress=0; progress(p,s); }
                else try {
                    var data=SwarmSavedData.get(level); List<StructureRecord> records=new ArrayList<>();
                    for(var id:s.demolishing) { var r=data.structures.get(id); if(r==null||Legacy.distance(r.bounds,p.getPositionVector())>64*64) throw new UserMessageException("error.target_invalid"); records.add(r); }
                    s.progress++;
                    if(s.progress>=s.total) {
                        for(var r:records) { validateDemolition(p,r); if(!s.confirmedContents&&r.cells.stream().anyMatch(c->WorldSafety.hasContents(level,c.pos()))) throw new UserMessageException("error.contents_changed"); }
                        for(var r:records) dismantleChecked(level,r,p);
                        s.selection.clear(); s.demolishing=Collections.emptyList(); s.warned=Collections.emptyList(); s.progress=0; sendSelection(p,s);
                    } if(level.getTotalWorldTime()%2==0||s.demolishing.isEmpty()) progress(p,s);
                } catch(Exception e) { report(p,e); s.demolishing=Collections.emptyList(); s.progress=0; progress(p,s); }
            }
        }
        if(level.getTotalWorldTime()%5==0) {
            var data=SwarmSavedData.get(level);
            for(var p:Legacy.players(level)) {
                var session=SESSIONS.get(p.getUniqueID());
                boolean hasJobs=!data.jobs.isEmpty();
                if(hasJobs||(p.getHeldItemMainhand().getItem()==BuildSwarm.RAY.get())||(session!=null&&session.trackingJobs)) {
                    if(session==null) session=SESSIONS.computeIfAbsent(p.getUniqueID(),id->new Session());
                    syncWorld(p,session);
                }
            }
        }
    }
    // The equip gesture and the demolition colour travel together, without writing item data.
    private static int redSlot(EntityPlayerMP player,Session session) {
        return session.rayDemolition&&!player.isSpectator()&&(player.getHeldItemMainhand().getItem()==BuildSwarm.RAY.get())
            ?player.inventory.currentItem:-1;
    }
    private static NBTTagCompound rayAppearance(EntityPlayerMP player,boolean red,boolean animate) {
        var out=Network.message("ray_mode");
        out.setUniqueId("player",player.getUniqueID());
        out.setBoolean("demolish",red);
        out.setBoolean("animate",animate);
        return out;
    }
    static void syncRay(EntityPlayerMP player,Session session,boolean animate) {
        int selected=player.inventory.currentItem;
        boolean equip=session.lastHotbarSlot>=0&&session.lastHotbarSlot!=selected&&!animate
            &&(player.getHeldItemMainhand().getItem()==BuildSwarm.RAY.get())&&!player.isSpectator();
        session.lastHotbarSlot=selected;
        int slot=redSlot(player,session);
        if(session.visibleRaySlot==slot&&!equip) return;
        session.visibleRaySlot=slot;
        var packet=rayAppearance(player,slot>=0,animate);
        if(equip) packet.setBoolean("equip",true);
        Network.sendToTracking(player,packet);
    }
    static void startTrackingRay(EntityPlayerMP observer,EntityPlayerMP subject) {
        var session=SESSIONS.get(subject.getUniqueID());
        if(session!=null&&redSlot(subject,session)>=0) Network.send(observer,rayAppearance(subject,true,false));
    }
    private static void validateDemolition(EntityPlayerMP p,StructureRecord r) {
        if(!r.complete) throw new UserMessageException("error.construction_unfinished");
        if(Config.OWNER_ONLY.get()&&!r.owner.equals(p.getUniqueID())&&!p.canUseCommand(2, "buildswarm")) throw new UserMessageException("error.owner");
        if(Legacy.distance(r.bounds,p.getPositionVector())>64*64) throw new UserMessageException("error.demolition_range");
        for(var c:r.cells) if(!p.getServerWorld().isBlockLoaded(c.pos())||!WorldSafety.breakAllowed(p,p.getServerWorld(),c.pos())) throw new UserMessageException("error.demolition_denied");
        if(r.assemblies.stream().anyMatch(a->MachinePresets.isMek(a.type()))&&!WorldSafety.intact(p.getServerWorld(),r,true))
            throw new UserMessageException("variant.empty_first");
        if(!WorldSafety.demolitionIntact(p.getServerWorld(),r)) throw new UserMessageException("error.target_invalid");
        if(!WorldSafety.machinesIntact(p.getServerWorld(),r)) throw new UserMessageException("machine.invalid");
        if(!WorldSafety.canRemoveMachines(p.getServerWorld(),r,false)) throw new UserMessageException("machine.secure_first");
    }
    // Vanilla removal events can target a single edge. Check the entire bill before
    // refunding, just as a selection in the demolition UI does.
    public static boolean dismantle(WorldServer level,StructureRecord r,EntityPlayerMP executor) {
        if(SwarmSavedData.get(level).structures.get(r.id)!=r || !r.complete) return false;
        try {
            if(executor!=null) {
                if(executor.world!=level) return false;
                validateDemolition(executor,r);
            } else {
                for(var sample:r.chunkSamples) if(!level.isBlockLoaded(sample)) return false;
                if(!WorldSafety.demolitionIntact(level,r)) return false;
                if(!WorldSafety.machinesIntact(level,r)) return false;
                if(r.assemblies.stream().anyMatch(a->MachinePresets.isMek(a.type()))&&!WorldSafety.intact(level,r,true)) return false;
            }
            if(!WorldSafety.canRemoveMachines(level,r,true)) throw new UserMessageException("machine.secure_first");
        } catch(UserMessageException ex) {
            if(executor!=null) report(executor,ex);
            return false;
        }
        dismantleChecked(level,r,executor);
        return true;
    }
    private static void dismantleChecked(WorldServer level,StructureRecord r,EntityPlayerMP executor) {
        var data=SwarmSavedData.get(level); if(!data.structures.containsKey(r.id)) return;
        WorldSafety.erase(level,r,true); data.remove(r);
        BuildEffects.sound(level,r.bounds.getCenter(),SoundEvents.BLOCK_ANVIL_BREAK,0.45f,1.45f);
        if(r.refundable) {
            if(executor!=null) InventoryTransaction.refund(executor,r.paid);
            else { var owner=level.getMinecraftServer().getPlayerList().getPlayerByUUID(r.owner); if(owner!=null) InventoryTransaction.refund(owner,r.paid); else data.pending.computeIfAbsent(r.owner,id->new ArrayList<>()).addAll(r.paid); }
        } data.changed();
    }
    public static boolean canView(EntityPlayerMP p,ResourceLocation id) {
        if(!StructureCatalog.hidden(id)) return true;
        var session=SESSIONS.get(p.getUniqueID());
        return session!=null&&session.developer&&!p.isSpectator()&&p.canUseCommand(2, "buildswarm");
    }
    public static void syncCatalog(EntityPlayerMP p) {
        var session=SESSIONS.computeIfAbsent(p.getUniqueID(),id->new Session());
        boolean editor=session.developer&&!p.isSpectator()&&p.canUseCommand(2, "buildswarm");
        var clear=Network.message("catalog_clear");
        clear.setBoolean("developer",editor);
        clear.setLong("revision",StructureCatalog.revision);
        Network.send(p,clear);
        for(var def:StructureCatalog.ALL.values()) {
            if(!editor&&StructureCatalog.hidden(def.id())) continue;
            var out=Network.message("catalog_entry");
            if(editor) {
                var recipe=StructureCatalog.recipesByStructure.get(def.id());
                if(recipe!=null) {
                    out.setBoolean("hidden",recipe.hidden());
                    out.setBoolean("auto",recipe.autoMaterials());
                    Material.writeList(out,"manual",recipe.materials().orElse(Collections.emptyList()));
                }
            }
            out.setTag("definition",def.save());
            Network.send(p,out);
        }
        for(var category:StructureCatalog.CATEGORIES) {
            var out=Network.message("catalog_category");
            var visible=editor?category:new StructureCategory(category.id(),category.order(),
                category.structures().stream().filter(id->!StructureCatalog.hidden(id)).collect(java.util.stream.Collectors.toList()));
            if(!editor&&visible.structures().isEmpty()) continue;
            out.setTag("category",visible.save());
            Network.send(p,out);
        }
        Network.send(p,Network.message("catalog_done")); syncWorld(p,session);
    }
    private static void sendBlueprint(EntityPlayerMP p,Session session,BlueprintService.Preview preview,boolean paste,boolean captured) {
        session.preview=preview;
        if(paste) {
            session.library.clearProjection();
            session.selected=null;
            session.selectedPreview=null;
            session.projectedBlueprint=preview;
        }
        var out=Network.message("blueprint");
        var list=new NBTTagList();
        for(var def:preview.parts()) list.appendTag(def.save());
        var skipped=new NBTTagCompound();
        preview.skipped().forEach(skipped::setInteger);
        out.setTag("skipped",skipped); out.setTag("Parts",list); out.setBoolean("paste",paste);
        out.setBoolean("captured",captured);
        Network.send(p,out);
    }

    // This is a read-only lookup. The client uses the normal selection path only
    // if the reply is still relevant, so a miss or delayed response changes nothing.
    static NBTTagCompound pickStructure(EntityPlayerMP player,int request) {
        var record=target(player);
        if(record==null||!record.complete||record.source.equals(BlueprintService.ORDINARY)) return null;
        var source=MachinePresets.resolve(record.source);
        if(source==null||!source.buildable()||!canView(player,record.source)) return null;
        var min=new BlockPos(record.bounds.minX,record.bounds.minY,record.bounds.minZ);
        int turns=BlueprintService.matchingTurns(source,record.cells,min,record.assemblies);
        if(turns<0) return null;
        var result=Network.message("pick_structure");
        result.setInteger("request",request);
        result.setString("id",source.id().toString());
        result.setInteger("rotation",turns);
        result.setLong("revision",StructureCatalog.revision);
        return result;
    }

    // A large or hollow bounding box may contain blocks that belong to another structure.
    static NBTTagCompound demolitionHover(EntityPlayerMP p) {
        var hit=aim(p);
        var out=Network.message("demo_hover");
        out.setString("Dimension",String.valueOf(p.dimension));
        if(hit.typeOfHit==RayTraceResult.Type.BLOCK) {
            var pos=hit.getBlockPos();
            out.setLong("pos",pos.toLong());
            var record=SwarmSavedData.get(p.getServerWorld()).at(pos);
            if(record!=null) out.setUniqueId("id",record.id);
        }
        return out;
    }
    public static void syncWorld(EntityPlayerMP p,Session s) {
        var data=SwarmSavedData.get(p.getServerWorld()); var out=Network.message("world"); var list=new NBTTagList();
        out.setString("Dimension",String.valueOf(p.dimension));
        double range=Config.HIGHLIGHT_RANGE.get();
        if((p.getHeldItemMainhand().getItem()==BuildSwarm.RAY.get())) for(var r:data.structures.values()) if(Legacy.distance(r.bounds,p.getPositionVector())<=range*range&&p.getServerWorld().isBlockLoaded(r.cells.get(0).pos())) list.appendTag(r.summary()); out.setTag("Structures",list);
        var jobs=new NBTTagList();
        for(var j:data.jobs) {
            var row=j.summary(); int placed=0,total=0; AxisAlignedBB bounds=null;
            List<StructureRecord> records=new ArrayList<>();
            for(var id:j.parts) { var r=data.structures.get(id); if(r!=null) { records.add(r); placed+=r.placed; total+=r.cells.size(); bounds=bounds==null?r.bounds:bounds.union(r.bounds); } }
            row.setInteger("Placed",placed); row.setInteger("Total",total); row.setBoolean("Paused",j.paused);
            if(j.owner.equals(p.getUniqueID())&&!records.isEmpty()) {
                var first=records.get(0).source;
                if(records.stream().allMatch(record->first.equals(record.source))) row.setString("Source",first.toString());
            }
            if(bounds!=null) { row.setDouble("X",bounds.getCenter().x); row.setDouble("Y",bounds.minY); row.setDouble("Z",bounds.getCenter().z); row.setDouble("Width",Math.max((bounds.maxX-bounds.minX),(bounds.maxZ-bounds.minZ))); row.setDouble("Height",(bounds.maxY-bounds.minY)); }
            if(j.owner.equals(p.getUniqueID())||(bounds!=null&&Legacy.distance(bounds,p.getPositionVector())<=range*range)) {
                if(bounds!=null&&(bounds.maxZ-bounds.minZ)>(bounds.maxX-bounds.minX)) row.setBoolean("AlongZ",true);
                if(!j.paused&&j.returnTicks==0&&placed<total) {
                    var upcoming=BuildService.upcoming(records,Math.min(600,Math.max(1,(BuildService.speed(j)+1)/2)),j.sectional);
                    row.setTag("Upcoming",Voxels.write(upcoming.stream().map(c->new Cell(c.pos(),c.state(),null)).collect(java.util.stream.Collectors.toList())));
                }
                jobs.appendTag(row);
            }
        }
        s.trackingJobs=!jobs.isEmpty();
        out.setTag("Jobs",jobs); out.setInteger("PendingDrones",data.pendingDrones.getOrDefault(p.getUniqueID(),0)); Network.send(p,out);
    }
    private static void sendSelection(EntityPlayerMP p,Session s) { var out=Network.message("selection"); var a=new NBTTagList(); for(var id:s.selection) a.appendTag(NBTUtil.createUUIDTag(id)); out.setTag("Ids",a); Network.send(p,out); }
    private static void progress(EntityPlayerMP p,Session s) { var out=Network.message("progress"); out.setInteger("value",s.progress); out.setInteger("total",s.total); out.setInteger("count",s.demolishing.size()); Network.send(p,out); }
    public static void notice(EntityPlayerMP player,String key,Object... arguments) {
        if(player!=null) player.sendStatusMessage(new TextComponentTranslation("buildswarm."+key,arguments),true);
    }
    static void report(EntityPlayerMP player, Exception error) {
        if(error instanceof UserMessageException) player.sendStatusMessage(((UserMessageException)error).component(),true);
        else {
            BuildSwarm.LOG.debug("BuildSwarm server action failed",error);
            notice(player,"error.failed");
        }
    }
    private static BlockPos pos(NBTTagCompound t,String key) { if(!t.hasKey(key,4)) throw new UserMessageException("error.position_missing"); return BlockPos.fromLong(t.getLong(key)); }
    public static RayTraceResult aim(EntityPlayerMP p) {
        Vec3d eye=p.getPositionEyes(1f);
        Vec3d end=eye.add(p.getLookVec().scale(Config.RANGE.get()));
        RayTraceResult hit=p.getServerWorld().rayTraceBlocks(eye,end,false,false,true);
        return hit!=null?hit:new RayTraceResult(RayTraceResult.Type.MISS,end,EnumFacing.UP,new BlockPos(end));
    }
    private static StructureRecord target(EntityPlayerMP p) { var hit=aim(p); return hit.typeOfHit==RayTraceResult.Type.BLOCK?SwarmSavedData.get(p.getServerWorld()).at(hit.getBlockPos()):null; }
}
