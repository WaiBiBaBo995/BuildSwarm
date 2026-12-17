package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.benchmark.Scenario;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.*;
import com.pureneko.buildswarm.util.UserMessageException;
import static com.pureneko.buildswarm.benchmark.Scenario.*;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=BuildSwarm.ID)
public final class BuildBenchmark {
    private static final List<Scenario> RUNS=Scenario.runs();
    private static final BlockPos BASE=new BlockPos(256,112,0);
    private static final List<Long> server=new ArrayList<>(), service=new ArrayList<>();
    private static GameTestHelper helper;
    private static ServerLevel level;
    private static ServerPlayer player;
    private static Scenario scenario;
    private static SwarmSavedData data;
    private static List<Definition> parts;
    private static BlockPos origin;
    private static BuildJob job;
    private static long serverStart,levelEnd,peak,begin;
    private static List<StructureRecord> undoRecords;
    private static long undoStart,undoPeak,undoPeakGc,undoNoGc;
    // Correlate long construction ticks with the VM's collection-time counter.
    // This is overlap, not a measurement of time caused by the collector.
    private static final List<java.lang.management.GarbageCollectorMXBean> COLLECTORS=
        java.lang.management.ManagementFactory.getGarbageCollectorMXBeans();
    private static long gcStart,maxTick,maxTickGc,maxNoGcTick;
    private static int maxTickIndex,over50WithGc;
    private static long collectionTime() {
        long total=0;
        for(var pool:COLLECTORS) total+=Math.max(0,pool.getCollectionTime());
        return total;
    }
    private static int undoTicks;
    private static int current=-1,delay,blocks;
    private static final List<String> steps = new ArrayList<>();

