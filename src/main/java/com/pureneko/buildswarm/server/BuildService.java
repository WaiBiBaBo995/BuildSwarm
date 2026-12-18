package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.UserMessageException;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.util.Rules;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

public final class BuildService {
    public static void start(ServerPlayer p,List<Definition> parts,BlockPos origin,int turns,int dx,int dz,int count) {
        start(p,parts,origin,turns,dx,dz,count,1,false);
    }
    static void start(ServerPlayer p,List<Definition> parts,BlockPos origin,int turns,int dx,int dz,int count,int requestedGap,boolean personal) {
        int gap=Placement.hasMek(parts)?net.minecraft.util.Mth.clamp(requestedGap,1,16):0;
        var level=p.serverLevel(); var data=SwarmSavedData.get(level); var gun=GunData.id(p.getMainHandItem());
        if(data.jobs.stream().anyMatch(j->j.gun.equals(gun))) throw new UserMessageException("error.ray_busy");
        if(count<1 || count>Config.MAX_BATCH.get() || (count>1 && Math.abs(dx)+Math.abs(dz)!=1)) throw new UserMessageException("error.batch");
        if(p.distanceToSqr(origin.getX()+0.5,origin.getY()+0.5,origin.getZ()+0.5)>64*64) throw new UserMessageException("error.anchor_range");
        int blocks=parts.stream().mapToInt(d->d.cells().size()).sum(); var size=Placement.size(parts,turns);
        boolean external=personal&&parts.stream().allMatch(d->d.id().equals(BlueprintService.ORDINARY)&&d.category().equals("external"));
        boolean sectional=external&&Placement.sectional(parts);
        if(sectional) {
            if((long)blocks*count>500_000) throw new UserMessageException("error.structure_size");
            for(var part:parts) {
                var span=Voxels.size(part.cells());
                if(part.cells().size()>Config.MAX_BLOCKS.get()||Math.max(span.getX(),Math.max(span.getY(),span.getZ()))>Config.MAX_AXIS.get())
                    throw new UserMessageException("error.structure_size");
            }
        } else if(blocks>Config.MAX_BLOCKS.get() || Math.max(size.getX(),Math.max(size.getY(),size.getZ()))>Config.MAX_AXIS.get()) throw new UserMessageException("error.structure_size");
        var offset=Placement.anchor(parts);
        List<StructureRecord> records=new ArrayList<>();
        List<List<Material>> costs=new ArrayList<>();
        // Each record already checks uniqueness within its own footprint.
        var occupied=count==1 && parts.size()==1 ? null : new BlockMask();
        for(int i=0;i<count;i++) for(var def:parts) {
            if(!def.buildable()) throw new UserMessageException("missing_recipe");
            var start=origin.offset(dx*(size.getX()+gap)*i,0,dz*(size.getZ()+gap)*i);
            var cells=Placement.transform(def,offset,start,turns);
            if(!def.allowSpecial()&&!external&&cells.stream().anyMatch(c->c.nbt()!=null)) {
                cells=cells.stream().map(c->c.nbt()==null?c:new Cell(c.pos(),c.state(),WorldSafety.sanitize(c.nbt(),false))).toList();
            }
            var rotation=Placement.rotation(turns);
            var machines=Assembly.transform(def.assemblies(),start.subtract(offset.rotate(rotation)),rotation);
            var record=new StructureRecord(p.getUUID(),def.id(),cells,machines);
            if(external&&!def.glue().isEmpty()) {
                var shift=start.subtract(offset.rotate(rotation));
                record.glue=def.glue().stream().map(b->b.at(shift,rotation)).toList();
                for(var box:record.glue) for(var pos:BlockPos.betweenClosed(box.min(),box.max())) {
                    if(!level.hasChunkAt(pos)||!level.getWorldBorder().isWithinBounds(pos)||!level.mayInteract(p,pos)
                            ||!record.footprint.contains(pos)&&!level.isEmptyBlock(pos))
                        throw new UserMessageException("error.invalid_position",pos.toShortString());
                }
            }
            for(var plan:record.plans(level)) {
                if(MachinePresets.isMek(plan.assembly().type())&&!MachinePresets.clearInterior(level,plan))
                    throw new UserMessageException("error.occupied",plan.assembly().origin().toShortString());
            }
            var entities=level.getEntitiesOfClass(LivingEntity.class,record.bounds,e->e.isAlive()&&!e.isSpectator());
            for(var cell:cells) {
                var pos=cell.pos();
                if((occupied!=null && !occupied.add(pos))||data.at(pos)!=null) throw new UserMessageException("error.overlap", pos.toShortString());
                if(level.isOutsideBuildHeight(pos)||!level.getWorldBorder().isWithinBounds(pos)||!level.hasChunkAt(pos)) throw new UserMessageException("error.invalid_position", pos.toShortString());
                if(!level.getBlockState(pos).canBeReplaced()) throw new UserMessageException("error.occupied", pos.toShortString());
                if(!def.allowSpecial()&&WorldSafety.special(cell.state())) throw new UserMessageException("error.special");
                if(!entities.isEmpty()&&!cell.state().getCollisionShape(level,pos).isEmpty()&&entities.stream().anyMatch(e->e.getBoundingBox().intersects(new AABB(pos)))) throw new UserMessageException("error.entity_collision");
                if(!WorldSafety.placeAllowed(p,level,cell)) throw new UserMessageException("error.place_denied", pos.toShortString());
            }
            records.add(record); costs.add(def.materials());
        }
        int total=Math.multiplyExact(blocks,count);
        int drones=Rules.drones(sectional?Placement.droneWork(parts,total):total,Config.FREE_BLOCKS.get(),Config.BLOCKS_PER_DRONE.get());
        boolean creative=p.isCreative();
        var job=new BuildJob(); job.sectional=sectional; job.owner=p.getUUID(); job.gun=gun; job.launchTicks=drones>0?24:0;
        if(creative) job.virtualDrones=drones;
        else job.drones=drones;
        if(!creative&&GunData.drones(p.getMainHandItem())<drones) throw new InventoryTransaction.MissingMaterials(net.minecraft.network.chat.Component.translatable("buildswarm.missing_drones", drones-GunData.drones(p.getMainHandItem())));
        var wear=ImportedGlue.payment(p,records);
        var payment=creative?null:InventoryTransaction.plan(p,costs,ServerActions.meMaterials(p));
        job.materials=MaterialFlow.create(p.level().registryAccess(),costs,payment,total,speed(job),job.launchTicks);
        // No world or inventory mutations occur before the entire request passes validation.
        if(payment!=null) InventoryTransaction.commit(p,payment);
        wear.run();
        if(job.drones>0) GunData.drones(p.getMainHandItem(),GunData.drones(p.getMainHandItem())-job.drones);
        for(int i=0;i<records.size();i++) { var r=records.get(i); if(payment!=null) r.paid.addAll(payment.parts().get(i)); data.add(r); job.parts.add(r.id); }
        data.jobs.add(job); data.changed(); ServerActions.notice(p,"notice.build_started");
        BuildEffects.sound(level,p.position(),SoundEvents.BEACON_ACTIVATE,0.45f,1.45f);
    }
    public static void tick(ServerLevel level) {
        var data=SwarmSavedData.get(level); boolean changed=false;
        LargeUndo.tick(level,data);
        for(var iterator=data.jobs.iterator();iterator.hasNext();) {
            var job=iterator.next(); var player=level.getServer().getPlayerList().getPlayer(job.owner);
            var records=job.parts.stream().map(data.structures::get).filter(Objects::nonNull).toList();
            if(records.isEmpty()) { returnDrones(level,data,job); iterator.remove(); changed=true; continue; }
            if(job.returnTicks>0) {
                if(job.returnTicks==1 && job.updatePart<records.size() && !loaded(level,records)) {
                    job.paused=true;
                    continue;
                }
                job.returnTicks--; changed=true;
                if(job.returnTicks==0) {
                    if(notifyNeighbors(level,job,records)) { finish(level,data,job,records); iterator.remove(); }
                    else job.returnTicks=1;
                }
                continue;
            }
            boolean wasPaused=job.paused;
            job.paused=player==null || player.serverLevel()!=level;
            if(!job.paused) job.paused=!loaded(level,records);
            if(job.paused) continue;
            if(job.retryTicks>0) { job.retryTicks--; job.paused=true; continue; }
            try {
                for(var r:records) if(!r.assemblies.isEmpty()) r.plans(level);
            } catch(UserMessageException e) {
                // A saved job may temporarily lack a required adapter after a pack change.
                if(!wasPaused) ServerActions.report(player,e);
                job.paused=true;
                job.retryTicks=19;
                continue;
            }
            int speed=speed(job);
            if(job.launchTicks>0) {
                if(job.materials!=null) job.materials.tick(player,job,records,speed);
                job.launchTicks--; changed=true; continue;
            }
            job.budget+=speed;
            int allowance=job.budget/20; job.budget%=20;
            if(allowance==0) {
                // Keep the last placement result until the next block is due. Do not
                // send extra placement events to other mods just to advance the effect.
                job.paused=wasPaused;
                if(!wasPaused&&job.materials!=null) job.materials.tick(player,job,records,speed);
                changed=true;
                continue;
            }
            for(int n=0;n<allowance;n++) {
                StructureRecord next=null;
                for(var r:records) if(r.placed<r.cells.size()&&(next==null||r.cells.get(r.placed).pos().getY()<next.cells.get(next.placed).pos().getY())) {
                    next=r;
                    if(job.sectional) break;
                }
                if(next==null) break;
                var cell=next.cells.get(next.placed);
                if(!level.getBlockState(cell.pos()).canBeReplaced()||!WorldSafety.placeAllowed(player,level,cell)) { job.paused=true; break; }
                var collisions=level.getEntitiesOfClass(LivingEntity.class,new AABB(cell.pos()),e->e.isAlive()&&!e.isSpectator());
                if(!collisions.isEmpty()&&!cell.state().getCollisionShape(level,cell.pos()).isEmpty()) { job.paused=true; break; }
                if(n==0&&job.materials!=null) job.materials.tick(player,job,records,speed);
                if(!next.deferred(level,cell.pos())) {
                    WorldSafety.place(level,cell);
                    if(!level.getBlockState(cell.pos()).is(cell.state().getBlock())) { job.paused=true; break; }
                }
                next.placed++;
                changed=true;
                if(n==0&&level.getGameTime()%3==0) {
                    var sound=cell.state().getSoundType(level,cell.pos(),player);
                    BuildEffects.sound(level,net.minecraft.world.phys.Vec3.atCenterOf(cell.pos()),sound.getPlaceSound(),0.45f,sound.getPitch());
                }
            }
            if(records.stream().allMatch(r->r.placed==r.cells.size())) {
                changed=true;
                if(job.updatePart==0 && job.updateCell==0) {
                    var result=assembleAll(level,player,records);
                    if(result==Formation.YIELD) continue;
                    if(result==Formation.BLOCKED) {
                        if(!wasPaused) ServerActions.notice(player,"machine.paused");
                        job.paused=true;
                        job.retryTicks=19;
                        continue;
                    }
                }
                if(!ImportedGlue.place(level,records)) {
                    if(!wasPaused) ServerActions.notice(player,"machine.paused");
                    job.paused=true;
                    job.retryTicks=19;
                    continue;
                }
                if(!notifyNeighbors(level,job,records)) continue;
                if(job.drones>0) job.returnTicks=24;
                else { finish(level,data,job,records); iterator.remove(); }
            }
        } if(changed) data.changed();
    }
    private static boolean loaded(ServerLevel level,List<StructureRecord> records) {
        for(var r:records) for(var pos:r.chunkSamples) if(!level.hasChunkAt(pos)) return false;
        return true;
    }
    static int speed(BuildJob job) { return (int)Math.min(Config.MAX_SPEED.get(),Config.BASE_SPEED.get()+(long)job.activeDrones()*Config.DRONE_SPEED.get()); }
    record Cursor(StructureRecord record,int index,int order) {
        Cell cell() { return record.cells.get(index); }
    }
    static List<Cell> upcoming(List<StructureRecord> records,int limit,boolean sectional) {
        List<Cell> result=new ArrayList<>();
        preview(records,limit,result,sectional);
        return result;
    }
    // Both the preview and arriving materials must use the same layer and part ordering as tick().
    static Cursor preview(List<StructureRecord> records,int limit,List<Cell> result,boolean sectional) {
        var order=Comparator.comparingInt(Cursor::order);
        if(!sectional) order=Comparator.comparingInt((Cursor c)->c.cell().pos().getY()).thenComparing(order);
        var queue=new PriorityQueue<Cursor>(order);
        for(int i=0;i<records.size();i++) {
            var record=records.get(i);
            if(record.placed<record.cells.size()) queue.add(new Cursor(record,record.placed,i));
        }
        Cursor cursor=null;
        while(limit>0&&!queue.isEmpty()) {
            limit--;
            cursor=queue.remove();
            if(result!=null) result.add(cursor.cell());
            if(limit>0&&cursor.index()+1<cursor.record().cells.size()) queue.add(new Cursor(cursor.record(),cursor.index()+1,cursor.order()));
        }
        return cursor;
    }
    private enum Formation { FINISHED, YIELD, BLOCKED }

