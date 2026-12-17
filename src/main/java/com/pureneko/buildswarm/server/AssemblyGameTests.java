package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.BlueprintShare;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class AssemblyGameTests {
    public static final class DenyTuff {
        int blocked;
        @SubscribeEvent public void place(BlockEvent.EntityPlaceEvent event) {
            if(event.getPlacedBlock().is(Blocks.TUFF) && event.getState().is(Blocks.TUFF)
                && event.getLevel().getBlockState(event.getPos()).isAir()) {
                blocked++;
                event.setCanceled(true);
            }
        }
    }

    // Test the public adapter contract even on versions with neither optional mod.
    static final class Fixture implements AssemblyAdapter {
        static final ResourceLocation ID=BuildSwarm.id("test/assembly");
        boolean veto;
        int attempts;
        @Override public boolean accepts(ResourceLocation id) { return id.equals(ID); }
        @Override public boolean owns(BlockState state) {
            return state.is(Blocks.WAXED_OXIDIZED_COPPER)||state.is(Blocks.WAXED_WEATHERED_COPPER);
        }
        @Override public Assembly locate(ServerLevel level,BlockPos pos,BlockState state) {
            for(var facing:Direction.Plane.HORIZONTAL) {
                var origin=state.is(Blocks.WAXED_OXIDIZED_COPPER)?pos:pos.relative(facing.getOpposite());
                if(level.getBlockState(origin).is(Blocks.WAXED_OXIDIZED_COPPER)
                    &&level.getBlockState(origin.relative(facing)).is(Blocks.WAXED_WEATHERED_COPPER))
                    return new Assembly(ID,origin,facing,false,Optional.empty());
            }
            return null;
        }
        @Override public List<Cell> layout(ServerLevel level,Assembly ref) {
            if(ref.mirrored()||ref.finish().isPresent()||!ref.facing().getAxis().isHorizontal()) throw Assemblies.invalid();
            return List.of(new Cell(ref.origin(),Blocks.ANDESITE.defaultBlockState(),null),
                new Cell(ref.origin().relative(ref.facing()),Blocks.TUFF.defaultBlockState(),null));
        }
        @Override public boolean matches(ServerLevel level,Assembly ref,Cell c) {
            return level.getBlockState(c.pos()).is(c.pos().equals(ref.origin())?Blocks.WAXED_OXIDIZED_COPPER:Blocks.WAXED_WEATHERED_COPPER);
        }
        @Override public boolean form(ServerPlayer player,Assembly ref,List<Cell> cells) {
            attempts++;
            var level=player.serverLevel();
            return WorldSafety.assemble(level,cells,()->{
                level.setBlock(ref.origin(),Blocks.WAXED_OXIDIZED_COPPER.defaultBlockState(),18);
                // A partial native failure exercises rollback before retry.
                if(veto) return false;
                level.setBlock(ref.origin().relative(ref.facing()),Blocks.WAXED_WEATHERED_COPPER.defaultBlockState(),18);
                return true;
            });
        }

        Definition part(ServerLevel level,BlockPos pos) {
            var ref=new Assembly(ID,pos,Direction.EAST,false,Optional.empty());
            var cells=layout(level,ref);
            return new Definition(BlueprintService.ORDINARY,"blueprint",cells,StructureMaterials.fromTemplate(cells),true,false,List.of(ref));
        }
    }

    private static void rejected(Runnable action) {
        try { action.run(); }
        catch(UserMessageException expected) { return; }
        throw new AssertionError("Accepted an invalid machine");
    }

    @GameTest(template="empty",batch="assemblies",timeoutTicks=400)
    public static void assemblyRoundTrip(GameTestHelper h) {
        var level=h.getLevel();
        if(!(level.getServer() instanceof GameTestServer)) { h.succeed(); return; }
        var p=SwarmGameTests.survival(h);
        var adapter=new Fixture();
        try {
            CompoundTag saved;
            var start=h.absolutePos(new BlockPos(3,4,3));
            p.teleportTo(start.getX()+8,start.getY()+1,start.getZ());
            p.getInventory().clearContent();
            p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
            p.getInventory().setItem(1,new ItemStack(Items.ANDESITE,2));
            p.getInventory().setItem(2,new ItemStack(Items.TUFF,2));
            var data=SwarmSavedData.get(level);
            try(var registration=Assemblies.register(adapter)) {
                var source=adapter.part(level,BlockPos.ZERO);
                var cells=source.cells();
                rejected(()->Assemblies.validate(level,cells.subList(0,1),source.assemblies()));
                rejected(()->Assemblies.validate(level,cells,List.of(source.assemblies().get(0),source.assemblies().get(0))));
                var guard=new DenyTuff();
                MinecraftForge.EVENT_BUS.register(guard);
                try {
                    rejected(()->BuildService.start(p,List.of(source),start,1,0,0,1));
                    h.assertTrue(guard.blocked==1&&data.at(start)==null&&p.getInventory().countItem(Items.TUFF)==2,
                        "A protection mod can reject a material while the world and inventory are untouched");
                } finally { MinecraftForge.EVENT_BUS.unregister(guard); }
                adapter.veto=true;
                BuildService.start(p,List.of(source),start,1,0,0,1);
                var job=data.jobs.stream().filter(j->j.owner.equals(p.getUUID())).findFirst().orElseThrow();
                for(int i=0;i<80&&!job.paused;i++) BuildService.tick(level);
                var r=data.structures.get(job.parts.get(0));
                h.assertTrue(job.paused&&r.formed==0&&r.placed==2&&WorldSafety.intact(level,r,true),
                    "A failed callback must restore the materials and pause the job");
                h.assertTrue(p.getInventory().countItem(Items.ANDESITE)==1&&p.getInventory().countItem(Items.TUFF)==1,
                    "Charge once for both materials");
                BuildService.cancel(p,job.id);
                h.assertTrue(p.getInventory().countItem(Items.ANDESITE)==2&&p.getInventory().countItem(Items.TUFF)==2
                    &&r.cells.stream().allMatch(c->level.getBlockState(c.pos()).isAir()),"Cancel returns materials once");
                BuildService.start(p,List.of(source),start,1,0,0,1);
                job=data.jobs.stream().filter(j->j.owner.equals(p.getUUID())).findFirst().orElseThrow();
                for(int i=0;i<80&&!job.paused;i++) BuildService.tick(level);
                r=data.structures.get(job.parts.get(0));
                var restored=StructureRecord.load(r.save(),level.registryAccess());
                data.structures.put(r.id,restored);
                data.jobs.set(data.jobs.indexOf(job),BuildJob.load(job.save()));
                adapter.veto=false;
                for(int i=0;i<80&&!restored.complete;i++) BuildService.tick(level);
                h.assertTrue(restored.complete&&restored.formed==1&&adapter.attempts==3&&WorldSafety.intact(level,restored,true)
                    &&restored.assemblies.get(0).facing()==Direction.SOUTH,"Reload retries and preserves rotation");
                var one=restored.assemblies.get(0).origin();
                var other=one.south();
                level.setBlock(one.west(),Blocks.STONE.defaultBlockState(),18);
                GunData.blueprint(p.getMainHandItem(),BlueprintService.capture(p,one.west(),one));
                var clipped=BlueprintService.resolve(p);
                h.assertTrue(clipped.parts().size()==1&&clipped.parts().get(0).cells().size()==1&&clipped.skipped().size()==1,
                    "An incomplete machine cannot erase an unrelated house");
                rejected(()->BlueprintService.capture(p,one,one));
                GunData.blueprint(p.getMainHandItem(),BlueprintService.capture(p,one,other));
                saved=PersonalTemplate.capture(p);
                var decoded=BlueprintShare.decode(new BlueprintShare("test",saved).encode());
                var parts=PersonalTemplate.resolve(p,decoded.template());
                h.assertTrue(parts.equals(BlueprintService.read(p)),"Share code preserves the final machine descriptor");
                var changed=saved.copy();
                var entry=(CompoundTag)changed.getList("Parts",Tag.TAG_COMPOUND).get(0);
                entry.putByteArray("shape",new byte[32]);
                rejected(()->PersonalTemplate.resolve(p,changed));
                var injected=saved.copy();
                var unsafe=(CompoundTag)injected.getList("Parts",Tag.TAG_COMPOUND).get(0);
                unsafe.getCompound("machine").putString("inventory","injected");
                rejected(()->PersonalTemplate.resolve(p,injected));
                BuildService.undo(p);
                h.assertTrue(data.at(one)==null&&level.getBlockState(other).isAir()
                    &&p.getInventory().countItem(Items.TUFF)==2,"Retry and undo must conserve the bill");
                BuildService.start(p,parts,start,2,1,0,2);
                for(int i=0;i<80&&data.jobs.stream().anyMatch(j->j.owner.equals(p.getUUID()));i++) BuildService.tick(level);
                h.assertTrue(data.undo.get(p.getUUID()).size()==2&&p.getInventory().countItem(Items.TUFF)==0,
                    "Two copies reserve independent records");
                BuildService.undo(p);
                h.assertTrue(p.getInventory().countItem(Items.TUFF)==2&&data.at(start)==null,"One undo covers the batch");
                // The 16-wide catalog extends beyond the small test room. Run it above the barrier walls.
                resumeFactory(h,p,start.above(36),adapter);
            }
            rejected(()->PersonalTemplate.resolve(p,saved));
            largeUndo(h,p,start.above(80));
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="empty",batch="optional_adapters",timeoutTicks=400)
    public static void optionalAdapters(GameTestHelper h) {
        var level=h.getLevel();
        if(!(level.getServer() instanceof GameTestServer)) { h.succeed(); return; }
        var p=SwarmGameTests.survival(h);
        try {
            var start=h.absolutePos(new BlockPos(3,8,3));
            p.teleportTo(start.getX()+8,start.getY()+1,start.getZ());
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
            var data=SwarmSavedData.get(level);
            var wheel=new Assembly(Assembly.WHEEL,BlockPos.ZERO,Direction.SOUTH,false,
                Optional.of(new ResourceLocation("minecraft:oak_planks")));
            var oven=new Assembly(new ResourceLocation("immersiveengineering:multiblocks/coke_oven"),
                BlockPos.ZERO,Direction.NORTH,false,Optional.empty());
            for(var ref:List.of(wheel,oven)) {
                boolean installed=net.minecraftforge.fml.ModList.get().isLoaded(ref.type().getNamespace());
                if(!installed) {
                    rejected(()->Assemblies.resolve(level,ref));
                    continue;
                }
                var cells=Assemblies.resolve(level,ref).cells();
                if(ref.type().equals(Assembly.WHEEL)) {
                    var wheels=new ArrayList<Cell>();
                    for(int i=0;i<64;i++) wheels.addAll(cells);
                    var price=StructureMaterials.fromBlocks(wheels);
                    h.assertTrue(price.size()==1 && price.get(0).id().equals("create:large_water_wheel") && price.get(0).count()==64,
                        "A 64-wheel bill must not include the 512 support cells");
                }
                var def=new Definition(BlueprintService.ORDINARY,"blueprint",cells,StructureMaterials.fromTemplate(cells),
                    true,false,List.of(ref));
                BuildService.start(p,List.of(def),start,1,0,0,1);
                for(int i=0;i<120&&!data.undo.containsKey(p.getUUID());i++) BuildService.tick(level);
                var r=data.structures.get(data.undo.get(p.getUUID()).get(0));
                h.assertTrue(r.formed==1&&r.complete&&WorldSafety.intact(level,r,true),"Optional adapter failed "+ref.type());
                BuildService.undo(p);
                h.assertTrue(r.cells.stream().allMatch(c->data.at(c.pos())==null&&level.getBlockState(c.pos()).isAir()),
                    "Optional adapter left residue "+ref.type());
            }
            System.out.println("[MACHINES] optional create="+net.minecraftforge.fml.ModList.get().isLoaded("create")
                +" immersiveengineering="+net.minecraftforge.fml.ModList.get().isLoaded("immersiveengineering"));
        } finally { p.discard(); }
        h.succeed();
    }

    private static void resumeFactory(GameTestHelper h,ServerPlayer p,BlockPos at,Fixture adapter) {
        var level=h.getLevel();
        var data=SwarmSavedData.get(level);
        var refs=new ArrayList<Assembly>();
        var cells=new ArrayList<Cell>();
        for(int i=0;i<32;i++) {
            var machine=adapter.part(level,new BlockPos((i&7)*2,0,(i>>3)*2));
            cells.addAll(machine.cells());
            refs.addAll(machine.assemblies());
        }
        // All 32 machines share one payment and one public catalog record.
        var factory=new Definition(BuildSwarm.id("test/factory"),"blueprint",cells,
            StructureMaterials.fromTemplate(cells),true,false,refs);
        p.teleportTo(at.getX()+1,at.getY()+6,at.getZ());
        p.getInventory().clearContent();
        p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        p.getInventory().setItem(1,new ItemStack(Items.ANDESITE,32));
        p.getInventory().setItem(2,new ItemStack(Items.TUFF,32));
        for(boolean cancel:new boolean[]{true,false}) {
            int attempts=adapter.attempts;
            BuildService.start(p,List.of(factory),at,0,0,0,1);
            var job=data.jobs.stream().filter(j->j.owner.equals(p.getUUID())).findFirst().orElseThrow();
            var record=data.structures.get(job.parts.get(0));
            for(int i=0;i<100&&record.formed==0;i++) BuildService.tick(level);
            h.assertTrue(record.formed>0&&record.formed<=16&&!job.paused&&!record.complete,
                "A time slice must finish whole machines and leave the job runnable");
            var restored=StructureRecord.load(record.save(),level.registryAccess());
            data.structures.put(record.id,restored);
            var loaded=BuildJob.load(job.save());
            data.jobs.set(data.jobs.indexOf(job),loaded);
            adapter.veto=true;
            BuildService.tick(level);
            h.assertTrue(loaded.paused&&restored.formed==record.formed&&WorldSafety.intact(level,restored,true)
                &&p.getInventory().countItem(Items.TUFF)==0,"Keep successful machines on veto after a restart");
            adapter.veto=false;
            if(cancel) BuildService.cancel(p,loaded.id);
            else {
                for(int i=0;i<120&&!restored.complete;i++) BuildService.tick(level);
                h.assertTrue(restored.complete&&restored.formed==32&&adapter.attempts-attempts==33,
                    "Only the vetoed machine may be attempted twice");
                BuildService.undo(p);
            }
            h.assertTrue(p.getInventory().countItem(Items.ANDESITE)==32&&p.getInventory().countItem(Items.TUFF)==32
                &&restored.cells.stream().allMatch(c->level.getBlockState(c.pos()).isAir()&&data.at(c.pos())==null),
                "Undo or cancel must clear both states and return exactly one public bill");
        }
        System.out.println("[MACHINES] partial 32-machine catalog save, veto, resume, cancel and undo passed");
    }

    public static final class DenyRemoval {
        BlockPos blocked;
        int count;
        @SubscribeEvent public void breakBlock(BlockEvent.BreakEvent event) {
            if(event.getPos().equals(blocked)) {
                count++;
                event.setCanceled(true);
            }
        }
    }

    // Dedicated GameTest only. Never populate a large fixture in a player's world.
    private static void largeUndo(GameTestHelper h,ServerPlayer p,BlockPos origin) {
        var level=h.getLevel();
        var data=SwarmSavedData.get(level);
        p.teleportTo(origin.getX()-2,origin.getY()+1,origin.getZ());
        p.getInventory().clearContent();
        p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        var cells=new ArrayList<Cell>();
        for(int i=0;i<=32768;i++) {
            var cell=new Cell(origin.offset(i&31,i>>10,(i>>5)&31),Blocks.STONE_BRICKS.defaultBlockState(),null);
            if(!level.getBlockState(cell.pos()).isAir()) throw new AssertionError("Unexpected giant fixture terrain");
            WorldSafety.place(level,cell);
            cells.add(cell);
        }
        var record=new StructureRecord(p.getUUID(),BlueprintService.ORDINARY,cells);
        record.placed=cells.size();
        record.complete=true;
        record.paid.add(new ItemStack(Items.DIAMOND,3));
        data.add(record);
        data.undo.put(p.getUUID(),List.of(record.id));
        var guard=new DenyRemoval();
        MinecraftForge.EVENT_BUS.register(guard);
        try {
            guard.blocked=cells.get(32768).pos();
            BuildService.undo(p);
            rejected(()->BuildService.undo(p));
            for(int i=0;i<300&&record.undo!=null;i++) BuildService.tick(level);
            h.assertTrue(guard.count==1&&record.complete&&record.undo==null
                &&cells.stream().allMatch(c->level.getBlockState(c.pos())==c.state())
                &&p.getInventory().countItem(Items.DIAMOND)==0,"A veto on the last block must abort before any removal");
            guard.blocked=null;
            BuildService.undo(p);
            for(int i=0;i<300&&record.undo.removed()==0;i++) BuildService.tick(level);
            int removed=record.undo.removed();
            h.assertTrue(removed>0&&removed<=8192&&!record.complete&&!ServerActions.dismantle(level,record,p)
                &&data.at(origin)==record&&!level.setBlock(origin,Blocks.TUFF.defaultBlockState(),18),
                "Partial removal must keep the entire footprint reserved");
            guard.blocked=cells.get(removed).pos();
            BuildService.tick(level);
            h.assertTrue(guard.count==2&&record.undo.removed()==removed&&p.getInventory().countItem(Items.DIAMOND)==0,
                "A new protection must stop removal without paying out");
            var saved=record.save();
            var invalid=saved.copy();
            invalid.putInt("UndoCursor",cells.size());
            malformed(()->StructureRecord.load(invalid,level.registryAccess()));
            var restored=StructureRecord.load(saved,level.registryAccess());
            data.remove(record);
            data.add(restored);
            h.assertTrue(restored.undo.removed()==removed&&data.undoing.contains(restored),"Lost cursor on reload");
            rejected(()->BuildService.undo(p));
            // A subsequent completed job has its own history. Never consume that later entry.
            var next=List.of(UUID.randomUUID());
            data.undo.put(p.getUUID(),next);
            guard.blocked=null;
            for(int i=0;i<500&&data.at(origin)!=null;i++) BuildService.tick(level);
            BuildService.tick(level);
            h.assertTrue(data.undoing.isEmpty()&&data.undo.get(p.getUUID()).equals(next)
                &&p.getInventory().countItem(Items.DIAMOND)==3
                &&cells.stream().allMatch(c->level.getBlockState(c.pos()).isAir()&&data.at(c.pos())==null),
                "Restore the world, release reservations, refund once and keep newer undo history");
            data.undo.remove(p.getUUID());
            System.out.println("[MACHINES] large undo 32769: last veto, mid-removal veto, restart and one refund passed");
        } finally { MinecraftForge.EVENT_BUS.unregister(guard); }
    }

    private static void malformed(Runnable action) {
        try { action.run(); }
        catch(IllegalArgumentException | ArithmeticException expected) { return; }
        throw new AssertionError("Corrupt structure was accepted");
    }

    @GameTest(template="empty",batch="assemblies",timeoutTicks=400)
    public static void compactStructures(GameTestHelper h) {
        var lookup=h.getLevel().registryAccess();
        var owner=UUID.randomUUID();
        var cells=new ArrayList<Cell>();
        var id=BuildSwarm.id("test/compact");
        for(int i=0;i<576;i++) {
            var pos=new BlockPos((i%24)-19, (i%4)-18, (i/24)-8);
            cells.add(new Cell(pos,(i%2==0?Blocks.STONE:Blocks.GLASS).defaultBlockState(),null));
        }
        var grouped=new ArrayList<Cell>();
        for(int i=0;i<128;i++) {
            grouped.add(new Cell(new BlockPos(i,1,1),Blocks.OAK_SLAB.defaultBlockState()
                .setValue(SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.DOUBLE),null));
            grouped.add(new Cell(new BlockPos(i,1,2),Blocks.POTTED_DANDELION.defaultBlockState(),null));
            grouped.add(new Cell(new BlockPos(i,1,3),Blocks.OAK_SLAB.defaultBlockState(),null));
            grouped.add(new Cell(new BlockPos(i,1,4),Blocks.FLOWER_POT.defaultBlockState(),null));
        }
        var materials=StructureMaterials.fromTemplate(grouped);
        h.assertTrue(materials.stream().map(Material::id).toList().equals(
             List.of("minecraft:oak_slab","minecraft:flower_pot","minecraft:dandelion"))
             &&materials.stream().map(Material::count).toList().equals(List.of(384,256,128)),
            "Repeated states must preserve the order and multiplicity of a mixed bill");
        malformed(()->StructureMaterials.fromBlocks(Collections.nCopies(500001,grouped.get(0))));
        var record=new StructureRecord(owner,id,cells);
        record.placed=513;
        var packed=record.save();
        h.assertTrue(packed.contains("BuildSwarmDeltas")&&!packed.contains("blocks"),"Large job must use compact storage");
        var restored=StructureRecord.load(packed,lookup);
        h.assertTrue(restored.cells.equals(cells)&&restored.placed==513&&restored.id.equals(record.id),
            "Negative positions, states and progress must survive a restart");
        h.assertTrue(Voxels.read(Voxels.write(cells),lookup).equals(cells),"Read the vanilla representation too");
        var invalid=packed.copy();
        invalid.putIntArray("BuildSwarmDeltas",new int[]{1,2,3});
        malformed(()->Voxels.read(invalid,lookup));
        invalid.putIntArray("BuildSwarmDeltas",new int[]{1,2,3,2});
        malformed(()->Voxels.read(invalid,lookup));
        invalid.putIntArray("BuildSwarmDeltas",new int[]{Integer.MAX_VALUE,2,3,0,1,2,3,0});
        malformed(()->Voxels.read(invalid,lookup));
        invalid.put("blocks",new ListTag());
        malformed(()->Voxels.read(invalid,lookup));
        var mixed=new ArrayList<>(cells);
        mixed.add(new Cell(BlockPos.ZERO,Blocks.CHEST.defaultBlockState(),new CompoundTag()));
        var vanilla=Voxels.writeInternal(mixed);
        h.assertTrue(vanilla.contains("blocks")&&Voxels.read(vanilla,lookup).equals(mixed),"Do not discard block entities");

        var ledger=new SwarmSavedData();
        ledger.add(restored);
        var small=new ArrayList<StructureRecord>();
        for(int i=0;i<20;i++) {
            var pos=new BlockPos(-16+(i&15),-1,-16+(i>>4));
            var r=new StructureRecord(owner,id,List.of(new Cell(pos,Blocks.DIRT.defaultBlockState(),null)));
            ledger.add(r);
            small.add(r);
        }
        var untouched=new Cell(new BlockPos(1024,32,-4096),Blocks.GLASS.defaultBlockState(),null);
        var conflict=new StructureRecord(owner,id,List.of(untouched,cells.get(0)));
        malformed(()->ledger.add(conflict));
        h.assertTrue(ledger.at(untouched.pos())==null&&!ledger.structures.containsKey(conflict.id),
            "A rejected overlap must not leave reservations");
        for(int n=0;n<small.size();n++) {
            for(int i=0;i<small.size();i++) {
                var other=small.get(i);
                h.assertTrue(ledger.at(other.cells.get(0).pos())==(i<n?null:other),"Wrong owner in shared section");
            }
            ledger.remove(small.get(n));
        }
        for(var c:cells) h.assertTrue(ledger.at(c.pos())==restored,"Lost a neighbor in the same section");
        ledger.remove(restored);
        h.assertTrue(cells.stream().allMatch(c->ledger.at(c.pos())==null),"Left a stale reservation");
        var job=new BuildJob();
        job.owner=owner;
        job.gun=UUID.randomUUID();
        job.parts.add(record.id);
        job.updatePart=0;
        job.updateCell=514;
        h.assertTrue(BuildJob.load(job.save()).updateCell==514,"Neighbor notifications must resume after a restart");
        h.succeed();
    }
}
