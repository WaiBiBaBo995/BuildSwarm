package com.pureneko.buildswarm.server;

import java.util.*;
import com.pureneko.buildswarm.data.Cell;
import com.pureneko.buildswarm.util.UserMessageException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Build fresh payloads rather than loading any source block entity. */
final class ImportedDecor {
    static boolean copycat(BlockState state) {
        if(!state.hasBlockEntity()) return false;
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("create")&&(id.getPath().equals("copycat_panel")||id.getPath().equals("copycat_step"));
    }

    static boolean skinMatches(ServerLevel level,Cell cell) {
        if(!level.getBlockState(cell.pos()).is(cell.state().getBlock())) return false;
        var be=level.getBlockEntity(cell.pos());
        if(be==null) return false;
        var actual=be.saveWithFullMetadata();
        var expected=cell.nbt();
        if(expected==null||!expected.contains("Material"))
            return ItemStack.of(actual.getCompound("Item")).isEmpty()
                &&"create:copycat_base".equals(actual.getCompound("Material").getString("Name"));
        return expected.getCompound("Material").equals(actual.getCompound("Material"))
            &&expected.getCompound("Item").equals(actual.getCompound("Item"));
    }

    // Forge Create 6.0.8 drops the saved item in onRemove but does not implement Clearable.
    // Empty its local item before removing the host block; the ledger pays the refund once.
    static void clearSkin(ServerLevel level,BlockPos pos) {
        var be=level.getBlockEntity(pos);
        if(be==null||!copycat(be.getBlockState())) return;
        var tag=be.saveWithFullMetadata();
        tag.remove("Item");
        be.load(tag);
    }

    // Create validates both fields when loading the entity. Use the same material rule here
    // so unsupported skins never enter the bill. The input can supply only a registry key.
    private static final class CreateSkin {
        static boolean write(ServerPlayer player,BlockState state,Block skin,CompoundTag safe) {
            if(!(state.getBlock() instanceof com.simibubi.create.content.decoration.copycat.CopycatBlock block)) return false;
            var item=new ItemStack(skin);
            var accepted=block.getAcceptedBlockState(player.serverLevel(),player.blockPosition(),item,null);
            if(accepted==null||!accepted.is(skin)) return false;
            safe.putString("id",BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(block.getBlockEntityType()).toString());
            safe.put("Material",NbtUtils.writeBlockState(accepted));
            safe.put("Item",item.save(new CompoundTag()));
            return true;
        }

    }

    static Map<BlockPos,CompoundTag> read(ServerPlayer player,CompoundTag source,Map<BlockPos,BlockState> states) {
        var result=new HashMap<BlockPos,CompoundTag>();
        for(var item:source.getList("decor",Tag.TAG_COMPOUND)) {
            var data=(CompoundTag)item;
            var xyz=data.getIntArray("pos");
            if(xyz.length!=3||result.size()>=8192) throw invalid();
            var pos=new BlockPos(xyz[0],xyz[1],xyz[2]);
            var state=states.get(pos);
            if(state==null||result.containsKey(pos)) throw invalid();
            var safe=new CompoundTag();
            var blockId=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            if(blockId.equals("create:large_water_wheel")&&data.contains("timber")) continue;
            if(copycat(state)&&data.contains("skin")) {
                var id=ResourceLocation.tryParse(data.getString("skin"));
                if(id==null||id.toString().length()>256) throw invalid();
                var skin=BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(ImportedDecor::invalid);
                var material=skin.defaultBlockState();
                if(material.hasBlockEntity()||!com.pureneko.buildswarm.external.ImportableBlock.ordinary(material)
                    ||skin.asItem()==net.minecraft.world.item.Items.AIR||!skin.isEnabled(player.serverLevel().enabledFeatures())
                    ||!CreateSkin.write(player,state,skin,safe))
                    continue;
            } else if(state.getBlock() instanceof SignBlock) {
                safe.putString("id",state.getBlock() instanceof CeilingHangingSignBlock||state.getBlock() instanceof WallHangingSignBlock?"minecraft:hanging_sign":"minecraft:sign");
                for(String side:List.of("front","back")) {
                    var lines=data.getList(side,Tag.TAG_STRING);
                    var texts=new ListTag();
                    for(int i=0;i<4;i++) {
                        String s=i<lines.size()?lines.getString(i):"";
                        if(s.codePointCount(0,s.length())>90) throw invalid();
                        texts.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(s))));
                    }
                    var face=new CompoundTag();
                    face.put("messages",texts);
                    face.putString("color",DyeColor.byName(data.getString(side+"Color"),DyeColor.BLACK).getName());
                    face.putBoolean("has_glowing_text",data.getBoolean(side+"Glow"));
                    safe.put(side+"_text",face);
                }
            } else if(state.getBlock() instanceof AbstractBannerBlock) {
                safe.putString("id","minecraft:banner");
                var layers=new ListTag();
                for(var raw:data.getList("patterns",Tag.TAG_COMPOUND)) {
                    var layer=(CompoundTag)raw;
                    var id=ResourceLocation.tryParse(layer.getString("pattern"));
                    if(layers.size()>=6||id==null||!BuiltInRegistries.BANNER_PATTERN.containsKey(id))
                        throw invalid();
                    var pattern=new CompoundTag();
                    pattern.putString("Pattern",BuiltInRegistries.BANNER_PATTERN.get(id).getHashname());
                    pattern.putInt("Color",DyeColor.byName(layer.getString("color"),DyeColor.WHITE).getId());
                    layers.add(pattern);
                }
                if(!layers.isEmpty()) safe.put("Patterns",layers);
            } else throw invalid();
            result.put(pos,safe);
        }
        return result;
    }
    private static UserMessageException invalid() { return new UserMessageException("personal.invalid"); }
}
