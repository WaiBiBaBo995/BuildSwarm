package com.pureneko.buildswarm.server;

import blusunrize.immersiveengineering.common.blocks.metal.ClocheBlockEntity;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.*;

import static com.pureneko.buildswarm.server.NativeAssemblyChecks.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class SingleItemChecks {
    private static final Item[] STOCK={Items.DIRT,Items.WHEAT_SEEDS,Items.BONE_MEAL,Items.WHEAT,Items.CARROT,Items.POTATO,Items.BEETROOT};

    private static void load(ClocheBlockEntity machine) {
        check(machine.getInventory().size()==STOCK.length,"Unexpected slot count");
        for(int i=0;i<STOCK.length;i++) machine.getInventory().set(i,new ItemStack(STOCK[i],i+1));
        machine.tank.setFluid(new FluidStack(Fluids.WATER,500));
        machine.energyStorage.setStoredEnergy(1200);
    }

    private static ClocheBlockEntity verify(ServerLevel level,BlockPos base) {
        var machine=(ClocheBlockEntity)level.getBlockEntity(base);
        for(int i=0;i<3;i++) {
            var be=(ClocheBlockEntity)level.getBlockEntity(base.above(i));
            check(be!=null&&be.dummy==i&&be.master()==machine&&be.getGuiMaster()==machine,"Broken cloche layer "+i);
            check(be.getModelOffset(level.getBlockState(base.above(i)),null).getY()==i,"Missing model offset "+i);
        }
        return machine;
    }

    private static Definition single(List<Definition> parts,Assembly ref) {
        check(parts.size()==1,"Expected one part "+ref.type());
        var part=parts.get(0);
        check(part.assemblies().size()==1&&part.assemblies().get(0).type().equals(ref.type()),"Lost assembly "+ref.type());
        check(part.materials().size()==1&&part.materials().get(0).count()==1&&part.materials().get(0).id().equals(ref.type().toString()),
            "Wrong material bill "+ref.type()+" "+part.materials());
        check(part.cells().stream().noneMatch(c->c.nbt()!=null),"Leaked BE data");
        return part;
    }

    // Reproduce the old gun format (one bill per cell), old personal palette and external file.
    private static void previous(ServerPlayer p,Definition part,Assembly ref) {
        var cells=part.cells();
        var legacy=new Definition(BlueprintService.ORDINARY,"blueprint",cells,
            List.of(Material.exact(new ItemStack(part.materials().get(0).icon().getItem(),cells.size()))),true,false);
        var tag=new CompoundTag();
        var parts=new ListTag();
        parts.add(legacy.save(p.level().registryAccess()));
        tag.put("Parts",parts);
        tag.putInt("Blocks",cells.size());
        GunData.blueprint(p.getMainHandItem(),tag);
        single(BlueprintService.read(p),ref);
        check(GunData.blueprint(p.getMainHandItem()).equals(tag),"Old gun data was overwritten");
        var palette=new ListTag();
        var indices=new HashMap<net.minecraft.world.level.block.state.BlockState,Integer>();
        var data=new int[cells.size()*4];
        for(int i=0;i<cells.size();i++) {
            var cell=cells.get(i);
            int index=indices.computeIfAbsent(cell.state(),state->{
                palette.add(NbtUtils.writeBlockState(state));
                return palette.size()-1;
            });
            data[4*i]=cell.pos().getX();
            data[4*i+1]=cell.pos().getY();
            data[4*i+2]=cell.pos().getZ();
            data[4*i+3]=index;
        }
        var blocks=new CompoundTag();
        blocks.put("palette",palette);
        blocks.putIntArray("blocks",data);
        var library=new CompoundTag();
        var rows=new ListTag();
        rows.add(blocks);
        library.put("Parts",rows);
        single(PersonalTemplate.resolve(p,library),ref);
        single(ExternalPlan.resolve(p,blocks),ref);
    }

    private static void cycle(ServerPlayer p,BlockPos src,BlockPos target,Assembly example) {
        var level=p.serverLevel();
        var item=BuiltInRegistries.ITEM.getOptional(example.type()).orElseThrow();
        p.getInventory().clearContent();
        p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(item));
        p.setYRot(0);
        var hit=new BlockHitResult(Vec3.atCenterOf(src),Direction.NORTH,src,false);
        var result=p.getMainHandItem().useOn(new UseOnContext(p,InteractionHand.MAIN_HAND,hit));
        check(result.consumesAction()&&p.getMainHandItem().isEmpty(),"Native item did not place "+example.type()+" result="+result+" stack="+p.getMainHandItem()+" state="+level.getBlockState(src));
        var state=level.getBlockState(src);
        var owner=Assemblies.owner(state);
        check(owner instanceof IEDummyAdapter,"No adapter for "+example.type());
        var ref=owner.locate(level,src,state);
        check(ref!=null&&example.type().equals(ref.type()),"Native source not located "+example.type());
        var plan=Assemblies.resolve(level,ref);
        check(plan.formed(level),"Native layout disagreement "+ref);
        var min=src;
        var max=src;
        for(var c:plan.cells()) {
            min=Placement.minimum(min,c.pos());
            max=Placement.maximum(max,c.pos());
            check(ref.equals(owner.locate(level,c.pos(),level.getBlockState(c.pos()))),"Wrong master "+ref+" at "+c.pos());
        }
        boolean cloche=ref.type().getPath().equals("cloche");
        p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        if(cloche) {
            load(verify(level,src));
            reject(()->BlueprintService.capture(p,src.above(),src.above(2)),"Clipped cloche accepted");
            level.setBlockAndUpdate(src.east(),Blocks.STONE.defaultBlockState());
            var mixed=BlueprintService.capture(p,src,src.east().above());
            check(mixed.getInt("Blocks")==1&&mixed.getCompound("Skipped").getInt(ref.type().toString())==1,
                "Incomplete cloche should be counted once");
            level.removeBlock(src.east(),false);
        }
        var parts=exchange(p,min,max);
        var part=single(parts,ref);
        check(part.cells().size()==plan.cells().size(),"Footprint changed "+ref);
        previous(p,part,ref);
        p.getInventory().setItem(1,new ItemStack(item));
        for(int turns=0;turns<4;turns++) {
            var records=finish(p,start(p,parts,target,turns,1));
            var built=records.get(0);
            check(p.getInventory().countItem(item)==0,"No payment");
            var actual=built.assemblies.get(0);
            check(actual.facing()==ref.at(BlockPos.ZERO,Placement.rotation(turns)).facing(),"Wrong rotation "+ref);
            if(cloche) {
                var be=verify(level,actual.origin());
                check(be.getInventory().stream().allMatch(ItemStack::isEmpty)&&be.tank.isEmpty()
                    &&be.energyStorage.getEnergyStored()==0,"Contents cloned");
            }
            BuildService.undo(p);
            check(p.getInventory().countItem(item)==1,"Wrong refund "+ref);
            removed(level,records);
        }
        if(cloche) {
            var machine=verify(level,src);
            check(machine.getInventory().get(6).getCount()==7&&machine.tank.getFluidAmount()==500
                &&machine.energyStorage.getEnergyStored()==1200,"Source was modified");
            machine.getInventory().clear();
            protect(p,parts,target,item);
        }
        level.removeBlock(ref.origin(),false);
        for(var cell:plan.cells()) check(level.isEmptyBlock(cell.pos()),"Native teardown failed "+ref);
        System.out.println("[SINGLE] PASS "+ref.type()+" "+plan.cells().size()+" cells, four rotations");
    }

    private static void protect(ServerPlayer p,List<Definition> parts,BlockPos at,Item item) {
        var level=p.serverLevel();
        var gate=new NativeAssemblyChecks.Gate();
        MinecraftForge.EVENT_BUS.register(gate);
        try {
            gate.denyCells=3;
            var job=start(p,parts,at,0,1);
            for(int i=0;i<200&&!job.paused;i++) BuildService.tick(level);
            check(job.paused&&gate.denials==1,"No three-cell placement veto");
            for(int i=0;i<3;i++) check(level.isEmptyBlock(at.above(i)),"Partial native placement");
            BuildService.cancel(p,job.id);
            check(p.getInventory().countItem(item)==1,"Cancelled job did not refund exactly once");
            gate.denyCells=0;
            gate.protectedCell=at.above(2);
            var group=finish(p,start(p,parts,at,0,1));
            reject(()->BuildService.undo(p),"Could remove a protected top");
            check(!ServerActions.dismantle(level,group.get(0),p),"Could dismantle a protected top");
            gate.protectedCell=null;
            BuildService.undo(p);
            removed(level,group);
        } finally { MinecraftForge.EVENT_BUS.unregister(gate); }

        // Vertically adjacent cloches must never become one six-block machine.
        p.getInventory().setItem(1,new ItemStack(item,2));
        var high=finish(p,start(p,parts,at.above(3),2,1)).get(0);
        var low=finish(p,start(p,parts,at,0,1)).get(0);
        var machine=verify(level,at);
        var data=SwarmSavedData.get(level);
        var pair=exchange(p,at,at.above(5));
        check(pair.size()==2&&pair.stream().allMatch(d->d.materials().get(0).count()==1),"Adjacent machines merged");
        machine.energyStorage.setStoredEnergy(80);
        reject(()->BuildService.undo(p),"Ignored energy");
        machine.energyStorage.setStoredEnergy(0);
        machine.tank.setFluid(new FluidStack(Fluids.WATER,100));
        reject(()->BuildService.undo(p),"Ignored water");
        machine.tank.setFluid(FluidStack.EMPTY);
        for(int i=0;i<STOCK.length;i++) {
            machine.getInventory().set(i,new ItemStack(STOCK[i]));
            reject(()->BuildService.undo(p),"Ignored slot "+i);
            machine.getInventory().set(i,ItemStack.EMPTY);
        }
        // Use IE's real recipe manager and server tick on the rebuilt machine.
        check(machine.canUseGui(p),"Rebuilt cloche GUI refused the builder");
        machine.getInventory().set(ClocheBlockEntity.SLOT_SOIL,new ItemStack(Items.DIRT));
        machine.getInventory().set(ClocheBlockEntity.SLOT_SEED,new ItemStack(Items.WHEAT_SEEDS));
        machine.tank.setFluid(new FluidStack(Fluids.WATER,1000));
        for(int tick=0;tick<2048&&!machine.getInventory().get(3).is(Items.WHEAT);tick++) {
            machine.energyStorage.setStoredEnergy(1200);
            machine.tickServer();
        }
        check(machine.getInventory().stream().anyMatch(stack->stack.is(Items.WHEAT))
            &&machine.tank.getFluidAmount()<1000&&machine.energyStorage.getEnergyStored()<1200,
            "Rebuilt cloche did not grow wheat");
        reject(()->BuildService.undo(p),"Ignored a working cloche");
        System.out.println("[SINGLE] PASS rebuilt cloche grew wheat with water and energy");
        load(machine);
        check(!ServerActions.dismantle(level,low,p)&&!ServerActions.dismantle(level,low,null),"Bypassed confirmation");
        var s=new ServerActions.Session();
        ServerActions.SESSIONS.put(p.getUUID(),s);
        s.selection.add(low.id);
        ServerActions.handle(p,Network.message("demo_start"));
        check(s.requireRelease&&s.demolishing.isEmpty(),"Expected confirmation");
        ServerActions.handle(p,Network.message("demo_stop"));
        ServerActions.handle(p,Network.message("demo_start"));
        check(s.confirmedContents&&s.demolishing.size()==1,"Second hold failed");
        for(int i=s.total;i>0;i--) ServerActions.tick(level);
        check(!data.structures.containsKey(low.id)&&data.structures.containsKey(high.id),"Wrong record removed");
        verify(level,at.above(3));
        var drops=level.getEntitiesOfClass(ItemEntity.class,low.bounds.inflate(.25));
        check(drops.size()==STOCK.length&&p.getInventory().countItem(item)==1,"Wrong number of drops or refunds");
        for(int i=0;i<STOCK.length;i++) {
            Item expected=STOCK[i];
            check(drops.stream().filter(e->e.getItem().is(expected)).mapToInt(e->e.getItem().getCount()).sum()==i+1,"Drop mismatch "+i);
        }
        drops.forEach(ItemEntity::discard);
        check(!ServerActions.dismantle(level,low,p)&&ServerActions.dismantle(level,high,p)
            &&p.getInventory().countItem(item)==2,"Double refund or stale adjacent machine");
        removed(level,List.of(low,high));
        System.out.println("[SINGLE] PASS protected placement, stacked cloches, seven slots, water, power, confirmed removal");
    }

    @GameTest(template="empty",batch="single_item_ie",timeoutTicks=500)
    public static void singleItemRoundTrip(GameTestHelper h) {
        if(!(h.getLevel().getServer() instanceof GameTestServer)) { h.succeed(); return; }
        var p=survival(h);
        try {
            var src=h.absolutePos(new BlockPos(6,18,6));
            p.teleportTo(src.getX()+6,src.getY()+1,src.getZ()+6);
            var examples=new ArrayList<>(IEDummyAdapter.examples());
            examples.sort(Comparator.comparing(a->!a.type().getPath().equals("cloche")));
            check(!examples.isEmpty(),"No IE devices");
            var failures=new ArrayList<String>();
            for(var example:examples) {
                // Keep each footprint clear of adjacent native structures and pending drops.
                src=src.above(7);
                p.teleportTo(src.getX()+6,src.getY()+1,src.getZ()+6);
                System.out.println("[SINGLE] testing "+example.type());
                try { cycle(p,src,src.east(12),example); }
                catch(RuntimeException|AssertionError e) {
                    System.out.println("[SINGLE] FAILED "+example.type()+" "+e);
                    e.printStackTrace();
                    failures.add(example.type().toString());
                }
            }
            check(failures.isEmpty(),"Failed devices "+failures);
            System.out.println("[SINGLE] ALL PASS "+examples.size());
        } finally { ServerActions.SESSIONS.remove(p.getUUID()); p.discard(); }
        h.succeed();
    }
}