    private static Formation assembleAll(ServerLevel level,ServerPlayer player,List<StructureRecord> records) {
        if(records.stream().allMatch(r->r.assemblies.isEmpty())) return Formation.FINISHED;
        long start=System.nanoTime();
        int built=0;
        // A native machine may try to assemble adjacent blocks itself. Finish its
        // neighbors first, also when they have separate bills and ledger records.
        for(int phase=0;phase<2;phase++) for(var record:records) {
            if(record.formed==record.assemblies.size()) continue;
            var plans=record.plans(level);
            while(record.formed<plans.size()) {
                var plan=plans.get(record.formed);
                if(plan.adapter().formsNeighbors(plan.assembly())!=(phase==1)) break;
                // Do not interrupt a native transaction. The saved formed count advances
                // only after verification, so a yield is distinct from a failed attempt.
                if(built>=16 || (built>0 && System.nanoTime()-start>=6_000_000L)) return Formation.YIELD;
                if(!assembleOne(level,player,plan)) return Formation.BLOCKED;
                record.formed++;
                built++;
            }
        }
        for(var r:records) if(!r.assemblies.isEmpty()) {
            for(var plan:r.plans(level)) plan.adapter().afterAssembly(level,plan.assembly());
        }
        return Formation.FINISHED;
    }

