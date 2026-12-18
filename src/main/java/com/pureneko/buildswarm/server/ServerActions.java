package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.compat.IEDummyAdapter;

import com.pureneko.buildswarm.util.UserMessageException;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.compat.Ae2Integration;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.util.Rules;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.fml.ModList;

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
        List<UUID> demolishing=List.of(),warned=List.of();
        long warningUntil,lastHeartbeat,lastExpensive=-100,lastSync=-100,lastAeStatus=-100,lastAeToggle=-100,packetTick=-1,lastRevision=-1;
        int progress,total,packets;
        boolean requireRelease,confirmedContents,trackingJobs;
    }
    public static void handle(ServerPlayer p,CompoundTag t) {
        String op=t.getString("op");
        if(op.equals("drone_click")) { droneClick(p,t); return; }
        // The tool can leave the hand while an open menu or a paste response exits demolition.
        boolean clearRay=op.equals("ray_mode")&&!t.getBoolean("demolish");
        if(!clearRay&&(p.isSpectator()||(!p.getMainHandItem().is(BuildSwarm.RAY.get())&&!op.equals("ae_transfer")&&!op.equals("developer")))) {
            if(op.equals("build")) buildResult(p,t,false);
            if(op.equals("editor_save")) WorldStructurePack.failure(p,new UserMessageException("editor.gun"));
            if(op.equals("library")) LibraryActions.failed(p,t,new UserMessageException("editor.gun"));
            return;
        }
        var s=SESSIONS.computeIfAbsent(p.getUUID(),id->new Session()); long now=p.serverLevel().getGameTime();
        if(s.packetTick!=now) { s.packetTick=now; s.packets=0; }
        if(++s.packets>40) {
            if(op.equals("build")) buildResult(p,t,false);
            if(op.equals("editor_save")) WorldStructurePack.failure(p,new UserMessageException("editor.busy"));
            if(op.equals("library")) LibraryActions.failed(p,t,new UserMessageException("error.wait"));
            return;
        }
        try {
            switch(op) {
                case "ray_mode" -> {
                    boolean next=t.getBoolean("demolish");
                    if(next!=s.rayDemolition) {
                        s.rayDemolition=next;
                        syncRay(p,s,t.getBoolean("animate"));
                    }
                }
                case "developer" -> {
                    if(!p.hasPermissions(2)) {
                        if(s.developer) { s.developer=false; syncCatalog(p); }
                        notice(p,"editor.denied");
                        return;
                    }
                    s.developer=!s.developer;
                    syncCatalog(p);
                    notice(p,s.developer?"editor.on":"editor.off");
                }
                case "editor_save" -> {
                    if(!s.developer||!p.hasPermissions(2)) throw new UserMessageException("editor.denied");
                    WorldStructurePack.save(p,s,t);
                }
                case "demo_hover" -> Network.send(p,demolitionHover(p));
                case "ae_status" -> {
                    if(now-s.lastAeStatus>=10) { s.lastAeStatus=now; sendAeStatus(p); }
                }
                case "ae_toggle" -> {
                    if(ModList.get().isLoaded("ae2")&&now-s.lastAeToggle>=3) {
                        s.lastAeToggle=now;
                        p.getPersistentData().putBoolean(AE_MATERIALS,t.getBoolean("enabled"));
                        sendAeStatus(p);
                    } else sendAeStatus(p);
                }
                case "ae_transfer" -> {
                    expensive(s,now);
                    if(ModList.get().isLoaded("ae2")) Ae2Integration.transfer(p,t);
                }
                case "sync" -> { if(now-s.lastSync>=20) { s.lastSync=now; syncCatalog(p); } }
                case "quick_slots" -> QuickSlots.handle(p,t);
                case "external_create" -> {
                    var result=Network.message("external_create");
                    result.putUUID("request",t.getUUID("request"));
                    try {
                        expensive(s,now);
                        result.put("source",com.pureneko.buildswarm.external.CreateBlueprintSource.read(p));
                        Network.send(p,result);
                    } catch(Exception ex) {
                        result.remove("source");
                        var message=ex instanceof UserMessageException known?known.component():Component.translatable("buildswarm.personal.invalid");
                        result.putString("error",Component.Serializer.toJson(message));
                        Network.send(p,result);
                    }
                }
                case "library" -> s.library.handle(p,s,t,now);
                case "pick_structure" -> {
                    if(s.lastPick==now||s.rayDemolition) return;
                    s.lastPick=now;
                    var result=pickStructure(p,t.getInt("request"));
                    if(result!=null) Network.send(p,result);
                }
                case "select" -> {
                    s.library.clearProjection();
                    s.selected=new ResourceLocation(t.getString("id")); s.projectedBlueprint=null;
                    s.selectedPreview=t.contains("revision")&&t.getLong("revision")!=StructureCatalog.revision
                        ? null : MachinePresets.resolve(s.selected);
                }
                case "clear_projection" -> { s.selected=null; s.selectedPreview=null; s.projectedBlueprint=null; s.library.clearProjection(); }
                case "paste" -> {
                    var preview=BlueprintService.resolve(p);
                    boolean confirmed=t.getBoolean("confirm")&&preview.equals(s.preview);
                    sendBlueprint(p,s,preview,confirmed&&!preview.parts().isEmpty()?BlueprintAction.PASTE:BlueprintAction.PREVIEW);
                }
                case "build" -> {
                    expensive(s,now); List<Definition> parts;
                    if(!s.library.matches(t)) throw new UserMessageException("editor.preview_changed");
                    if(s.library.projecting()) {
                        if(!s.library.current()) {
                            Network.send(p,Network.message("review_structure"));
                            throw new UserMessageException("editor.preview_changed");
                        }
                        parts=s.library.resolveProjection(p);
                        PersonalTemplate.checkBatch(parts.size(),t.getInt("count"));
                    } else if(s.projectedBlueprint!=null) {
                        var preview=BlueprintService.resolve(p);
                        if(!preview.equals(s.projectedBlueprint)||preview.parts().isEmpty()) {
                            sendBlueprint(p,s,preview,BlueprintAction.PREVIEW);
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
                        parts=List.of(def);
                    }
                    BuildService.start(p,parts,pos(t,"origin"),Math.floorMod(t.getInt("rotation"),4),t.getInt("dx"),t.getInt("dz"),t.getInt("count"),t.getInt("gap"),s.library.projecting());
                    if(!t.getBoolean("continueProjection")) {
                        s.selected=null;
                        s.selectedPreview=null;
                        s.projectedBlueprint=null;
                        s.library.clearProjection();
                    }
                    buildResult(p,t,true);
                    syncWorld(p,s);
                }
                case "corner" -> {
                    var target=aim(p); if(target.getType()!=HitResult.Type.BLOCK) throw new UserMessageException("error.aim_block");
                    if(t.getBoolean("second")) s.cornerB=target.getBlockPos(); else s.cornerA=target.getBlockPos();
                    var out=Network.message("corners"); if(s.cornerA!=null) out.putLong("a",s.cornerA.asLong()); if(s.cornerB!=null) out.putLong("b",s.cornerB.asLong()); Network.send(p,out);
                }
                case "copy_begin" -> { s.cornerA=s.cornerB=null; s.selection.clear(); s.demolishing=List.of(); s.warned=List.of(); s.requireRelease=false; sendSelection(p,s); }
                case "copy" -> {
                    if(s.cornerA==null||s.cornerB==null) throw new UserMessageException("error.corners");
                    if(GunData.hasBlueprint(p.getMainHandItem())&&!t.getBoolean("overwrite")) { Network.send(p,Network.message("confirm_overwrite")); return; }
                    expensive(s,now);
                    var blueprint=BlueprintService.capture(p,s.cornerA,s.cornerB); GunData.blueprint(p.getMainHandItem(),blueprint); p.containerMenu.broadcastChanges();
                    sendBlueprint(p,s,BlueprintService.resolve(p),BlueprintAction.CAPTURE);
                    s.cornerA=s.cornerB=null;
                    notice(p,"notice.blueprint_saved");
                }
                case "undo" -> { expensive(s,now); BuildService.undo(p); }
                case "demo_select" -> {
                    s.demolishing=List.of(); var r=target(p);
                    if(r!=null&&s.stroke.add(r.id)) {
                        if(!s.selection.remove(r.id)) {
                            if(s.selection.size()>=Config.MAX_DEMOLITION.get()) throw new UserMessageException("error.selection_limit");
                            validateDemolition(p,r); s.selection.add(r.id);
                        }
                        s.warned=List.of(); s.requireRelease=false; sendSelection(p,s); progress(p,s);
                    }
                }
                case "demo_clear" -> { s.selection.clear(); s.stroke.clear(); s.demolishing=List.of(); s.warned=List.of(); s.requireRelease=false; sendSelection(p,s); progress(p,s); }
                case "demo_start" -> { s.lastHeartbeat=now; if(!s.requireRelease) beginDemolition(p,s); }
                case "demo_stop" -> { s.stroke.clear(); s.demolishing=List.of(); s.progress=0; s.requireRelease=false; progress(p,s); }
                case "cancel_job" -> { expensive(s,now); BuildService.cancel(p,t.getUUID("id")); }
                case "claim" -> { expensive(s,now); BuildService.claim(p); }
                default -> { }
            }
        } catch(Exception e) {
            if(op.equals("build")) buildResult(p,t,false);
            if(op.equals("editor_save")) WorldStructurePack.failure(p,e);
            else if(op.equals("library")) LibraryActions.failed(p,t,e);
            else report(p,e);
        }
    }
    static InventoryTransaction.ExternalMaterials meMaterials(ServerPlayer player) {
        return ModList.get().isLoaded("ae2")&&player.getPersistentData().getBoolean(AE_MATERIALS)
            ? Ae2Integration.materials(player) : null;
    }
    private static void sendAeStatus(ServerPlayer player) {
        var status=Network.message("ae_status");
        boolean enabled=ModList.get().isLoaded("ae2")&&player.getPersistentData().getBoolean(AE_MATERIALS);
        status.putBoolean("enabled",enabled);
        status.putBoolean("connected",enabled&&meMaterials(player)!=null);
        Network.send(player,status);
    }
    private static void buildResult(ServerPlayer p,CompoundTag request,boolean accepted) {
        var result=Network.message("build_result"); result.putInt("request",request.getInt("request"));
        result.putBoolean("accepted",accepted); Network.send(p,result);
    }
    private static void droneClick(ServerPlayer p,CompoundTag t) {
        if(p.isSpectator()||t.getInt("menu")!=p.containerMenu.containerId) return;
        net.minecraft.world.item.ItemStack gun;
        if(t.contains("inventorySlot")&&p.isCreative()) {
            int index=t.getInt("inventorySlot"); if(index<0||index>=p.getInventory().getContainerSize()) return; gun=p.getInventory().getItem(index);
        } else {
            int index=t.getInt("slot"); if(index<0||index>=p.containerMenu.slots.size()) return;
            var slot=p.containerMenu.getSlot(index); if(!slot.allowModification(p)) return; gun=slot.getItem();
        }
        if(!gun.is(BuildSwarm.RAY.get())) return;
        int index=t.getInt("droneSlot"),button=t.getInt("button");
        if(index < -1 || index >= 16 || button < 0 || button > 1) return;
        boolean creativeInventory=t.contains("inventorySlot")&&p.isCreative();
        if(creativeInventory) {
            var supplied=net.minecraft.world.item.ItemStack.of(t.getCompound("creativeCursor"));
            if((!supplied.isEmpty()&&!supplied.is(BuildSwarm.DRONE.get()))||supplied.getCount()>64) return;
            p.containerMenu.setCarried(supplied);
        }
        var cursor=p.containerMenu.getCarried(); int current=GunData.drones(gun);
        int[] amounts=GunData.droneSlots(gun);
        if(index==-1) {
            if(button==0&&cursor.is(BuildSwarm.DRONE.get())) {
                int n=Math.min(cursor.getCount(),GunData.freeDroneSlots(gun,Config.DRONE_SLOTS.get()));
                cursor.shrink(n); GunData.drones(gun,current+n);
            }
        } else if(index<Config.DRONE_SLOTS.get()||amounts[index]>0) {
            int stored=amounts[index];
            if(button==0&&t.getBoolean("shift")&&cursor.isEmpty()) {
                amounts[index]-=insertDrones(p,stored);
            } else if(cursor.isEmpty()&&stored>0) {
                int n=button==0?stored:(stored+1)/2;
                amounts[index]-=n; p.containerMenu.setCarried(new net.minecraft.world.item.ItemStack(BuildSwarm.DRONE.get(),n));
            } else if(cursor.is(BuildSwarm.DRONE.get())&&index<Config.DRONE_SLOTS.get()) {
                int n=Math.min(64-stored,button==0?cursor.getCount():1);
                amounts[index]+=n; cursor.shrink(n);
            }
            GunData.droneSlots(gun,amounts);
        }
        p.containerMenu.broadcastFullState();
        if(creativeInventory) {
            var out=Network.message("drone_inventory"); out.putInt("slot",t.getInt("inventorySlot")); out.putIntArray("slots",GunData.droneSlots(gun)); if(!p.containerMenu.getCarried().isEmpty()) out.put("cursor",p.containerMenu.getCarried().save(new net.minecraft.nbt.CompoundTag())); Network.send(p,out);
        }
        if(current!=GunData.drones(gun)) BuildEffects.sound(p,net.minecraft.sounds.SoundEvents.BUNDLE_INSERT,0.45f,1.2f);
    }
    private static int insertDrones(ServerPlayer player,int count) {
        var inventory=player.getInventory();
        int remaining=count;
        for(int pass=0;pass<2;pass++) for(int i=0;i<36&&remaining>0;i++) {
            var stack=inventory.getItem(i);
            if(pass==0&&stack.is(BuildSwarm.DRONE.get())&&!stack.hasTag()) {
                int n=Math.min(remaining,64-stack.getCount()); stack.grow(n); remaining-=n;
            } else if(pass==1&&stack.isEmpty()) {
                inventory.setItem(i,new net.minecraft.world.item.ItemStack(BuildSwarm.DRONE.get(),remaining)); remaining=0;
            }
        }
        inventory.setChanged(); return count-remaining;
    }
    private static void expensive(Session s,long now) { if(now-s.lastExpensive<5) throw new UserMessageException("error.wait"); s.lastExpensive=now; }
    private static void beginDemolition(ServerPlayer p,Session s) {
        var data=SwarmSavedData.get(p.serverLevel());
        var aimed=s.selection.isEmpty()?target(p):null;
        List<UUID> ids=aimed==null?List.copyOf(s.selection):List.of(aimed.id);
        if(ids.isEmpty()) return;
        if(ids.equals(s.demolishing)) return;
        double seconds=0; boolean contents=false;
        for(var id:ids) { var r=data.structures.get(id); if(r==null) throw new UserMessageException("error.structure_missing"); validateDemolition(p,r); seconds+=Rules.demolitionSeconds(r.cells.size(),Config.DEMOLISH_BASE.get()); contents|=r.cells.stream().anyMatch(c->WorldSafety.hasContents(p.serverLevel(),c.pos())); }
        long now=p.serverLevel().getGameTime();
        if(contents&&(!ids.equals(s.warned)||now>s.warningUntil)) {
            s.warned=ids; s.warningUntil=now+200; s.requireRelease=true;
            boolean device=ids.stream().map(data.structures::get).flatMap(r->r.assemblies.stream())
                .anyMatch(a->IEDummyAdapter.isDummy(a.type()));
            notice(p,device?"notice.demolition_device":"notice.demolition_contents"); return;
        }
        s.confirmedContents=contents; s.demolishing=ids; s.progress=0; s.total=Rules.secondsToTicks(seconds/ids.size()*Config.DEMOLISH_MULTIPLIER.get()); progress(p,s);
    }
    public static void tick(ServerLevel level) {
        for(var p:level.players()) {
            var s=SESSIONS.get(p.getUUID()); if(s==null) continue;
            s.library.tick(level.getGameTime());
            if(s.rayDemolition||s.visibleRaySlot>=0||s.lastHotbarSlot!=p.getInventory().selected) syncRay(p,s,false);
            if(s.developer&&(!p.hasPermissions(2)||p.isSpectator())) { s.developer=false; syncCatalog(p); }
            if(!s.demolishing.isEmpty()) {
                if(!p.getMainHandItem().is(BuildSwarm.RAY.get())||p.isSpectator()||level.getGameTime()-s.lastHeartbeat>8) { s.demolishing=List.of(); s.progress=0; progress(p,s); }
                else try {
                    var data=SwarmSavedData.get(level); List<StructureRecord> records=new ArrayList<>();
                    for(var id:s.demolishing) { var r=data.structures.get(id); if(r==null||r.bounds.distanceToSqr(p.position())>64*64) throw new UserMessageException("error.target_invalid"); records.add(r); }
                    s.progress++;
                    if(s.progress>=s.total) {
                        for(var r:records) { validateDemolition(p,r); if(!s.confirmedContents&&r.cells.stream().anyMatch(c->WorldSafety.hasContents(level,c.pos()))) throw new UserMessageException("error.contents_changed"); }
                        for(var r:records) dismantleChecked(level,r,p);
                        s.selection.clear(); s.demolishing=List.of(); s.warned=List.of(); s.progress=0; sendSelection(p,s);
                    } if(level.getGameTime()%2==0||s.demolishing.isEmpty()) progress(p,s);
                } catch(Exception e) { report(p,e); s.demolishing=List.of(); s.progress=0; progress(p,s); }
            }
        }
        if(level.getGameTime()%5==0) {
            var data=SwarmSavedData.get(level);
            for(var p:level.players()) {
                var session=SESSIONS.get(p.getUUID());
                boolean hasJobs=!data.jobs.isEmpty();
                if(hasJobs||p.getMainHandItem().is(BuildSwarm.RAY.get())||(session!=null&&session.trackingJobs)) {
                    if(session==null) session=SESSIONS.computeIfAbsent(p.getUUID(),id->new Session());
                    syncWorld(p,session);
                }
            }
        }
    }
    // The equip gesture and the demolition colour travel together, without writing item data.
    private static int redSlot(ServerPlayer player,Session session) {
        return session.rayDemolition&&!player.isSpectator()&&player.getMainHandItem().is(BuildSwarm.RAY.get())
            ?player.getInventory().selected:-1;
    }
    private static CompoundTag rayAppearance(ServerPlayer player,boolean red,boolean animate) {
        var out=Network.message("ray_mode");
        out.putUUID("player",player.getUUID());
        out.putBoolean("demolish",red);
        out.putBoolean("animate",animate);
        return out;
    }
    static void syncRay(ServerPlayer player,Session session,boolean animate) {
        int selected=player.getInventory().selected;
        boolean equip=session.lastHotbarSlot>=0&&session.lastHotbarSlot!=selected&&!animate
            &&player.getMainHandItem().is(BuildSwarm.RAY.get())&&!player.isSpectator();
        session.lastHotbarSlot=selected;
        int slot=redSlot(player,session);
        if(session.visibleRaySlot==slot&&!equip) return;
        session.visibleRaySlot=slot;
        var packet=rayAppearance(player,slot>=0,animate);
        if(equip) packet.putBoolean("equip",true);
        Network.sendToTracking(player,packet);
    }
    static void startTrackingRay(ServerPlayer observer,ServerPlayer subject) {
        var session=SESSIONS.get(subject.getUUID());
        if(session!=null&&redSlot(subject,session)>=0) Network.send(observer,rayAppearance(subject,true,false));
    }
    private static void validateDemolition(ServerPlayer p,StructureRecord r) {
        if(!r.complete) throw new UserMessageException("error.construction_unfinished");
        if(Config.OWNER_ONLY.get()&&!r.owner.equals(p.getUUID())&&!p.hasPermissions(2)) throw new UserMessageException("error.owner");
        if(r.bounds.distanceToSqr(p.position())>64*64) throw new UserMessageException("error.demolition_range");
        for(var c:r.cells) if(!p.serverLevel().hasChunkAt(c.pos())||!WorldSafety.breakAllowed(p,p.serverLevel(),c.pos())) throw new UserMessageException("error.demolition_denied");
        if(r.assemblies.stream().anyMatch(a->MachinePresets.isMek(a.type()))&&!WorldSafety.intact(p.serverLevel(),r,true))
            throw new UserMessageException("variant.empty_first");
        if(!WorldSafety.demolitionIntact(p.serverLevel(),r)) throw new UserMessageException("error.target_invalid");
        if(!WorldSafety.machinesIntact(p.serverLevel(),r)) throw new UserMessageException("machine.invalid");
        if(!WorldSafety.canRemoveMachines(p.serverLevel(),r,false)) throw new UserMessageException("machine.secure_first");
    }
    // Vanilla removal events can target a single edge. Check the entire bill before
    // refunding, just as a selection in the demolition UI does.
    public static boolean dismantle(ServerLevel level,StructureRecord r,ServerPlayer executor) {
        if(SwarmSavedData.get(level).structures.get(r.id)!=r || !r.complete) return false;
        try {
            if(executor!=null) {
                if(executor.level()!=level) return false;
                validateDemolition(executor,r);
            } else {
                for(var sample:r.chunkSamples) if(!level.hasChunkAt(sample)) return false;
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
    private static void dismantleChecked(ServerLevel level,StructureRecord r,ServerPlayer executor) {
        var data=SwarmSavedData.get(level); if(!data.structures.containsKey(r.id)) return;
        WorldSafety.erase(level,r,true); data.remove(r);
        BuildEffects.sound(level,r.bounds.getCenter(),net.minecraft.sounds.SoundEvents.ANVIL_BREAK,0.45f,1.45f);
        if(r.refundable) {
            if(executor!=null) InventoryTransaction.refund(executor,r.paid);
            else { var owner=level.getServer().getPlayerList().getPlayer(r.owner); if(owner!=null) InventoryTransaction.refund(owner,r.paid); else data.pending.computeIfAbsent(r.owner,id->new ArrayList<>()).addAll(r.paid); }
        } data.changed();
    }
    public static boolean canView(ServerPlayer p,ResourceLocation id) {
        if(!StructureCatalog.hidden(id)) return true;
        var session=SESSIONS.get(p.getUUID());
        return session!=null&&session.developer&&!p.isSpectator()&&p.hasPermissions(2);
    }
    public static void syncCatalog(ServerPlayer p) {
        var session=SESSIONS.computeIfAbsent(p.getUUID(),id->new Session());
        boolean editor=session.developer&&!p.isSpectator()&&p.hasPermissions(2);
        var clear=Network.message("catalog_clear");
        clear.putBoolean("developer",editor);
        clear.putLong("revision",StructureCatalog.revision);
        Network.send(p,clear);
        for(var def:StructureCatalog.ALL.values()) {
            if(!editor&&StructureCatalog.hidden(def.id())) continue;
            var out=Network.message("catalog_entry");
            if(editor) {
                var recipe=StructureCatalog.recipesByStructure.get(def.id());
                if(recipe!=null) {
                    out.putBoolean("hidden",recipe.hidden());
                    out.putBoolean("auto",recipe.autoMaterials());
                    Material.writeList(out,"manual",recipe.materials().orElse(List.of()),p.level().registryAccess());
                }
            }
            out.put("definition",def.save(p.level().registryAccess()));
            Network.send(p,out);
        }
        for(var category:StructureCatalog.CATEGORIES) {
            var out=Network.message("catalog_category");
            var visible=editor?category:new StructureCategory(category.id(),category.order(),
                category.structures().stream().filter(id->!StructureCatalog.hidden(id)).toList());
            if(!editor&&visible.structures().isEmpty()) continue;
            out.put("category",visible.save());
            Network.send(p,out);
        }
        Network.send(p,Network.message("catalog_done")); syncWorld(p,session);
    }
    private enum BlueprintAction { PREVIEW, CAPTURE, PASTE }
    private static void sendBlueprint(ServerPlayer p,Session session,BlueprintService.Preview preview,BlueprintAction action) {
        boolean paste=action==BlueprintAction.PASTE;
        session.preview=preview;
        if(paste) {
            session.library.clearProjection();
            session.selected=null;
            session.selectedPreview=null;
            session.projectedBlueprint=preview;
        }
        var out=Network.message("blueprint");
        var list=new ListTag();
        for(var def:preview.parts()) list.add(def.save(p.level().registryAccess()));
        var skipped=new CompoundTag();
        preview.skipped().forEach(skipped::putInt);
        out.put("skipped",skipped); out.put("Parts",list); out.putBoolean("paste",paste);
        if(action==BlueprintAction.CAPTURE) out.putBoolean("captured",true);
        Network.send(p,out);
    }

    // This is a read-only lookup. The client uses the normal selection path only
    // if the reply is still relevant, so a miss or delayed response changes nothing.
    static CompoundTag pickStructure(ServerPlayer player,int request) {
        var record=target(player);
        if(record==null||!record.complete||record.source.equals(BlueprintService.ORDINARY)) return null;
        var source=MachinePresets.resolve(record.source);
        if(source==null||!source.buildable()||!canView(player,record.source)) return null;
        var min=BlockPos.containing(record.bounds.minX,record.bounds.minY,record.bounds.minZ);
        int turns=BlueprintService.matchingTurns(source,record.cells,min,record.assemblies);
        if(turns<0) return null;
        var result=Network.message("pick_structure");
        result.putInt("request",request);
        result.putString("id",source.id().toString());
        result.putInt("rotation",turns);
        result.putLong("revision",StructureCatalog.revision);
        return result;
    }

    // A large or hollow bounding box may contain blocks that belong to another structure.
    static CompoundTag demolitionHover(ServerPlayer p) {
        var hit=aim(p);
        var out=Network.message("demo_hover");
        out.putString("Dimension",p.serverLevel().dimension().location().toString());
        if(hit.getType()==HitResult.Type.BLOCK) {
            var pos=hit.getBlockPos();
            out.putLong("pos",pos.asLong());
            var record=SwarmSavedData.get(p.serverLevel()).at(pos);
            if(record!=null) out.putUUID("id",record.id);
        }
        return out;
    }
    public static void syncWorld(ServerPlayer p,Session s) {
        var data=SwarmSavedData.get(p.serverLevel()); var out=Network.message("world"); var list=new ListTag();
        out.putString("Dimension",p.serverLevel().dimension().location().toString());
        double range=Config.HIGHLIGHT_RANGE.get();
        if(p.getMainHandItem().is(BuildSwarm.RAY.get())) for(var r:data.structures.values()) if(r.bounds.distanceToSqr(p.position())<=range*range&&p.serverLevel().hasChunkAt(r.cells.get(0).pos())) list.add(r.summary()); out.put("Structures",list);
        var jobs=new ListTag();
        for(var j:data.jobs) {
            var row=j.summary(); int placed=0,total=0; AABB bounds=null;
            List<StructureRecord> records=new ArrayList<>();
            for(var id:j.parts) { var r=data.structures.get(id); if(r!=null) { records.add(r); placed+=r.placed; total+=r.cells.size(); bounds=bounds==null?r.bounds:bounds.minmax(r.bounds); } }
            row.putInt("Placed",placed); row.putInt("Total",total); row.putBoolean("Paused",j.paused);
            if(j.owner.equals(p.getUUID())&&!records.isEmpty()) {
                var first=records.get(0).source;
                if(records.stream().allMatch(record->first.equals(record.source))) row.putString("Source",first.toString());
            }
            if(bounds!=null) { row.putDouble("X",bounds.getCenter().x); row.putDouble("Y",bounds.minY); row.putDouble("Z",bounds.getCenter().z); row.putDouble("Width",Math.max(bounds.getXsize(),bounds.getZsize())); row.putDouble("Height",bounds.getYsize()); }
            if(j.owner.equals(p.getUUID())||(bounds!=null&&bounds.distanceToSqr(p.position())<=range*range)) {
                if(bounds!=null&&bounds.getZsize()>bounds.getXsize()) row.putBoolean("AlongZ",true);
                if(!j.paused&&j.returnTicks==0&&placed<total) {
                    var upcoming=BuildService.upcoming(records,Math.min(600,Math.max(1,(BuildService.speed(j)+1)/2)),j.sectional);
                    row.put("Upcoming",Voxels.write(upcoming.stream().map(c->new Cell(c.pos(),c.state(),null)).toList()));
                }
                jobs.add(row);
            }
        }
        s.trackingJobs=!jobs.isEmpty();
        out.put("Jobs",jobs); out.putInt("PendingDrones",data.pendingDrones.getOrDefault(p.getUUID(),0)); Network.send(p,out);
    }
    private static void sendSelection(ServerPlayer p,Session s) { var out=Network.message("selection"); var a=new ListTag(); for(var id:s.selection) a.add(NbtUtils.createUUID(id)); out.put("Ids",a); Network.send(p,out); }
    private static void progress(ServerPlayer p,Session s) { var out=Network.message("progress"); out.putInt("value",s.progress); out.putInt("total",s.total); out.putInt("count",s.demolishing.size()); Network.send(p,out); }
    public static void notice(ServerPlayer player,String key,Object... arguments) {
        if(player!=null) player.displayClientMessage(Component.translatable("buildswarm."+key,arguments),true);
    }
    static void report(ServerPlayer player, Exception error) {
        if(error instanceof UserMessageException message) player.displayClientMessage(message.component(),true);
        else {
            BuildSwarm.LOG.debug("BuildSwarm server action failed",error);
            notice(player,"error.failed");
        }
    }
    private static BlockPos pos(CompoundTag t,String key) { if(!t.contains(key,Tag.TAG_LONG)) throw new UserMessageException("error.position_missing"); return BlockPos.of(t.getLong(key)); }
    public static BlockHitResult aim(ServerPlayer p) { var eye=p.getEyePosition(); return p.serverLevel().clip(new ClipContext(eye,eye.add(p.getLookAngle().scale(Config.RANGE.get())),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p)); }
    private static StructureRecord target(ServerPlayer p) { var hit=aim(p); return hit.getType()==HitResult.Type.BLOCK?SwarmSavedData.get(p.serverLevel()).at(hit.getBlockPos()):null; }
}
