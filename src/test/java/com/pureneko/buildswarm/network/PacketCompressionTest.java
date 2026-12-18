package com.pureneko.buildswarm.network;

import java.util.*;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PacketCompressionTest {
    private static NBTTagCompound payload(int seed) {
        byte[] bytes=new byte[650_000];
        new Random(seed).nextBytes(bytes);
        NBTTagCompound tag=Network.message("catalog");
        tag.setByteArray("cells",bytes);
        return tag;
    }

    @Test void interleavedCataloguesRoundTrip() {
        NBTTagCompound a=payload(11), b=payload(19);
        List<NBTTagCompound> first=PacketCompression.encode(a), second=PacketCompression.encode(b);
        assertEquals(3,first.size());
        assertEquals(first.size(),second.size());
        PacketCompression.Reassembler receiver=new PacketCompression.Reassembler();
        for(int i=2;i>0;i--) {
            assertFalse(receiver.accept(first.get(i)).isPresent());
            assertFalse(receiver.accept(second.get(i)).isPresent());
        }
        assertEquals(a,receiver.accept(first.get(0)).get());
        assertEquals(b,receiver.accept(second.get(0)).get());
    }

    @Test void malformedBoundsAndTransferChangesAreRejected() {
        PacketCompression.Reassembler receiver=new PacketCompression.Reassembler();
        List<NBTTagCompound> parts=PacketCompression.encode(payload(17));
        assertFalse(receiver.accept(parts.get(0)).isPresent());
        NBTTagCompound bad=parts.get(1).copy();
        bad.setInteger("count",4);
        assertThrows(IllegalArgumentException.class,()->receiver.accept(bad));
        bad.setInteger("count",3);
        bad.setInteger("index",3);
        assertThrows(IllegalArgumentException.class,()->receiver.accept(bad));
        bad.setInteger("index",1);
        bad.setByteArray("bytes",new byte[256*1024+1]);
        assertThrows(IllegalArgumentException.class,()->receiver.accept(bad));
    }

    @Test void shortNoticesAreDeliveredIntact() {
        NBTTagCompound message=Network.message("notice");
        message.setString("key","notice.build_done");
        assertSame(message,PacketCompression.encode(message).get(0));
        assertSame(message,new PacketCompression.Reassembler().accept(message).get());
    }
}
