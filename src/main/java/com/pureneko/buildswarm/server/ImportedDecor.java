package com.pureneko.buildswarm.server;

import java.util.*;
import com.pureneko.buildswarm.util.UserMessageException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Build fresh payloads rather than loading any source block entity. */
final class ImportedDecor {
    static Map<BlockPos,CompoundTag> read(ServerPlayer player,CompoundTag source,Map<BlockPos,BlockState> states) {
        var result=new HashMap<BlockPos,CompoundTag>();
        for(var item:source.getListOrEmpty("decor")) {
            if(!(item instanceof CompoundTag data)) throw invalid();
            var xyz=data.getIntArray("pos").orElseGet(()->new int[0]);
            if(xyz.length!=3||result.size()>=8192) throw invalid();
            var pos=new BlockPos(xyz[0],xyz[1],xyz[2]);
            var state=states.get(pos);
            if(state==null||result.containsKey(pos)) throw invalid();
            var safe=new CompoundTag();
            if(state.getBlock() instanceof SignBlock) {
                safe.putString("id",state.getBlock() instanceof CeilingHangingSignBlock||state.getBlock() instanceof WallHangingSignBlock?"minecraft:hanging_sign":"minecraft:sign");
                for(String side:List.of("front","back")) {
                    var lines=data.getListOrEmpty(side);
                    var texts=new ListTag();
                    for(int i=0;i<4;i++) {
                        String s=i<lines.size()?lines.getStringOr(i, ""):"";
                        if(s.codePointCount(0,s.length())>90) throw invalid();
                        texts.add(StringTag.valueOf(s));
                    }
                    var face=new CompoundTag();
                    face.put("messages",texts);
                    face.putString("color",DyeColor.byName(data.getStringOr(side+"Color", ""),DyeColor.BLACK).getName());
                    face.putBoolean("has_glowing_text",data.getBooleanOr(side+"Glow", false));
                    safe.put(side+"_text",face);
                }
            } else if(state.getBlock() instanceof AbstractBannerBlock) {
                safe.putString("id","minecraft:banner");
                var layers=new ListTag();
                for(var raw:data.getListOrEmpty("patterns")) {
                    if(!(raw instanceof CompoundTag layer)) throw invalid();
                    var id=Identifier.tryParse(layer.getStringOr("pattern", ""));
                    if(layers.size()>=6||id==null||!player.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN).containsKey(id))
                        throw invalid();
                    var pattern=new CompoundTag();
                    pattern.putString("pattern",id.toString());
                    pattern.putString("color",DyeColor.byName(layer.getStringOr("color", ""),DyeColor.WHITE).getName());
                    layers.add(pattern);
                }
                if(!layers.isEmpty()) safe.put("patterns",layers);
            } else throw invalid();
            result.put(pos,safe);
        }
        return result;
    }
    private static UserMessageException invalid() { return new UserMessageException("personal.invalid"); }
}
