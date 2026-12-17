package com.pureneko.buildswarm.server;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import blusunrize.immersiveengineering.api.multiblocks.*;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import java.nio.file.Files;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.network.BlueprintShare;
import net.minecraft.server.level.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class NativeAssemblyChecks {
    private static net.minecraft.server.level.ServerPlayer survival(GameTestHelper h) {
        var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(),"swarm-test"),false);
        var player=new net.minecraft.server.level.ServerPlayer(h.getLevel().getServer(),h.getLevel(),cookie.gameProfile(),cookie.clientInformation());
        var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND); new EmbeddedChannel(connection);
        net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection,player,cookie); player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); return player;
    }

    private static final ResourceLocation OVEN=ResourceLocation.parse("immersiveengineering:multiblocks/coke_oven");
    private static final ResourceLocation BIRCH=ResourceLocation.parse("minecraft:birch_planks");

    private static void check(boolean ok,String message) {
        if(!ok) throw new AssertionError(message);
    }
    private static void reject(Runnable task,String message) {
        try { task.run(); }
        catch(com.pureneko.buildswarm.util.UserMessageException expected) { return; }
        throw new AssertionError(message);
    }

    private static Definition machine(ServerLevel level,Assembly a) {
        var cells=Assemblies.resolve(level,a).cells();
        return new Definition(BlueprintService.ORDINARY,"blueprint",cells,StructureMaterials.fromTemplate(cells),true,false,List.of(a));
    }

    private static BuildJob start(ServerPlayer p,List<Definition> parts,BlockPos pos,int turns,int count) {
        BuildService.start(p,parts,pos,turns,1,0,count);
        return SwarmSavedData.get(p.serverLevel()).jobs.stream().filter(j->j.owner.equals(p.getUUID())).findFirst().orElseThrow();
    }

    private static List<StructureRecord> finish(ServerPlayer p,BuildJob job) {
        var level=p.serverLevel();
        var data=SwarmSavedData.get(level);
        for(int tick=0;tick<1000&&data.jobs.contains(job);tick++) BuildService.tick(level);
        check(!data.jobs.contains(job),"Construction stalled "+job.parts.stream().map(data.structures::get).map(r->r.assemblies).toList());
        var records=job.parts.stream().map(data.structures::get).toList();
        for(var r:records) {
            check(r.complete&&r.formed==r.assemblies.size()&&WorldSafety.intact(level,r,true),"Incomplete construction "+r.assemblies);
            var reloaded=StructureRecord.load(r.save(level.registryAccess()),level.registryAccess());
            check(reloaded.assemblies.equals(r.assemblies)&&WorldSafety.intact(level,reloaded,true),"Lost assembly on disk");
        }
        return records;
    }

    private static List<Definition> exchange(ServerPlayer p,BlockPos min,BlockPos max) {
        var blueprint=BlueprintService.capture(p,min,max);
        GunData.blueprint(p.getMainHandItem(),blueprint);
        var captured=BlueprintService.read(p);
        var stored=PersonalTemplate.capture(p);
        var share=BlueprintShare.decode(new BlueprintShare("factory",stored).encode());
        var restored=PersonalTemplate.resolve(p,share.template());
        check(restored.size()==captured.size(),"Part count changed");
        for(int i=0;i<restored.size();i++) {
            var a=captured.get(i);
            var b=restored.get(i);
            check(a.assemblies().equals(b.assemblies())&&a.materials().equals(b.materials())&&b.cells().stream().noneMatch(c->c.nbt()!=null),
                "Machine reference, price or data changed "+b.assemblies());
        }
        return restored;
    }

    private static List<Definition> exchange(ServerPlayer p,StructureRecord r) {
        var b=r.bounds;
        return exchange(p,BlockPos.containing(b.minX,b.minY,b.minZ),BlockPos.containing(b.maxX-1,b.maxY-1,b.maxZ-1));
    }

    private static void removed(ServerLevel level,List<StructureRecord> records) {
        var data=SwarmSavedData.get(level);
        for(var r:records) {
            for(var c:r.cells) check(level.getBlockState(c.pos()).isAir()&&data.at(c.pos())==null,"Residue at "+c.pos()+" "+r.assemblies);
            check(level.getEntitiesOfClass(ItemEntity.class,r.bounds.inflate(0.5)).isEmpty(),"Unexpected drop "+r.assemblies);
        }
    }

    private static int power(ServerLevel level,StructureRecord crusher,boolean charge) {
        for(var cell:crusher.cells) for(var side:Direction.values()) {
            var pos=cell.pos();
            var port=level.getCapability(Capabilities.EnergyStorage.BLOCK,pos,side);
            if(port==null || !port.canReceive()) continue;
            if(charge) check(port.receiveEnergy(512,false)==512,"Could not power the source crusher");
            return port.getEnergyStored();
        }
        throw new AssertionError("No power input on the IE crusher");
    }

    private static void energy(ServerPlayer p,BlockPos at) {
        var level=p.serverLevel();
        var ref=new Assembly(ResourceLocation.parse("immersiveengineering:multiblocks/crusher"),
            BlockPos.ZERO,Direction.NORTH,true,Optional.empty());
        var original=finish(p,start(p,List.of(machine(level,ref)),at,0,1)).get(0);
        check(power(level,original,true)==512,"Power not stored");
        reject(()->BuildService.undo(p),"Undo must refuse a powered machine");
        var shared=exchange(p,original);
        var clone=finish(p,start(p,shared,at.south(9),1,1)).get(0);
        check(power(level,clone,false)==0 && power(level,original,false)==512,"Power copied or consumed");
        BuildService.undo(p);
        check(ServerActions.dismantle(level,original,p),"Could not remove powered source");
        removed(level,List.of(original,clone));
        System.out.println("[MACHINES] powered mirrored crusher kept 512 FE at source and 0 FE in rotated copy");
    }

    private static void matrix(ServerPlayer p,BlockPos at) {
        var level=p.serverLevel();
        var refs=new ArrayList<Assembly>();
        for(var d:List.of(Direction.EAST,Direction.SOUTH,Direction.UP))
            refs.add(new Assembly(Assembly.WHEEL,BlockPos.ZERO,d,false,Optional.of(BIRCH)));
        int rejected=0;
        for(var mb:MultiblockHandler.getMultiblocks()) {
            if(!(mb instanceof TemplateMultiblock tm)||!tm.getUniqueName().getNamespace().equals("immersiveengineering")) continue;
            var ref=new Assembly(tm.getUniqueName(),BlockPos.ZERO,Direction.NORTH,false,Optional.empty());
            refs.add(ref);
            if(!tm.canBeMirrored()) continue;
            var mirrored=new Assembly(ref.type(),ref.origin(),ref.facing(),true,Optional.empty());
            if(!tm.getBlock().defaultBlockState().hasProperty(blusunrize.immersiveengineering.api.IEProperties.MIRRORED)
                ||tm.getUniqueName().getPath().equals("multiblocks/chunk_loader")) {
                reject(()->machine(level,mirrored),"Unformable mirror accepted "+mirrored);
                System.out.println("[MACHINES] rejected impossible mirror "+mirrored.type());
                rejected++;
            } else refs.add(mirrored);
        }
        check(refs.stream().anyMatch(a->a.type().equals(OVEN))&&refs.size()>=30,"IE registry not initialized");
        for(var ref:refs) {
            var source=machine(level,ref);
            for(int i=0;i<4;i++) {
                var records=finish(p,start(p,List.of(source),at,i,1));
                var record=records.get(0);
                for(var cell:record.cells) if(cell.state().is(Blocks.CAULDRON))
                    check(level.getPoiManager().getType(cell.pos()).equals(net.minecraft.world.entity.ai.village.poi.PoiTypes.forState(level.getBlockState(cell.pos()))),
                        "Stale cauldron POI after formation "+cell.pos());
                var copied=exchange(p,record).get(0);
                var actual=copied.assemblies().get(0);
                if(ref.type().equals(Assembly.WHEEL)) {
                    var full=BlueprintLibrary.thumbnail(List.of(copied));
                    check(Assembly.read(full).get(0).finish().orElseThrow().equals(BIRCH),"Wheel finish missing in library");
                    var reduced=Placement.iconCells(List.of(copied),BlockPos.ZERO,3);
                    check(!reduced.isEmpty()&&reduced.stream().allMatch(c->c.state().is(Blocks.BIRCH_PLANKS)),
                        "Reduced icon must show the correct timber instead of invisible cells");
                }
                var expected=ref.at(BlockPos.ZERO,Placement.rotation(i));
                check(actual.facing()==expected.facing()&&actual.mirrored()==expected.mirrored()&&actual.finish().equals(ref.finish())
                    &&actual.type().equals(expected.type()),"Changed orientation or finish "+ref+" to "+actual);
                check(copied.cells().size()==record.cells.size(),"Truncated capture "+ref);
                BuildService.undo(p);
                removed(level,records);
                // Run the next angle from the share result, avoiding a synthetic-only formation test.
                source=copied;
                ref=actual;
            }
            System.out.println("[MACHINES] rotated, captured, shared, undone "+ref.type()+" mirror="+ref.mirrored());
        }
        System.out.println("[MACHINES] matrix="+refs.size()+" rotations="+(4*refs.size())+" invalid_mirrors="+rejected);
    }

    public static final class Gate {
        boolean denyAssembly,denyPlacement,denyBrick;
        int bricks;
        int denyCells,denials;
        @SubscribeEvent public void multi(BlockEvent.EntityMultiPlaceEvent event) {
            if(denyCells>0 && event.getReplacedBlockSnapshots().size()==denyCells) {
                event.setCanceled(true);
                denials++;
            }
        }
        BlockPos protectedCell;
        @SubscribeEvent public void denyBreak(BlockEvent.BreakEvent event) {
            if(event.getPos().equals(protectedCell)) event.setCanceled(true);
        }
        int events;
        @SubscribeEvent public void form(MultiblockHandler.MultiblockFormEvent event) {
            if(!event.getMultiblock().getUniqueName().equals(OVEN)) return;
            check(!event.getHammer().isEmpty(),"Formation event requires the tool context");
            events++;
            if(denyAssembly) event.setCanceled(true);
        }
        @SubscribeEvent public void place(BlockEvent.EntityPlaceEvent event) {
            if(denyPlacement) event.setCanceled(true);
            if(denyBrick && BuiltInRegistries.BLOCK.getKey(event.getPlacedBlock().getBlock()).toString()
                    .equals("immersiveengineering:cokebrick")) {
                check(event.getState()==event.getPlacedBlock()&&event.getLevel().getBlockState(event.getPos()).isAir(),
                    "Planned placement must name the material without touching the destination");
                bricks++;
                event.setCanceled(true);
            }
        }
    }

    private static void fillOven(ServerLevel level,BlockPos pos) {
        var entity=(IMultiblockBE<?>)level.getBlockEntity(pos);
        var state=entity.getHelper().getState();
        var input=level.getCapability(Capabilities.ItemHandler.BLOCK,pos,null);
        check(input!=null&&input.insertItem(0,new ItemStack(Items.COAL,4),false).isEmpty(),"Could not fill source oven");
        var data=new CompoundTag();
        state.writeSaveNBT(data,level.registryAccess());
        data.putInt("process",42);
        data.putInt("processMax",100);
        var tank=new FluidTank(12000);
        tank.setFluid(new FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000));
        data.put("tank",tank.writeToNBT(level.registryAccess(),new CompoundTag()));
        state.readSaveNBT(data,level.registryAccess());
        check(WorldSafety.hasContents(level,pos),"Machine content must be detected");
    }

    private static int fluidAmount(ServerLevel level,CompoundTag data) {
        var tank=new FluidTank(12000);
        tank.readFromNBT(level.registryAccess(),data.getCompound("tank"));
        return tank.getFluidAmount();
    }

    private static void sourceOven(ServerLevel level,BlockPos pos) {
        var input=level.getCapability(Capabilities.ItemHandler.BLOCK,pos,null);
        check(input!=null&&input.getStackInSlot(0).is(Items.COAL)&&input.getStackInSlot(0).getCount()==4,
            "Source inventory changed during copy");
        var data=new CompoundTag();
        ((IMultiblockBE<?>)level.getBlockEntity(pos)).getHelper().getState().writeSaveNBT(data,level.registryAccess());
        check(fluidAmount(level,data)==1000&&data.getInt("process")==42&&data.getInt("processMax")==100,
            "Source tank or process changed "+data);
    }

    private static void emptyOven(ServerLevel level,BlockPos pos) {
        var entity=(IMultiblockBE<?>)level.getBlockEntity(pos);
        var data=new CompoundTag();
        entity.getHelper().getState().writeSaveNBT(data,level.registryAccess());
        check(!WorldSafety.hasContents(level,pos)&&fluidAmount(level,data)==0&&data.getInt("process")==0&&data.getInt("processMax")==0,
            "Fresh formation copied running data "+data);
    }

    private static void pay(ServerPlayer p,List<Definition> parts) {
        p.getInventory().clearContent();
        p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.toStack());
        for(var d:parts) for(var bill:d.materials()) {
            var stack=bill.icon();
            stack.setCount(bill.count());
            check(p.getInventory().add(stack),"Cannot fund test");
        }
    }

    private static void paid(ServerPlayer p,List<Definition> parts,int multiplier) {
        for(var d:parts) for(var bill:d.materials())
            check(p.getInventory().countItem(bill.icon().getItem())==bill.count()*multiplier,"Wrong inventory count "+bill.id());
    }

    private static void factory(ServerPlayer p,BlockPos base) throws Exception {
        var level=p.serverLevel();
        var data=SwarmSavedData.get(level);
        var oven=(TemplateMultiblock)MultiblockHandler.getByUniqueName(OVEN);
        for(var block:oven.getStructure(level)) level.setBlock(base.offset(block.pos()),block.state(),18);
        check(oven.createStructure(level,base.offset(oven.getTriggerOffset()),Direction.SOUTH,p),"Could not make source oven");
        var master=base.offset(oven.getMasterFromOriginOffset());
        fillOven(level,master);
        var axle=base.offset(4,1,1);
        var state=BuiltInRegistries.BLOCK.getOptional(Assembly.WHEEL).orElseThrow().defaultBlockState().setValue(BlockStateProperties.AXIS,Direction.Axis.X);
        level.setBlock(axle,state,18);
        state.tick(level,axle,level.getRandom());
        level.setBlock(base.east(5),Blocks.STONE.defaultBlockState(),18);
        var end=base.offset(5,2,2);
        GunData.blueprint(p.getMainHandItem(),BlueprintService.capture(p,base.offset(2,0,0),end));
        var clipped=BlueprintService.resolve(p);
        check(clipped.skipped().equals(Map.of("immersiveengineering:coke_oven",1))&&clipped.parts().size()==2,"Partial oven "+clipped);
        GunData.blueprint(p.getMainHandItem(),BlueprintService.capture(p,base.offset(4,0,0),base.offset(5,2,0)));
        var edge=BlueprintService.resolve(p);
        check(edge.skipped().equals(Map.of(Assembly.WHEEL.toString(),1))&&edge.parts().size()==1,"Partial water wheel "+edge);
        var parts=exchange(p,base,end);
        var library=new BlueprintLibrary();
        var entry=library.add("Factory",PersonalTemplate.capture(p),37,BlueprintLibrary.thumbnail(parts));
        var disk=library.save(new CompoundTag(),p.registryAccess());
        var saved=BlueprintLibrary.load(disk.copy(),p.registryAccess()).find(entry.id());
        check(saved.blocks()==37&&Assembly.read(saved.icon()).size()==2
            &&PersonalTemplate.resolve(p,saved.template()).equals(parts),"Personal library lost a machine or its cost");
        System.out.println("[MACHINES] personal library save and load retained two machines, 37 cells and both bills");
        sourceOven(level,master);
        check(parts.size()==3&&WorldSafety.hasContents(level,master),"Source must keep its inventory");
        var wheel=parts.stream().filter(d->!d.assemblies().isEmpty()&&d.assemblies().get(0).type().equals(Assembly.WHEEL)).findFirst().orElseThrow();
        var ie=parts.stream().filter(d->!d.assemblies().isEmpty()&&d.assemblies().get(0).type().equals(OVEN)).findFirst().orElseThrow();
        check(wheel.cells().size()==9&&wheel.materials().size()==1&&wheel.materials().get(0).id().equals(Assembly.WHEEL.toString())
            &&wheel.materials().get(0).count()==1,"Water wheel must cost one item");
        check(ie.cells().size()==27&&ie.materials().size()==1&&ie.materials().get(0).count()==27
            &&ie.materials().get(0).id().equals("immersiveengineering:cokebrick"),"Wrong oven bill "+ie.materials());
        var fake=new Assembly(Assembly.WHEEL,axle,Direction.EAST,false,Optional.of(ResourceLocation.parse("minecraft:diamond_block")));
        reject(()->machine(level,fake),"Accepted a non-plank finish");
        reject(()->Assemblies.validate(level,wheel.cells(),List.of()),"Accepted loose wheel parts");
        var target=base.south(8);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        pay(p,parts);
        Gate gate=new Gate();
        NeoForge.EVENT_BUS.register(gate);
        try {
            gate.denyPlacement=true;
            reject(()->start(p,parts,target,1,1),"Protection must block the commit");
            paid(p,parts,1);
            gate.denyPlacement=false;
            var existing=Map.copyOf(data.structures);
            var active=List.copyOf(data.jobs);
            long revision=data.revision;
            gate.denyBrick=true;
            reject(()->start(p,parts,target,1,1),"A block-specific rule must reject raw coke bricks");
            check(gate.bricks==1,"Expected one denied raw coke brick, got "+gate.bricks);
            check(active.equals(data.jobs)&&existing.equals(data.structures)&&revision==data.revision,
                "Block veto changed the ledger");
            check(data.at(target)==null&&level.getBlockState(target).isAir(),"Block veto reserved or changed the destination");
            paid(p,parts,1);
            gate.denyBrick=false;
            System.out.println("[MACHINES] raw coke brick veto before payment; original destination untouched");
            gate.denyAssembly=true;
            var job=start(p,parts,target,1,1);
            for(int i=0;i<200&&!job.paused;i++) BuildService.tick(level);
            check(job.paused&&gate.events==1,"IE event veto must pause work");
            paid(p,parts,0);
            var blocked=job.parts.stream().map(data.structures::get).toList();
            gate.protectedCell=blocked.stream().filter(r->r.cells.size()==27).findFirst().orElseThrow().cells.get(4).pos();
            var blockedId=job.id;
            reject(()->BuildService.cancel(p,blockedId),"Cancel must honor protected raw materials");
            paid(p,parts,0);
            gate.protectedCell=null;
            BuildService.cancel(p,job.id);
            removed(level,blocked);
            paid(p,parts,1);
            job=start(p,parts,target,1,1);
            for(int i=0;i<200&&!job.paused;i++) BuildService.tick(level);
            check(job.paused&&gate.events==2,"Second veto");
            gate.denyAssembly=false;
            var records=finish(p,job);
            check(gate.events==3&&records.size()==3,"Retry must not double assemble");
            paid(p,parts,0);
            var builtOven=records.stream().filter(r->r.cells.size()==27).findFirst().orElseThrow();
            var center=builtOven.cells.stream().map(Cell::pos).filter(pos->level.getBlockEntity(pos) instanceof IMultiblockBE<?> be
                &&be.getHelper().getPositionInMB().equals(oven.getMasterFromOriginOffset())).findFirst().orElseThrow();
            emptyOven(level,center);
            sourceOven(level,master);
            System.out.println("[MACHINES] source 4 coal, 1000 mB and process 42/100 unchanged, clone empty");
            gate.protectedCell=builtOven.cells.get(26).pos();
            check(!ServerActions.dismantle(level,builtOven,p),"Dismantling must honor the last protected cell");
            reject(()->BuildService.undo(p),"Undo must honor the last protected cell");
            check(WorldSafety.intact(level,builtOven,true),"Partial removal after denying a single cell");
            paid(p,parts,0);
            gate.protectedCell=null;
            BuildService.undo(p);
            paid(p,parts,1);
            removed(level,records);
            for(int size:new int[]{9,27}) {
                gate.denyCells=size;
                var denied=start(p,parts,target,3,1);
                for(int tick=0;tick<200&&!denied.paused;tick++) BuildService.tick(level);
                check(denied.paused&&!level.captureBlockSnapshots&&level.capturedBlockSnapshots.isEmpty(),
                    "Multi-place denial must stop cleanly at "+size);
                var failed=denied.parts.stream().map(data.structures::get).toList();
                var paused=failed.stream().filter(r->r.cells.size()==size).findFirst().orElseThrow();
                check(paused.formed==0&&WorldSafety.intact(level,paused,true),"Denied native assembly did not roll back");
                paid(p,parts,0);
                BuildService.cancel(p,denied.id);
                removed(level,failed);
                paid(p,parts,1);
            }
            gate.denyCells=0;
            check(gate.denials==2,"Missing protection event");
            System.out.println("[MACHINES] multi-place veto restored wheel (9) and oven (27), cancelled and refunded once");
            var again=finish(p,start(p,parts,target,3,1));
            var machine=again.stream().filter(r->r.cells.size()==27).findFirst().orElseThrow();
            var wheelRecord=again.stream().filter(r->r.cells.size()==9).findFirst().orElseThrow();
            var other=again.stream().filter(r->r.cells.size()==1).findFirst().orElseThrow();
            fillOven(level,machine.cells.get(0).pos());
            reject(()->BuildService.undo(p),"Undo must refuse a nonempty machine");
            ServerActions.dismantle(level,wheelRecord,p);
            removed(level,List.of(wheelRecord));
            check(WorldSafety.intact(level,machine,false)&&data.at(other.cells.get(0).pos())==other,"Dismantling wheel touched house");
            ServerActions.dismantle(level,machine,p);
            var drops=level.getEntitiesOfClass(ItemEntity.class,machine.bounds.inflate(1));
            check(drops.size()==1&&drops.get(0).getItem().is(Items.COAL)&&drops.get(0).getItem().getCount()==4,"Inventory must spill once "+drops);
            drops.forEach(ItemEntity::discard);
            ServerActions.dismantle(level,other,p);
            removed(level,again);
            paid(p,parts,1);
            System.out.println("[MACHINES] survival permissions, veto, retry, cancel, individual dismantle, drops and undo passed");
        } finally { NeoForge.EVENT_BUS.unregister(gate); }
        catalog(p,base,end,target);
    }

    private static void catalog(ServerPlayer p,BlockPos base,BlockPos end,BlockPos target) throws Exception {
        var level=p.serverLevel();
        var server=level.getServer();
        var name="test_factory_"+UUID.randomUUID().toString().replace("-","");
        var id=BuildSwarm.id(name);
        var root=server.getWorldPath(net.minecraft.world.level.storage.LevelResource.DATAPACK_DIR).resolve("buildswarm_editor");
        var selected=List.copyOf(server.getPackRepository().getSelectedIds());
        boolean hadMeta=Files.exists(root.resolve("pack.mcmeta"));
        var request=new CompoundTag();
        request.putString("id",id.toString());
        request.putBoolean("create",true);
        request.putLong("revision",StructureCatalog.revision);
        Material.writeList(request,"manual",List.of(Material.exact(new ItemStack(Items.DIAMOND,3))),p.registryAccess());
        exchange(p,base,end);
        var session=new ServerActions.Session();
        session.preview=BlueprintService.resolve(p);
        try {
            WorldStructurePack.save(p,session,request);
            var def=StructureCatalog.ALL.get(id);
            check(def!=null&&def.assemblies().size()==2&&def.materials().get(0).id().equals("minecraft:diamond"),"Export lost recipe");
            var recipe=List.of(def);
            pay(p,recipe);
            var records=finish(p,start(p,recipe,target,1,1));
            check(records.size()==1&&records.get(0).paid.size()==1&&records.get(0).paid.get(0).getCount()==3,"Wrong catalog cost");
            paid(p,recipe,0);
            var again=exchange(p,records.get(0));
            check(again.size()==1&&again.get(0).id().equals(id)&&again.get(0).assemblies().size()==2,"Catalog refund boundary lost");
            ServerActions.dismantle(level,records.get(0),p);
            removed(level,records);
            paid(p,recipe,1);
            var rebuilt=finish(p,start(p,again,target,2,1));
            BuildService.undo(p);
            removed(level,rebuilt);
            paid(p,recipe,1);
            System.out.println("[MACHINES] editor export, pack reload, rotated catalog reference, single recipe, refund passed");
        } finally {
            Files.deleteIfExists(root.resolve("data/buildswarm/buildswarm/structures/"+name+".nbt"));
            Files.deleteIfExists(root.resolve("data/buildswarm/recipe/"+name+".json"));
            if(!hadMeta) Files.deleteIfExists(root.resolve("pack.mcmeta"));
            server.getPackRepository().reload();
            server.reloadResources(selected).join();
        }
    }

    // Same 63 x 3 x 63 grid for every run. Measure construction service calls directly,
    // with real native callbacks and separate bills for each machine.
    private static void machineGrid(ServerPlayer p,BlockPos at) {
        var level=p.serverLevel();
        var data=SwarmSavedData.get(level);
        var parts=new ArrayList<Definition>();
        for(int x=0;x<16;x++) for(int z=0;z<16;z++) {
            var corner=new BlockPos(x*4,0,z*4);
            parts.add(machine(level,(x+z)%2==0
                ? new Assembly(OVEN,corner,Direction.NORTH,false,Optional.empty())
                : new Assembly(Assembly.WHEEL,corner.offset(1,1,1),Direction.SOUTH,false,Optional.of(BIRCH))));
        }
        check(parts.stream().mapToInt(d->d.cells().size()).sum()==4608,"Grid block count");
        for(int x=-3;x<=3;x++) for(int z=-3;z<=3;z++)
            level.getChunk((at.getX()>>4)+x,(at.getZ()>>4)+z);
        p.teleportTo(at.getX()+0.5,at.getY()+8,at.getZ()+0.5);
        for(int pass=1;pass<=3;pass++) {
            long begin=System.nanoTime();
            var job=start(p,parts,at,0,1);
            long startNs=System.nanoTime()-begin;
            var records=job.parts.stream().map(data.structures::get).toList();
            int ticks=0,assembled=0,assemblyTicks=0,burst=0;
            long peak=0,total=0,assemblyPeak=0;
            while(data.jobs.contains(job)) {
                check(++ticks<2000&&!job.paused,"Factory grid failed to progress");
                long t=System.nanoTime();
                BuildService.tick(level);
                long elapsed=System.nanoTime()-t;
                total+=elapsed;
                peak=Math.max(peak,elapsed);
                int current=records.stream().mapToInt(r->r.formed).sum();
                if(current>assembled) {
                    burst=Math.max(burst,current-assembled);
                    assemblyPeak=Math.max(assemblyPeak,elapsed);
                    assemblyTicks++;
                }
                assembled=current;
            }
            check(records.size()==256&&assembled==256&&records.stream().allMatch(r->r.complete&&WorldSafety.intact(level,r,true)),
                "Incomplete machine grid");
            var low=at.offset(-31,0,-31);
            var high=at.offset(31,2,31);
            long t=System.nanoTime();
            var copy=exchange(p,low,high);
            long captureNs=System.nanoTime()-t;
            check(copy.size()==256&&copy.stream().flatMap(d->d.materials().stream()).mapToInt(Material::count).sum()==3584,
                "Machine grid lost a bill");
            t=System.nanoTime();
            BuildService.undo(p);
            long undoNs=System.nanoTime()-t;
            removed(level,records);
            System.out.printf(Locale.ROOT,"[MACHINES] grid=%d ovens=128 wheels=128 cells=4608 bills=256 startMs=%.3f ticks=%d totalMs=%.3f maxMs=%.3f assemblyTicks=%d maxFormed=%d assemblyPeakMs=%.3f exchangeMs=%.3f undoMs=%.3f%n",
                pass,startNs/1e6,ticks,total/1e6,peak/1e6,assemblyTicks,burst,assemblyPeak/1e6,captureNs/1e6,undoNs/1e6);
        }
    }

    private static void coupledMachines(ServerPlayer p,BlockPos base) {
        var level=p.serverLevel();
        var front=Direction.NORTH;
        var wheelFront=front.getCounterClockWise();
        var bucket=ResourceLocation.parse("immersiveengineering:multiblocks/bucket_wheel");
        var excavator=ResourceLocation.parse("immersiveengineering:multiblocks/excavator");
        var tm=(TemplateMultiblock)MultiblockHandler.getByUniqueName(bucket);
        var position=new blusunrize.immersiveengineering.api.multiblocks.blocks.util.MultiblockOrientation(wheelFront,false);
        var center=new BlockPos(1,1,1);
        var machine=machine(level,new Assembly(excavator,BlockPos.ZERO,front,false,Optional.empty()));
        var wheel=machine(level,new Assembly(bucket,center.subtract(position.getAbsoluteOffset(tm.getTriggerOffset())),wheelFront,false,Optional.empty()));
        var records=finish(p,start(p,List.of(machine,wheel),base,0,1));
        var b=records.get(0).bounds.minmax(records.get(1).bounds);
        var roundTrip=exchange(p,BlockPos.containing(b.minX,b.minY,b.minZ),BlockPos.containing(b.maxX-1,b.maxY-1,b.maxZ-1));
        check(roundTrip.size()==2,"An excavator and bucket wheel have separate bills");
        ServerActions.dismantle(level,records.get(0),p);
        check(WorldSafety.intact(level,records.get(1),true),"Excavator dismantle touched bucket wheel");
        ServerActions.dismantle(level,records.get(1),p);
        removed(level,records);
        records=finish(p,start(p,roundTrip,base,1,1));
        BuildService.undo(p);
        removed(level,records);
        System.out.println("[MACHINES] coupled excavator and bucket wheel passed");
    }

    @GameTest(template="empty",batch="native_ticks",timeoutTicks=400)
    public static void wheelChain(GameTestHelper h) {
        var level=h.getLevel();
        if(!(level.getServer() instanceof GameTestServer)) { h.succeed(); return; }
        var p=survival(h);
        var at=h.absolutePos(new BlockPos(7,4,7));
        p.teleportTo(at.getX()+9,at.getY()+2,at.getZ());
        var wheel=machine(level,new Assembly(Assembly.WHEEL,BlockPos.ZERO,Direction.EAST,false,Optional.of(BIRCH)));
        p.getInventory().clearContent();
        p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.toStack());
        var item=wheel.materials().get(0).icon().getItem();
        p.getInventory().setItem(1,new ItemStack(item,3));
        var data=SwarmSavedData.get(level);
        BuildService.start(p,List.of(wheel),at,0,-1,0,3);
        var job=data.jobs.stream().filter(j->j.owner.equals(p.getUUID())).findFirst().orElseThrow();
        h.runAfterDelay(50,()->{
            check(!data.jobs.contains(job)&&p.getInventory().countItem(item)==0,"Timed construction did not finish");
            var records=job.parts.stream().map(data.structures::get).toList();
            for(int i=0;i<records.size();i++) {
                var r=records.get(i);
                var a=r.assemblies.get(0);
                check(WorldSafety.intact(level,r,true),"Scheduled structure update broke wheel "+i);
                var state=level.getBlockState(a.origin());
                var prop=(net.minecraft.world.level.block.state.properties.BooleanProperty)state.getBlock().getStateDefinition().getProperty("extension");
                check(state.getValue(prop)==(i<2),"Extension must follow the actual adjacent wheel");
            }
            var reread=exchange(p,at.offset(-2,0,-1),at.offset(0,2,1));
            check(reread.size()==3&&reread.stream().allMatch(d->d.assemblies().get(0).finish().orElseThrow().equals(BIRCH)),
                "All wheels retain their finish across scheduled ticks");
            ServerActions.dismantle(level,records.get(1),p);
            h.runAfterDelay(5,()->{
                var first=level.getBlockState(at.above());
                var prop=(net.minecraft.world.level.block.state.properties.BooleanProperty)first.getBlock().getStateDefinition().getProperty("extension");
                check(!first.getValue(prop)&&WorldSafety.intact(level,records.get(0),true)
                    &&WorldSafety.intact(level,records.get(2),true),"Neighbor removal must split the chain");
                var replacement=finish(p,start(p,List.of(wheel),at.west(),0,1));
                check(level.getBlockState(at.above()).getValue(prop)
                    &&level.getBlockState(at.west().above()).getValue(prop),"Separate placement must reconnect both neighbors");
                BuildService.undo(p);
                removed(level,replacement);
                check(!level.getBlockState(at.above()).getValue(prop),"Undo must remove only the connecting wheel");
                for(var r:records) ServerActions.dismantle(level,r,p);
                removed(level,records);
                check(p.getInventory().countItem(item)==3,"Wheel chain must consume and refund exactly three wheels");
                System.out.println("[MACHINES] timed negative-axis wheel chain and split passed");
                p.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template="empty",batch="native_machines",timeoutTicks=1200)
    public static void nativeMachines(GameTestHelper h) throws Exception {
        var level=h.getLevel();
        if(!(level.getServer() instanceof GameTestServer)) { h.succeed(); return; }
        var p=survival(h);
        try {
            var at=h.absolutePos(new BlockPos(7,24,7));
            p.teleportTo(at.getX()+14,at.getY()+2,at.getZ());
            p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.toStack());
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            matrix(p,at);
            energy(p,at);
            coupledMachines(p,at);
            machineGrid(p,at);
            p.teleportTo(at.getX()+14,at.getY()+2,at.getZ());
            factory(p,at);
            System.out.println("[MACHINES] PASS");
        } finally { p.discard(); }
        h.succeed();
    }
}
