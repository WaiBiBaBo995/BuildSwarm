package com.pureneko.buildswarm.external;

import com.google.gson.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;

/** Project foreign block entities onto a very small data-only vocabulary. */
final class ExternalDecoration {
    private ExternalDecoration() {}

    static CompoundTag read(CompoundTag data,int x,int y,int z) {
        var out=new CompoundTag();
        if(data.contains("front_text")||data.contains("back_text")||data.contains("Text1")) {
            face(data,out,"front");
            face(data,out,"back");
        } else if(data.contains("patterns")) {
            var patterns=new ListTag();
            for(var entry:data.getListOrEmpty("patterns")) {
                if(!(entry instanceof CompoundTag source)) continue;
                var id=Identifier.tryParse(source.getStringOr("pattern", ""));
                var dye=DyeColor.byName(source.getStringOr("color", ""),null);
                if(id==null||id.toString().length()>256||dye==null) continue;
                var layer=new CompoundTag();
                layer.putString("pattern",id.toString());
                layer.putString("color",dye.getName());
                patterns.add(layer);
                if(patterns.size()==6) break;
            }
            if(!patterns.isEmpty()) out.put("patterns",patterns);
        }
        if(!out.isEmpty()) out.putIntArray("pos",new int[]{x,y,z});
        return out;
    }

    private static void face(CompoundTag source,CompoundTag result,String side) {
        var data=source.getCompoundOrEmpty(side+"_text");
        var lines=data.getListOrEmpty("messages");
        boolean legacy=side.equals("front")&&source.contains("Text1")&&lines.isEmpty();
        if(!legacy&&lines.isEmpty()) return;
        var messages=new ListTag();
        for(int i=0;i<4;i++) {
            String text=legacy?plain(source.getStringOr("Text"+(i+1), "")):i<lines.size()?plain(lines.get(i)):"";
            messages.add(StringTag.valueOf(text));
        }
        result.put(side,messages);
        String color=legacy?source.getStringOr("Color", ""):data.getStringOr("color", "");
        result.putString(side+"Color",DyeColor.byName(color,DyeColor.BLACK).getName());
        result.putBoolean(side+"Glow",legacy?source.getBooleanOr("GlowingText", false):data.getBooleanOr("has_glowing_text", false));
    }

    // Never resolve components, commands, selectors, scoreboards or attached events.
    // Modern structure files encode components directly as NBT, older files use JSON strings.
    private static String plain(Tag value) {
        if(value instanceof StringTag text) return plain(text.value());
        var result=new StringBuilder();
        literal(value,result,0);
        return clean(result);
    }

    private static void literal(Tag value,StringBuilder out,int depth) {
        if(value==null||depth>16||out.length()>=180) return;
        if(value instanceof StringTag text) out.append(text.value());
        else if(value instanceof ListTag list) {
            for(var part:list) literal(part,out,depth+1);
        } else if(value instanceof CompoundTag obj) {
            literal(obj.get("text"),out,depth+1);
            literal(obj.get("extra"),out,depth+1);
        }
    }

    static String plain(String line) {
        if(line.isBlank()||line.length()>4096) return "";
        var result=new StringBuilder();
        char first=line.stripLeading().charAt(0);
        if(first=='{'||first=='['||first=='"') {
            try { literal(JsonParser.parseString(line),result,0); }
            catch(JsonParseException badJson) { result.append(line); }
        } else result.append(line);
        return clean(result);
    }

    private static String clean(StringBuilder result) {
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
}
