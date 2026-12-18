package com.pureneko.buildswarm.server;

import com.mojang.authlib.GameProfile;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.Network;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class EditorGameTests {
    @GameTest(template="empty")
    public static void materialDataReadsLegacyAndPreservesComponents(GameTestHelper h) {
        var lookup=h.getLevel().registryAccess();
        var named=new ItemStack(Items.PAPER,3);
        named.set(DataComponents.CUSTOM_NAME,Component.literal("Card"));
        var tag=new CompoundTag();
        tag.putString("materials","[{\"tag\":\"minecraft:planks\",\"count\":12}]");
        var old=Material.readList(tag,"materials",lookup);
        h.assertTrue(old.getFirst().id().equals("#minecraft:planks"),"Read a legacy JSON material list");
        var materials=List.of(old.getFirst(),Material.exact(named));
        Material.writeList(tag,"materials",materials,lookup);
        h.assertTrue(Material.readList(tag,"materials",lookup).equals(materials),"Preserve tags, counts and item components");
        h.succeed();
    }

    private static CompoundTag blueprint(ServerPlayer player,Definition... definitions) {
        var entries=new ListTag();
        for(var definition:definitions) entries.add(definition.save(player.registryAccess()));
        var blueprint=new CompoundTag();
        blueprint.put("Parts",entries);
        GunData.blueprint(player.getMainHandItem(),blueprint);
        return blueprint;
    }

    @GameTest(template="empty")
    public static void hiddenPartsUseCopiedBlocksAndPreserveOriginal(GameTestHelper h) {
        var player=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"editor-test"));
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.toStack());
        var source=BuildSwarm.id("platform");
        var cells=List.of(new Cell(BlockPos.ZERO,Blocks.COBBLESTONE.defaultBlockState(),null),
            new Cell(BlockPos.ZERO.above(),Blocks.FIRE.defaultBlockState(),null));
        var original=blueprint(player,new Definition(source,"",cells,List.of(),true,false));
        var before=StructureCatalog.recipesByStructure;
        try {
            var hidden=new HashMap<>(before);
            var recipe=before.get(source);
            hidden.put(source,new StructureRecipe(recipe.structure(),recipe.category(),recipe.materials(),
                recipe.allowSpecial(),recipe.autoMaterials(),true,true));
            StructureCatalog.recipesByStructure=Map.copyOf(hidden);
            var preview=BlueprintService.resolve(player);
            var part=preview.parts().getFirst();
            h.assertTrue(part.id().equals(BlueprintService.ORDINARY)&&part.cells().equals(List.of(cells.getFirst())),
                "A hidden source becomes ordinary blocks");
            h.assertTrue(part.materials().equals(StructureMaterials.fromBlocks(part.cells()))&&preview.skipped().equals(Map.of("minecraft:fire",1)),
                "Unsupported blocks are reported and excluded from the cost");
            h.assertTrue(GunData.blueprint(player.getMainHandItem()).equals(original),"Preview preserves the saved blueprint");
            blueprint(player,new Definition(source,"",List.of(cells.getLast()),List.of(),true,false));
            h.assertTrue(BlueprintService.resolve(player).parts().isEmpty(),"Skipping every cell yields an empty preview");
        } finally {
            StructureCatalog.recipesByStructure=before;
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty",batch="editor_export",timeoutTicks=400)
    public static void worldPackRoundTrip(GameTestHelper h) throws Exception {
        var server=h.getLevel().getServer();
        // Never create fixtures or reload packs on a player's actual save.
        if(!(server instanceof GameTestServer)) { h.succeed(); return; }
        var cookie=CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(),"editor-test"),false);
        var player=new ServerPlayer(server,h.getLevel(),cookie.gameProfile(),cookie.clientInformation()) {
            int permission;
            @Override protected int getPermissionLevel() { return permission; }
        };
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
        player.connection=new ServerGamePacketListenerImpl(server,connection,player,cookie);
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.toStack());
        String fixture="fixture_"+UUID.randomUUID().toString().replace("-","");
        var id=BuildSwarm.id(fixture);
        var root=server.getWorldPath(LevelResource.DATAPACK_DIR).resolve("buildswarm_editor");
        var previous=List.copyOf(server.getPackRepository().getSelectedIds());
        boolean hadMeta=Files.exists(root.resolve("pack.mcmeta"));
        var template=root.resolve("data/buildswarm/buildswarm/structures/"+fixture+".nbt");
        var category=root.resolve("data/buildswarm/buildswarm/categories/"+fixture+".json");
        var recipe=root.resolve("data/buildswarm/recipe/"+fixture+".json");
        var source=StructureCatalog.ALL.get(BuildSwarm.id("platform"));
        var adapter=new AssemblyGameTests.Fixture();
        var machine=adapter.part(h.getLevel(),new BlockPos(12,0,12));
        var combined=new ArrayList<>(source.cells());
        combined.addAll(machine.cells());
        blueprint(player,source,machine);
        var request=Network.message("editor_save");
        request.putString("id",id.toString());
        request.putString("category",fixture);
        request.putBoolean("create",true);
        request.putLong("revision",StructureCatalog.revision);
        Material.writeList(request,"manual",List.of(Material.exact(new ItemStack(Items.DIAMOND,3))),player.registryAccess());
        try(var registration=com.pureneko.buildswarm.compat.Assemblies.register(adapter)) {
            var toggle=Network.message("developer");
            ServerActions.handle(player,toggle);
            var session=ServerActions.SESSIONS.get(player.getUUID());
            h.assertTrue(!session.developer,"A non-admin cannot enter developer mode");
            player.permission=2;
            ServerActions.handle(player,toggle);
            ServerActions.handle(player,Network.message("paste"));
            h.assertTrue(session.developer&&session.projectedBlueprint==null&&session.preview!=null,"An admin gets a review page before pasting");
            player.permission=0;
            ServerActions.handle(player,request);
            h.assertTrue(!Files.exists(template),"A revoked admin cannot save an open draft");
            player.permission=2;
            var invalid=request.copy();
            invalid.putString("id","buildswarm:../"+fixture);
            ServerActions.handle(player,invalid);
            h.assertTrue(!Files.exists(category)&&StructureCatalog.revision==request.getLong("revision"),
                "An invalid path must not write files or start reloading");
            // A file that was never loaded must also be protected from new exports.
            Files.createDirectories(recipe.getParent());
            Files.writeString(recipe,"{}",StandardOpenOption.CREATE_NEW);
            ServerActions.handle(player,request);
            h.assertTrue(Files.readString(recipe).equals("{}")&&!Files.exists(template)&&!Files.exists(category),
                "A late recipe collision must roll back the template and category without replacing the recipe");
            Files.delete(recipe);
            ServerActions.handle(player,request);
            var result=StructureCatalog.ALL.get(id);
            h.assertTrue(result!=null&&result.cells().equals(combined)&&result.assemblies().equals(machine.assemblies())&&result.materials().getFirst().count()==3,
                "Template, machine and manual recipe reload as one catalog entry");
            blueprint(player,result);
            var shared=PersonalTemplate.resolve(player,PersonalTemplate.capture(player));
            h.assertTrue(shared.size()==1&&shared.get(0).assemblies().equals(machine.assemblies())
                &&shared.get(0).materials().equals(result.materials()),"Public recipes keep the whole bill on a share round trip");
            h.assertTrue(StructureCatalog.CATEGORIES.stream().anyMatch(c->id.equals(c.id())&&c.structures().contains(id)),
                "New category reloads");
            var cloche=ResourceLocation.tryParse("immersiveengineering:cloche");
            if(IEDummyAdapter.isDummy(cloche)) {
                // Replace this test's temporary template with the previous export format.
                // The unrelated machine already had a reference, the cloche did not.
                var ref=new Assembly(cloche,new BlockPos(18,0,18),Direction.EAST,false,Optional.empty());
                combined.addAll(IEDummyAdapter.preview(ref));
                var old=Voxels.write(combined);
                Assembly.write(old,machine.assemblies());
                try(var out=Files.newOutputStream(template)) { NbtIo.writeCompressed(old,out); }
                server.reloadResources(List.copyOf(server.getPackRepository().getSelectedIds())).join();
                var current=StructureCatalog.ALL.get(id);
                h.assertTrue(current.assemblies().size()==2&&current.assemblies().contains(ref)
                    &&current.materials().equals(result.materials()),"Upgrade the old layout without overriding a manual recipe");
                var entry=new CompoundTag();
                entry.putString("id",id.toString());
                entry.putIntArray("min",new int[]{0,0,0});
                entry.putInt("turns",1);
                var shape=PersonalTemplate.fingerprint(combined,machine.assemblies());
                entry.putByteArray("shape",shape);
                var list=new ListTag(); list.add(entry);
                var share=new CompoundTag(); share.put("Parts",list);
                var restored=PersonalTemplate.resolve(player,share).get(0);
                h.assertTrue(restored.assemblies().size()==2&&restored.materials().equals(result.materials()),
                    "Restore a rotated old share using the upgraded local recipe");
                shape[0]^=1;
                entry.putByteArray("shape",shape);
                try {
                    PersonalTemplate.resolve(player,share);
                    h.fail("A changed legacy digest cannot authorize a different template");
                } catch(com.pureneko.buildswarm.util.UserMessageException expected) { }
            }
            var initial=Files.readString(recipe);
            request.putBoolean("hidden",true);
            request.putLong("revision",StructureCatalog.revision);
            ServerActions.handle(player,request);
            h.assertTrue(Files.readString(recipe).equals(initial),"Creating a duplicate does not overwrite the recipe");
            request.putBoolean("create",false);
            request.putBoolean("auto",true);
            ServerActions.handle(player,request);
            h.assertTrue(StructureCatalog.hidden(id)&&StructureCatalog.ALL.get(id).materials().equals(StructureMaterials.fromTemplate(combined)),
                "Editing reloads hidden and automatic cost");
            h.assertTrue(StructureCatalog.recipesByStructure.get(id).materials().orElseThrow().getFirst().count()==3,
                "Switching to automatic preserves manual entries");
            h.assertTrue(ServerActions.canView(player,id),"The editor can find a hidden structure");
            request.putBoolean("hidden",false);
            ServerActions.handle(player,request);
            h.assertTrue(StructureCatalog.hidden(id),"A stale edit must be reviewed before retrying");
            request.putLong("revision",StructureCatalog.revision);
            request.putBoolean("auto",false);
            Material.writeList(request,"manual",List.of(),player.registryAccess());
            ServerActions.handle(player,request);
            h.assertTrue(StructureCatalog.hidden(id),"No free structure without confirmation");
            ServerActions.handle(player,toggle);
            h.assertTrue(!ServerActions.canView(player,id),"Leaving developer mode hides the structure again");
            ServerActions.handle(player,toggle);
            request.putBoolean("confirmFree",true);
            ServerActions.handle(player,request);
            h.assertTrue(!StructureCatalog.hidden(id)&&StructureCatalog.ALL.get(id).materials().isEmpty(),"Confirmed free structure reloads");
        } finally {
            Files.deleteIfExists(template);
            Files.deleteIfExists(category);
            Files.deleteIfExists(recipe);
            if(!hadMeta) Files.deleteIfExists(root.resolve("pack.mcmeta"));
            server.getPackRepository().reload();
            server.reloadResources(previous).join();
            ServerActions.SESSIONS.remove(player.getUUID());
            channel.finishAndReleaseAll();
        }
        h.succeed();
    }
}
