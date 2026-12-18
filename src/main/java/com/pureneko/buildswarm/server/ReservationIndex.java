package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.BlockMask;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import lombok.var;
import net.minecraft.util.math.BlockPos;

/** Index the immutable footprints shared by the ledger, instead of hashing each cell again. */
final class ReservationIndex {
    private final Long2ObjectOpenHashMap<Section> sections=new Long2ObjectOpenHashMap<>();

    UUID at(BlockPos pos) {
        var section=sections.get(BlockMask.section(pos));
        return section==null ? null : section.at(BlockMask.index(pos));
    }

    void add(StructureRecord record) {
        // A saved record can be corrupt. Never leave half its reservations behind.
        record.footprint.forEachSection((key,bits)->{
            var section=sections.get(key.longValue());
            if(section!=null && section.overlaps(bits)) throw new IllegalArgumentException("Overlapping reservations");
        });
        record.footprint.forEachSection((key,bits)->
            sections.computeIfAbsent(key.longValue(),ignored->new Section()).add(record.id,bits));
    }

    void remove(StructureRecord record) {
        record.footprint.forEachSection((key,bits)->{
            var section=sections.get(key.longValue());
            if(section!=null && section.remove(record.id)) sections.remove(key.longValue());
        });
    }

    private static final class Section {
        private final Map<UUID,BitSet> owners=new LinkedHashMap<>();
        // Only dense groups of *independent* buildings need a direct lookup table.
        private UUID[] lookup;

        UUID at(int i) {
            if(lookup!=null) return lookup[i];
            for(var entry:owners.entrySet()) if(entry.getValue().get(i)) return entry.getKey();
            return null;
        }
        boolean overlaps(BitSet bits) {
            for(var occupied:owners.values()) if(bits.intersects(occupied)) return true;
            return false;
        }
        void add(UUID id,BitSet bits) {
            owners.put(id,bits);
            if(lookup!=null) fill(id,bits);
            else if(owners.size()>8) {
                lookup=new UUID[4096];
                owners.forEach(this::fill);
            }
        }
        boolean remove(UUID id) {
            var bits=owners.remove(id);
            if(lookup!=null && bits!=null) {
                if(owners.size()<=4) lookup=null;
                else fill(null,bits);
            }
            return owners.isEmpty();
        }
        private void fill(UUID id,BitSet bits) {
            for(int i=bits.nextSetBit(0);i>=0;i=bits.nextSetBit(i+1)) lookup[i]=id;
        }
    }
}
