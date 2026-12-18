package com.pureneko.buildswarm.network;

import lombok.var;

import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BlueprintShareTest {
    private BlueprintShare largeCode() {
        byte[] data=new byte[100_000];
        new Random(4444).nextBytes(data);
        var tag=new NBTTagCompound();
        tag.setByteArray("test",data);
        return new BlueprintShare("庭院 1",tag);
    }

    @Test void multipartRoundTrip() {
        var expected=largeCode();
        var parts=BlueprintShare.fragments(" "+BlueprintShare.text(expected.encode())+"\n",UUID.randomUUID());
        var upload=new BlueprintShare.Upload();
        assertTrue(parts.size()>2);
        for(int i=0;i<parts.size()-1;i++) assertFalse(upload.accept(parts.get(i),0).isPresent());
        assertEquals(expected,upload.accept(parts.get(parts.size()-1),1).get());
        assertThrows(UserMessageException.class,()->upload.accept(parts.get(parts.size()-1),1));
    }

    @Test void incompleteMixedAndExpiredTransfersFail() {
        var encoded=BlueprintShare.text(largeCode().encode());
        var parts=BlueprintShare.fragments(encoded,UUID.randomUUID());
        var other=BlueprintShare.fragments(encoded,UUID.randomUUID());
        var upload=new BlueprintShare.Upload();
        assertThrows(UserMessageException.class,()->upload.accept(parts.get(1),0));
        upload.accept(parts.get(0),1);
        assertThrows(UserMessageException.class,()->upload.accept(other.get(1),2));
        assertThrows(UserMessageException.class,()->upload.accept(parts.get(2),3));
        assertThrows(UserMessageException.class,()->upload.accept(parts.get(1),202));
        parts.get(0).setInteger("size",1_048_577);
        assertThrows(UserMessageException.class,()->upload.accept(parts.get(0),205));
    }

    @Test void importFieldFitsTheLargestShareAndRejectsOverflow() {
        String code=BlueprintShare.text(new byte[1_048_576]);
        assertTrue(code.length()<=BlueprintShare.MAX_TEXT_LENGTH);
        assertEquals(35,BlueprintShare.fragments(code,UUID.randomUUID()).size());
        String oversized=code+com.google.common.base.Strings.repeat(" ",BlueprintShare.MAX_TEXT_LENGTH-code.length()+1);
        assertThrows(UserMessageException.class,()->BlueprintShare.fragments(oversized,UUID.randomUUID()));
    }

    @Test void badClipboardAndNamesFail() {
        for(String text:com.google.common.collect.ImmutableList.of("","abc","BuildSwarm:2:eA==","BuildSwarm:1:%%%","BuildSwarm:1:"))
            assertThrows(UserMessageException.class,()->BlueprintShare.fragments(text,UUID.randomUUID()));
        for(String name:com.google.common.collect.ImmutableList.of("  ","§cText","a\nb",com.google.common.base.Strings.repeat("a",49),"ab\u202Ecd"))
            assertThrows(UserMessageException.class,()->BlueprintShare.cleanName(name));
        assertThrows(UserMessageException.class,()->BlueprintShare.decode(new byte[]{1,2,3}));
        assertThrows(UserMessageException.class,()->BlueprintShare.decode(new byte[1_048_577]));
    }
}
