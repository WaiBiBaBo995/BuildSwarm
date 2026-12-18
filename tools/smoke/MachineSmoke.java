package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.server.*;
import java.util.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;

public final class MachineSmoke {
    private static void check(boolean success,String message) {
        if(!success) throw new AssertionError(message);
    }
    public static void run(WorldServer level,EntityPlayerMP player) {
        GameType mode=player.interactionManager.getGameType();
        player.setGameType(GameType.CREATIVE);
        try {
            int completed=0;
            checkNeighborProtection(level,player);
            List<String> failed=new ArrayList<>();
            for(ImmersiveAdapter.Template template:ImmersiveAdapter.Template.values()) {
                String name=template.type.getPath();
                Definition preset=StructureCatalog.ALL.get(BuildSwarm.id("immersiveengineering/"+name));
                if(preset==null||!preset.buildable()) { failed.add(name); continue; }
                checkBill(template,preset);
                attempt(level,player,name,preset,failed);
                completed++;
            }
            Definition excavator=StructureCatalog.ALL.get(BuildSwarm.id("immersiveengineering/excavator_full"));
            check(excavator!=null&&excavator.assemblies().size()==2,"Missing combined excavator");
            attempt(level,player,"excavator_full",excavator,failed);
            completed++;
            for(String name:Arrays.asList("cloche","sample_drill","blastfurnace_preheater","fluid_pump","turret_gun","turret_chem")) {
                Assembly item=new Assembly(new ResourceLocation("immersiveengineering",name),BlockPos.ORIGIN,EnumFacing.NORTH,false,Optional.empty());
                List<Cell> layout=IEDummyAdapter.preview(item);
                List<Material> materials=StructureMaterials.fromTemplate(layout);
                check(materials.size()==1 && materials.get(0).count()==1,"Wrong IE device bill "+name);
                Definition preset=new Definition(BuildSwarm.id("copied_blocks"),"blueprint",layout,materials,true,false,Collections.singletonList(item));
                attempt(level,player,name,preset,failed);
                completed++;
            }
            check(failed.isEmpty(),"IE failed "+failed);
            BuildSwarm.LOG.info("BUILDSWARM_IE_OK {} machines, four orientations each, adjacent wheel protected",completed);
        } finally { player.setGameType(mode); }
    }
    private static void checkBill(ImmersiveAdapter.Template template,Definition preset) {
        Map<Material,Integer> expected=new HashMap<>(), actual=new HashMap<>();
        for(ItemStack[][] layer:template.template().getStructureManual()) for(ItemStack[] row:layer)
            for(ItemStack item:row) if(item!=null&&!item.isEmpty()) {
                ItemStack one=item.copy();
                one.setCount(1);
                expected.merge(Material.exact(one),1,Integer::sum);
            }
        if(template==ImmersiveAdapter.Template.BOTTLING) {
            // Both parts of one fluid pump appear in the IE manual.
            net.minecraft.block.state.IBlockState pump=DeviceAccess.state(new ResourceLocation("immersiveengineering:fluid_pump"),EnumFacing.NORTH);
            expected.put(Material.exact(new ItemStack(pump.getBlock(),1,pump.getBlock().getMetaFromState(pump))),1);
        }
        for(Material line:preset.materials()) actual.put(new Material(line.id(),1,line.components()),line.count());
        check(expected.equals(actual),"Wrong IE bill "+template+" expected "+expected+" found "+actual);
    }
    private static void checkNeighborProtection(WorldServer level,EntityPlayerMP player) {
        BlockPos origin=player.getPosition().add(6,11,6);
        Assembly body=new Assembly(ImmersiveAdapter.Template.EXCAVATOR.type,origin,EnumFacing.NORTH,false,Optional.empty());
        Assembly wheel=new Assembly(ImmersiveAdapter.Template.WHEEL.type,origin.south(4),EnumFacing.NORTH,false,Optional.empty());
        Assemblies.Plan bodyPlan=Assemblies.resolve(level,body);
        List<Cell> raw=new ArrayList<>(bodyPlan.cells());
        raw.addAll(Assemblies.resolve(level,wheel).cells());
        for(Cell cell:raw) {
            level.getChunk(cell.pos());
            check(level.isAirBlock(cell.pos()),"Unexpected fixture collision");
            WorldSafety.place(level,cell);
        }
        check(!bodyPlan.adapter().form(player,body,bodyPlan.cells()),"Assembled unclaimed adjacent wheel");
        for(Cell cell:raw) {
            check(level.getBlockState(cell.pos())==cell.state(),"Unowned wheel material changed");
            level.setBlockToAir(cell.pos());
        }
    }
    private static void attempt(WorldServer level,EntityPlayerMP player,String name,Definition preset,List<String> failed) {
        try {
            for(int rotation=0;rotation<4;rotation++) build(level,player,preset,rotation,failed.size());
        } catch(RuntimeException | AssertionError ex) {
            failed.add(name);
            BuildSwarm.LOG.error("BUILDSWARM_IE_FAILED "+name,ex);
            SwarmSavedData data=SwarmSavedData.get(level);
            for(BuildJob job:new ArrayList<>(data.jobs)) BuildService.cancel(player,job.id);
        }
    }
    private static void build(WorldServer level,EntityPlayerMP player,Definition preset,int rotation,int offset) {
        SwarmSavedData data=SwarmSavedData.get(level);
        BlockPos base=player.getPosition().add(5,8+offset*9,5);
        for(BlockPos p:BlockPos.getAllInBox(base.add(-2,0,-2),base.add(2,3,2))) level.getChunk(p);
        BuildService.start(player,Collections.singletonList(preset),base,rotation,0,0,1);
        for(int i=0;i<200&&!data.jobs.isEmpty();i++) BuildService.tick(level);
        String id=preset.assemblies().get(0).type().toString();
        check(data.jobs.isEmpty(),"IE formation failed "+id);
        StructureRecord record=data.at(Placement.transform(preset,Placement.anchor(Collections.singletonList(preset)),base,rotation).get(0).pos());
        check(record!=null&&record.assemblies.size()==preset.assemblies().size(),"Missing assembly "+id);
        for(Assembly a:record.assemblies) {
            check(Assemblies.resolve(level,a).formed(level),"Broken IE machine "+id);
            check(a.equals(Assemblies.adapter(a.type()).locate(level,a.origin(),level.getBlockState(a.origin()))),"IE orientation mismatch "+id);
        }
        NBTTagCompound saved=Voxels.write(record.cells);
        Assembly.write(saved,record.assemblies);
        DummyBlueprints.Prepared restored=DummyBlueprints.prepare(Voxels.read(saved),Assembly.read(saved),
            DummyBlueprints.ingredients(new ArrayList<>(StructureCatalog.ALL.values())));
        check(restored.assemblies().equals(record.assemblies)&&restored.cells().equals(record.cells),"IE blueprint changed "+id);
        Assemblies.validate(level,restored.cells(),restored.assemblies());
        BuildService.undo(player);
        for(Cell cell:record.cells) check(level.isAirBlock(cell.pos()),"IE rollback retained part of "+id);
    }
}
