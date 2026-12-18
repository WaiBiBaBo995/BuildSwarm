package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.external.ExternalBlueprint.Region;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.Arrays;
import lombok.var;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExternalSelectionTest {
    // Deliberately invalid IDs exercise the missing-block path without a running client registry.
    private static Region layer(String type,int height) {
        var state=new NBTTagCompound();
        state.setString("Name",type);
        var palette=new NBTTagList();
        palette.appendTag(state);
        return new Region("row",new int[]{-4,height,0},new int[]{3,1,1},palette,(lo,hi,emit)->{
            for(int x=lo[0];x<=hi[0];x++) emit.accept(x,0,0,0);
        },new NBTTagList(),new NBTTagList(),Mirror.NONE,Rotation.NONE);
    }

    @Test void croppedRegionsHighlightHiddenCellsAndRequireResolution() {
        var selection=new ExternalSelection("house",Arrays.asList(layer("Missing A",0),layer("Missing B",1)),
            new int[]{-3,0,0},new int[]{-2,1,0});
        assertEquals(2,selection.missing.get("Missing A"));
        assertEquals(2,selection.missing.get("Missing B"));
        assertArrayEquals(new byte[]{2},selection.projection("Missing A",false,1,1).pixels());
        assertArrayEquals(new byte[]{1,1,2,2},selection.projection("Missing A",true,2,2).pixels());
        assertThrows(UserMessageException.class,selection::encode);
    }

    @Test void repeatedCellsMergeButDifferentStatesConflict() {
        var a=layer("Missing A",0);
        var min=new int[]{-4,0,0};
        var max=new int[]{-2,0,0};
        var same=new ExternalSelection("house",Arrays.asList(a,a),min,max);
        assertEquals(3,same.missing.get("Missing A"));
        assertThrows(UserMessageException.class,()->new ExternalSelection("house",Arrays.asList(a,layer("Missing B",0)),min,max));
        assertThrows(UserMessageException.class,()->new ExternalSelection("house",Arrays.asList(a),min,new int[]{508,0,0}));
    }
}
