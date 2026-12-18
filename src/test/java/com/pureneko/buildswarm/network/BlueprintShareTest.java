package com.pureneko.buildswarm.network;

import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BlueprintShareTest {
    private BlueprintShare largeCode() {
        byte[] data=new byte[100_000];
        new Random(4444).nextBytes(data);
        var tag=new CompoundTag();
        tag.putByteArray("test",data);
        return new BlueprintShare("庭院 1",tag);
    }

    @Test void multipartRoundTrip() {
        var expected=largeCode();
        var parts=BlueprintShare.fragments(" "+BlueprintShare.text(expected.encode())+"\n",UUID.randomUUID());
        var upload=new BlueprintShare.Upload();
        assertTrue(parts.size()>2);
        for(int i=0;i<parts.size()-1;i++) assertTrue(upload.accept(parts.get(i),0).isEmpty());
        assertEquals(expected,upload.accept(parts.getLast(),1).orElseThrow());
        assertThrows(UserMessageException.class,()->upload.accept(parts.getLast(),1));
    }

    @Test void projectionUploadDoesNotRaiseTheShareLimit() {
        byte[] noise=new byte[1_100_000];
        new Random(4528).nextBytes(noise);
        var tag=new CompoundTag();
        tag.putByteArray("payload",noise);
        var source=new BlueprintShare("Test",tag);
        assertThrows(UserMessageException.class,source::encode);
        var parts=source.externalFragments(UUID.randomUUID());
        assertThrows(UserMessageException.class,()->new BlueprintShare.Upload().accept(parts.getFirst(),0));
        var external=new BlueprintShare.Upload(BlueprintShare.EXTERNAL_LIMIT);
        for(int i=0;i<parts.size()-1;i++) {
            assertEquals("external",parts.get(i).getStringOr("action",""));
            assertTrue(external.accept(parts.get(i),i/6).isEmpty());
        }
        assertEquals(source,external.accept(parts.getLast(),parts.size()/6).orElseThrow());
    }

    @Test void incompleteMixedAndExpiredTransfersFail() {
        var encoded=BlueprintShare.text(largeCode().encode());
        var parts=BlueprintShare.fragments(encoded,UUID.randomUUID());
        var other=BlueprintShare.fragments(encoded,UUID.randomUUID());
        var upload=new BlueprintShare.Upload();
        assertThrows(UserMessageException.class,()->upload.accept(parts.get(1),0));
        upload.accept(parts.getFirst(),1);
        assertThrows(UserMessageException.class,()->upload.accept(other.get(1),2));
        assertThrows(UserMessageException.class,()->upload.accept(parts.get(2),3));
        assertThrows(UserMessageException.class,()->upload.accept(parts.get(1),202));
        parts.getFirst().putInt("size",1_048_577);
        assertThrows(UserMessageException.class,()->upload.accept(parts.getFirst(),205));
    }

    @Test void importFieldFitsTheLargestShareAndRejectsOverflow() {
        String code=BlueprintShare.text(new byte[1_048_576]);
        assertTrue(code.length()<=BlueprintShare.MAX_TEXT_LENGTH);
        assertEquals(35,BlueprintShare.fragments(code,UUID.randomUUID()).size());
        String oversized=code+" ".repeat(BlueprintShare.MAX_TEXT_LENGTH-code.length()+1);
        assertThrows(UserMessageException.class,()->BlueprintShare.fragments(oversized,UUID.randomUUID()));
    }

    @Test void badClipboardAndNamesFail() {
        for(String text:List.of("","abc","BuildSwarm:2:eA==","BuildSwarm:1:%%%","BuildSwarm:1:"))
            assertThrows(UserMessageException.class,()->BlueprintShare.fragments(text,UUID.randomUUID()));
        for(String name:List.of("  ","§cText","a\nb","a".repeat(49),"ab\u202Ecd"))
            assertThrows(UserMessageException.class,()->BlueprintShare.cleanName(name));
        assertThrows(UserMessageException.class,()->BlueprintShare.decode(new byte[]{1,2,3}));
        assertThrows(UserMessageException.class,()->BlueprintShare.decode(new byte[1_048_577]));
    }
}
