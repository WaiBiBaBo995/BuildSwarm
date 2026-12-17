package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.benchmark.Scenario;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.server.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent.*;
import static com.pureneko.buildswarm.benchmark.Scenario.*;

/** A paced singleplayer trial. Each volatile state transfers ownership to the indicated thread.
 * Only the isolated run with -PbenchLive loads this source directory. */
@EventBusSubscriber(modid=BuildSwarm.ID,value=Dist.CLIENT)
public final class LiveBenchmark {
    private enum Phase { WAIT, SETUP, READY, MENU, CONFIRM, AIM, REQUEST, BUILDING, SETTLE, UNDO, REST, DONE, FAILED }
    private static volatile Phase phase=Phase.WAIT;
    private static volatile Throwable failure;
    private static final List<Scenario> trials=Scenario.runs();
    private static int index=-1;
    private static Scenario scenario;
    private static UUID playerId;
    private static long deadline,waitUntil;
    private static int blocks;
    private static BlockPos origin;
    private static Definition definition;
    private static boolean synthetic;

    // Client samples. The request and undo intervals include both logical sides of the local connection.
    private static long previous,setupStart,menuRequested,readyAt,menuAt,confirmAt,projectAt,requestAt,undoAt;
    private static boolean measuring,undoing;
    private static int withJobs;
    private static final ArrayList<Long> frames=new ArrayList<>(),removal=new ArrayList<>();

    // Server samples. Durations within tick events exclude inter-tick waits and packet queue time.
    private static long tickStart,acceptedAt,completeAt,emptyAt;
    private static int age;
    private static final ArrayList<Long> ticks=new ArrayList<>();
    private static BuildJob job;
    private static List<StructureRecord> completed;

    @SubscribeEvent public static void before(ServerTickEvent event) { if(event.phase!=net.minecraftforge.event.TickEvent.Phase.START) return;
        tickStart=System.nanoTime();
    }

