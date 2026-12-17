package com.pureneko.buildswarm.client;

import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.MultiblockOrientation;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.*;
import com.pureneko.buildswarm.server.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent.*;

/** Opt-in only. Uses the same new flat world as ClientBenchmark. Validate native client
 * block entities and renderer synchronization after a real paste, then undo over the network. */
@EventBusSubscriber(modid=BuildSwarm.ID,value=Dist.CLIENT)
public final class AssemblyClientCheck {
    private enum Phase { WAIT, SEED, SOURCE, READY, MENU, PROJECT, REQUEST, COMPLETE, UNDO, REMOVED, FAILED, DONE }
    private static volatile Phase phase=Phase.WAIT;
    private static final BlockPos TARGET=new BlockPos(1,-60,-73);
    private static final ResourceLocation CRUSHER=new ResourceLocation("immersiveengineering:multiblocks/crusher");
    private static final ResourceLocation BIRCH=new ResourceLocation("minecraft:birch_planks");
    private static Throwable failure;
    private static UUID owner;
    private static List<StructureRecord> result;
    private static List<Definition> design;
    private static long deadline;
    private static int age;
    private static String shot;

    private static void check(boolean ok,String message) {
        if(!ok) throw new AssertionError(message);
    }

    private static Definition part(ServerLevel level,Assembly ref) {
        var cells=Assemblies.resolve(level,ref).cells();
        return new Definition(BlueprintService.ORDINARY,"blueprint",cells,StructureMaterials.fromBlocks(cells),
            true,false,List.of(ref));
    }