    private static net.minecraft.server.level.ServerPlayer survival(GameTestHelper h) {
        var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(UUID.randomUUID(),"swarm-test"),false);
        // NeoForge distinguishes test players from real login connections when syncing server configs.
        var player=new net.minecraft.server.level.ServerPlayer(h.getLevel().getServer(),h.getLevel(),cookie.gameProfile(),cookie.clientInformation()) {};
        var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND); new EmbeddedChannel(connection);
        net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection,player,cookie); player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); return player;
    }
    @SubscribeEvent public static void functions(RegisterEvent e) {
        var id=BuildSwarm.id("swarmbenchmark");
        e.register(Registries.TEST_FUNCTION,r->r.register(id,BuildBenchmark::swarmBenchmark));
    }
    @SubscribeEvent public static void instances(RegisterGameTestsEvent e) {
        var id=BuildSwarm.id("swarmbenchmark");
        var env=e.registerEnvironment(id);
        e.registerTest(id,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,id),
            new TestData<>(env,BuildSwarm.id("empty"),30000,0,true)));
    }
    public static void swarmBenchmark(GameTestHelper h) {
        if(!Boolean.getBoolean("buildswarm.benchmark")) throw new AssertionError("opt-in required");
        helper=h; level=h.getLevel(); data=SwarmSavedData.get(level); player=survival(h);
        player.setNoGravity(true);
        player.teleportTo(BASE.getX(),BASE.getY(),BASE.getZ()-58);
        for(int x=12;x<=20;x++) for(int z=-4;z<=4;z++) {
            level.setChunkForced(x,z,true);
            level.getChunk(x,z);
        }
        System.out.println("[SWARM_BENCH] seed="+level.getSeed()+" base="+BASE.toShortString());
        delay=55;
        System.out.println("[SWARM_BENCH] ready heapLimitMiB="+Runtime.getRuntime().maxMemory()/1048576);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beginTick(ServerTickEvent.Pre e) { if(job!=null || undoRecords!=null) gcStart=collectionTime(); serverStart=System.nanoTime(); }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void before(LevelTickEvent.Post e) {
        if(e.getLevel()==level) levelEnd=System.nanoTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void after(LevelTickEvent.Post e) {
        if(job!=null && e.getLevel()==level) service.add(System.nanoTime()-levelEnd);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void endTick(ServerTickEvent.Post e) {
        if(helper==null) return;
        try {
            if(undoRecords!=null) {
                if(++undoTicks>2500) throw new AssertionError("stalled undo");
                measureUndo(System.nanoTime()-serverStart);
                finishUndo();
            } else if(job!=null) {
                long dt=System.nanoTime()-serverStart;
                server.add(dt);
                long gcDelta=collectionTime()-gcStart;
                if(dt>maxTick) {
                    maxTick=dt;
                    maxTickIndex=server.size();
                    maxTickGc=gcDelta;
                }
                if(gcDelta==0) maxNoGcTick=Math.max(maxNoGcTick,dt);
                else if(dt>50_000_000L) over50WithGc++;
                peak=Math.max(peak,heap());
                if(job.paused) throw new AssertionError("paused at tick "+server.size());
                if(data.jobs.contains(job)) return;
                complete();
            } else if(--delay<=0) {
                if(++current==RUNS.size()) {
                    defaultLimits();
                    System.out.println("[SWARM_BENCH] SERVER PASS");
                    player.discard();
                    var h=helper; helper=null; h.succeed();
                } else start(RUNS.get(current));
            }
        } catch(Throwable ex) {
            ex.printStackTrace();
            var h=helper; helper=null;
            System.out.println("[SWARM_BENCH] FAILED "+ex);
            h.fail(ex.toString());
        }
    }

    /** Probe the unchanged entry points after timing, so these allocations don't perturb the samples. */
    private static void defaultLimits() {
        Config.MAX_BLOCKS.set(32768);
        Config.MAX_AXIS.set(64);
        Config.MAX_SPEED.set(1024);
        Config.BASE_SPEED.set(64);
        player.teleportTo(BASE.getX(),BASE.getY(),BASE.getZ()-58);
        player.getInventory().clearContent();
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.toStack());
        GunData.drones(player.getMainHandItem(),64);
        player.getInventory().setItem(1,new ItemStack(Items.IRON_INGOT));
        var bill=List.of(Material.exact(new ItemStack(Items.IRON_INGOT)));
        for(int count:new int[]{16449,32769,100000,1000000}) {
            boolean survival=count==16449;
            player.setGameMode(survival ? GameType.SURVIVAL : GameType.CREATIVE);
            int width=count==1000000 ? 100 : count==100000 ? 50 : 32;
            int height=(count+width*width-1)/(width*width);
            var cells=new Scenario("limit",width,height,width,1).generate().subList(0,count);
            var def=new Definition(BlueprintService.ORDINARY,"blueprint",cells,bill,true,false);
            try {
                BuildService.start(player,List.of(def),BASE,0,0,0,1);
                throw new AssertionError("Exceeded default limits at "+count);
            } catch(UserMessageException ex) {
                if(survival!=(ex instanceof InventoryTransaction.MissingMaterials)) throw ex;
                System.out.println("[SWARM_BENCH] limit blocks="+count+" survival="+survival+" rejected="+ex.getMessage());
            }
            if(!data.jobs.isEmpty() || !data.structures.isEmpty() || GunData.drones(player.getMainHandItem())!=64
                || player.getInventory().countItem(Items.IRON_INGOT)!=1) throw new AssertionError("Limit rejection changed the ledger");
        }
    }

    private static void start(Scenario s) {
        Scenario.startSample();
        scenario=s; server.clear(); service.clear(); steps.clear();
        maxTick=maxTickGc=maxNoGcTick=0; maxTickIndex=over50WithGc=0;
        boolean survival=s.name().equals("survival");
        var cells=s.generate();
        blocks=cells.size()*s.count();
        boolean large=blocks>32768;
        Config.MAX_AXIS.set(large?100:64);
        Config.MAX_BLOCKS.set(large?1_000_000:32768);
        Config.MAX_SPEED.set(large?32768:1024);
        Config.BASE_SPEED.set(large?32768:64);
        player.setGameMode(survival?GameType.SURVIVAL:GameType.CREATIVE);
        player.getInventory().clearContent();
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.toStack());
        if(survival) {
            GunData.drones(player.getMainHandItem(),64);
            player.getInventory().setItem(1,new ItemStack(Items.IRON_INGOT));
        }
        long t=System.nanoTime();
        var price=StructureMaterials.fromBlocks(cells);
        long counted=System.nanoTime();
        if(price.stream().mapToInt(Material::count).sum()!=cells.size()) throw new AssertionError("material count");
        // Fixed test recipe isolates the 64-drone survival boundary from backpack capacity.
        if(survival) price=List.of(Material.exact(new ItemStack(Items.IRON_INGOT)));
        parts=List.of(new Definition(BlueprintService.ORDINARY,"blueprint",cells,price,true,false));
        origin=BASE.offset(-s.width()*(s.count()-1)/2,0,0);
        player.teleportTo(BASE.getX()+0.5,BASE.getY(),BASE.getZ()-(s.count()>1 ? 40.5 : 57.5));
        s.log("begin blocks=%d copies=%d material_ms=%.3f",blocks,s.count(),ms(counted-t));
        t=System.nanoTime();
        BuildService.start(player,parts,origin,0,s.count()>1?1:0,0,s.count());
        begin=System.nanoTime();
        job=data.jobs.stream().filter(j->j.owner.equals(player.getUUID())).findFirst().orElseThrow();
        peak=heap();
        s.log("start_ms=%.3f speed=%d drones=%d",ms(begin-t),BuildService.speed(job),job.activeDrones());
    }

    private static void complete() {
        long end=System.nanoTime();
        var records=job.parts.stream().map(data.structures::get).toList();
        if(records.stream().anyMatch(r->!r.complete||r.placed!=r.cells.size()) ||
            records.stream().mapToInt(r->r.placed).sum()!=blocks)
            throw new AssertionError("incomplete ledger");
        scenario.log("ticks=%d wall_ms=%.3f unthrottled_blocks_per_s=%.2f tick50=%.3f tick95=%.3f tick99=%.3f tickMax=%.3f over50=%d service50=%.3f service95=%.3f serviceMax=%.3f serviceTotal=%.3f buildHeapMiB=%d",
            server.size(),ms(end-begin),blocks*1e9/(end-begin),percentile(server,.50),percentile(server,.95),percentile(server,.99),percentile(server,1),
            server.stream().filter(n->n>50_000_000L).count(),percentile(service,.5),percentile(service,.95),percentile(service,1),
            ms(service.stream().mapToLong(Long::longValue).sum()),peak);
        scenario.log("maxTickIndex=%d maxTickGcMs=%d over50WithGc=%d maxNoGcTickMs=%.3f",
            maxTickIndex,maxTickGc,over50WithGc,ms(maxNoGcTick));
        for(var r:records) for(var c:r.cells)
            if(!level.getBlockState(c.pos()).equals(c.state())) throw new AssertionError("missing "+c.pos());
        var low=BlockPos.containing(records.get(0).bounds.minX,BASE.getY(),records.get(0).bounds.minZ);
        var high=low.offset(scenario.width()*scenario.count()-1,scenario.height()-1,scenario.depth()-1);
        player.teleportTo((low.getX()+high.getX()+1)/2.0,(low.getY()+high.getY()+1)/2.0,(low.getZ()+high.getZ()+1)/2.0);
        roundTrip(low,high);
        if(blocks<1_000_000) captureUntracked(records,low,high);
        player.teleportTo(BASE.getX(),BASE.getY(),BASE.getZ()-(scenario.count()>1 ? 40 : 58));
        job=null;
        undoRecords=records;
        undoTicks=0;
        undoPeak=undoPeakGc=undoNoGc=0;
        gcStart=collectionTime();
        undoStart=System.nanoTime();
        BuildService.undo(player);
        measureUndo(System.nanoTime()-undoStart);
        finishUndo();
    }

    private static void measureUndo(long elapsed) {
        long gc=collectionTime()-gcStart;
        if(elapsed>undoPeak) {
            undoPeak=elapsed;
            undoPeakGc=gc;
        }
        if(gc==0) undoNoGc=Math.max(undoNoGc,elapsed);
    }

    // Synchronous builds finish on the call above. For incremental undo, wait for
    // actual world removal. Keep elapsed time and the largest individual step separate.
    private static void finishUndo() {
        if(data.structures.values().stream().anyMatch(r->r.owner.equals(player.getUUID()))) return;
        if(data.undo.containsKey(player.getUUID())) throw new AssertionError("undo history");
        var records=undoRecords;
        if(scenario.name().equals("survival") && (GunData.drones(player.getMainHandItem())!=64 || player.getInventory().countItem(Items.IRON_INGOT)!=1))
            throw new AssertionError("survival refund");
        scenario.log("undo_ms=%.3f undoTicks=%d undoPeakMs=%.3f undoPeakGcMs=%d undoNoGcMs=%.3f sampleHeapMiB=%d %s",
            ms(System.nanoTime()-undoStart),undoTicks,ms(undoPeak),undoPeakGc,ms(undoNoGc),Math.max(heap(),peak),String.join(" ",steps)+Scenario.sample());
        for(var r:records) for(var c:r.cells)
            if(!level.getBlockState(c.pos()).isAir() || data.at(c.pos())!=null) throw new AssertionError("undo residue "+c.pos());
        undoRecords=null; parts=null; delay=25;
    }

    // This second capture treats the same world blocks as an existing hand-built structure.
    // Remove only this fixture's reservations, then restore them before measuring undo.
    private static void captureUntracked(List<StructureRecord> records,BlockPos low,BlockPos high) {
        records.forEach(data::remove);
        try {
            if(data.at(low)!=null) throw new AssertionError("reservation left before loose capture");
            long start=System.nanoTime();
            var captured=BlueprintService.capture(player,low,high);
            step("looseCapture",start);
            var entries=captured.getListOrEmpty("Parts");
            if(entries.size()!=1||captured.getIntOr("Blocks",0)!=blocks) throw new AssertionError("loose capture count");
            var d=Definition.load((CompoundTag)entries.get(0),player.registryAccess());
            if(d.cells().size()!=blocks||d.materials().stream().mapToInt(Material::count).sum()!=blocks)
                throw new AssertionError("loose capture bill");
            for(var c:d.cells()) if(c.state()!=level.getBlockState(c.pos().offset(low)))
                throw new AssertionError("loose capture changed state");
        } finally {
            records.forEach(data::add);
        }
    }

    private static long step(String name,long t) {
        long end=System.nanoTime();
        steps.add(String.format(Locale.ROOT,"%s_ms=%.3f",name,ms(end-t)));
        peak=Math.max(peak,heap());
        return System.nanoTime();
    }
    private static void roundTrip(BlockPos low,BlockPos high) {
        var ray=player.getMainHandItem();
        long t=System.nanoTime();
        CompoundTag data;
        try {
            data=BlueprintService.capture(player,low,high);
            if(data.getIntOr("Blocks",0)!=blocks) throw new AssertionError("capture count");
            t=step("capture",t);
        } catch(UserMessageException ex) {
            if(blocks!=1_000_000) throw ex;
            scenario.log("capture_rejected=%s",ex.getMessage());
            var list=new ListTag();
            list.add(parts.get(0).save(player.registryAccess()));
            data=new CompoundTag(); data.put("Parts",list); data.putInt("Blocks",blocks);
            t=step("synthetic",t);
        }
        boolean gun=false;
        try {
            GunData.blueprint(ray,data);
            t=step("gunWrite",t);
            var read=BlueprintService.read(player);
            if(read.stream().mapToInt(d->d.cells().size()).sum()!=blocks) throw new AssertionError("gun count");
            t=step("gunRead",t); gun=true;
        } catch(RuntimeException ex) {
            if(blocks<=32768) throw ex;
            step("gunReject",t);
            scenario.log("gun_rejected=%s",ex.getMessage());
            t=System.nanoTime();
        }
        try {
            var fragments=PacketCompression.encode(data);
            t=step("networkEncode",t);
            steps.add("fragments="+fragments.size());
            var reassembler=new PacketCompression.Reassembler();
            CompoundTag decoded=null;
            for(var fragment:fragments) decoded=reassembler.accept(fragment).orElse(null);
            if(decoded==null||decoded.getIntOr("Blocks",0)!=blocks) throw new AssertionError("packet count");
            t=step("networkRead",t);
        } catch(RuntimeException ex) {
            if(blocks<=32768) throw ex;
            step("networkReject",t);
            scenario.log("network_rejected=%s",ex.getMessage());
            t=System.nanoTime();
        }
        try {
            CompoundTag template;
            if(gun) template=PersonalTemplate.capture(player);
            else {
                // Exercise the sharing limit independently when the normal gun route is blocked.
                var method=PersonalTemplate.class.getDeclaredMethod("blocks",List.class); method.setAccessible(true);
                var list=new ListTag(); list.add((CompoundTag)method.invoke(null,parts.get(0).cells()));
                template=new CompoundTag(); template.put("Parts",list);
                steps.add("syntheticShare=true");
            }
            t=step("personal",t);
            var share=new BlueprintShare("Swarm bench",template).encode();
            t=step("shareWrite",t);
            steps.add("shareBytes="+share.length);
            var result=PersonalTemplate.resolve(player,BlueprintShare.decode(share).template());
            if(result.stream().mapToInt(d->d.cells().size()).sum()!=blocks) throw new AssertionError("share count");
            step("shareRead",t);
        } catch(ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        } catch(RuntimeException ex) {
            if(blocks<=32768) throw ex;
            step("shareReject",t);
            scenario.log("share_rejected=%s",ex.getMessage());
        }
    }
}
