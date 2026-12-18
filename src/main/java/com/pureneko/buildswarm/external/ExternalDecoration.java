package com.pureneko.buildswarm.external;

import com.google.gson.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;

/** Project foreign block entities onto a very small data-only vocabulary. */
final class ExternalDecoration {
    private ExternalDecoration() {}

    static CompoundTag read(CompoundTag data,int x,int y,int z) {
        var out=new CompoundTag();
        var material=ResourceLocation.tryParse(data.getCompound("Material").getString("Name"));
        if(material!=null&&material.toString().length()<=256&&!material.toString().equals("create:copycat_base")) {
            String id=data.getString("id");
            if(id.equals("create:large_water_wheel")||id.equals("create:water_wheel")) out.putString("timber",material.toString());
            else if(id.startsWith("create:copycat")) out.putString("skin",material.toString());
            else if(id.isEmpty()) {
                // Some schematic writers omit the type. The enclosing state decides which field is valid.
                out.putString("timber",material.toString());
                out.putString("skin",material.toString());
            }
        }
        if(data.contains("front_text")||data.contains("back_text")||data.contains("Text1")) {
            face(data,out,"front");
            face(data,out,"back");
        } else if(data.contains("patterns")||data.contains("Patterns")) {
            boolean legacy=!data.contains("patterns");
            var patterns=new ListTag();
            for(var entry:data.getList(legacy?"Patterns":"patterns",Tag.TAG_COMPOUND)) {
                var source=(CompoundTag)entry;
                var id=ResourceLocation.tryParse(source.getString("pattern"));
                var dye=DyeColor.byName(source.getString("color"),null);
                if(legacy) {
                    var holder=net.minecraft.world.level.block.entity.BannerPattern.byHash(source.getString("Pattern"));
                    int color=source.getInt("Color");
                    if(holder==null||holder.unwrapKey().isEmpty()||!source.contains("Color",Tag.TAG_ANY_NUMERIC)||color<0||color>15) continue;
                    id=holder.unwrapKey().orElseThrow().location();
                    dye=DyeColor.byId(color);
                }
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
        var data=source.getCompound(side+"_text");
        var lines=data.getList("messages",Tag.TAG_STRING);
        boolean legacy=side.equals("front")&&source.contains("Text1")&&lines.isEmpty();
        if(!legacy&&lines.isEmpty()) return;
        var messages=new ListTag();
        for(int i=0;i<4;i++) {
            String text=legacy?source.getString("Text"+(i+1)):lines.getString(i);
            messages.add(StringTag.valueOf(plain(text)));
        }
        result.put(side,messages);
        String color=legacy?source.getString("Color"):data.getString("color");
        // The server resolves DyeColor after the Forge registries are initialized.
        result.putString(side+"Color",color.matches("[a-z_]{1,16}")?color:"black");
        result.putBoolean(side+"Glow",legacy?source.getBoolean("GlowingText"):data.getBoolean("has_glowing_text"));
    }

    // Never resolve components, commands, selectors, scoreboards or attached events.
    static String plain(String line) {
        if(line.isBlank()||line.length()>4096) return "";
        var result=new StringBuilder();
        try { literal(JsonParser.parseString(line),result,0); }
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
    static void glue(ListTag result,CompoundTag entity,ListTag pos,int dx,int dy,int dz) {
        if(!"create:super_glue".equals(entity.getString("id"))) return;
        var from=entity.getList("From",Tag.TAG_DOUBLE);
        var to=entity.getList("To",Tag.TAG_DOUBLE);
        if(pos.size()!=3||from.size()!=3||to.size()!=3) return;
        int[] box=new int[6],shift={dx,dy,dz};
        for(int i=0;i<3;i++) {
            double a=pos.getDouble(i)+from.getDouble(i)+shift[i];
            double b=pos.getDouble(i)+to.getDouble(i)+shift[i];
            if(!Double.isFinite(a)||!Double.isFinite(b)||a<0||b>32_000_000||a>=b
                ||Math.abs(a-Math.rint(a))>0.0001||Math.abs(b-Math.rint(b))>0.0001) return;
            box[i]=(int)Math.rint(a);
            box[i+3]=(int)Math.rint(b)-1;
            if(box[i]>box[i+3]) return;
        }
        result.add(new IntArrayTag(box));
    }
}