    @SubscribeEvent public static void server(ServerTickEvent event) { if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END) return;
        var state=phase;
        if(state!=Phase.SEED&&state!=Phase.SOURCE&&state!=Phase.REQUEST&&state!=Phase.UNDO) return;
        try {
            var player=Objects.requireNonNull(event.getServer().getPlayerList().getPlayer(owner));
            var level=player.serverLevel();
            var ledger=SwarmSavedData.get(level);
            if(state==Phase.SEED) {
                var refs=List.of(
                    part(level,new Assembly(Assembly.WHEEL,new BlockPos(5,1,1),Direction.SOUTH,false,Optional.of(BIRCH))),
                    part(level,new Assembly(CRUSHER,new BlockPos(3,0,0),Direction.NORTH,true,Optional.empty())));
                BuildService.start(player,refs,TARGET.east(18),3,0,0,1);
                phase=Phase.SOURCE;
            } else if(state==Phase.UNDO) {
                if(!ledger.structures.isEmpty()) return;
                for(var ref:result) for(var cell:ref.cells)
                    check(ledger.at(cell.pos())==null&&level.getBlockState(cell.pos()).isAir(),"Server residue");
                check(GunData.drones(player.getMainHandItem())==4,"Drone balance");
                for(var d:design) for(var cost:d.materials())
                    check(player.getInventory().countItem(cost.icon().getItem())==cost.count(),"Refund "+cost.id());
                phase=Phase.REMOVED;
            } else {
                check(ledger.jobs.stream().noneMatch(j->j.paused),"Paused machine");
                if(!ledger.jobs.isEmpty()||!ledger.undo.containsKey(owner)) return;
                var records=ledger.undo.get(owner).stream().map(ledger.structures::get).toList();
                check(records.size()==2&&records.stream().allMatch(r->r.complete&&WorldSafety.intact(level,r,true)),
                    "Invalid server assembly");
                if(state==Phase.REQUEST) {
                    result=records;
                    for(var d:design) for(var cost:d.materials())
                        check(player.getInventory().countItem(cost.icon().getItem())==0,"Bill "+cost.id());
                    phase=Phase.COMPLETE;
                    return;
                }
                var a=records.get(0).bounds;
                var b=records.get(1).bounds;
                var box=a.minmax(b);
                var captured=BlueprintService.capture(player,BlockPos.containing(box.minX,box.minY,box.minZ),
                    BlockPos.containing(box.maxX-1,box.maxY-1,box.maxZ-1));
                GunData.blueprint(player.getMainHandItem(),captured);
                var shared=BlueprintShare.decode(new BlueprintShare("Wheel and crusher",PersonalTemplate.capture(player)).encode());
                design=PersonalTemplate.resolve(player,shared.template());
                BuildService.undo(player);
                check(ledger.structures.isEmpty()&&design.size()==2,"Shared copy");
                player.setGameMode(GameType.SURVIVAL);
                player.getAbilities().mayfly=player.getAbilities().flying=true;
                player.onUpdateAbilities();
                player.getInventory().clearContent();
                player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
                GunData.drones(player.getMainHandItem(),4);
                var list=new ListTag();
                var data=new CompoundTag();
                int count=0;
                for(var d:design) {
                    list.add(d.save(player.level().registryAccess()));
                    count+=d.cells().size();
                    for(var cost:d.materials()) {
                        ItemStack stack=cost.icon();
                        stack.setCount(cost.count());
                        check(player.getInventory().add(stack),"Cannot fund "+cost.id());
                    }
                }
                data.put("Parts",list);
                data.putInt("Blocks",count);
                GunData.blueprint(player.getMainHandItem(),data);
                player.containerMenu.broadcastChanges();
                phase=Phase.READY;
            }
        } catch(Throwable t) { failure=t; phase=Phase.FAILED; }
    }

    private static void verifyClient(Minecraft mc) {
        boolean wheel=false,crusher=false;
        int count=0;
        for(var record:result) {
            var ref=record.assemblies.get(0);
            if(ref.type().equals(Assembly.WHEEL)) {
                var axle=mc.level.getBlockEntity(ref.origin());
                check(axle!=null&&mc.level.getBlockState(ref.origin()).getValue(BlockStateProperties.AXIS)==Direction.Axis.Z,
                    "Missing axle or incorrect axis");
                var material=axle.saveWithFullMetadata().getCompound("Material");
                check(material.getString("Name").equals(BIRCH.toString()),"Wrong client timber "+material);
                for(var c:record.cells) if(!c.pos().equals(ref.origin()))
                    check(mc.level.getBlockState(c.pos()).is(c.state().getBlock()),"Missing wheel support");
                wheel=true;
            } else {
                check(ref.type().equals(CRUSHER),"Wrong machine");
                for(var c:record.cells) {
                    var be=(IMultiblockBE<?>)Objects.requireNonNull(mc.level.getBlockEntity(c.pos()));
                    var helper=be.getHelper();
                    var orientation=new MultiblockOrientation(mc.level.getBlockState(c.pos()),helper.getMultiblock().mirrorable());
                    check(orientation.front()==Direction.NORTH&&orientation.mirrored(),"Wrong client crusher orientation");
                    check(ref.origin().offset(orientation.getAbsoluteOffset(helper.getPositionInMB())).equals(c.pos()),
                        "Client dummy not linked");
                    count++;
                }
                crusher=true;
            }
        }
        check(wheel&&crusher,"Missing machine");
        System.out.println("[MACHINES] client birch wheel Z 9 cells, mirrored north crusher "+count+" cells synchronized");
    }

    private static void change(Phase next) { age=0; phase=next; }

    @SubscribeEvent public static void tick(ClientTickEvent event) { if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END) return;
        if(phase==Phase.DONE) return;
        var mc=Minecraft.getInstance();
        try {
            if(phase==Phase.FAILED) throw new IllegalStateException("Server check",failure);
            if(phase==Phase.WAIT) {
                if(mc.player==null||mc.level==null||mc.screen!=null||mc.getSingleplayerServer()==null||
                    mc.player.getZ()>-70||!ClientInput.holding()||++age<100) return;
                owner=mc.player.getUUID();
                deadline=System.nanoTime()+60_000_000_000L;
                change(Phase.SEED);
                return;
            }
            if(System.nanoTime()>deadline) throw new AssertionError("Client timeout "+phase);
            if(shot!=null) return;
            if(phase==Phase.READY) {
                // Let the source machine's recipe and advancement notifications fade.
                if(++age<220) return;
                Network.request(Network.message("paste"));
                change(Phase.MENU);
            } else if(phase==Phase.MENU&&mc.screen instanceof BlueprintScreen) {
                if(++age==25) shot="menu";
                if(age<30) return;
                mc.setScreen(null);
                var request=Network.message("paste");
                request.putBoolean("confirm",true);
                Network.request(request);
                change(Phase.PROJECT);
            } else if(phase==Phase.PROJECT&&ClientState.paste&&!ClientState.parts().isEmpty()) {
                check(ClientState.parts().size()==2,"Projection component count");
                ClientState.rotation=1;
                ClientState.batch=false;
                ClientState.origin=ClientState.locked=TARGET;
                if(++age==35) shot="world";
                if(age<40) return;
                var request=Network.message("build");
                request.putLong("origin",TARGET.asLong());
                request.putInt("rotation",1);
                request.putInt("count",1);
                ClientState.continueProjection=false;
                ClientState.pendingBuild=++ClientState.buildRequest;
                request.putInt("request",ClientState.pendingBuild);
                change(Phase.REQUEST);
                Network.request(request);
            } else if(phase==Phase.COMPLETE) {
                if(++age==30) {
                    verifyClient(mc);
                    mc.options.hideGui=true;
                }
                if(age==45) shot="formed";
                if(age<50) return;
                mc.options.hideGui=false;
                change(Phase.UNDO);
                Network.request(Network.message("undo"));
            } else if(phase==Phase.REMOVED&&++age>=25) {
                for(var record:result) for(var c:record.cells)
                    check(mc.level.getBlockState(c.pos()).isAir()&&mc.level.getBlockEntity(c.pos())==null,
                        "Client residue at "+c.pos());
                System.out.println("[MACHINES] CLIENT PASS survival share paste build undo");
                change(Phase.DONE);
                mc.stop();
            }
        } catch(Throwable t) {
            t.printStackTrace();
            System.out.println("[MACHINES] CLIENT FAILED "+t);
            change(Phase.DONE);
            mc.stop();
        }
    }

    @SubscribeEvent public static void post(RenderTickEvent event) { if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END) return;
        if(shot==null) return;
        try(var image=net.minecraft.client.Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            var folder=java.nio.file.Files.createDirectories(java.nio.file.Path.of("screenshots"));
            image.writeToFile(folder.resolve(shot+".png"));
            shot=null;
        } catch(Throwable t) {
            failure=t;
            phase=Phase.FAILED;
        }
    }
}
