package com.pureneko.buildswarm.data;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlacementTest {
    private static final BlockPos TARGET=new BlockPos(31,70,-12);

    private static Definition part(BlockPos pos) {
        // Geometry only needs positions, so these fixtures require no block registry.
        return new Definition(ResourceLocation.fromNamespaceAndPath("buildswarm","fixture"),
            "blueprint",List.of(new Cell(pos,null,null)),List.of(),true,false);
    }

    @Test void singleBlockTouchesTheSelectedFace() {
        var parts=List.of(part(new BlockPos(6,5,-3)));
        for(var face:Direction.values()) {
            assertEquals(TARGET.relative(face),Placement.snappedOrigin(parts,1,TARGET,face));
        }
    }

    @Test void centersTheContactFaceOfAnOddSizedBox() {
        var parts=List.of(part(BlockPos.ZERO),part(new BlockPos(4,2,6)));
        assertEquals(TARGET.above(),Placement.snappedOrigin(parts,0,TARGET,Direction.UP));
        assertEquals(TARGET.below(3),Placement.snappedOrigin(parts,0,TARGET,Direction.DOWN));
        assertEquals(TARGET.east(3).below(),Placement.snappedOrigin(parts,0,TARGET,Direction.EAST));
        assertEquals(TARGET.west(3).below(),Placement.snappedOrigin(parts,0,TARGET,Direction.WEST));
        assertEquals(TARGET.north(4).below(),Placement.snappedOrigin(parts,0,TARGET,Direction.NORTH));
        assertEquals(TARGET.south(4).below(),Placement.snappedOrigin(parts,0,TARGET,Direction.SOUTH));
    }

    @Test void rotatingAnEvenWidthBlueprintKeepsBothPartsOutsideTheHitBlock() {
        var first=new BlockPos(-6,7,2);
        var last=new BlockPos(-3,10,8);
        var parts=List.of(part(first),part(last));
        var anchor=Placement.anchor(parts);
        assertEquals(new BlockPos(-5,7,5),anchor);
        for(int turns=0;turns<4;turns++) {
            var rotation=Placement.rotation(turns);
            var size=turns%2==0 ? new BlockPos(4,4,7) : new BlockPos(7,4,4);
            assertEquals(size,Placement.size(parts,turns));
            for(var face:Direction.values()) {
                var origin=Placement.snappedOrigin(parts,turns,TARGET,face);
                var axis=face.getAxis();
                int sign=face.getAxisDirection().getStep();
                var a=first.subtract(anchor).rotate(rotation).offset(origin);
                var b=last.subtract(anchor).rotate(rotation).offset(origin);
                int distanceA=sign*(a.get(axis)-TARGET.get(axis));
                int distanceB=sign*(b.get(axis)-TARGET.get(axis));
                String context="face="+face+", turns="+turns;
                assertEquals(1,Math.min(distanceA,distanceB),context);
                assertEquals(size.get(axis),Math.max(distanceA,distanceB),context);
                if(axis!=Direction.Axis.X) assertEquals(TARGET.getX(),origin.getX(),context);
                if(axis!=Direction.Axis.Y) assertEquals(TARGET.getY()-1,origin.getY(),context);
                if(axis!=Direction.Axis.Z) assertEquals(TARGET.getZ(),origin.getZ(),context);
            }
        }
    }
}
