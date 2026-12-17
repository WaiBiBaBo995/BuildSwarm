package com.pureneko.buildswarm.benchmark;

import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** Deterministic inputs shared by client and server. The first case warms up JIT and game caches. */
public record Scenario(String name, int width, int height, int depth, int count) {
    public static final List<Scenario> ALL = List.of(
        new Scenario("warmup",16,16,16,1),
        new Scenario("sparse",64,64,64,1),
        new Scenario("survival",32,17,32,1),
        new Scenario("creative",32,32,32,1),
        new Scenario("batch",1,16,32,64),
        new Scenario("100k",50,40,50,1),
        new Scenario("1m",100,100,100,1));

    public static List<Scenario> runs() {
        String filter=System.getProperty("buildswarm.benchFilter","");
        return ALL.stream().filter(x -> filter.isEmpty() || x.name.equals("warmup")
            || Arrays.asList(filter.split(",")).contains(x.name)).toList();
    }

    public List<Cell> generate() {
        var cells=new ArrayList<Cell>(width*height*depth);
        for(int y=0;y<height;y++) for(int x=0;x<width;x++) for(int z=0;z<depth;z++) {
            if(name.equals("sparse") && (x+3*y+7*z)%32!=0) continue;
            if(name.equals("survival") && y==16 && x>=2) continue;
            var block=(x+z+3*y)%11==0 ? Blocks.POLISHED_ANDESITE : Blocks.STONE_BRICKS;
            cells.add(new Cell(new BlockPos(x,y,z),block.defaultBlockState(),null));
        }
        return List.copyOf(cells);
    }

    // Measure the whole JVM (including the integrated server on the client). A sampler
    // also sees allocations during single long operations, between tick and frame events.
    private static final java.util.concurrent.atomic.AtomicLong peak=new java.util.concurrent.atomic.AtomicLong();
    private static boolean sampling;
    private static long gcBase;
    private static long gcTime() {
        return java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream()
            .mapToLong(pool->Math.max(0,pool.getCollectionTime())).sum();
    }
    public static void startSample() {
        if(!sampling) {
            sampling=true;
            var timer=new java.util.Timer("swarm-bench-heap",true);
            timer.schedule(new java.util.TimerTask() {
                @Override public void run() { peak.accumulateAndGet(heap(),Math::max); }
            },0,10);
            System.out.println("[SWARM_BENCH] process="+ProcessHandle.current().pid()+" java="+Runtime.version());
        }
        peak.set(heap());
        gcBase=gcTime();
    }
    public static String sample() {
        return " heapPeakMiB="+Math.max(peak.get(),heap())+" gcMs="+(gcTime()-gcBase);
    }

    public static double ms(long nanos) { return nanos/1e6; }
    public static long heap() {
        return (Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1048576;
    }
    public static double percentile(List<Long> v,double quantile) {
        var sorted=v.stream().mapToLong(Long::longValue).sorted().toArray();
        return sorted.length==0?0:ms(sorted[(int)Math.ceil(quantile*sorted.length)-1]);
    }
    public void log(String format, Object... args) {
        System.out.printf(Locale.ROOT, "[SWARM_BENCH] "+name+" "+format+"%n",args);
    }
}
