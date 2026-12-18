package com.pureneko.buildswarm.external;

import com.google.gson.*;
import lombok.var;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.BannerPattern;
import net.minecraftforge.common.util.Constants.NBT;

/** Project foreign block entities onto a very small data-only vocabulary. */
final class ExternalDecoration {
    private ExternalDecoration() {}

    static NBTTagCompound read(NBTTagCompound data,int x,int y,int z) {
        var out=new NBTTagCompound();
        if(data.hasKey("front_text")||data.hasKey("back_text")||data.hasKey("Text1")) {
            face(data,out,"front");
            face(data,out,"back");
        } else if(data.hasKey("patterns")||data.hasKey("Patterns")) {
            boolean legacy=!data.hasKey("patterns");
            var patterns=new NBTTagList();
            for(var entry:data.getTagList(legacy?"Patterns":"patterns",NBT.TAG_COMPOUND)) {
                var source=(NBTTagCompound)entry;
                String id=source.getString(legacy?"Pattern":"pattern").replaceFirst("^minecraft:","");
                String dye=source.getString("color");
                if(legacy) {
                    int color=source.getInteger("Color");
                    if(!source.hasKey("Color",99)||color<0||color>15) continue;
                    dye=EnumDyeColor.byMetadata(color).getName();
                }
                for(BannerPattern pattern:BannerPattern.values()) {
                    if(!pattern.getHashname().equals(id)&&!pattern.name().equalsIgnoreCase(id)) continue;
                    var layer=new NBTTagCompound();
                    layer.setString("pattern","minecraft:"+pattern.name().toLowerCase(java.util.Locale.ROOT));
                    layer.setString("color",dye);
                    patterns.appendTag(layer);
                    break;
                }
                if(patterns.tagCount()==6) break;
            }
            if(!patterns.isEmpty()) out.setTag("patterns",patterns);
        }
        if(!out.isEmpty()) out.setIntArray("pos",new int[]{x,y,z});
        return out;
    }

    private static void face(NBTTagCompound source,NBTTagCompound result,String side) {
        var data=source.getCompoundTag(side+"_text");
        var lines=data.getTagList("messages",NBT.TAG_STRING);
        boolean legacy=side.equals("front")&&source.hasKey("Text1")&&lines.isEmpty();
        if(!legacy&&lines.isEmpty()) return;
        var messages=new NBTTagList();
        for(int i=0;i<4;i++) {
            String text=legacy?source.getString("Text"+(i+1)):lines.getStringTagAt(i);
            messages.appendTag(new NBTTagString(plain(text)));
        }
        result.setTag(side,messages);
        String color=legacy?source.getString("Color"):data.getString("color");
        // The server resolves DyeColor after the Forge registries are initialized.
        result.setString(side+"Color",color.matches("[a-z_]{1,16}")?color:"black");
        result.setBoolean(side+"Glow",legacy?source.getBoolean("GlowingText"):data.getBoolean("has_glowing_text"));
    }

    // Never resolve components, commands, selectors, scoreboards or attached events.
    static String plain(String line) {
        if(line.trim().isEmpty()||line.length()>4096) return "";
        var result=new StringBuilder();
        try { literal(new JsonParser().parse(line),result,0); }
        catch(JsonParseException badJson) { result.append(line); }
        var cleaned=new StringBuilder();
        result.codePoints().filter(c->c!='§'&&!Character.isISOControl(c)&&Character.getType(c)!=Character.FORMAT
            &&Character.getType(c)!=Character.SURROGATE).limit(90).forEach(cleaned::appendCodePoint);
        if(cleaned.length()>90) cleaned.setLength(Character.isHighSurrogate(cleaned.charAt(89))?89:90);
        return cleaned.toString();
    }

    private static void literal(JsonElement element,StringBuilder out,int depth) {
        if(element==null||depth>16||out.length()>=180) return;
        if(element.isJsonPrimitive()) out.append(element.getAsString());
        else if(element.isJsonArray()) {
            for(var part:element.getAsJsonArray()) literal(part,out,depth+1);
        } else if(element.isJsonObject()) {
            var obj=element.getAsJsonObject();
            literal(obj.get("text"),out,depth+1);
            literal(obj.get("extra"),out,depth+1);
        }
    }

    /** Create stores a fractional entity origin and two relative corners. The upper corner is exclusive. */
    static void glue(NBTTagList result,NBTTagCompound entity,NBTTagList pos,int dx,int dy,int dz) {
        if(!"create:super_glue".equals(entity.getString("id"))) return;
        var from=entity.getTagList("From",NBT.TAG_DOUBLE);
        var to=entity.getTagList("To",NBT.TAG_DOUBLE);
        if(pos.tagCount()!=3||from.tagCount()!=3||to.tagCount()!=3) return;
        int[] box=new int[6],shift={dx,dy,dz};
        for(int i=0;i<3;i++) {
            double a=pos.getDoubleAt(i)+from.getDoubleAt(i)+shift[i];
            double b=pos.getDoubleAt(i)+to.getDoubleAt(i)+shift[i];
            if(!Double.isFinite(a)||!Double.isFinite(b)||a<0||b>32_000_000||a>=b
                ||Math.abs(a-Math.rint(a))>0.0001||Math.abs(b-Math.rint(b))>0.0001) return;
            box[i]=(int)Math.rint(a);
            box[i+3]=(int)Math.rint(b)-1;
            if(box[i]>box[i+3]) return;
        }
        result.appendTag(new NBTTagIntArray(box));
    }
}