    private static boolean assembleOne(ServerLevel level,ServerPlayer player,
                                       Assemblies.Plan plan) {
        boolean mek=MachinePresets.isMek(plan.assembly().type());
        var deferred=plan.adapter().deferred();
        var previous=new ArrayList<Cell>(plan.cells().size());
        for(var cell:plan.cells()) {
            var pos=cell.pos();
            if(!level.hasChunkAt(pos)||!WorldSafety.placeAllowed(player,level,cell)) return false;
            var state=level.getBlockState(pos);
            if(mek ? !state.is(cell.state().getBlock()) : deferred ? !state.canBeReplaced() : state!=cell.state()) return false;
            if(WorldSafety.hasContents(level,pos)) return false;
            if(!level.getEntitiesOfClass(LivingEntity.class,new AABB(pos),e->e.isAlive()&&!e.isSpectator()).isEmpty())
                return false;
            previous.add(new Cell(pos,state,null));
        }
        boolean success;
        try {
            if(mek) return MachinePresets.prepare(level,plan)&&plan.formed(level);
            success=plan.adapter().form(player,plan.assembly(),plan.cells())&&plan.formed(level);
        } catch(RuntimeException ex) {
            BuildSwarm.LOG.warn("Failed to assemble {}",plan.assembly(),ex);
            if(mek) return false;
            success=false;
        }
        if(!success) {
            // A veto normally leaves all parts untouched. If a native callback stopped
            // mid-assembly, remove only this adapter's new blocks, never refund twice.
            if(previous.stream().anyMatch(c->plan.adapter().owns(level.getBlockState(c.pos())))) {
                WorldSafety.assemble(level,plan.cells(),()->{
                    plan.adapter().prepareRemoval(level,plan.assembly(),plan.cells());
                    for(var c:previous) {
                        var actual=level.getBlockState(c.pos());
                        if(plan.adapter().owns(actual)||actual.isAir()) WorldSafety.place(level,c);
                    }
                    return true;
                });
            }
            return false;
        }
        return true;
    }

