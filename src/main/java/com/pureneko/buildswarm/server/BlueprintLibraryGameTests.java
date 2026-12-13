package com.pureneko.buildswarm.server;

import com.mojang.authlib.GameProfile;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.network.BlueprintShare;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.UUID;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class BlueprintLibraryGameTests {
    @GameTest(template="empty")
    public static void librariesArePrivateAndPersistWithoutTheTool(GameTestHelper h) {
        var alice=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"library-a"));
        var bob=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"library-b"));
        try {
            var library=BlueprintLibrary.get(alice);
            var other=BlueprintLibrary.get(bob);
            var template=new CompoundTag();
            template.putString("fixture","庭院");
            var first=library.add("庭院",template,42,new CompoundTag());
            var second=library.add("庭院",template,42,new CompoundTag());
            h.assertTrue(!first.id().equals(second.id())&&second.name().equals("庭院 (2)"),"Collisions must not overwrite");
            h.assertTrue(other.summaries().isEmpty(),"Private entries leaked to another player");
            try {
                other.find(first.id());
                h.fail("Looking up another player's entry by UUID must fail");
            } catch(UserMessageException expected) {}
            alice.getInventory().setItem(0,BuildSwarm.RAY.toStack());
            h.assertTrue(BlueprintLibrary.get(alice).find(first.id()).template().equals(template),"Changing tools retains the library");
            var restored=BlueprintLibrary.load(library.save(new CompoundTag(),alice.registryAccess()),alice.registryAccess());
            var changed=restored.rename(second.id(),"屋顶");
            h.assertTrue(BlueprintShare.decode(changed.data()).name().equals("屋顶"),"Export must include the current name");
            h.assertTrue(restored.find(first.id()).blocks()==42&&changed.template().equals(template),"Lossless persistence");
            restored.remove(first.id());
            h.assertTrue(restored.summaries().size()==1&&restored.find(second.id()).name().equals("屋顶"),"Only the requested entry was deleted");
            library.remove(first.id());
            library.remove(second.id());
        } finally {
            alice.discard();
            bob.discard();
        }
        h.succeed();
    }
}
