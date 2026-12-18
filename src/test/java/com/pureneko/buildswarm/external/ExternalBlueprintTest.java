package com.pureneko.buildswarm.external;

import com.google.gson.JsonObject;
import com.pureneko.buildswarm.util.UserMessageException;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ExternalBlueprintTest {
    @TempDir Path folder;

    @Test void negativeLitematicaRegionsAndCrossWordEntries() throws Exception {
        var root=TagParser.parseTag("""
            {Version:7,Regions:{One:{Position:{x:8,y:3,z:-4},Size:{x:-22,y:1,z:1},BlockStatePalette:[
              {Name:"minecraft:air"},{Name:"a:one"},{Name:"a:two"},{Name:"a:three"},{Name:"a:four"}]},
              Two:{Position:{x:-15,y:4,z:-4},Size:{x:1,y:1,z:1},BlockStatePalette:[{Name:"a:one"}],BlockStates:[L;0L]}}}
            """);
        var one=root.getCompound("Regions").getCompound("One");
        one.putLongArray("BlockStates",new long[]{Long.MIN_VALUE,1L});
        var path=folder.resolve("house.litematic");
        NbtIo.writeCompressed(root,path);
        var result=ExternalBlueprint.read(path);
        assertEquals(2,result.regions().size());
        var region=result.regions().getFirst();
        assertArrayEquals(new int[]{-13,3,-4},region.origin());
        var ids=new ArrayList<Integer>();
        region.source().visit(new int[]{20,0,0},new int[]{21,0,0},(x,y,z,id)->ids.add(id));
        assertEquals(List.of(0,3),ids);
        one.putLongArray("BlockStates",new long[]{1});
        assertThrows(UserMessageException.class,()->ExternalBlueprint.litematica(root,"test"));
    }

    @Test void buildingGadgetsTraversesYBeforeZAndIgnoresTheBill() {
        var json=new JsonObject();
        json.addProperty("name","Portal");
        json.addProperty("requiredItems","untrusted");
        json.addProperty("statePosArrayList","""
            {startpos:{X:1,Y:-1,Z:2},endpos:{X:2,Y:0,Z:3},
             blockstatemap:[{Name:"minecraft:air"},{Name:"missing:portal"}],statelist:[I;0,0,1,0,0,0,0,0]}
            """);
        var file=ExternalBlueprint.gadgets(json.toString(),"");
        assertEquals("Portal",file.name());
        var region=file.regions().getFirst();
        var cells=new ArrayList<String>();
        region.source().visit(new int[3],new int[]{1,1,1},(x,y,z,id)->{
            if(id!=0) cells.add(x+","+y+","+z);
        });
        assertEquals(List.of("0,1,0"),cells);
        assertEquals("missing:portal",region.palette().getCompound(1).getString("Name"));
        assertThrows(UserMessageException.class,()->ExternalBlueprint.gadgets("[".repeat(128),""));
    }

    @Test void createRetainsOnlyDecorativeDataAndUsesOffhandOrientation() throws Exception {
        var root=TagParser.parseTag("""
            {size:[3,1,2],palette:[{Name:"minecraft:oak_sign"}],blocks:[
             {state:0,pos:[0,0,0],nbt:{Items:[{id:"bad"}],front_text:{messages:['{"text":"Oak","clickEvent":{"action":"run_command","value":"bad"}}','','',''],color:"red",has_glowing_text:1b}}}],
             entities:[{pos:[1.5d,0d,1d],nbt:{id:"create:super_glue",From:[-1.5d,0d,-1d],To:[1.5d,1d,1d]}},
               {nbt:{id:"minecraft:pig"}}]}
            """);
        var data=ExternalBlueprint.structure(root,"test");
        assertFalse(data.toString().contains("bad"));
        var decor=data.getList("decor",Tag.TAG_COMPOUND).getCompound(0);
        assertEquals("Oak",decor.getList("front",Tag.TAG_STRING).getString(0));
        assertTrue(decor.getBoolean("frontGlow"));
        assertEquals("red",decor.getString("frontColor"));
        assertArrayEquals(new int[]{0,0,0,2,0,1},data.getList("glue",Tag.TAG_INT_ARRAY).getIntArray(0));
        data.putString("rotation","CLOCKWISE_90");
        data.putString("mirror","FRONT_BACK");
        var region=ExternalBlueprint.create(data).regions().getFirst();
        assertEquals(2,region.span(0));
        assertEquals(3,region.span(2));
        assertEquals(1,region.x(0,0));
        assertEquals(2,region.z(0,0));
    }

    @Test void uploadedSchematicMustResolveToAFileInTheOriginalUploadDirectory() throws Exception {
        var user=Files.createDirectories(folder.resolve("schematics/uploaded/Player1"));
        var file=Files.createFile(user.resolve("桥.nbt"));
        assertEquals(file.toRealPath(),CreateBlueprintSource.resolve(folder,"Player1","桥.nbt"));
        assertThrows(IOException.class,()->CreateBlueprintSource.resolve(folder,"Player2","../Player1/桥.nbt"));
        assertThrows(IOException.class,()->CreateBlueprintSource.resolve(folder,"Player2","桥.nbt"));
        assertThrows(IOException.class,()->CreateBlueprintSource.resolve(folder,"../Player1","桥.nbt"));
    }
}
