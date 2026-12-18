package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.block.BlockBanner;
import net.minecraft.block.BlockSign;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.BannerPattern;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;

/** Only plain, non-executable text and recognised banner patterns enter a tile entity. */
final class ImportedDecor {
    static Map<BlockPos,NBTTagCompound> read(net.minecraft.entity.player.EntityPlayerMP player,NBTTagCompound source,Map<BlockPos,IBlockState> states) {
        Map<BlockPos,NBTTagCompound> result=new HashMap<>();
        for(NBTBase item:source.getTagList("decor",10)) {
            NBTTagCompound data=(NBTTagCompound)item;
            int[] xyz=data.getIntArray("pos");
            if(xyz.length!=3||result.size()>=8192) throw invalid();
            BlockPos pos=new BlockPos(xyz[0],xyz[1],xyz[2]);
            IBlockState state=states.get(pos);
            if(state==null||result.containsKey(pos)) throw invalid();
            NBTTagCompound safe=new NBTTagCompound();
            if(state.getBlock() instanceof BlockSign) {
                safe.setString("id","minecraft:sign");
                NBTTagList lines=data.getTagList("front",8);
                for(int i=0;i<4;i++) {
                    String text=lines.getStringTagAt(i);
                    if(text.codePointCount(0,text.length())>90) throw invalid();
                    safe.setString("Text"+(i+1),ITextComponent.Serializer.componentToJson(new TextComponentString(text)));
                }
            } else if(state.getBlock() instanceof BlockBanner) {
                safe.setString("id","minecraft:banner");
                NBTTagList layers=new NBTTagList();
                for(NBTBase raw:data.getTagList("patterns",10)) {
                    NBTTagCompound layer=(NBTTagCompound)raw;
                    String id=layer.getString("pattern");
                    if(layers.tagCount()>=6||!id.startsWith("minecraft:")) throw invalid();
                    try {
                        BannerPattern pattern=BannerPattern.valueOf(id.substring(10).toUpperCase(Locale.ROOT));
                        EnumDyeColor color=EnumDyeColor.valueOf(layer.getString("color").toUpperCase(Locale.ROOT).replace("LIGHT_GRAY","SILVER"));
                        NBTTagCompound output=new NBTTagCompound();
                        output.setString("Pattern",pattern.getHashname());
                        output.setInteger("Color",color.getDyeDamage());
                        layers.appendTag(output);
                    } catch(IllegalArgumentException bad) { throw invalid(); }
                }
                if(!layers.isEmpty()) safe.setTag("Patterns",layers);
            } else throw invalid();
            result.put(pos,safe);
        }
        return result;
    }
    private static UserMessageException invalid() { return new UserMessageException("personal.invalid"); }
}
