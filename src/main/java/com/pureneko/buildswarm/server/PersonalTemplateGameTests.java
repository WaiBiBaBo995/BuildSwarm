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
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.fabricmc.fabric.api.entity.FakePlayer;

public final class PersonalTemplateGameTests {
    private static ServerPlayer player(GameTestHelper h) {
        var player=FakePlayer.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"blueprint-test"));
        player.setItemSlot(EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(BuildSwarm.RAY));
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

    public static void externalSectionsKeepPairsAndSanitizeSignText(GameTestHelper h) {
        var p=player(h);
        try {
            var tag=new CompoundTag();
            var data=new CompoundTag();
            tag.put("External",data);
            var palette=new ListTag();
            var left=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE,net.minecraft.world.level.block.state.properties.ChestType.LEFT);
            var right=left.setValue(ChestBlock.TYPE,net.minecraft.world.level.block.state.properties.ChestType.RIGHT);
            var dir=ChestBlock.getConnectedDirection(left);
            int border=Config.MAX_AXIS.get();
            var a=new BlockPos(dir.getStepX()>0?border-1:border,0,0);
            var b=a.relative(dir);
            for(var state:List.of(Blocks.STONE.defaultBlockState(),left,right,Blocks.OAK_SIGN.defaultBlockState()))
                palette.add(com.pureneko.buildswarm.data.Voxels.writeState(state));
            data.put("palette",palette);
            data.putIntArray("blocks",new int[]{0,0,0,0, a.getX(),0,a.getZ(),1, b.getX(),0,b.getZ(),2, 0,1,0,3});
            var messages=new ListTag();
            messages.add(StringTag.valueOf("Hello"));
            var sign=new CompoundTag();
            sign.putIntArray("pos",new int[]{0,1,0});
            sign.put("front",messages);
            sign.putString("Command","never");
            var decor=new ListTag(); decor.add(sign);
            data.put("decor",decor);
            var parts=PersonalTemplate.resolve(p,tag);
            h.assertTrue(parts.size()==2&&Placement.sectional(parts),"Two sections expected");
            h.assertTrue(parts.stream().anyMatch(d->d.cells().stream().filter(c->c.state().is(Blocks.CHEST)).count()==2),"No split pair");
            var shown=parts.stream().flatMap(d->d.cells().stream()).filter(c->c.nbt()!=null).findFirst().orElseThrow().nbt();
            h.assertTrue(shown.toString().contains("Hello")&&!shown.toString().contains("never"),"Only plain text survives");
            var restored=Definition.load(parts.getFirst().save(p.registryAccess()),p.registryAccess());
            h.assertTrue(restored.equals(parts.getFirst()),"Preview cells survive transport");
            palette.set(0,com.pureneko.buildswarm.data.Voxels.writeState(Blocks.COMMAND_BLOCK.defaultBlockState()));
            reject(h,()->PersonalTemplate.resolve(p,tag),"Command blocks cannot be imported");
        } finally { p.discard(); }
        h.succeed();
    }

    public static void externalDecorLoadsIntoVanillaEntities(GameTestHelper h) {
        var p=player(h);
        var level=h.getLevel();
        var base=h.absolutePos(new BlockPos(2,1,2));
        try {
            var template=TagParser.parseCompoundFully("""
                {External:{
                    blocks:[I; 0,0,0,0, 1,0,0,0, 0,1,0,1, 1,1,0,2],
                    decor:[
                        {pos:[I;0,1,0],front:["Hello"],frontColor:"red",frontGlow:1b,back:["Back"],Command:"forbidden"},
                        {pos:[I;1,1,0],patterns:[{pattern:"minecraft:cross",color:"blue"}],Items:[{id:"bad"}]}
                    ]
                }}
                """);
            var palette=new ListTag();
            for(var block:List.of(Blocks.STONE,Blocks.OAK_SIGN,Blocks.BANNER.white()))
                palette.add(com.pureneko.buildswarm.data.Voxels.writeState(block.defaultBlockState()));
            template.getCompoundOrEmpty("External").put("palette",palette);
            var parts=PersonalTemplate.resolve(p,template);
            h.assertTrue(parts.size()==1&&parts.getFirst().materials().size()==3,"Reprice all imported blocks");
            for(var cell:parts.getFirst().cells())
                WorldSafety.place(level,new Cell(base.offset(cell.pos()),cell.state(),cell.nbt()));
            var sign=(SignBlockEntity)level.getBlockEntity(base.above());
            h.assertTrue(sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.FRONT).getMessages(false).getFirst().getString().equals("Hello")
                &&sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.FRONT).getColor()==DyeColor.RED&&sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.FRONT).hasGlowingText()
                &&sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.BACK).getMessages(false).getFirst().getString().equals("Back"),"Keep sign faces, color and glow");
            var banner=(BannerBlockEntity)level.getBlockEntity(base.above().east());
            var layers=banner.getPatterns().layers();
            h.assertTrue(layers.size()==1&&layers.getFirst().color()==DyeColor.BLUE,"Keep a validated banner pattern");
        } catch(com.mojang.brigadier.exceptions.CommandSyntaxException ex) {
            throw new IllegalStateException(ex);
        } finally {
            for(var pos:BlockPos.betweenClosed(base,base.above().east())) level.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
            p.discard();
        }
        h.succeed();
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
            for(var block:List.of(Blocks.COMMAND_BLOCK,Blocks.WATER,Blocks.OAK_DOOR,Blocks.BED.white())) {
                palette.set(0,com.pureneko.buildswarm.data.Voxels.writeState(block.defaultBlockState()));
                reject(h,()->PersonalTemplate.normalize(p,template),"Reject restricted blocks and incomplete pairs: "+block);
            }
            palette.set(0,com.pureneko.buildswarm.data.Voxels.writeState(Blocks.OAK_STAIRS.defaultBlockState()));
            palette.getCompoundOrEmpty(0).getCompoundOrEmpty("Properties").putString("facing","invalid");
            reject(h,()->PersonalTemplate.normalize(p,template),"Invalid states must not default to a different state");
        } finally { p.discard(); }
        h.succeed();
    }
}
