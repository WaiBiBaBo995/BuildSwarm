package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.external.CreateBlueprintSource;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.schematics.SchematicItem;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class ImportedMachineChecks {
    @GameTest(template="empty",batch="copycat_imports")
    public static void copycatsKeepTheirPaidSkinsAndNeverRefundTwice(GameTestHelper h) {
        var level=h.getLevel();
        if(!(level.getServer() instanceof GameTestServer)) { h.succeed(); return; }
        var player=NativeAssemblyChecks.survival(h);
        try {
            var at=h.absolutePos(new BlockPos(12,20,12));
            player.teleportTo(at.getX()+6,at.getY()+2,at.getZ());
            player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
            var source=new CompoundTag();
            var template=new CompoundTag();
            template.put("External",source);
            var palette=new ListTag();
            var decor=new ListTag();
            var costs=new TreeMap<String,Integer>();
            for(String name:List.of("copycat_panel","copycat_step")) {
                var id=new ResourceLocation("create:"+name);
                var block=BuiltInRegistries.BLOCK.getOptional(id).orElseThrow();
                var face=new CompoundTag();
                face.putIntArray("pos",new int[]{palette.size(),0,0});
                face.putString("skin","minecraft:bricks");
                face.putString("Item","minecraft:diamond");
                decor.add(face);
                palette.add(NbtUtils.writeBlockState(block.defaultBlockState()));
                costs.put(id.toString(),1);
                player.getInventory().setItem(palette.size(),new ItemStack(block));
            }
            source.put("palette",palette);
            source.putIntArray("blocks",new int[]{0,0,0,0,1,0,0,1});
            source.put("decor",decor);
            costs.put("minecraft:bricks",2);
            player.getInventory().setItem(3,new ItemStack(Items.BRICKS,2));
            var parts=PersonalTemplate.resolve(player,template);
            var actual=new TreeMap<String,Integer>();
            for(var d:parts) for(var m:d.materials()) actual.merge(m.id(),m.count(),Integer::sum);
            h.assertTrue(parts.size()==1&&actual.equals(costs),"Wrong copycat materials "+actual);
            var data=SwarmSavedData.get(level);
            for(int i=0;i<2;i++) {
                BuildService.start(player,parts,at,i,1,0,1,1,true);
                var job=data.jobs.stream().filter(j->j.owner.equals(player.getUUID())).findFirst().orElseThrow();
                for(int t=0;t<100&&data.jobs.contains(job);t++) BuildService.tick(level);
                var r=data.structures.get(job.parts.get(0));
                h.assertTrue(r.complete&&WorldSafety.intact(level,r,true),"Fresh copycat does not match the ledger");
                var restored=StructureRecord.load(r.save(),level.registryAccess());
                h.assertTrue(WorldSafety.intact(level,restored,true),"Copycat skin lost on reload");
                for(String key:costs.keySet()) h.assertTrue(player.getInventory().countItem(
                    BuiltInRegistries.ITEM.get(new ResourceLocation(key)))==0,"Unpaid copycat material "+key);
                for(var cell:r.cells) {
                    var be=level.getBlockEntity(cell.pos());
                    var initial=be.saveWithFullMetadata();
                    var skin=ItemStack.of(initial.getCompound("Item"));
                    h.assertTrue(initial.getCompound("Material").equals(NbtUtils.writeBlockState(Blocks.BRICKS.defaultBlockState()))
                        &&skin.is(Items.BRICKS)&&skin.getCount()==1,"Native copycat lacks its paid skin");
                    ImportedDecor.clearSkin(level,cell.pos());
                    if(i==1) {
                        var changed=initial.copy();
                        changed.put("Material",NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState()));
                        changed.put("Item",new ItemStack(Items.STONE).save(new CompoundTag()));
                        be.load(changed);
                    }
                    h.assertTrue(!WorldSafety.intact(level,r,true),"Stripped or replaced skin was ignored");
                    boolean rejected=false;
                    try { BuildService.undo(player); }
                    catch(com.pureneko.buildswarm.util.UserMessageException expected) { rejected=true; }
                    h.assertTrue(rejected&&!ServerActions.dismantle(level,r,player)&&!ServerActions.dismantle(level,r,null),
                        "Changed copycat allowed a refund");
                    h.assertTrue(player.getInventory().countItem(Items.BRICKS)==0,"Refunded changed skin");
                    be.load(initial);
                }
                if(i==0) BuildService.undo(player);
                else h.assertTrue(ServerActions.dismantle(level,r,player),"Intact copycat demolition failed");
                for(var cost:costs.entrySet()) h.assertTrue(player.getInventory().countItem(
                    BuiltInRegistries.ITEM.get(new ResourceLocation(cost.getKey())))==cost.getValue(),"Wrong refund "+cost);
                h.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,r.bounds.inflate(1)).isEmpty(),
                    "Native removal dropped a duplicate skin");
            }
            System.out.println("[IMPORT] Copycat panel and step skins, billing, removal veto and exact refunds passed");
        } finally { player.discard(); }
        h.succeed();
    }

    @GameTest(template="empty",batch="machine_imports")
    public static void attachedPipesKeepTheirOwnMaterialBill(GameTestHelper h) {
        if(!(h.getLevel().getServer() instanceof GameTestServer)||!ModList.get().isLoaded("mekanism")) {
            h.succeed();
            return;
        }
        var player=NativeAssemblyChecks.survival(h);
        try {
            var pipeId=new ResourceLocation("mekanism:basic_mechanical_pipe");
            var pipe=BuiltInRegistries.BLOCK.getOptional(pipeId).orElseThrow().defaultBlockState();
            for(String machine:List.of("tank","turbine")) {
                if(machine.equals("turbine")&&!ModList.get().isLoaded("mekanismgenerators")) continue;
                var id=MachinePresets.preset(BuildSwarm.id("mekanism/"+machine),0);
                var preset=StructureCatalog.ALL.get(id);
                var cells=new ArrayList<Cell>();
                // This pipe touches the front valve. It should never be part of the casing bounds.
                cells.add(new Cell(new BlockPos(1,1,0),pipe,null));
                for(var c:preset.cells()) cells.add(new Cell(c.pos().south(),c.state(),null));
                var palette=new LinkedHashMap<BlockState,Integer>();
                int[] data=new int[cells.size()*4];
                int i=0;
                for(var cell:cells) {
                    data[i++]=cell.pos().getX(); data[i++]=cell.pos().getY(); data[i++]=cell.pos().getZ();
                    data[i++]=palette.computeIfAbsent(cell.state(),key->palette.size());
                }
                var raw=new CompoundTag();
                var states=new ListTag();
                for(var state:palette.keySet()) states.add(NbtUtils.writeBlockState(state));
                raw.put("palette",states);
                raw.putIntArray("blocks",data);
                var parts=ExternalPlan.resolve(player,raw);
                var assemblies=parts.stream().flatMap(d->d.assemblies().stream()).toList();
                h.assertTrue(assemblies.size()==1&&assemblies.get(0).type().equals(id),"Missing machine beside pipe "+id);
                var expected=new TreeMap<String,Integer>();
                for(var m:preset.materials()) expected.merge(m.id(),m.count(),Integer::sum);
                expected.put(pipeId.toString(),1);
                var actual=new TreeMap<String,Integer>();
                for(var d:parts) for(var m:d.materials()) actual.merge(m.id(),m.count(),Integer::sum);
                h.assertTrue(actual.equals(expected),"Incorrect import costs for "+id+" "+actual);
                System.out.println("[IMPORT] Pipe and "+id+" retained their placement and bill");
            }
        } finally { player.discard(); }
        h.succeed();
    }

    @GameTest(template="empty",batch="create_imports")
    public static void otherPlayersUploadedSchematicBuildsAndUndoesWithGlue(GameTestHelper h) throws Exception {
        var level=h.getLevel();
        if(!(level.getServer() instanceof GameTestServer)) { h.succeed(); return; }
        var player=NativeAssemblyChecks.survival(h);
        try {
            String owner="SwarmUploader";
            h.assertTrue(!player.getGameProfile().getName().equals(owner),"Test requires another uploader");
            var dir=FMLPaths.GAMEDIR.get().resolve("schematics/uploaded").resolve(owner);
            Files.createDirectories(dir);
            var file=Files.createTempFile(dir,"bond-", ".nbt");
            var raw=Voxels.write(List.of(new Cell(BlockPos.ZERO,Blocks.STONE.defaultBlockState(),null),
                    new Cell(BlockPos.ZERO.east(),Blocks.STONE.defaultBlockState(),null)));
            var size=new ListTag();
            for(int v:new int[]{2,1,1}) size.add(IntTag.valueOf(v));
            raw.put("size",size);
            var box=new GlueBox(BlockPos.ZERO,BlockPos.ZERO.east());
            var glue=new SuperGlueEntity(level,box.bounds());
            var nbt=new CompoundTag();
            h.assertTrue(glue.save(nbt),"Could not serialize the native glue entity");
            var entity=new CompoundTag();
            entity.put("nbt",nbt);
            entity.put("pos",nbt.getList("Pos",Tag.TAG_DOUBLE).copy());
            var blockPos=new ListTag();
            for(int v:new int[]{1,0,0}) blockPos.add(IntTag.valueOf(v));
            entity.put("blockPos",blockPos);
            var entities=new ListTag();
            entities.add(entity);
            raw.put("entities",entities);
            NbtIo.writeCompressed(raw,file.toFile());
            var schematic=SchematicItem.create(level,file.getFileName().toString(),owner);
            player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
            player.setItemSlot(EquipmentSlot.OFFHAND,schematic);
            schematic.getOrCreateTag().putString("Mirror","LEFT_RIGHT");
            schematic.getOrCreateTag().putString("Rotation","CLOCKWISE_90");
            var source=CreateBlueprintSource.read(player);
            h.assertTrue("LEFT_RIGHT".equals(source.getString("mirror"))&&"CLOCKWISE_90".equals(source.getString("rotation")),
                "Create item mirror or rotation lost");
            h.assertTrue(GlueBox.read(source).equals(List.of(box)),"Uploaded schematic lost its glue bounds");
            var template=new CompoundTag();
            template.put("External",source);
            var parts=PersonalTemplate.resolve(player,template);
            h.assertTrue(parts.size()==1&&parts.get(0).glue().equals(List.of(box)),"Glue split during import");
            var glueItem=new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("create:super_glue")));
            player.getInventory().setItem(1,new ItemStack(Items.STONE,2));
            player.getInventory().setItem(2,glueItem);
            var at=h.absolutePos(new BlockPos(12,20,12));
            player.teleportTo(at.getX()+6,at.getY()+2,at.getZ());
            var data=SwarmSavedData.get(level);
            BuildService.start(player,parts,at,1,1,0,1,1,true);
            var job=data.jobs.stream().filter(j->j.owner.equals(player.getUUID())).findFirst().orElseThrow();
            for(int tick=0;tick<100&&data.jobs.contains(job);tick++) BuildService.tick(level);
            var record=data.structures.get(job.parts.get(0));
            h.assertTrue(record.complete&&record.glueIds.size()==1,"Missing finished glue bond");
            h.assertTrue(record.cells.size()==2&&record.cells.stream().allMatch(c->level.getBlockState(c.pos()).is(Blocks.STONE)),
                "Imported blocks were not built");
            var bond=record.glueIds.get(0);
            var region=record.glue.get(0);
            h.assertTrue(level.getEntity(bond) instanceof SuperGlueEntity
                &&SuperGlueEntity.isGlued(level,region.min(),Direction.SOUTH,new HashSet<>()),"No native bond after rotation");
            h.assertTrue(player.getInventory().countItem(Items.STONE)==0&&glueItem.getDamageValue()==1,
                "Expected two stone and one use of super glue");
            BuildService.undo(player);
            h.assertTrue(level.getEntity(bond)==null&&record.cells.stream().allMatch(c->level.getBlockState(c.pos()).isAir()),
                "Undo left glue or blocks");
            h.assertTrue(player.getInventory().countItem(Items.STONE)==2&&player.getOffhandItem()==schematic,
                "Unexpected material refund or schematic consumption");
            System.out.println("[IMPORT] Create offhand, other uploader, native super glue, rotated survival build and undo passed");
        } finally { player.discard(); }
        h.succeed();
    }
}
