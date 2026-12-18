package com.pureneko.buildswarm.data;

import lombok.var;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.BitSet;
import java.util.function.BiConsumer;
import net.minecraft.util.math.BlockPos;


/** A sparse set of 16x16x16 sections with a bit per occupied cell inside each section. */
public final class BlockMask {
    private final Long2ObjectOpenHashMap<BitSet> sections=new Long2ObjectOpenHashMap<>();
    private BitSet last;
    private long lastSection;
    private int count;

    public static long section(BlockPos p) {
        return new BlockPos(p.getX()>>4,p.getY()>>4,p.getZ()>>4).toLong();
    }
    public static int index(BlockPos p) {
        return ((p.getY()&15)<<8)|((p.getX()&15)<<4)|(p.getZ()&15);
    }
    public boolean add(BlockPos p) {
        long key=section(p);
        if(last==null || key!=lastSection) {
            lastSection=key;
            last=sections.get(key); if(last==null) { last=new BitSet(); sections.put(key,last); };
        }
        int i=index(p);
        if(last.get(i)) return false;
        last.set(i);
        count++;
        return true;
    }
    public int size() { return count; }
    public int sectionCount() { return sections.size(); }
    public boolean contains(BlockPos p) {
        var bits=sections.get(section(p));
        return bits!=null && bits.get(index(p));
    }
    /** Callers can retain a finished mask's section bitsets but must never mutate them. */
    public void forEachSection(BiConsumer<Long,BitSet> visitor) {
        sections.forEach(visitor);
    }
}