    @SubscribeEvent public static void server(ServerTickEvent event) { if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END) return;
        var state=phase;
        if(state!=Phase.SETUP&&state!=Phase.REQUEST&&state!=Phase.BUILDING&&state!=Phase.UNDO) return;
        try {
            var player=Objects.requireNonNull(event.getServer().getPlayerList().getPlayer(playerId));
            var level=player.serverLevel();
            var ledger=SwarmSavedData.get(level);
            if(state==Phase.SETUP) {
                configure(player);
                readyAt=System.nanoTime();
                phase=Phase.READY;
            } else if(state==Phase.REQUEST) {
                if(synthetic) BuildService.start(player,List.of(definition),origin,0,0,0,1);
                if(ledger.jobs.isEmpty()) return;
                job=ledger.jobs.get(0);
                if(!job.owner.equals(playerId)) throw new AssertionError("unexpected owner");
                age=0;
                ticks.clear();
                acceptedAt=System.nanoTime();
                phase=Phase.BUILDING;
            } else if(state==Phase.BUILDING) {
                long end=System.nanoTime();
                ticks.add(end-tickStart);
                if(++age>2000||job.paused) throw new AssertionError("stalled job at "+age);
                if(ledger.jobs.contains(job)) return;
                completed=job.parts.stream().map(ledger.structures::get).toList();
                if(!ledger.undo.containsKey(playerId)||completed.stream().anyMatch(r->!r.complete||r.placed!=r.cells.size())||
                    completed.stream().mapToInt(r->r.placed).sum()!=blocks) throw new AssertionError("invalid ledger");
                // The uncapped server suite also checks every cell. Keep the paced trial's
                // workload representative by sampling the start, middle and end of each record.
                for(var r:completed) for(int i:new int[]{0,r.cells.size()/2,r.cells.size()-1}) {
                    var c=r.cells.get(i);
                    if(ledger.at(c.pos())!=r||!level.getBlockState(c.pos()).equals(c.state()))
                        throw new AssertionError("lost block "+c.pos());
                }
                completeAt=end;
                phase=Phase.SETTLE;
            } else if(ledger.structures.isEmpty() && !ledger.undo.containsKey(playerId)) {
                for(var r:completed) for(int i:new int[]{0,r.cells.size()/2,r.cells.size()-1}) {
                    var pos=r.cells.get(i).pos();
                    if(ledger.at(pos)!=null||!level.getBlockState(pos).isAir())
                        throw new AssertionError("undo residue "+pos);
                }
                if(scenario.name().equals("survival") && (GunData.drones(player.getMainHandItem())!=64||
                    player.getInventory().countItem(Items.IRON_INGOT)!=1)) throw new AssertionError("survival payment");
                job=null; completed=null; definition=null;
                emptyAt=System.nanoTime();
                phase=Phase.REST;
            }
        } catch(Throwable t) { failure=t; phase=Phase.FAILED; }
    }

    private static void configure(ServerPlayer player) {
        var cells=scenario.generate();
        blocks=cells.size()*scenario.count();
        boolean survival=scenario.name().equals("survival");
        synthetic=blocks==1_000_000;
        boolean large=blocks>32768;
        Config.MAX_AXIS.set(large?100:64);
        Config.MAX_BLOCKS.set(large?1_000_000:32768);
        Config.MAX_SPEED.set(large?32768:1024);
        Config.BASE_SPEED.set(large?32768:64);
        origin=scenario.count()==1?new BlockPos(0,0,-22):new BlockPos(-31,0,-35);
        player.setGameMode(survival?GameType.SURVIVAL:GameType.CREATIVE);
        player.getAbilities().mayfly=true;
        player.getAbilities().flying=true;
        player.setNoGravity(true);
        player.onUpdateAbilities();
        player.getInventory().clearContent();
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        var price=StructureMaterials.fromBlocks(cells);
        if(survival) {
            GunData.drones(player.getMainHandItem(),64);
            player.getInventory().setItem(1,new ItemStack(Items.IRON_INGOT));
            price=List.of(Material.exact(new ItemStack(Items.IRON_INGOT)));
        }
        definition=new Definition(BlueprintService.ORDINARY,"blueprint",cells,price,true,false);
        // Both versions use the same generated million-cell definition. The normal range,
        // compression and clipboard boundaries are tested separately on the server.
        if(!synthetic) {
            var list=new ListTag();
            list.add(definition.save(player.level().registryAccess()));
            var tag=new CompoundTag();
            tag.put("Parts",list);
            tag.putInt("Blocks",cells.size());
            GunData.blueprint(player.getMainHandItem(),tag);
        }
        player.containerMenu.broadcastChanges();
    }

    @SubscribeEvent public static void tick(ClientTickEvent event) { if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        long now=System.nanoTime();
        try {
            if(phase==Phase.DONE) return;
            if(phase==Phase.FAILED) throw new IllegalStateException("server check",failure);
            if(phase==Phase.WAIT) {
                if(mc.player==null||mc.level==null||mc.screen!=null||mc.getSingleplayerServer()==null
                    ||mc.player.getZ()>-70||!ClientInput.holding()) return;
                if(waitUntil==0) waitUntil=now+6_000_000_000L;
                if(now>=waitUntil) {
                    playerId=mc.player.getUUID();
                    next(mc,now);
                }
                return;
            }
            if(phase==Phase.REQUEST && !synthetic && now-requestAt>1_500_000_000L
                && ClientState.pendingBuild==0 && ClientState.paste) {
                // The server already replied without accepting. Preserve its action-bar
                // diagnostic in the isolated test log instead of waiting for a generic timeout.
                String description="";
                for(Class<?> type=mc.gui.getClass();type!=null;type=type.getSuperclass()) {
                    for(var field:type.getDeclaredFields()) {
                        if(!net.minecraft.network.chat.Component.class.isAssignableFrom(field.getType())||
                            java.lang.reflect.Modifier.isStatic(field.getModifiers())||!field.trySetAccessible()) continue;
                        var value=(net.minecraft.network.chat.Component)field.get(mc.gui);
                        if(value!=null) description+=" "+field.getName()+"="+value.getString();
                    }
                }
                throw new AssertionError("Build rejected "+scenario.name()+description+
                    " drones="+GunData.drones(mc.player.getMainHandItem())+
                    " iron="+mc.player.getInventory().countItem(Items.IRON_INGOT)+" at "+mc.player.position());
            }
            if(now>deadline || phase==Phase.REQUEST&&now-requestAt>25_000_000_000L
                || phase==Phase.UNDO&&now-undoAt>60_000_000_000L
                || (phase==Phase.MENU||phase==Phase.CONFIRM)&&now-readyAt>25_000_000_000L)
                throw new AssertionError("timeout "+scenario.name()+" at "+phase);
            if(mc.player==null||mc.player.distanceToSqr(0.5,26,-79.5)>.25) throw new AssertionError("lost camera");
            if(phase==Phase.READY && now-readyAt>=500_000_000L) {
                menuAt=confirmAt=projectAt=0;
                if(synthetic) {
                    request(now);
                } else {
                    menuRequested=now;
                    Network.request(Network.message("paste"));
                    phase=Phase.MENU;
                }
            } else if(phase==Phase.MENU && mc.screen instanceof BlueprintScreen) {
                if(menuAt==0) menuAt=now;
                if(now-menuAt>700_000_000L) {
                    mc.setScreen(null);
                    var t=Network.message("paste");
                    t.putBoolean("confirm",true);
                    confirmAt=now;
                    Network.request(t);
                    phase=Phase.CONFIRM;
                }
            } else if(phase==Phase.CONFIRM && ClientState.paste && !ClientState.parts().isEmpty()) {
                if(ClientState.parts().get(0).cells().size()*scenario.count()!=blocks)
                    throw new AssertionError("different projection");
                ClientState.rotation=0;
                ClientState.batch=scenario.count()>1;
                ClientState.batchStart=ClientState.batch ? origin : null;
                ClientState.origin=ClientState.locked=ClientState.batch?origin.east(scenario.count()-1):origin;
                if(ClientInput.batchLayout()[2]!=scenario.count()) throw new AssertionError("wrong count");
                projectAt=now;
                phase=Phase.AIM;
            } else if(phase==Phase.AIM && now-projectAt>700_000_000L) {
                request(now);
            } else if(phase==Phase.SETTLE && now-completeAt>1_000_000_000L) {
                if(frames.isEmpty()||withJobs==0||ticks.isEmpty()) throw new AssertionError("missing client construction samples");
                undoAt=now; previous=now; undoing=true;
                phase=Phase.UNDO;
                Network.request(Network.message("undo"));
            } else if(phase==Phase.REST && now-emptyAt>1_200_000_000L) {
                measuring=false; undoing=false;
                if(removal.isEmpty()) throw new AssertionError("missing undo frames");
                double seconds=(completeAt-requestAt)/1e9;
                scenario.log("live=true path=%s blocks=%d setupMs=%.3f menuMs=%.3f confirmMs=%.3f acceptMs=%.3f seconds=%.3f realBlocksPerSec=%.2f ticks=%d tick50=%.3f tick95=%.3f tickMax=%.3f ticksOver50=%d frames=%d jobFrames=%d fps=%.2f frame50=%.3f frame95=%.3f frameMax=%.3f framesOver50=%d undoMs=%.3f undoFrameMax=%.3f undoFrame95=%.3f undoFrames=%d undoOver50=%d%s",
                    synthetic?"generated":"gun",blocks,ms(readyAt-setupStart),synthetic?0:ms(menuAt-menuRequested),ms(projectAt-confirmAt),
                    ms(acceptedAt-requestAt),seconds,blocks/seconds,ticks.size(),percentile(ticks,.50),percentile(ticks,.95),percentile(ticks,1),
                    ticks.stream().filter(n->n>50_000_000L).count(),frames.size(),withJobs,frames.size()*1e9/frames.stream().mapToLong(Long::longValue).sum(),
                    percentile(frames,.50),percentile(frames,.95),percentile(frames,1),frames.stream().filter(n->n>50_000_000L).count(),
                    ms(emptyAt-undoAt),percentile(removal,1),percentile(removal,.95),removal.size(),
                    removal.stream().filter(n->n>50_000_000L).count(),Scenario.sample());
                next(mc,now);
            }
        } catch(Throwable t) {
            t.printStackTrace();
            phase=Phase.DONE;
            System.out.println("[SWARM_BENCH] FAILED "+t);
            mc.stop();
        }
    }

    private static void next(Minecraft mc,long now) {
        if(++index>=trials.size()) {
            phase=Phase.DONE;
            System.out.println("[SWARM_BENCH] LIVE PASS");
            mc.stop();
            return;
        }
        ClientState.clearProjection();
        scenario=trials.get(index);
        scenario.log("liveStart=true");
        Scenario.startSample();
        setupStart=now;
        deadline=now+120_000_000_000L;
        phase=Phase.SETUP;
    }

    private static void request(long now) {
        requestAt=previous=now;
        frames.clear(); removal.clear(); withJobs=0;
        measuring=true;
        phase=Phase.REQUEST;
        if(!synthetic) {
            var t=Network.message("build");
            t.putLong("origin",origin.asLong());
            t.putInt("rotation",0);
            int[] layout=ClientInput.batchLayout();
            t.putInt("dx",layout[0]);
            t.putInt("dz",layout[1]);
            t.putInt("count",layout[2]);
            ClientState.continueProjection=false;
            ClientState.pendingBuild=++ClientState.buildRequest;
            t.putInt("request",ClientState.pendingBuild);
            Network.request(t);
        }
    }

    @SubscribeEvent public static void frame(RenderTickEvent event) { if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END) return;
        if(!measuring) return;
        long now=System.nanoTime();
        if(undoing) removal.add(now-previous);
        else {
            frames.add(now-previous);
            if(!ClientState.jobs.isEmpty()) withJobs++;
        }
        previous=now;
    }
}
