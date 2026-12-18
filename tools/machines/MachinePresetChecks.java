package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.GameType;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class MachinePresetChecks {
    @GameTest(template="empty",batch="machine_presets",timeoutTicks=4000)
    public static void buildCatalog(GameTestHelper h) {
        var level=h.getLevel();
        if(!(level.getServer() instanceof GameTestServer)) { h.succeed(); return; }
        var list=new ArrayList<Definition>();
        var mods=ModList.get();
        int ie=0,mek=0;
        for(var entry:StructureCatalog.ALL.values()) {
            if(!MachinePresets.isMachine(entry.id())) continue;
            h.assertTrue(entry.buildable()&&!entry.materials().isEmpty(),"Missing materials "+entry.id());
            if(MachinePresets.isMek(entry.id())) mek++; else ie++;
            list.add(entry);
        }
        System.out.println("[PRESETS] IE="+ie+" MEK="+mek);
        h.assertTrue(ie==(mods.isLoaded("immersiveengineering")?22:0),"Incomplete IE presets "+ie);
        h.assertTrue(mek==(mods.isLoaded("mekanismgenerators")?32:mods.isLoaded("mekanism")?20:0),"Incomplete MEK presets "+mek);
        if(mek>0) {
            for(String name:List.of("tank","matrix","boiler","evaporation","sps","turbine","fission","fusion")) {
                var base=BuildSwarm.id("mekanism/"+name);
                if(!mods.isLoaded("mekanismgenerators")&&!StructureCatalog.ALL.containsKey(MachinePresets.preset(base,0))) continue;
                int[] bounds=MachinePresets.limits(base);
                var custom=MachinePresets.variant(base,bounds[0],Math.min(bounds[1]+3,bounds[4]),Math.min(bounds[2]+2,bounds[5]),2,1);
                var def=MachinePresets.resolve(custom);
                h.assertTrue(def!=null&&def.equals(MachinePresets.resolve(custom)),"Invalid variant "+custom);
                list.add(def);
                h.assertTrue(MachinePresets.resolve(MachinePresets.variant(base,0,5,5,1,0))==null,"Unsafe dimension accepted");
            }
        }
        var player=NativeAssemblyChecks.survival(h);
        player.setGameMode(GameType.CREATIVE);
        player.setNoGravity(true);
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        var at=h.absolutePos(new BlockPos(24,80,24));
        for(int dx=-16;dx<=16;dx+=16) for(int dz=-16;dz<=16;dz+=16) level.getChunkAt(at.offset(dx,0,dz));
        player.teleportTo(at.getX()+22,at.getY()+2,at.getZ());
        run(h,player,list,at,0,null,0);
    }

    private static void run(GameTestHelper h,ServerPlayer player,List<Definition> list,BlockPos at,int i,BuildJob job,int waits) {
        var level=h.getLevel();
        var data=SwarmSavedData.get(level);
        if(i>=list.size()) {
            System.out.println("[PRESETS] PASS "+i);
            level.getServer().getPlayerList().remove(player);
            h.succeed();
            return;
        }
        var def=list.get(i);
        boolean survival=def.id().getPath().equals("mekanism/turbine/5_5_5_1_0");
        if(job==null) {
            System.out.println("[PRESETS] building "+def.id());
            if(survival) {
                player.setGameMode(GameType.SURVIVAL);
                GunData.drones(player.getMainHandItem(),1);
                for(var cost:def.materials()) player.getInventory().add(cost.icon().copyWithCount(cost.count()));
                h.assertTrue(def.materials().stream().anyMatch(m->m.id().equals("mekanismgenerators:turbine_blade")
                    &&m.count()==2),"Turbine blade cost missing");
            }
            BuildService.start(player,List.of(def),at,i%4,1,0,1);
            job=data.jobs.stream().filter(j->j.owner.equals(player.getUUID())).findFirst().orElseThrow();
        }
        for(int t=0;t<350&&data.jobs.contains(job)&&!job.paused;t++) BuildService.tick(level);
        var current=job;
        if(data.jobs.contains(job)) {
            h.assertTrue(waits<10,"Native formation stalled "+def.id());
            h.runAfterDelay(20,()->run(h,player,list,at,i,current,waits+1));
            return;
        }
        var r=data.structures.get(job.parts.get(0));
        h.assertTrue(r.complete&&WorldSafety.intact(level,r,true),"Incomplete "+def.id());
        var restored=StructureRecord.load(r.save(),level.registryAccess());
        h.assertTrue(WorldSafety.intact(level,restored,true),"Reload failed "+def.id());
        var copy=NativeAssemblyChecks.exchange(player,r);
        h.assertTrue(copy.size()==1&&copy.get(0).id().equals(def.id()),"Machine lost its preset "+def.id());
        if(def.id().getPath().equals("mekanism/tank/3_3_3_1_0")) StorageCheck.filledTank(h,player,r);
        if(survival) for(var cost:def.materials()) h.assertTrue(player.getInventory().countItem(cost.icon().getItem())==0,
            "Unspent turbine material "+cost);
        BuildService.undo(player);
        if(survival) {
            for(var cost:def.materials()) h.assertTrue(player.getInventory().countItem(cost.icon().getItem())==cost.count(),
                "Incorrect turbine refund "+cost);
            player.setGameMode(GameType.CREATIVE);
        }
        h.assertTrue(r.cells.stream().allMatch(c->level.getBlockState(c.pos()).isAir()),"Leftover blocks "+def.id());
        h.runAfterDelay(2,()->run(h,player,list,at,i+1,null,0));
    }

    private static final class StorageCheck {
        static void filledTank(GameTestHelper h,ServerPlayer player,StructureRecord r) {
            var level=h.getLevel();
            for(var c:r.cells) if(level.getBlockEntity(c.pos()) instanceof mekanism.common.lib.multiblock.IMultiblock<?> part) {
                var fluid=part.getMultiblock().getFluidTanks(null).get(0);
                fluid.setStack(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000));
                h.assertTrue(!WorldSafety.intact(level,r,true),"Filled dynamic tank considered empty");
                h.assertTrue(!ServerActions.dismantle(level,r,player),"Dismantled a filled dynamic tank");
                fluid.setStack(net.minecraftforge.fluids.FluidStack.EMPTY);
                var gas=part.getMultiblock().getGasTanks(null).get(0);
                gas.setStack(mekanism.common.registries.MekanismGases.HYDROGEN.getStack(1000));
                h.assertTrue(!WorldSafety.intact(level,r,true),"Gas-filled dynamic tank considered empty");
                h.assertTrue(!ServerActions.dismantle(level,r,player),"Dismantled a gas-filled dynamic tank");
                gas.setStack(mekanism.api.chemical.gas.GasStack.EMPTY);
                return;
            }
            h.fail("Native dynamic tank not found");
        }
    }
}
