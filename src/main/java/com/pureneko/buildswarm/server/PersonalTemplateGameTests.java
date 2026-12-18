package com.pureneko.buildswarm.server;

import com.mojang.authlib.GameProfile;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.*;

@GameTestHolder(BuildSwarm.ID)
@PrefixGameTestTemplate(false)
public final class PersonalTemplateGameTests {
    private static ServerPlayer player(GameTestHelper h) {
        var player=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"blueprint-test"));
        player.setItemSlot(EquipmentSlot.MAINHAND,BuildSwarm.RAY.get().getDefaultInstance());
        return player;
    }

    private static CompoundTag store(ServerPlayer player,Definition... parts) {
        var entries=new ListTag();
        for(var part:parts) entries.add(part.save(player.level().registryAccess()));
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

    @GameTest(template="empty")
    public static void oldMachineBlueprintsRequireCompleteLocalLayouts(GameTestHelper h) {
        var id=ResourceLocation.tryParse("immersiveengineering:cloche");
        if(!IEDummyAdapter.isDummy(id)) { h.succeed(); return; }
        var p=player(h);
        try {
            var first=new Assembly(id,BlockPos.ZERO,Direction.NORTH,false,Optional.empty());
            var second=new Assembly(id,BlockPos.ZERO.east(),Direction.EAST,false,Optional.empty());
            var a=IEDummyAdapter.preview(first);
            var b=IEDummyAdapter.preview(second);
            var dirty=new CompoundTag();
            dirty.putInt("dummy",42);
            dirty.putString("Items","untrusted");
            var mixed=new ArrayList<Cell>();
            mixed.add(new Cell(BlockPos.ZERO.south(),Blocks.STONE.defaultBlockState(),null));
            for(int i=2;i>=0;i--) for(var cells:List.of(a,b)) {
                var c=cells.get(i);
                mixed.add(new Cell(c.pos(),c.state(),dirty));
            }
            var original=store(p,ordinary(mixed));
            var parts=BlueprintService.read(p);
            var costs=parts.stream().flatMap(d->d.materials().stream()).toList();
            h.assertTrue(parts.size()==3&&parts.stream().flatMap(d->d.cells().stream()).noneMatch(c->c.nbt()!=null)
                &&costs.stream().filter(m->m.id().equals(id.toString())).mapToInt(Material::count).sum()==2
                &&costs.stream().filter(m->m.id().equals("minecraft:stone")).mapToInt(Material::count).sum()==1,
                "Resolve each adjacent device and the remaining blocks at local prices without copying NBT");
            var personal=PersonalTemplate.capture(p);
            h.assertTrue(PersonalTemplate.resolve(p,personal).size()==3&&original.equals(GunData.blueprint(p.getMainHandItem())),
                "Migrating a mixed capture for sharing must leave the original tool untouched");

            store(p,ordinary(a.subList(0,2)));
            reject(h,()->BlueprintService.read(p),"A partial old tool record cannot be built");
            store(p,new Definition(BlueprintService.ORDINARY,"blueprint",a,List.of(),true,false,List.of(second)));
            reject(h,()->BlueprintService.read(p),"An explicit wrong machine reference cannot be repaired from cells");

            var palette=new ListTag();
            palette.add(NbtUtils.writeBlockState(a.get(0).state()));
            palette.add(NbtUtils.writeBlockState(a.get(1).state()));
            var raw=new CompoundTag();
            raw.put("palette",palette);
            var list=new ListTag();
            list.add(raw);
            var old=new CompoundTag();
            old.put("Parts",list);
            var external=new CompoundTag();
            external.put("External",raw);
            raw.putIntArray("blocks",new int[]{0,0,0,0,0,1,0,1});
            reject(h,()->PersonalTemplate.resolve(p,old),"A single slave does not complete a cloche");
            reject(h,()->PersonalTemplate.resolve(p,external),"External imports must also reject clipped devices");
            raw.putIntArray("blocks",new int[]{0,0,0,0,0,1,0,1,0,2,0,1});
            palette.set(1,NbtUtils.writeBlockState(b.get(1).state()));
            reject(h,()->PersonalTemplate.resolve(p,old),"An incorrect slave facing is not a complete machine");
            reject(h,()->PersonalTemplate.resolve(p,external),"External matching must check the facing");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="empty")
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
                palette.add(NbtUtils.writeBlockState(state));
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
            var restored=Definition.load(parts.get(0).save(p.level().registryAccess()),p.level().registryAccess());
            h.assertTrue(restored.equals(parts.get(0)),"Preview cells survive transport");
            palette.set(0,NbtUtils.writeBlockState(Blocks.COMMAND_BLOCK.defaultBlockState()));
            reject(h,()->PersonalTemplate.resolve(p,tag),"Command blocks cannot be imported");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="empty")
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
            h.assertTrue(result.size()==2&&result.get(0).cells().equals(basin.cells())
                &&result.get(0).materials().equals(basin.materials()),"A trusted water basin keeps the server recipe and water");
            var blocks=result.get(result.size()-1);
            h.assertTrue(!blocks.allowSpecial()&&blocks.cells().get(0).nbt()==null&&blocks.materials().size()==2
                &&blocks.materials().get(blocks.materials().size()-1).count()==4,"Ordinary blocks are sanitized and priced from states");
            h.assertTrue(GunData.blueprint(p.getMainHandItem()).equals(original),"Saving or importing never replaces the held blueprint");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="empty")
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
            catalog.put(id,new Definition(id,"",com.google.common.collect.Lists.reverse(cells),cost,true,false));
            var resolved=PersonalTemplate.resolve(p,template).get(0);
            h.assertTrue(new HashSet<>(resolved.cells()).equals(new HashSet<>(rotated))&&resolved.materials().equals(cost),
                "Rotations and offsets survive a palette reorder and a changed server recipe");
            catalog.put(id,new Definition(id,"",List.of(cells.get(0)),cost,true,false));
            reject(h,()->PersonalTemplate.resolve(p,template),"Same ID with a different shape must fail");
            catalog.remove(id);
            reject(h,()->PersonalTemplate.resolve(p,template),"Missing source must fail");
        } finally {
            StructureCatalog.ALL=original;
            p.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty")
    public static void personalImportsRejectUntrustedFieldsAndGeometry(GameTestHelper h) {
        var p=player(h);
        try {
            PersonalTemplate.checkBatch(8,64);
            reject(h,()->PersonalTemplate.checkBatch(9,64),"Batch limits include all separately refundable parts");
            reject(h,()->PersonalTemplate.checkBatch(513,1),"Too many parts in one template");
            store(p,ordinary(List.of(new Cell(BlockPos.ZERO,Blocks.STONE.defaultBlockState(),null))));
            var template=PersonalTemplate.capture(p);
            var entries=template.getList("Parts",Tag.TAG_COMPOUND);
            var tag=entries.getCompound(0);
            entries.add(tag.copy());
            reject(h,()->PersonalTemplate.normalize(p,template),"Parts must not overlap");
            entries.remove(1);
            tag.putIntArray("blocks",new int[]{Config.MAX_AXIS.get(),0,0,0});
            reject(h,()->PersonalTemplate.normalize(p,template),"Axis limits must apply before import");
            tag.putIntArray("blocks",new int[]{0,0,0,0});
            tag.putBoolean("allowSpecial",true);
            reject(h,()->PersonalTemplate.normalize(p,template),"Clients cannot grant permissions");
            tag.remove("allowSpecial");
            var palette=tag.getList("palette",Tag.TAG_COMPOUND);
            palette.getCompound(0).put("nbt",new CompoundTag());
            reject(h,()->PersonalTemplate.normalize(p,template),"Arbitrary NBT must not be accepted");
            palette.getCompound(0).remove("nbt");
            palette.getCompound(0).putString("Name","missing:unknown");
            reject(h,()->PersonalTemplate.normalize(p,template),"Unknown blocks must not silently become air");
            for(var block:List.of(Blocks.COMMAND_BLOCK,Blocks.WATER,Blocks.OAK_DOOR,Blocks.WHITE_BED)) {
                palette.set(0,NbtUtils.writeBlockState(block.defaultBlockState()));
                reject(h,()->PersonalTemplate.normalize(p,template),"Reject restricted blocks and incomplete pairs: "+block);
            }
            palette.set(0,NbtUtils.writeBlockState(Blocks.OAK_STAIRS.defaultBlockState()));
            palette.getCompound(0).getCompound("Properties").putString("facing","invalid");
            reject(h,()->PersonalTemplate.normalize(p,template),"Invalid states must not default to a different state");
        } finally { p.discard(); }
        h.succeed();
    }
}