    // Avoid a single end-of-build spike. Only loaded, reserved cells are visited, in
    // placement order. The saved cursor also handles jobs from older worlds on return.
    private static boolean notifyNeighbors(ServerLevel level,BuildJob job,List<StructureRecord> records) {
        long started=System.nanoTime();
        int updates=0;
        while(job.updatePart<records.size()) {
            var cells=records.get(job.updatePart).cells;
            while(job.updateCell<cells.size()) {
                // Avoid a timer call per block. The cell ceiling also bounds very cheap updates.
                if(updates==65536 || (updates>0 && (updates&1023)==0 && System.nanoTime()-started>=6_000_000L))
                    return false;
                updates++;
                var c=cells.get(job.updateCell++);
                level.blockUpdated(c.pos(),level.getBlockState(c.pos()).getBlock());
            }
            job.updatePart++;
            job.updateCell=0;
        }
        return true;
    }
    private static void finish(ServerLevel level,SwarmSavedData data,BuildJob job,List<StructureRecord> records) {
        for(var r:records) r.complete=true;
        for(var other:level.getServer().getAllLevels()) if(other!=level) { var history=SwarmSavedData.get(other); if(history.undo.remove(job.owner)!=null) history.changed(); }
        data.undo.put(job.owner,List.copyOf(job.parts)); returnDrones(level,data,job);
        BuildEffects.sound(level,records.get(0).bounds.getCenter(),SoundEvents.BEACON_DEACTIVATE,0.5f,1.5f);
        ServerActions.notice(level.getServer().getPlayerList().getPlayer(job.owner),"notice.build_done");
    }
    public static void cancel(ServerPlayer p,UUID id) {
        var level=p.serverLevel(); var data=SwarmSavedData.get(level);
        var job=data.jobs.stream().filter(j->j.id.equals(id)&&j.owner.equals(p.getUUID())).findFirst().orElseThrow(()->new UserMessageException("error.job_missing"));
        var records=job.parts.stream().map(data.structures::get).filter(Objects::nonNull).toList();
        for(var r:records) {
            if(!WorldSafety.intact(level,r,true)) throw new UserMessageException("error.rollback");
            for(int i=0;i<r.placed;i++) {
                var pos=r.cells.get(i).pos();
                if(!r.deferred(level,pos)&&!WorldSafety.breakAllowed(p,level,pos)) throw new UserMessageException("error.undo_denied");
            }
        }
        for(var r:records) { WorldSafety.erase(level,r,false); if(r.refundable) InventoryTransaction.refund(p,r.paid); data.remove(r); }
        returnDrones(level,data,job); data.jobs.remove(job); data.changed();
    }
    public static void undo(ServerPlayer p) {
        var level=p.serverLevel(); var data=SwarmSavedData.get(level); var ids=data.undo.get(p.getUUID());
        if(ids==null||ids.isEmpty()) throw new UserMessageException("error.nothing_to_undo");
        if(ids.size()==1) {
            var record=data.structures.get(ids.get(0));
            if(record!=null && LargeUndo.eligible(record)) {
                LargeUndo.begin(data,record,p);
                return;
            }
        }
        List<StructureRecord> records=new ArrayList<>();
        for(var id:ids) {
            var r=data.structures.get(id);
            if(r==null||!r.complete||!r.refundable||!r.owner.equals(p.getUUID())||!WorldSafety.intact(level,r,true)) throw new UserMessageException("error.undo_invalid");
            if(r.bounds.distanceToSqr(p.position())>64*64) throw new UserMessageException("error.undo_range");
            for(var c:r.cells) if(!WorldSafety.breakAllowed(p,level,c.pos())) throw new UserMessageException("error.undo_denied"); records.add(r);
        }
        for(var r:records) { WorldSafety.erase(level,r,false); InventoryTransaction.refund(p,r.paid); data.remove(r); }
        data.undo.remove(p.getUUID()); data.changed(); ServerActions.notice(p,"notice.build_undone");
    }
    private static void returnDrones(ServerLevel level,SwarmSavedData data,BuildJob job) {
        if(job.drones==0) return;
        var p=level.getServer().getPlayerList().getPlayer(job.owner);
        if(p!=null) for(int slot=0;slot<p.getInventory().getContainerSize();slot++) {
            var s=p.getInventory().getItem(slot); if(s.is(BuildSwarm.RAY.get())&&GunData.id(s).equals(job.gun)) {
                int available=GunData.freeDroneSlots(s,Config.DRONE_SLOTS.get()); int n=Math.min(available,job.drones); GunData.drones(s,GunData.drones(s)+n); job.drones-=n; p.containerMenu.broadcastChanges(); break;
            }
        }
        if(job.drones>0) data.pendingDrones.merge(job.owner,job.drones,Integer::sum); job.drones=0; data.changed();
    }
    public static void claim(ServerPlayer p) {
        int capacity=GunData.freeDroneSlots(p.getMainHandItem(),Config.DRONE_SLOTS.get());
        for(var level:p.server.getAllLevels()) {
            var data=SwarmSavedData.get(level); var items=data.pending.remove(p.getUUID()); if(items!=null) InventoryTransaction.refund(p,items);
            int owed=data.pendingDrones.getOrDefault(p.getUUID(),0),n=Math.min(capacity,owed); GunData.drones(p.getMainHandItem(),GunData.drones(p.getMainHandItem())+n); capacity-=n;
            if(owed==n) data.pendingDrones.remove(p.getUUID()); else data.pendingDrones.put(p.getUUID(),owed-n); data.changed();
        }
    }
}
