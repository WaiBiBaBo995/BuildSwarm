package com.pureneko.buildswarm.server;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.util.Rules;
import com.pureneko.buildswarm.util.UserMessageException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraftforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class SwarmGameTests {
    @GameTest(template="empty")
    public static void reviewPreservesSelectionUntilExplicitConfirmation(GameTestHelper h) {
        var player=survival(h);
        var ray=BuildSwarm.RAY.get().getDefaultInstance();
        player.setItemSlot(EquipmentSlot.MAINHAND,ray);
        var source=StructureCatalog.ALL.get(BuildSwarm.id("platform"));
        var select=Network.message("select");
        select.putString("id",source.id().toString());
        var review=Network.message("paste");
        var confirm=review.copy();
        confirm.putBoolean("confirm",true);
        try {
            var entries=new ListTag();
            entries.add(source.save(player.level().registryAccess()));
            var data=new CompoundTag();
            data.put("Parts",entries);
            GunData.blueprint(ray,data);
            ServerActions.handle(player,select);
            var session=ServerActions.SESSIONS.get(player.getUUID());
            ServerActions.handle(player,review);
            ServerActions.handle(player,review);
            h.assertTrue(session.preview!=null&&session.projectedBlueprint==null&&session.selectedPreview==source,
                "Repeated Ctrl+V only reviews the tool blueprint and keeps a catalog projection");
            ServerActions.handle(player,confirm);
            var active=session.projectedBlueprint;
            h.assertTrue(active!=null&&session.selected==null,"The preview button accepts the reviewed blueprint");
            entries.set(0,StructureCatalog.ALL.get(BuildSwarm.id("calibration_station")).save(player.level().registryAccess()));
            GunData.blueprint(ray,data);
            ServerActions.handle(player,confirm);
            h.assertTrue(!active.equals(session.preview)&&active==session.projectedBlueprint,
                "A changed tool requires review again and cannot silently replace an active projection");
            ServerActions.handle(player,confirm);
            h.assertTrue(session.projectedBlueprint.equals(session.preview),"A second explicit confirmation accepts the new contents");
            var template=PersonalTemplate.capture(player);
            var library=BlueprintLibrary.get(player);
            var entry=library.add("Preview test",template,5,new CompoundTag());
            try {
                var project=Network.message("library");
                project.putUUID("request",UUID.randomUUID());
                project.putString("action","project");
                project.putUUID("id",entry.id());
                project.putLong("revision",StructureCatalog.revision);
                ServerActions.handle(player,project);
                ServerActions.handle(player,review);
                h.assertTrue(session.library.projecting()&&session.projectedBlueprint==null,
                    "Reviewing the held tool keeps the active personal entry");
                ServerActions.handle(player,confirm);
                h.assertTrue(!session.library.projecting()&&session.projectedBlueprint!=null,
                    "Only the paste button replaces a personal projection");
            } finally { library.remove(entry.id()); }
        } finally { ServerActions.SESSIONS.remove(player.getUUID()); player.discard(); }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void sameTickOverwriteChargesOnlyActualCapture(GameTestHelper h) {
        var player=survival(h);
        var ray=BuildSwarm.RAY.get().getDefaultInstance();
        player.setItemSlot(EquipmentSlot.MAINHAND,ray);
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(3,2,3));
        player.teleportTo(pos.getX()+2,pos.getY()+1,pos.getZ()+2);
        WorldSafety.place(level,new Cell(pos,Blocks.STONE.defaultBlockState(),null));
        try {
            var copy=Network.message("copy");
            var confirmed=copy.copy();
            confirmed.putBoolean("overwrite",true);
            GunData.blueprint(ray,BlueprintService.capture(player,pos,pos));
            WorldSafety.place(level,new Cell(pos,Blocks.GLASS.defaultBlockState(),null));
            ServerActions.handle(player,Network.message("copy_begin"));
            var session=ServerActions.SESSIONS.get(player.getUUID());
            session.cornerA=session.cornerB=pos;
            long before=session.lastExpensive;
            ServerActions.handle(player,copy);
            h.assertTrue(session.lastExpensive==before&&BlueprintService.read(player).get(0).cells().get(0).state().is(Blocks.STONE),
                "Opening the overwrite dialog neither writes nor starts a cooldown");
            h.assertTrue(pos.equals(session.cornerA)&&pos.equals(session.cornerB),"Keep both corners until the save succeeds");
            ServerActions.handle(player,confirmed);
            h.assertTrue(session.lastExpensive==level.getGameTime()&&BlueprintService.read(player).get(0).cells().get(0).state().is(Blocks.GLASS),
                "An immediate confirmation overwrites the existing blueprint");
            h.assertTrue(session.cornerA==null&&session.cornerB==null,"Saving ends the selection");
            session.cornerA=session.cornerB=pos;
            WorldSafety.place(level,new Cell(pos,Blocks.STONE.defaultBlockState(),null));
            ServerActions.handle(player,confirmed);
            h.assertTrue(BlueprintService.read(player).get(0).cells().get(0).state().is(Blocks.GLASS),
                "A second actual write still respects the cooldown");
        } finally {
            level.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
            ServerActions.SESSIONS.remove(player.getUUID());
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void pickingFindsCompletedCatalogPartsAtAllFourAngles(GameTestHelper h) {
        var player=survival(h);
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        var level=h.getLevel();
        var data=SwarmSavedData.get(level);
        var pos=h.absolutePos(new BlockPos(4,2,4));
        var id=BuildSwarm.id("pick_fixture");
        var source=new Definition(id,"",List.of(new Cell(BlockPos.ZERO,Blocks.GLASS.defaultBlockState(),null),
            new Cell(BlockPos.ZERO.east(),Blocks.OAK_STAIRS.defaultBlockState(),null)),List.of(),true,false);
        var previous=StructureCatalog.ALL;
        var recipes=StructureCatalog.recipesByStructure;
        var catalog=new HashMap<>(previous);
        catalog.put(id,source);
        StructureCatalog.ALL=catalog;
        player.teleportTo(pos.getX()+0.5,pos.getY()+8,pos.getZ()+0.5);
        player.setXRot(90);
        WorldSafety.place(level,source.cells().get(0).at(pos,net.minecraft.world.level.block.Rotation.NONE));
        try {
            h.assertTrue(ServerActions.pickStructure(player,1)==null,"An ordinary block is a miss");
            for(int i=0;i<4;i++) {
                var record=new StructureRecord(UUID.randomUUID(),id,Placement.transform(source,BlockPos.ZERO,pos,i));
                data.add(record);
                try {
                    h.assertTrue(ServerActions.pickStructure(player,2)==null,"Incomplete structures are skipped");
                    record.complete=true;
                    var result=ServerActions.pickStructure(player,42);
                    h.assertTrue(result!=null&&result.getInt("rotation")==i&&result.getString("id").equals(id.toString())
                        &&result.getInt("request")==42,"Pick the other owner's oriented template at tool range");
                    record.source=BlueprintService.ORDINARY;
                    h.assertTrue(ServerActions.pickStructure(player,3)==null,"Free blocks in a mixed blueprint are excluded");
                    record.source=id;
                    var hidden=new HashMap<>(recipes);
                    hidden.put(id,new StructureRecipe(Optional.of(id),Optional.empty(),Optional.of(List.of()),false,false,true,true));
                    StructureCatalog.recipesByStructure=hidden;
                    h.assertTrue(ServerActions.pickStructure(player,4)==null,"A hidden definition must not leak to an ordinary player");
                    StructureCatalog.recipesByStructure=recipes;
                    catalog.remove(id);
                    h.assertTrue(ServerActions.pickStructure(player,5)==null,"A missing source does not replace a selection");
                    catalog.put(id,source);
                } finally { data.remove(record); }
            }
            h.assertTrue(!GunData.hasBlueprint(player.getMainHandItem()),"Picking must never write to the tool");
        } finally {
            StructureCatalog.ALL=previous;
            StructureCatalog.recipesByStructure=recipes;
            level.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
            ServerActions.SESSIONS.remove(player.getUUID());
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void demolitionStrokeTogglesOnceUntilReleased(GameTestHelper h) {
        var player=survival(h);
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(2,2,2));
        var cell=new Cell(pos,Blocks.STONE.defaultBlockState(),null);
        WorldSafety.place(level,cell);
        var record=new StructureRecord(player.getUUID(),BuildSwarm.id("platform"),List.of(cell));
        record.complete=true; record.placed=1;
        var data=SwarmSavedData.get(level);
        data.add(record);
        try {
            player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
            player.teleportTo(pos.getX()+0.5,pos.getY()+2,pos.getZ()+0.5); player.setXRot(90);
            var select=Network.message("demo_select"); var stop=Network.message("demo_stop");
            var hover=ServerActions.demolitionHover(player);
            h.assertTrue(hover.getLong("pos")==pos.asLong()&&hover.getUUID("id").equals(record.id),
                "The crosshair identifies the same structure as the demolition action");
            player.setXRot(-90);
            h.assertTrue(!ServerActions.demolitionHover(player).hasUUID("id"),"Looking away clears the highlighted target");
            player.setXRot(90);
            ServerActions.handle(player,select);
            var session=ServerActions.SESSIONS.get(player.getUUID());
            h.assertTrue(session.selection.contains(record.id),"The first press selects the structure");
            ServerActions.handle(player,select);
            h.assertTrue(session.selection.contains(record.id),"Drag updates cannot flip the same structure twice");
            ServerActions.handle(player,stop); ServerActions.handle(player,select);
            h.assertTrue(!session.selection.contains(record.id),"The next stroke deselects it");
        } finally {
            data.remove(record); level.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
            ServerActions.SESSIONS.remove(player.getUUID()); player.discard();
        }
        h.succeed();
    }
    @GameTest(template="empty")
    public static void droneSlotClickUsesVanillaStackSizes(GameTestHelper h) {
        var player=survival(h);
        try {
            var ray=BuildSwarm.RAY.get().getDefaultInstance();
            player.getInventory().clearContent(); player.getInventory().setItem(0,ray);
            int menuSlot=player.containerMenu.slots.stream()
                .filter(slot->slot.getItem()==ray).findFirst().orElseThrow().index;
            var request=Network.message("drone_click");
            request.putInt("menu",player.containerMenu.containerId); request.putInt("slot",menuSlot);
            request.putInt("droneSlot",0);
            player.containerMenu.setCarried(new ItemStack(BuildSwarm.DRONE.get(),5));
            ServerActions.handle(player,request);
            h.assertTrue(player.containerMenu.getCarried().isEmpty(),"Left click places the entire drone stack");
            request.putInt("button",1); ServerActions.handle(player,request);
            h.assertTrue(player.containerMenu.getCarried().getCount()==3,"Right click takes the larger half of an odd stack");
            ServerActions.handle(player,request);
            h.assertTrue(player.containerMenu.getCarried().getCount()==2,"Right click with drones on cursor places one");
            player.containerMenu.setCarried(ItemStack.EMPTY);
            request.putInt("button",0); request.putBoolean("shift",true); ServerActions.handle(player,request);
            h.assertTrue(player.getInventory().countItem(BuildSwarm.DRONE.get())==3,"Shift click moves the slot's stack directly into the inventory");
            h.assertTrue(com.pureneko.buildswarm.item.GunData.drones(ray)==0,"Shift click empties the drone slot");
        } finally { player.discard(); }
        h.succeed();
    }
    @GameTest(template="empty")
    public static void legacyDroneStorageAndIndependentSlots(GameTestHelper h) {
        var ray=BuildSwarm.RAY.get().getDefaultInstance();
        var old=new CompoundTag();
        old.putInt("Drones",87);
        com.pureneko.buildswarm.item.GunData.write(ray,old);
        var amounts=com.pureneko.buildswarm.item.GunData.droneSlots(ray);
        h.assertTrue(amounts[0]==64&&amounts[1]==23,"Legacy count migrates into actual stacks");
        amounts[0]=12; amounts[1]=0; amounts[2]=23;
        com.pureneko.buildswarm.item.GunData.droneSlots(ray,amounts);
        com.pureneko.buildswarm.item.GunData.drones(ray,30);
        var changed=com.pureneko.buildswarm.item.GunData.droneSlots(ray);
        h.assertTrue(changed[0]==12&&changed[1]==0&&changed[2]==18,"Consuming drones preserves independent slots and gaps");
        h.succeed();
    }
    @GameTest(template="empty")
    public static void constructionPreviewFollowsPlacementOrder(GameTestHelper h) {
        var owner=UUID.randomUUID();
        Cell placed=new Cell(new BlockPos(0,0,0),Blocks.STONE.defaultBlockState(),null);
        Cell upper=new Cell(new BlockPos(0,2,0),Blocks.STONE.defaultBlockState(),null);
        Cell lower=new Cell(new BlockPos(1,1,0),Blocks.STONE.defaultBlockState(),null);
        var first=new StructureRecord(owner,BuildSwarm.id("first"),List.of(placed,upper));
        first.placed=1;
        var second=new StructureRecord(owner,BuildSwarm.id("second"),List.of(lower));
        h.assertTrue(BuildService.upcoming(List.of(first,second),3,true).equals(List.of(upper,lower)),"Sectional preview completes each part in order");
        h.assertTrue(BuildService.upcoming(List.of(first,second),1,false).equals(List.of(lower)),"Nearest construction tick previews the next unplaced cell");
        h.assertTrue(BuildService.upcoming(List.of(first,second),3,false).equals(List.of(lower,upper)),"Large window preserves cross-structure placement order");
        h.succeed();
    }
    @GameTest(template="empty")
    public static void protectedGravityBlocksCannotCreateLooseDuplicates(GameTestHelper h) {
        var level=h.getLevel(); var pos=h.absolutePos(new BlockPos(3,4,3)); var cell=new Cell(pos,Blocks.SAND.defaultBlockState(),null); WorldSafety.place(level,cell);
        var r=new StructureRecord(UUID.randomUUID(),BuildSwarm.id("platform"),List.of(cell)); r.complete=true; r.placed=1; var data=SwarmSavedData.get(level); data.add(r);
        try {
            net.minecraft.world.entity.item.FallingBlockEntity.fall(level,pos,cell.state());
            h.assertTrue(level.getBlockState(pos).is(Blocks.SAND),"Protected gravity block must remain in its structure");
            h.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class,new net.minecraft.world.phys.AABB(pos).inflate(3)).isEmpty(),"Blocked removal must not leave a duplicate falling entity");
        } finally { data.remove(r); level.setBlock(pos,Blocks.AIR.defaultBlockState(),18); } h.succeed();
    }
    @GameTest(template="empty")
    public static void largePayloadReassemblesOutOfOrder(GameTestHelper h) {
        var tag=Network.message("large_test"); byte[] bytes=new byte[800*1024]; new Random(12345).nextBytes(bytes); tag.putByteArray("data",bytes);
        var packets=new ArrayList<>(com.pureneko.buildswarm.network.PacketCompression.encode(tag)); h.assertTrue(packets.size()>1,"Large incompressible data must be fragmented"); Collections.reverse(packets);
        var reader=new com.pureneko.buildswarm.network.PacketCompression.Reassembler(); CompoundTag decoded=null;
        for(var p:packets) { var result=reader.accept(p); if(result.isPresent()) decoded=result.get(); }
        h.assertTrue(tag.equals(decoded),"Out-of-order fragments preserve the exact NBT");
        var invalid=packets.get(0).copy(); invalid.putInt("count",0); try { reader.accept(invalid); h.fail("Invalid fragment count must be rejected"); } catch(IllegalArgumentException expected) { } h.succeed();
    }
    @GameTest(template="empty")
    public static void maximumBlueprintUsesCompressedItemData(GameTestHelper h) {
        List<Cell> cells=new ArrayList<>(); for(int x=0;x<32;x++) for(int y=0;y<32;y++) for(int z=0;z<32;z++) cells.add(new Cell(new BlockPos(x,y,z),Blocks.STONE.defaultBlockState(),null));
        var tag=Voxels.write(cells); var ray=BuildSwarm.RAY.get().getDefaultInstance(); com.pureneko.buildswarm.item.GunData.blueprint(ray,tag);
        h.assertTrue(com.pureneko.buildswarm.item.GunData.blueprint(ray).equals(tag),"32,768 block blueprint round-trips without losing states or positions");
        h.assertTrue(com.pureneko.buildswarm.item.GunData.read(ray).getByteArray("BlueprintCompressed").length<256*1024,"Gun components remain comfortably below packet limits"); h.succeed();
    }
    @GameTest(template="empty")
    public static void copySkipsClippedFixturesAndKeepsOtherBlocks(GameTestHelper h) {
        var player=survival(h);
        var level=h.getLevel();
        var start=h.absolutePos(new BlockPos(2,2,2));
        player.teleportTo(start.getX()+3,start.getY()+1,start.getZ()+3);
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        var door=Blocks.OAK_DOOR.defaultBlockState();
        var bed=Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING,Direction.SOUTH);
        var chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.EAST).setValue(ChestBlock.TYPE,ChestType.LEFT);
        var sunflower=Blocks.SUNFLOWER.defaultBlockState();
        var cells=List.of(new Cell(start,door,null),new Cell(start.above(),door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),null),
            new Cell(start.east(),Blocks.STONE.defaultBlockState(),null),
            new Cell(start.east(2),bed.setValue(BedBlock.PART,BedPart.FOOT),null),
            new Cell(start.east(2).south(),bed.setValue(BedBlock.PART,BedPart.HEAD),null),
            new Cell(start.east(3),chest,null),
            new Cell(start.east(3).relative(ChestBlock.getConnectedDirection(chest)),chest.setValue(ChestBlock.TYPE,ChestType.RIGHT),null),
            new Cell(start.east(4),sunflower,null),
            new Cell(start.east(4).above(),sunflower.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER),null));
        try {
            for(var cell:cells) WorldSafety.place(level,cell);
            try {
                BlueprintService.capture(player,start.above(),start.above());
                h.fail("An upper door half alone must leave an empty selection");
            } catch(UserMessageException ex) {
                h.assertTrue(ex.component().equals(Component.translatable("buildswarm.error.copy_empty")),"Only clipped fixtures remain");
            }
            GunData.blueprint(player.getMainHandItem(),BlueprintService.capture(player,start,start.east(4)));
            var clipped=BlueprintService.read(player);
            h.assertTrue(clipped.size()==1&&clipped.get(0).cells().equals(List.of(new Cell(BlockPos.ZERO.east(),Blocks.STONE.defaultBlockState(),null)))
                &&clipped.get(0).materials().equals(List.of(Material.exact(new ItemStack(Items.STONE)))),
                "Only the stone survives a cut through the door, bed, double chest and sunflower");
            GunData.blueprint(player.getMainHandItem(),BlueprintService.capture(player,start.north(),start.east(4).south().above()));
            var whole=PersonalTemplate.capture(player);
            var part=PersonalTemplate.resolve(player,whole).get(0);
            var costs=part.materials().stream().collect(java.util.stream.Collectors.toMap(Material::id,Material::count));
            h.assertTrue(part.cells().size()==9&&costs.equals(Map.of("minecraft:oak_door",1,"minecraft:stone",1,"minecraft:white_bed",1,
                "minecraft:chest",2,"minecraft:sunflower",1)),"Complete fixtures remain shareable and cost their placement items");
        } finally {
            for(var cell:cells) level.setBlock(cell.pos(),Blocks.AIR.defaultBlockState(),18);
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void mixedCaptureRepricesClippedRecords(GameTestHelper h) {
        var player=survival(h);
        var level=h.getLevel();
        var data=SwarmSavedData.get(level);
        var origin=h.absolutePos(new BlockPos(1,2,2));
        player.teleportTo(origin.getX()+4,origin.getY()+1,origin.getZ()+3);
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        var id=BuildSwarm.id("capture_fixture");
        var glass=Blocks.GLASS.defaultBlockState();
        var stone=Blocks.STONE.defaultBlockState();
        var slab=Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.DOUBLE);
        var source=new Definition(id,"",List.of(new Cell(BlockPos.ZERO,glass,null),new Cell(BlockPos.ZERO.east(),stone,null),
            new Cell(BlockPos.ZERO.east(2),Blocks.GOLD_BLOCK.defaultBlockState(),null)),
            List.of(Material.exact(new ItemStack(Items.IRON_INGOT,3))),true,false);
        var old=StructureCatalog.ALL;
        var catalog=new HashMap<>(old);
        catalog.put(id,source);
        var previous=new StructureRecord(player.getUUID(),BlueprintService.ORDINARY,
            List.of(new Cell(origin,stone,null),new Cell(origin.east(),slab,null)));
        var whole=new StructureRecord(player.getUUID(),id,Placement.transform(source,BlockPos.ZERO,origin.east(3),0));
        var cut=new StructureRecord(player.getUUID(),id,Placement.transform(source,BlockPos.ZERO,origin.east(6),0));
        var records=List.of(previous,whole,cut);
        var loose=new Cell(origin.east(2),glass,null);
        try {
            StructureCatalog.ALL=catalog;
            for(var record:records) {
                for(var cell:record.cells) WorldSafety.place(level,cell);
                record.complete=true;
                record.placed=record.cells.size();
                data.add(record);
            }
            WorldSafety.place(level,loose);
            GunData.blueprint(player.getMainHandItem(),BlueprintService.capture(player,origin.east(7),origin.east()));
            var parts=BlueprintService.read(player);
            h.assertTrue(parts.size()==2&&parts.get(0).id().equals(id)&&parts.get(0).materials().equals(source.materials()),
                "The full structure keeps its custom price exactly once");
            var ordinary=parts.get(1);
            var expected=List.of(new Cell(BlockPos.ZERO,slab,null),new Cell(BlockPos.ZERO.east(),glass,null),
                new Cell(BlockPos.ZERO.east(5),glass,null),new Cell(BlockPos.ZERO.east(6),stone,null));
            h.assertTrue(ordinary.id().equals(BlueprintService.ORDINARY)&&ordinary.cells().equals(expected)
                &&ordinary.materials().equals(StructureMaterials.fromBlocks(expected)),
                "Clipped ordinary and catalogue records merge with loose blocks at their original offsets");
            h.assertTrue(PersonalTemplate.resolve(player,PersonalTemplate.capture(player)).equals(parts),
                "Sharing keeps the whole recipe and the clipped blocks without double charging");
            cut.complete=false;
            try {
                BlueprintService.capture(player,origin.east(6),origin.east(6));
                h.fail("Partial selection cannot copy an unfinished record");
            } catch(UserMessageException ex) {
                h.assertTrue(ex.component().equals(Component.translatable("buildswarm.error.copy_unfinished")),"Unfinished record protection");
            }
            cut.complete=true;
            WorldSafety.place(level,new Cell(origin.east(8),glass,null));
            try {
                BlueprintService.capture(player,origin.east(6),origin.east(6));
                h.fail("A changed record must not become copyable by clipping it");
            } catch(UserMessageException ex) {
                h.assertTrue(ex.component().equals(Component.translatable("buildswarm.error.copy_modified")),"Modified record protection");
            }
        } finally {
            StructureCatalog.ALL=old;
            for(var record:records) {
                data.remove(record);
                WorldSafety.erase(level,record,false);
            }
            level.setBlock(loose.pos(),Blocks.AIR.defaultBlockState(),18);
            player.discard();
        }
        h.succeed();
    }
    static net.minecraft.server.level.ServerPlayer survival(GameTestHelper h) {
        var profile=new com.mojang.authlib.GameProfile(UUID.randomUUID(),"swarm-test");
        var player=new net.minecraft.server.level.ServerPlayer(h.getLevel().getServer(),h.getLevel(),profile);
        var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND); new EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection,player); player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); return player;
    }
    @GameTest(template="empty",timeoutTicks=200)
    public static void survivalBuildAndUndoConserveMaterialsAndDrones(GameTestHelper h) {
        var p=survival(h); var level=h.getLevel(); var d=SwarmSavedData.get(level); p.getInventory().clearContent(); p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance()); com.pureneko.buildswarm.item.GunData.drones(p.getMainHandItem(),4); p.getInventory().setItem(1,new ItemStack(Items.IRON_INGOT,3));
        var origin=h.absolutePos(new BlockPos(7,2,3)); p.teleportTo(origin.getX(),origin.getY()+2,origin.getZ()+9); List<Cell> cells=new ArrayList<>(); for(int x=0;x<13;x++) for(int z=0;z<5;z++) cells.add(new Cell(new BlockPos(x,0,z),Blocks.STONE.defaultBlockState(),null));
        var def=new Definition(BuildSwarm.id("test"),"test",cells,List.of(new Material("minecraft:iron_ingot",3,new net.minecraft.nbt.CompoundTag())),true,false);
        try {
            BuildService.start(p,List.of(def),origin,0,0,0,1);
            h.assertTrue(p.getInventory().countItem(Items.IRON_INGOT)==0&&com.pureneko.buildswarm.item.GunData.drones(p.getMainHandItem())==3,"Reserve paid items and exactly one drone for 65 blocks");
            BuildService.tick(level); h.assertTrue(d.jobs.stream().filter(j->j.owner.equals(p.getUUID())).allMatch(j->j.launchTicks>0),"Drone departure precedes construction");
            var job=d.jobs.stream().filter(j->j.owner.equals(p.getUUID())).findFirst().orElseThrow();
            for(int i=0;i<80&&job.returnTicks==0;i++) BuildService.tick(level);
            h.assertTrue(job.returnTicks>0,"Construction enters the drone return phase");
            int raySlot=p.getInventory().selected;
            p.getInventory().selected=(raySlot+1)%9;
            for(int i=0;i<24;i++) BuildService.tick(level);
            h.assertTrue(d.jobs.stream().noneMatch(j->j.owner.equals(p.getUUID())),"Construction should complete");
            h.assertTrue(com.pureneko.buildswarm.item.GunData.drones(p.getInventory().getItem(raySlot))==4,"The occupied drone returns to the ray even when another slot is held");
            p.getInventory().selected=raySlot;
            h.assertTrue(d.structures.values().stream().anyMatch(r->r.owner.equals(p.getUUID())&&r.complete&&r.placed==65),"Record all completed cells");
            BuildService.undo(p); h.assertTrue(p.getInventory().countItem(Items.IRON_INGOT)==3,"Undo refunds the original payment");
            h.assertTrue(d.structures.values().stream().noneMatch(r->r.owner.equals(p.getUUID())),"Undo removes the ledger record");
            try { BuildService.undo(p); h.fail("Undo may settle a payment only once"); } catch(IllegalArgumentException expected) { }
            h.assertTrue(p.getInventory().countItem(Items.IRON_INGOT)==3,"Second undo cannot create items");
        } finally {
            for(var r:new ArrayList<>(d.structures.values())) if(r.owner.equals(p.getUUID())) { WorldSafety.erase(level,r,false); d.remove(r); }
            d.jobs.removeIf(j->j.owner.equals(p.getUUID())); p.discard();
        } h.succeed();
    }
    @GameTest(template="empty",batch="creative_flight")
    public static void creativeFlightNeverBecomesAReservation(GameTestHelper h) {
        var player=survival(h);
        var level=h.getLevel();
        var data=SwarmSavedData.get(level);
        var origin=h.absolutePos(new BlockPos(7,2,4));
        var tool=BuildSwarm.RAY.get().getDefaultInstance();
        player.getInventory().clearContent();
        player.setItemSlot(EquipmentSlot.MAINHAND,tool);
        player.teleportTo(origin.getX(),origin.getY()+2,origin.getZ()+8);
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        var cells=new ArrayList<Cell>();
        for(int x=0;x<13;x++) for(int z=0;z<5;z++) cells.add(new Cell(new BlockPos(x,0,z),Blocks.STONE.defaultBlockState(),null));
        var cost=List.of(Material.exact(new ItemStack(Items.COPPER_INGOT,25)));
        var large=new Definition(BuildSwarm.id("large_test"),"test",cells,cost,true,false);
        var small=new Definition(BuildSwarm.id("small_test"),"test",cells.subList(0,64),cost,true,false);
        try {
            BuildService.start(player,List.of(large),origin,0,0,0,1);
            var job=data.jobs.stream().filter(j->j.owner.equals(player.getUUID())).findFirst().orElseThrow();
            var structure=data.structures.get(job.parts.get(0));
            h.assertTrue(job.drones==0&&job.activeDrones()==1&&job.summary().getInt("Drones")==1&&job.launchTicks==24,
                "Creative dispatches a virtual drone for 65 blocks with an empty tool");
            h.assertTrue(structure.paid.isEmpty()&&job.materials!=null&&ItemStack.of(job.materials.sample(0,0)).is(Items.COPPER_INGOT),
                "Only the recipe supplies creative visual samples, with no payment record");
            for(int i=0;i<24;i++) BuildService.tick(level);
            h.assertTrue(structure.placed==0&&job.launchTicks==0,"The first block waits for takeoff");
            var restored=BuildJob.load(job.save());
            h.assertTrue(restored.drones==0&&restored.activeDrones()==1&&restored.materials.save().equals(job.materials.save()),
                "Restart preserves the visual sample and separates virtual from reserved drones");
            data.jobs.set(data.jobs.indexOf(job),restored);
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            var obstacle=structure.cells.get(0).pos();
            WorldSafety.place(level,new Cell(obstacle,Blocks.DIRT.defaultBlockState(),null));
            var before=restored.materials.save();
            BuildService.tick(level);
            h.assertTrue(restored.paused&&before.equals(restored.materials.save()),"A blocked task stops emitting items");
            WorldSafety.place(level,new Cell(obstacle,Blocks.AIR.defaultBlockState(),null));
            BuildService.tick(level);
            h.assertTrue(structure.placed==6&&BuildService.speed(restored)==128,"Virtual drones provide the same acceleration after a mode change");
            for(int i=0;i<10;i++) BuildService.tick(level);
            h.assertTrue(structure.complete&&!data.jobs.contains(restored)&&restored.returnTicks==0,"Virtual return does not keep the tool busy");
            BuildService.undo(player);
            h.assertTrue(GunData.drones(tool)==0&&player.getInventory().countItem(Items.COPPER_INGOT)==0&&!data.pendingDrones.containsKey(player.getUUID()),
                "Undo after a mode change cannot mint materials or drones");
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            GunData.drones(tool,3);
            player.getInventory().setItem(1,new ItemStack(Items.COPPER_INGOT,30));
            BuildService.start(player,List.of(small),origin,0,0,0,1);
            var next=data.jobs.stream().filter(j->j.owner.equals(player.getUUID())).findFirst().orElseThrow();
            h.assertTrue(next.activeDrones()==0&&next.launchTicks==0&&next.materials!=null,"64 blocks use the tool with visible material flights");
            BuildService.cancel(player,next.id);
            BuildService.start(player,List.of(large),origin,0,0,0,1);
            var retry=data.jobs.stream().filter(j->j.owner.equals(player.getUUID())).findFirst().orElseThrow();
            h.assertTrue(GunData.drones(tool)==3&&player.getInventory().countItem(Items.COPPER_INGOT)==30,"Creative leaves stocked tools and inventory alone");
            BuildService.cancel(player,retry.id);
            h.assertTrue(GunData.drones(tool)==3&&player.getInventory().countItem(Items.COPPER_INGOT)==30&&!data.pendingDrones.containsKey(player.getUUID()),
                "Cancelling a virtual flight cannot add items");
        } finally {
            for(var r:new ArrayList<>(data.structures.values())) if(r.owner.equals(player.getUUID())) { WorldSafety.erase(level,r,false); data.remove(r); }
            data.jobs.removeIf(j->j.owner.equals(player.getUUID()));
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void materialFlightsRespectEmptyRecipesAndRelativeAmounts(GameTestHelper h) {
        var lookup=h.getLevel().registryAccess();
        h.assertTrue(MaterialFlow.create(lookup,List.of(List.of()),null,500,128,24)==null,"Empty recipes never emit phantom items");
        var sample=MaterialFlow.create(lookup,List.of(List.of(Material.exact(new ItemStack(Items.IRON_INGOT,3)),
            Material.exact(new ItemStack(Items.GOLD_INGOT,1)))),null,500,128,24);
        int iron=0;
        for(int i=0;i<100;i++) if(ItemStack.of(sample.sample(0,i)).is(Items.IRON_INGOT)) iron++;
        h.assertTrue(Math.abs(75-iron)<=2,"Visual sampling follows the 3:1 material ratio");
        var copper=List.of(Material.exact(new ItemStack(Items.COPPER_INGOT,25)));
        var mixed=MaterialFlow.create(lookup,List.of(copper,List.of(),copper),null,75,128,24);
        h.assertTrue(mixed.sample(1,0)==null&&mixed.sample(0,0).equals(mixed.sample(2,0))&&mixed.save().getList("Palettes",10).size()==1,
            "Mixed blueprints skip empty parts and share duplicate samples");
        h.succeed();
    }
    @GameTest(template="empty")
    public static void bundledStructureRecipeComesFromRecipeManager(GameTestHelper h) {
        var id=BuildSwarm.id("platform");
        var holder=h.getLevel().getServer().getRecipeManager().byKey(id).orElseThrow();
        h.assertTrue(holder instanceof StructureRecipe,"The standard recipe directory supplies a registered structure recipe");
        var recipe=(StructureRecipe)holder;
        var definition=StructureCatalog.ALL.get(id);
        h.assertTrue(recipe.structure().isEmpty()&&recipe.enabled()&&!recipe.autoMaterials()&&definition.buildable()
            &&definition.materials().equals(recipe.materials().orElseThrow()),
            "A recipe without a structure field prices the NBT with the same ID");
        h.assertTrue(definition.translationKey().equals("buildswarm.structure.platform"),"Catalog definitions derive their title key from their ID");
        h.succeed();
    }

    @GameTest(template="empty")
    public static void waterBasinHasManualCostAndContainedSources(GameTestHelper h) {
        var basin=StructureCatalog.ALL.get(BuildSwarm.id("water_basin"));
        h.assertTrue(basin!=null&&basin.buildable()&&basin.cells().size()==62,"Water basin is a small buildable template");
        h.assertTrue(StructureCatalog.CATEGORIES.stream().anyMatch(group->group.id().equals(BuildSwarm.id("workstations"))
            &&group.structures().contains(basin.id())),"Water basin is in the special examples group");
        h.assertTrue(!StructureCatalog.recipesByStructure.get(basin.id()).autoMaterials()
            &&basin.materials().stream().anyMatch(m->m.id().equals("minecraft:water_bucket")&&m.count()==2),
            "The manual recipe charges two full water buckets");
        for(int turns=0;turns<4;turns++) {
            var placed=new HashSet<BlockPos>();
            var cells=Placement.transform(basin,Placement.anchor(List.of(basin)),BlockPos.ZERO,turns);
            h.assertTrue(cells.stream().filter(c->c.state().is(Blocks.WATER)).count()==9,"The pool contains nine water blocks");
            for(var cell:cells) {
                if(cell.state().is(Blocks.WATER)) {
                    var pos=cell.pos();
                    h.assertTrue(cell.state().getFluidState().isSource()&&placed.contains(pos.below()),"Each source has a solid floor");
                    for(var side:Direction.Plane.HORIZONTAL) {
                        var neighbor=pos.relative(side);
                        if(Math.abs(neighbor.getX())>1||Math.abs(neighbor.getZ())>1) {
                            h.assertTrue(placed.contains(neighbor),"Retaining walls are present before adjacent water");
                        }
                    }
                } else placed.add(cell.pos());
            }
        }
        h.succeed();
    }

    @GameTest(template="empty",batch="basin_build",timeoutTicks=180)
    public static void basinBuildCopyAndDismantle(GameTestHelper h) {
        var level=h.getLevel();
        var player=survival(h);
        var data=SwarmSavedData.get(level);
        var basin=StructureCatalog.ALL.get(BuildSwarm.id("water_basin"));
        var origin=h.absolutePos(new BlockPos(6,2,6));
        player.teleportTo(origin.getX()+6,origin.getY()+1,origin.getZ()+6);
        player.getInventory().clearContent();
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        int slot=1;
        for(var cost:basin.materials()) {
            var stack=cost.icon();
            for(int left=cost.count();left>0;left-=stack.getMaxStackSize()) {
                player.getInventory().setItem(slot++,stack.copyWithCount(Math.min(left,stack.getMaxStackSize())));
            }
        }
        BuildService.start(player,List.of(basin),origin,1,0,0,1);
        h.assertTrue(player.getInventory().countItem(Items.WATER_BUCKET)==0&&player.getInventory().countItem(Items.BUCKET)==0,
            "Building reserves both full buckets without issuing duplicate containers");
        // Wait past the vanilla water ticks so that escaping water or an unfinished basin is observable.
        h.runAtTickTime(80,()->{
            try {
                var center=origin.above();
                var record=data.at(center);
                h.assertTrue(record!=null&&record.complete&&WorldSafety.intact(level,record,true),"The completed pool is intact");
                for(var pos:BlockPos.betweenClosed(origin.offset(-4,-1,-4),origin.offset(4,1,4))) {
                    var fluid=level.getFluidState(pos);
                    if(pos.getY()==center.getY()&&Math.abs(pos.getX()-center.getX())<=1&&Math.abs(pos.getZ()-center.getZ())<=1) {
                        h.assertTrue(fluid.isSource(),"The basin retains every source");
                    } else h.assertTrue(fluid.isEmpty(),"Water stays inside the basin");
                }
                var state=level.getBlockState(center);
                var pickup=(BucketPickup)state.getBlock();
                h.assertTrue(pickup.pickupBlock(level,center,state).isEmpty(),"A dispenser cannot duplicate protected water");
                player.teleportTo(center.getX()+0.5,center.getY()+2,center.getZ()+0.5);
                player.setXRot(90);
                player.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.BUCKET,2));
                player.inventoryMenu.broadcastChanges();
                var channel=(EmbeddedChannel)player.connection.connection.channel();
                channel.flushOutbound();
                int before=channel.outboundMessages().size();
                var result=player.gameMode.useItem(player,level,player.getOffhandItem(),InteractionHand.OFF_HAND);
                channel.flushOutbound();
                h.assertTrue(result==InteractionResult.FAIL&&level.getFluidState(center).isSource()
                    &&player.getOffhandItem().getCount()==2,"A failed pickup preserves the source and empty bucket stack");
                h.assertTrue(channel.outboundMessages().stream().skip(before).anyMatch(message->
                    message instanceof ClientboundContainerSetContentPacket packet&&packet.getContainerId()==player.inventoryMenu.containerId
                    &&packet.getItems().stream().anyMatch(item->item.is(Items.BUCKET)&&item.getCount()==2)
                    &&packet.getItems().stream().noneMatch(item->item.is(Items.WATER_BUCKET))),
                    "A denied pickup corrects the predicted full bucket, including other inventory slots");
                var copy=BlueprintService.capture(player,origin.offset(-3,0,-3),origin.offset(3,1,3));
                var part=Definition.load(copy.getList("Parts",net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0),level.registryAccess());
                h.assertTrue(part.materials().equals(basin.materials())&&part.cells().stream().filter(c->c.state().is(Blocks.WATER)).count()==9,
                    "A complete managed structure retains its sources and recipe");
                ServerActions.dismantle(level,record,player);
                h.assertTrue(record.cells.stream().allMatch(c->level.getBlockState(c.pos()).isAir())
                    &&player.getInventory().countItem(Items.WATER_BUCKET)==2,"Dismantling removes all water and refunds exactly two buckets");
                h.succeed();
            } finally {
                for(var record:new ArrayList<>(data.structures.values())) if(record.owner.equals(player.getUUID())) {
                    WorldSafety.erase(level,record,false);
                    data.remove(record);
                }
                data.jobs.removeIf(j->j.owner.equals(player.getUUID()));
                data.undo.remove(player.getUUID());
                player.discard();
            }
        });
    }

    @GameTest(template="empty")
    public static void ordinaryCopyIgnoresWater(GameTestHelper h) {
        var player=survival(h);
        var level=h.getLevel();
        var pos=h.absolutePos(new BlockPos(2,2,2));
        player.teleportTo(pos.getX()+3,pos.getY()+1,pos.getZ()+3);
        WorldSafety.place(level,new Cell(pos,Blocks.STONE.defaultBlockState(),null));
        WorldSafety.place(level,new Cell(pos.above(),Blocks.WATER.defaultBlockState(),null));
        try {
            var copy=BlueprintService.capture(player,pos,pos.above());
            var part=Definition.load(copy.getList("Parts",net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0),level.registryAccess());
            h.assertTrue(part.cells().size()==1&&part.cells().get(0).state().is(Blocks.STONE),
                "Loose water sources are excluded from ordinary block copies");
        } finally {
            level.setBlock(pos.above(),Blocks.AIR.defaultBlockState(),18);
            level.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void structureRecipeFlagsControlWhenMaterialsMayBeOmitted(GameTestHelper h) {
        var recipe=h.getLevel().getRecipeManager().getAllRecipesFor(StructureRecipe.TYPE.get()).get(0);
        var serializer=StructureRecipe.CODEC;
        var ops=JsonOps.INSTANCE;
        var automatic=serializer.parse(ops,JsonParser.parseString("{\"auto_materials\":true}")).getOrThrow(false, message -> {});
        var disabled=serializer.parse(ops,JsonParser.parseString("{\"enabled\":false}")).getOrThrow(false, message -> {});
        var hidden=serializer.parse(ops,JsonParser.parseString("{\"hidden\":true,\"auto_materials\":true}")).getOrThrow(false, message -> {});
        h.assertTrue(!automatic.hidden()&&hidden.enabled()&&hidden.hidden(),"Hidden and disabled are independent flags");
        h.assertTrue(automatic.enabled()&&automatic.autoMaterials()&&automatic.materials().isEmpty(),"Automatic recipes may omit the materials field");
        h.assertTrue(!disabled.enabled()&&!disabled.autoMaterials(),"Disabled recipes may omit the materials field");
        h.assertTrue(serializer.parse(ops,JsonParser.parseString("{}")).error().isPresent(),"An enabled manual recipe still requires materials");
        h.succeed();
    }

    @GameTest(template="empty")
    public static void templateMaterialsCountPlacementItemsAndRejectPartialFixtures(GameTestHelper h) {
        var door=Blocks.OAK_DOOR.defaultBlockState();
        var bed=Blocks.RED_BED.defaultBlockState().setValue(BedBlock.PART,BedPart.FOOT).setValue(BedBlock.FACING,Direction.EAST);
        var slab=Blocks.OAK_SLAB.defaultBlockState();
        var lowerDoor=new Cell(BlockPos.ZERO,door.setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER),null);
        var upperDoor=new Cell(BlockPos.ZERO.above(),door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),null);
        var bedFoot=new Cell(new BlockPos(1,0,0),bed,null);
        var bedHead=new Cell(new BlockPos(2,0,0),bed.setValue(BedBlock.PART,BedPart.HEAD),null);
        var cells=List.of(lowerDoor,upperDoor,bedFoot,bedHead,
            new Cell(new BlockPos(3,0,0),slab.setValue(SlabBlock.TYPE,SlabType.DOUBLE),null),
            new Cell(new BlockPos(4,0,0),slab,null),
            new Cell(new BlockPos(5,0,0),Blocks.AIR.defaultBlockState(),null));
        var nbt=Voxels.write(cells);
        var automatic=StructureMaterials.fromTemplate(Voxels.read(nbt,h.getLevel().registryAccess()));
        h.assertTrue(automatic.equals(List.of(Material.exact(new ItemStack(Items.OAK_DOOR)),
            Material.exact(new ItemStack(Items.RED_BED)),Material.exact(new ItemStack(Items.OAK_SLAB,3)))),
            "A door and a bed use one item each, and single and double slabs are counted and grouped");

        var water=new Cell(new BlockPos(6,0,0),Blocks.WATER.defaultBlockState(),null);
        for(var broken:List.of(upperDoor,bedFoot,water)) {
            try {
                StructureMaterials.fromTemplate(List.of(broken));
                h.fail("Expected automatic materials to reject " + broken.state());
            } catch(IllegalArgumentException ex) {
                h.assertTrue(ex.getMessage().contains(broken.pos().toShortString()),"The error reports the block position");
            }
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void hiddenRecipeBlocksOldBlueprintButPreservesRefund(GameTestHelper h) {
        var level=h.getLevel();
        var data=SwarmSavedData.get(level);
        var player=survival(h);
        var gun=BuildSwarm.RAY.get().getDefaultInstance();
        player.setItemSlot(EquipmentSlot.MAINHAND,gun);
        var id=BuildSwarm.id("platform");
        var catalog=StructureCatalog.ALL;
        var definition=catalog.get(id);
        var blueprint=new CompoundTag();
        var entries=new ListTag();
        entries.add(definition.save(level.registryAccess()));
        blueprint.put("Parts",entries);
        GunData.blueprint(gun,blueprint);

        var cell=new Cell(h.absolutePos(new BlockPos(2,2,2)),Blocks.COBBLESTONE.defaultBlockState(),null);
        var built=new StructureRecord(player.getUUID(),id,List.of(cell));
        built.placed=1;
        built.complete=true;
        built.paid.add(new ItemStack(Items.COBBLESTONE,1));
        WorldSafety.place(level,cell);
        data.add(built);
        try {
            h.assertTrue(BlueprintService.read(player).get(0).id().equals(id),"The saved blueprint can use an enabled recipe");
            var filtered=new HashMap<>(catalog);
            filtered.remove(id);
            StructureCatalog.ALL=Map.copyOf(filtered);
            try {
                BlueprintService.read(player);
                h.fail("A saved blueprint must not bypass a removed catalog entry");
            } catch(UserMessageException ex) {
                h.assertTrue(ex.component().equals(Component.translatable("buildswarm.error.blueprint_source",id.toString())),
                    "The unavailable blueprint source is reported");
            }
            player.teleportTo(cell.pos().getX()+70,cell.pos().getY(),cell.pos().getZ());
            ServerActions.dismantle(level,built,player);
            h.assertTrue(data.at(cell.pos())==built && player.getInventory().countItem(Items.COBBLESTONE)==0,
                "Direct removal must honor the same distance check as the demolition UI");
            player.teleportTo(cell.pos().getX()+3,cell.pos().getY()+1,cell.pos().getZ());
            ServerActions.dismantle(level,built,player);
            h.assertTrue(level.getBlockState(cell.pos()).isAir()&&player.getInventory().countItem(Items.COBBLESTONE)==1,
                "Dismantling still refunds the actual payment for an already built structure");
            StructureCatalog.ALL=catalog;
            h.assertTrue(BlueprintService.read(player).get(0).id().equals(id),"Reenabling the recipe restores the saved blueprint");
        } finally {
            StructureCatalog.ALL=catalog;
            if(data.structures.containsKey(built.id)) { WorldSafety.erase(level,built,false); data.remove(built); }
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty",batch="projection_continuation")
    public static void acceptedBuildKeepsSelectionOnlyWithContinuation(GameTestHelper h) {
        var player=survival(h);
        var data=SwarmSavedData.get(h.getLevel());
        // Forge reuses the GameTest world. Clearing the template alone leaves reservations in SavedData.
        Runnable cleanup=()->{
            var owner=player.getUUID();
            for(var record:new ArrayList<>(data.structures.values())) if(record.owner.equals(owner)) {
                WorldSafety.erase(h.getLevel(),record,false);
                data.remove(record);
            }
            data.jobs.removeIf(job->job.owner.equals(owner));
            data.undo.remove(owner);
            ServerActions.SESSIONS.remove(owner);
            player.discard();
        };
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        var location=h.absolutePos(new BlockPos(9,2,10));
        player.teleportTo(location.getX()+0.5,location.getY(),location.getZ()+0.5);
        var select=Network.message("select");
        var source=BuildSwarm.id("calibration_station");
        select.putString("id",source.toString());
        var initial=Network.message("build");
        initial.putInt("count",1);
        initial.putLong("origin",h.absolutePos(new BlockPos(3,2,3)).asLong());
        ServerActions.Session session;
        try {
            ServerActions.handle(player,select);
            ServerActions.handle(player,initial);
            session=ServerActions.SESSIONS.get(player.getUUID());
            h.assertTrue(data.structures.values().stream().filter(r->r.owner.equals(player.getUUID())).count()==1,
                "The initial request must reserve exactly one structure");
            h.assertTrue(session.selected==null&&session.projectedBlueprint==null,"A regular accepted build clears the server-side projection");
        } catch(RuntimeException|Error failure) {
            cleanup.run();
            throw failure;
        }
        h.runAtTickTime(12,()->{
            try {
                var repeated=Network.message("build");
                repeated.putInt("count",1);
                repeated.putLong("origin",h.absolutePos(new BlockPos(7,2,3)).asLong());
                repeated.putBoolean("continueProjection",true);
                ServerActions.handle(player,select);
                ServerActions.handle(player,repeated);
                h.assertTrue(source.equals(session.selected)&&data.structures.values().stream().filter(r->r.owner.equals(player.getUUID())).count()==2,
                    "An accepted Alt build places the second structure and retains selection");
                h.succeed();
            } finally {
                cleanup.run();
            }
        });
    }

    @GameTest(template="empty")
    public static void ae2WirelessPaymentAndPatternTransfer(GameTestHelper h) {
        if(net.minecraftforge.fml.ModList.get().isLoaded("ae2")) {
            com.pureneko.buildswarm.compat.Ae2GameTest.test(h,survival(h));
        } else h.succeed();
    }

    @GameTest(template="empty")
    public static void calibrationStationRequiresNamedPaperAndHasCategory(GameTestHelper h) {
        var id=BuildSwarm.id("calibration_station");
        var definition=StructureCatalog.ALL.get(id);
        h.assertTrue(definition!=null&&definition.buildable()&&definition.cells().size()==5,"Calibration Station has a real template and recipe");
        h.assertTrue(StructureCatalog.CATEGORIES.stream().anyMatch(group->group.id().equals(BuildSwarm.id("workstations"))
            &&group.structures().contains(id)), "The category JSON groups the example as a workstation");
        var material=definition.materials().get(1);
        var paper=new ItemStack(Items.PAPER);
        h.assertTrue(!material.matches(paper),"Plain paper is insufficient");
        paper.setHoverName(Component.literal("Wrong name"));
        h.assertTrue(!material.matches(paper),"A different custom name is insufficient");
        paper.setHoverName(Component.literal("Calibration Card"));
        h.assertTrue(material.matches(paper),"The anvil name from the example matches exactly");
        h.succeed();
    }

    @GameTest(template="empty")
    public static void mixedInventoryPrioritizesMeAndRollsBackPartialCharge(GameTestHelper h) {
        var p=survival(h);
        try {
            p.getInventory().clearContent();
            p.getInventory().setItem(0,new ItemStack(Items.IRON_INGOT,3));
            var named=new ItemStack(Items.PAPER);
            named.setHoverName(Component.literal("Calibration Card"));
            var card=new InventoryTransaction.Stock(named,1);
            var iron=new InventoryTransaction.Stock(new ItemStack(Items.IRON_INGOT),2);
            class TestNetwork implements InventoryTransaction.ExternalMaterials {
                int storedCard=1,storedIron=2;
                boolean failCharge;
                public List<InventoryTransaction.Stock> find(List<Material> requests) { return List.of(iron,card); }
                public int limit() { return 3; }
                public int extract(InventoryTransaction.Stock stock,int amount) {
                    if(stock==card) {
                        if(failCharge) return 0;
                        storedCard-=amount;
                    } else storedIron-=amount;
                    return amount;
                }
                public int putBack(InventoryTransaction.Stock stock,int amount) {
                    if(stock==card) storedCard+=amount;
                    else storedIron+=amount;
                    return amount;
                }
            }
            var network=new TestNetwork();
            var parts=List.of(StructureCatalog.ALL.get(BuildSwarm.id("calibration_station")).materials());
            var payment=InventoryTransaction.plan(p,parts,network);
            network.failCharge=true;
            try {
                InventoryTransaction.commit(p,payment);
                h.fail("A late ME shortage should reject the whole charge");
            } catch(com.pureneko.buildswarm.util.UserMessageException expected) {
                h.assertTrue(network.storedCard==1&&network.storedIron==2&&p.getInventory().countItem(Items.IRON_INGOT)==3,
                    "The previous ME extraction is returned and the backpack is untouched");
            }
            network.failCharge=false;
            InventoryTransaction.commit(p,InventoryTransaction.plan(p,parts,network));
            h.assertTrue(network.storedCard==0&&network.storedIron==0&&p.getInventory().countItem(Items.IRON_INGOT)==1,
                "ME material is used before the backpack, with the backpack supplying the shortfall");
        } finally {
            p.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void missingMaterialsAggregateAndKeepTranslationKeys(GameTestHelper h) {
        var player=survival(h);
        player.getInventory().clearContent();
        var named=new ItemStack(Items.IRON_INGOT,2);
        named.setHoverName(Component.literal("precision alloy"));
        try {
            var patch=new net.minecraft.nbt.CompoundTag();
            var diamond=new Material("minecraft:diamond",1,patch);
            InventoryTransaction.plan(player,List.of(
                List.of(Material.exact(named),diamond,new Material("#minecraft:planks",3,patch),new Material("minecraft:gold_ingot",4,patch)),
                List.of(diamond)));
            h.fail("The build must reject the incomplete payment");
        } catch(InventoryTransaction.MissingMaterials missing) {
            var component=missing.component();
            h.assertTrue(component.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                &&translated.getKey().equals("buildswarm.missing_material"),"The client receives a translated component");
            String message=component.getString();
            h.assertTrue(message.contains("precision alloy")&&message.contains("Diamond ×2")&&message.contains("Planks")&&message.contains("1 more"),
                "Missing amounts are merged, names are shown, and the message is capped at three entries");
        } finally { player.discard(); }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void materialReservationIsAtomic(GameTestHelper h) {
        var p=survival(h); p.getInventory().clearContent(); p.getInventory().setItem(0,new ItemStack(Items.IRON_INGOT,5));
        try { InventoryTransaction.plan(p,List.of(List.of(new Material("minecraft:iron_ingot",3,new net.minecraft.nbt.CompoundTag())),List.of(new Material("minecraft:diamond",1,new net.minecraft.nbt.CompoundTag())))); h.fail("Missing second material should reject the entire reservation"); } catch(IllegalArgumentException expected) { }
        h.assertTrue(p.getInventory().getItem(0).getCount()==5,"Planning a failed batch must not consume the first ingredient");
        p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        try { InventoryTransaction.plan(p,List.of(List.of(new Material("buildswarm:constructor_ray",1,new net.minecraft.nbt.CompoundTag())))); h.fail("The active ray must never consume itself as a recipe ingredient"); } catch(IllegalArgumentException expected) { }
        p.discard(); h.succeed();
    }
    @GameTest(template="empty")
    public static void broadMaterialsDoNotStealSpecificComponents(GameTestHelper h) {
        var p=survival(h); p.getInventory().clearContent(); var named=new ItemStack(Items.IRON_INGOT,3); named.setHoverName(Component.literal("specific")); p.getInventory().setItem(0,named); p.getInventory().setItem(1,new ItemStack(Items.IRON_INGOT,3));
        var payment=InventoryTransaction.plan(p,List.of(List.of(new Material("minecraft:iron_ingot",3,new net.minecraft.nbt.CompoundTag())),List.of(Material.exact(named)))); InventoryTransaction.commit(p,payment);
        h.assertTrue(payment.parts().get(1).stream().allMatch(s->Component.literal("specific").equals(s.getHoverName())),"Narrow component requirement must receive the named items");
        h.assertTrue(p.getInventory().countItem(Items.IRON_INGOT)==0,"Both demands can be satisfied without false missing-material errors"); p.discard(); h.succeed();
    }
    @GameTest(template="empty")
    public static void exactComponentsSurvivePaymentAndRefund(GameTestHelper h) {
        var p=survival(h); p.getInventory().clearContent(); var named=new ItemStack(Items.IRON_INGOT,5); named.setHoverName(Component.literal("precision alloy")); p.getInventory().setItem(0,named);
        var plain=new Material("minecraft:iron_ingot",3,new net.minecraft.nbt.CompoundTag());
        var payment=InventoryTransaction.plan(p,List.of(List.of(plain))); InventoryTransaction.commit(p,payment);
        h.assertTrue(p.getInventory().getItem(0).getCount()==2,"Payment count"); InventoryTransaction.refund(p,payment.parts().get(0));
        h.assertTrue(p.getInventory().getItem(0).getCount()==5&&Component.literal("precision alloy").equals(p.getInventory().getItem(0).getHoverName()),"Refund must preserve the actual named stack");
        var other=new ItemStack(Items.IRON_INGOT); other.setHoverName(Component.literal("other")); h.assertTrue(!Material.exact(named).matches(other),"Specified components must match");
        p.discard(); h.succeed();
    }
    @GameTest(template="empty")
    public static void saveRestoresReservationsAndJobs(GameTestHelper h) {
        var d=new SwarmSavedData(); var r=new StructureRecord(UUID.randomUUID(),BuildSwarm.id("platform"),List.of(new Cell(h.absolutePos(new BlockPos(1,2,1)),Blocks.STONE.defaultBlockState(),null)));
        var paid=new ItemStack(Items.DIAMOND,2); paid.setHoverName(Component.literal("original")); r.paid.add(paid); r.placed=1; d.add(r);
        var j=new BuildJob(); j.owner=r.owner; j.gun=UUID.randomUUID(); j.parts.add(r.id); j.drones=3; j.budget=7; d.jobs.add(j); d.pendingDrones.put(r.owner,4); d.undo.put(r.owner,List.of(r.id));
        var restored=SwarmSavedData.load(d.save(new CompoundTag()),h.getLevel().registryAccess());
        h.assertTrue(restored.at(r.cells.get(0).pos()).id.equals(r.id),"Restore the block reservation index");
        h.assertTrue(restored.jobs.get(0).drones==3&&restored.jobs.get(0).gun.equals(j.gun)&&restored.jobs.get(0).budget==7,"Restore occupied drones, original gun and fractional speed budget");
        h.assertTrue(ItemStack.isSameItemSameTags(restored.structures.get(r.id).paid.get(0),paid)&&restored.pendingDrones.get(r.owner)==4,"Restore actual payment and pending returns"); h.succeed();
    }
    @GameTest(template="empty")
    public static void protectionBlocksDirectWritesBeforeDrops(GameTestHelper h) {
        var level=h.getLevel(); var pos=h.absolutePos(new BlockPos(2,2,2)); var cell=new Cell(pos,Blocks.STONE.defaultBlockState(),null); WorldSafety.place(level,cell);
        var r=new StructureRecord(UUID.randomUUID(),BuildSwarm.id("platform"),List.of(cell)); r.complete=true; r.placed=1; var d=SwarmSavedData.get(level); d.add(r);
        try {
            h.assertTrue(!level.setBlock(pos,Blocks.AIR.defaultBlockState(),3),"Protected direct setBlock must fail");
            h.assertTrue(!level.destroyBlock(pos,true),"Protected destroyBlock must fail before dropping resources");
            h.assertTrue(level.getBlockState(pos).is(Blocks.STONE),"Protected structure remains");
        } finally { d.remove(r); level.setBlock(pos,Blocks.AIR.defaultBlockState(),3); } h.succeed();
    }
    @GameTest(template="empty")
    public static void containerRequiresReleaseAndSecondHold(GameTestHelper h) {
        var p=survival(h); p.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance()); var pos=h.absolutePos(new BlockPos(3,2,3)); p.teleportTo(pos.getX()+3,pos.getY()+1,pos.getZ()+3);
        var cell=new Cell(pos,Blocks.CHEST.defaultBlockState(),null); WorldSafety.place(h.getLevel(),cell); ((ChestBlockEntity)h.getLevel().getBlockEntity(pos)).setItem(0,new ItemStack(Items.DIAMOND,3));
        var r=new StructureRecord(p.getUUID(),BuildSwarm.id("platform"),List.of(cell)); r.complete=true; r.placed=1; r.paid.add(new ItemStack(Items.COBBLESTONE,5)); var d=SwarmSavedData.get(h.getLevel()); d.add(r);
        var s=new ServerActions.Session(); ServerActions.SESSIONS.put(p.getUUID(),s); s.selection.add(r.id);
        try {
            ServerActions.handle(p,Network.message("demo_start")); h.assertTrue(s.requireRelease&&s.demolishing.isEmpty(),"First hold must refuse and warn");
            ServerActions.handle(p,Network.message("demo_start")); h.assertTrue(s.demolishing.isEmpty(),"Heartbeat must not bypass the release requirement");
            ServerActions.handle(p,Network.message("demo_stop")); ServerActions.handle(p,Network.message("demo_start")); h.assertTrue(s.demolishing.size()==1&&s.confirmedContents,"Second distinct hold confirms");
            int ticks=s.total; for(int i=0;i<ticks;i++) ServerActions.tick(h.getLevel());
            h.assertTrue(!d.structures.containsKey(r.id)&&h.getLevel().getBlockState(pos).isAir(),"Confirmed dismantle removes record and world block");
            int refunded=p.getInventory().countItem(Items.COBBLESTONE); ServerActions.dismantle(h.getLevel(),r,p); h.assertTrue(refunded==5&&p.getInventory().countItem(Items.COBBLESTONE)==5,"Repeated dismantle must never refund twice");
            var drops=h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new net.minecraft.world.phys.AABB(pos).inflate(1)); h.assertTrue(drops.stream().mapToInt(e->e.getItem().is(Items.DIAMOND)?e.getItem().getCount():0).sum()==3,"Contents drop at the original block");
        } finally { if(d.structures.containsKey(r.id)) { WorldSafety.erase(h.getLevel(),r,false); d.remove(r); } ServerActions.SESSIONS.remove(p.getUUID()); p.discard(); } h.succeed();
    }
    @GameTest(template="empty")
    public static void batchUsesMeanLogarithmicDuration(GameTestHelper h) {
        double one=Rules.demolitionSeconds(64,2),large=Rules.demolitionSeconds(4096,2); h.assertTrue(Math.abs(one-3)<1e-9,"64 blocks should take 3s");
        h.assertTrue(Rules.secondsToTicks((one+large)/2)==111,"Batch timer rounds the mean duration to ticks");
        h.assertTrue(Rules.drones(64,64,256)==0&&Rules.drones(65,64,256)==1&&Rules.drones(320,64,256)==1&&Rules.drones(321,64,256)==2,"Drone threshold boundaries"); h.succeed();
    }
}
