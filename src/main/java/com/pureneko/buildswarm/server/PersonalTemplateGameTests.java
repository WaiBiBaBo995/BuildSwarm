package com.pureneko.buildswarm.server;

import com.mojang.authlib.GameProfile;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

public final class PersonalTemplateGameTests {
    private static ServerPlayer player(GameTestHelper h) {
        var player=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"blueprint-test"));
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.toStack());
        return player;
    }

    private static CompoundTag store(ServerPlayer player,Definition... parts) {
        var entries=new ListTag();
        for(var part:parts) entries.add(part.save(player.registryAccess()));
        var blueprint=new CompoundTag();
        blueprint.put("Parts",entries);
        GunData.blueprint(player.getMainHandItem(),blueprint);
        return blueprint;
    }

    private static Definition ordinary(List<Cell> cells) {
        // The input deliberately claims free materials and special block permission.
        return new Definition(BlueprintService.ORDINARY,"",cells,List.of(),true,true);
    }

    private static void reject(GameTestHelper h,Runnable action,String message) {
        try { action.run(); }
        catch(UserMessageException expected) { return; }
        h.fail(message);
    }

    public static void mixedPersonalTemplateKeepsBoundariesAndReprices(GameTestHelper h) {
        var p=player(h);
        try {
            var basin=StructureCatalog.ALL.get(BuildSwarm.id("water_basin"));
            var privateData=new CompoundTag();
            privateData.putString("CustomName","Secret");
            privateData.putString("Items","Secret");
            var cells=List.of(new Cell(new BlockPos(8,0,0),Blocks.CHEST.defaultBlockState(),privateData),
                new Cell(new BlockPos(9,0,0),Blocks.PINK_PETALS.defaultBlockState().setValue(BlockStateProperties.FLOWER_AMOUNT,4),null));
            var original=store(p,basin,ordinary(cells));
            var captured=PersonalTemplate.capture(p);
            var normalized=PersonalTemplate.normalize(p,captured);
            var result=PersonalTemplate.resolve(p,normalized);
            h.assertTrue(captured.equals(normalized)&&!captured.toString().contains("Secret"),"Sharing excludes block entity data");
            h.assertTrue(result.size()==2&&result.getFirst().cells().equals(basin.cells())
                &&result.getFirst().materials().equals(basin.materials()),"A trusted water basin keeps the server recipe and water");
            var blocks=result.getLast();
            h.assertTrue(!blocks.allowSpecial()&&blocks.cells().getFirst().nbt()==null&&blocks.materials().size()==2
                &&blocks.materials().getLast().count()==4,"Ordinary blocks are sanitized and priced from states");
            h.assertTrue(GunData.blueprint(p.getMainHandItem()).equals(original),"Saving or importing never replaces the held blueprint");
        } finally { p.discard(); }
        h.succeed();
    }

    public static void personalReferencesCheckShapeAndUseLocalPrices(GameTestHelper h) {
        var p=player(h);
        var original=StructureCatalog.ALL;
        try {
            var id=BuildSwarm.id("test_asymmetric");
            var cells=List.of(new Cell(BlockPos.ZERO,Blocks.OAK_STAIRS.defaultBlockState(),null),
                new Cell(BlockPos.ZERO.east(),Blocks.GLASS.defaultBlockState(),null));
            var source=new Definition(id,"",cells,List.of(),true,false);
            var catalog=new HashMap<>(original);
            catalog.put(id,source);
            StructureCatalog.ALL=catalog;
            var rotated=Placement.transform(source,BlockPos.ZERO,new BlockPos(8,1,3),1);
            store(p,new Definition(id,"",rotated,List.of(),true,false));
            var template=PersonalTemplate.capture(p);
            var cost=List.of(Material.exact(new ItemStack(Items.IRON_INGOT,2)));
            catalog.put(id,new Definition(id,"",cells.reversed(),cost,true,false));
            var resolved=PersonalTemplate.resolve(p,template).getFirst();
            h.assertTrue(new HashSet<>(resolved.cells()).equals(new HashSet<>(rotated))&&resolved.materials().equals(cost),
                "Rotations and offsets survive a palette reorder and a changed server recipe");
            catalog.put(id,new Definition(id,"",List.of(cells.getFirst()),cost,true,false));
            reject(h,()->PersonalTemplate.resolve(p,template),"Same ID with a different shape must fail");
            catalog.remove(id);
            reject(h,()->PersonalTemplate.resolve(p,template),"Missing source must fail");
        } finally {
            StructureCatalog.ALL=original;
            p.discard();
        }
        h.succeed();
    }

    public static void personalImportsRejectUntrustedFieldsAndGeometry(GameTestHelper h) {
        var p=player(h);
        try {
            PersonalTemplate.checkBatch(8,64);
            reject(h,()->PersonalTemplate.checkBatch(9,64),"Batch limits include all separately refundable parts");
            reject(h,()->PersonalTemplate.checkBatch(513,1),"Too many parts in one template");
            store(p,ordinary(List.of(new Cell(BlockPos.ZERO,Blocks.STONE.defaultBlockState(),null))));
            var template=PersonalTemplate.capture(p);
            var entries=template.getListOrEmpty("Parts");
            var tag=entries.getCompoundOrEmpty(0);
            entries.add(IntTag.valueOf(1));
            reject(h,()->PersonalTemplate.normalize(p,template),"Mixed lists cannot inject non-compound entries");
            entries.remove(1);
            entries.add(tag.copy());
            reject(h,()->PersonalTemplate.normalize(p,template),"Parts must not overlap");
            entries.remove(1);
            tag.putIntArray("blocks",new int[]{Config.MAX_AXIS.get(),0,0,0});
            reject(h,()->PersonalTemplate.normalize(p,template),"Axis limits must apply before import");
            tag.putIntArray("blocks",new int[]{0,0,0,0});
            tag.putBoolean("allowSpecial",true);
            reject(h,()->PersonalTemplate.normalize(p,template),"Clients cannot grant permissions");
            tag.remove("allowSpecial");
            var palette=tag.getListOrEmpty("palette");
            var state = palette.set(0,IntTag.valueOf(1));
            reject(h,()->PersonalTemplate.normalize(p,template),"Each palette member must be a block state");
            palette.set(0,state);
            palette.getCompoundOrEmpty(0).put("nbt",new CompoundTag());
            reject(h,()->PersonalTemplate.normalize(p,template),"Arbitrary NBT must not be accepted");
            palette.getCompoundOrEmpty(0).remove("nbt");
            palette.getCompoundOrEmpty(0).putString("Name","missing:unknown");
            reject(h,()->PersonalTemplate.normalize(p,template),"Unknown blocks must not silently become air");
            for(var block:List.of(Blocks.COMMAND_BLOCK,Blocks.WATER,Blocks.OAK_DOOR,Blocks.WHITE_BED)) {
                palette.set(0,NbtUtils.writeBlockState(block.defaultBlockState()));
                reject(h,()->PersonalTemplate.normalize(p,template),"Reject restricted blocks and incomplete pairs: "+block);
            }
            palette.set(0,NbtUtils.writeBlockState(Blocks.OAK_STAIRS.defaultBlockState()));
            palette.getCompoundOrEmpty(0).getCompoundOrEmpty("Properties").putString("facing","invalid");
            reject(h,()->PersonalTemplate.normalize(p,template),"Invalid states must not default to a different state");
        } finally { p.discard(); }
        h.succeed();
    }
}
