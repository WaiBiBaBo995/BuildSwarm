package com.pureneko.buildswarm.external;

import com.google.gson.JsonObject;
import com.pureneko.buildswarm.util.UserMessageException;
import java.nio.file.*;
import java.util.*;
import lombok.var;
import net.minecraft.nbt.*;
import net.minecraftforge.common.util.Constants.NBT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ExternalBlueprintTest {
    @TempDir Path folder;

    @Test void negativeLitematicaRegionsAndCrossWordEntries() throws Exception {
        var root=JsonToNBT.getTagFromJson("{Version:7,Regions:{One:{Position:{x:8,y:3,z:-4},Size:{x:-22,y:1,z:1},BlockStatePalette:[              {Name:\"minecraft:air\"},{Name:\"a:one\"},{Name:\"a:two\"},{Name:\"a:three\"},{Name:\"a:four\"}]},              Two:{Position:{x:-15,y:4,z:-4},Size:{x:1,y:1,z:1},BlockStatePalette:[{Name:\"a:one\"}],BlockStates:[L;0L]}}}");
        var one=root.getCompoundTag("Regions").getCompoundTag("One");
        one.setTag("BlockStates",new NBTTagLongArray(new long[]{Long.MIN_VALUE,1L}));
        var path=folder.resolve("house.litematic");
        CompressedStreamTools.writeCompressed(root,Files.newOutputStream(path));
        var result=ExternalBlueprint.read(path);
        assertEquals(2,result.regions().size());
        var region=result.regions().get(0);
        assertArrayEquals(new int[]{-13,3,-4},region.origin());
        var ids=new ArrayList<Integer>();
        region.source().visit(new int[]{20,0,0},new int[]{21,0,0},(x,y,z,id)->ids.add(id));
        assertEquals(Arrays.asList(0,3),ids);
        one.setTag("BlockStates",new NBTTagLongArray(new long[]{1}));
        assertThrows(UserMessageException.class,()->ExternalBlueprint.litematica(root,"test"));
    }

    @Test void buildingGadgetsTraversesYBeforeZAndIgnoresTheBill() {
        var json=new JsonObject();
        json.addProperty("name","Portal");
        json.addProperty("requiredItems","untrusted");
        json.addProperty("statePosArrayList","{startpos:{X:1,Y:-1,Z:2},endpos:{X:2,Y:0,Z:3},             blockstatemap:[{Name:\"minecraft:air\"},{Name:\"missing:portal\"}],statelist:[I;0,0,1,0,0,0,0,0]}");
        var file=ExternalBlueprint.gadgets(json.toString(),"");
        assertEquals("Portal",file.name());
        var region=file.regions().get(0);
        var cells=new ArrayList<String>();
        region.source().visit(new int[3],new int[]{1,1,1},(x,y,z,id)->{
            if(id!=0) cells.add(x+","+y+","+z);
        });
        assertEquals(Arrays.asList("0,1,0"),cells);
        assertEquals("missing:portal",region.palette().getCompoundTagAt(1).getString("Name"));
        assertThrows(UserMessageException.class,()->ExternalBlueprint.gadgets(new String(new char[128]).replace((char)0,'['),""));
    }

    @Test void createRetainsOnlyDecorativeDataAndUsesOffhandOrientation() throws Exception {
        var root=JsonToNBT.getTagFromJson("{size:[3,1,2],palette:[{Name:\"minecraft:oak_sign\"}],blocks:[             {state:0,pos:[0,0,0],nbt:{Items:[{id:\"bad\"}],front_text:{messages:[\"{\\\"text\\\":\\\"Oak\\\",\\\"clickEvent\\\":{\\\"action\\\":\\\"run_command\\\",\\\"value\\\":\\\"bad\\\"}}\",\"\",\"\",\"\"],color:\"red\",has_glowing_text:1b}}}],             entities:[{pos:[1.5d,0d,1d],nbt:{id:\"create:super_glue\",From:[-1.5d,0d,-1d],To:[1.5d,1d,1d]}},               {nbt:{id:\"minecraft:pig\"}}]}");
        var data=ExternalBlueprint.structure(root,"test");
        assertFalse(data.toString().contains("bad"));
        var decor=data.getTagList("decor",NBT.TAG_COMPOUND).getCompoundTagAt(0);
        assertEquals("Oak",decor.getTagList("front",NBT.TAG_STRING).getStringTagAt(0));
        assertTrue(decor.getBoolean("frontGlow"));
        assertEquals("red",decor.getString("frontColor"));
        assertArrayEquals(new int[]{0,0,0,2,0,1},data.getTagList("glue",NBT.TAG_INT_ARRAY).getIntArrayAt(0));
        data.setString("rotation","CLOCKWISE_90");
        data.setString("mirror","FRONT_BACK");
        var region=ExternalBlueprint.create(data).regions().get(0);
        assertEquals(2,region.span(0));
        assertEquals(3,region.span(2));
        assertEquals(1,region.x(0,0));
        assertEquals(2,region.z(0,0));
    }

}
