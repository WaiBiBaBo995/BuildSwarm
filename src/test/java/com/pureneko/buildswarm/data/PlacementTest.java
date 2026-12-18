package com.pureneko.buildswarm.data;

import lombok.var;

import java.util.List;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlacementTest {
    private static final BlockPos TARGET=new BlockPos(31,70,-12);

    private static int axis(BlockPos p,EnumFacing.Axis axis) {
        return axis==EnumFacing.Axis.X?p.getX():axis==EnumFacing.Axis.Y?p.getY():p.getZ();
    }
    private static Definition part(BlockPos pos) {
        // Geometry only needs positions, so these fixtures require no block registry.
        return new Definition(new ResourceLocation("buildswarm","fixture"),
            "blueprint",com.google.common.collect.ImmutableList.of(new Cell(pos,null,null)),com.google.common.collect.ImmutableList.of(),true,false);
    }

    @Test void singleBlockTouchesTheSelectedFace() {
        var parts=com.google.common.collect.ImmutableList.of(part(new BlockPos(6,5,-3)));
        for(var face:EnumFacing.values()) {
            assertEquals(TARGET.offset(face),Placement.snappedOrigin(parts,1,TARGET,face));
        }
    }

    @Test void centersTheContactFaceOfAnOddSizedBox() {
        var parts=com.google.common.collect.ImmutableList.of(part(BlockPos.ORIGIN),part(new BlockPos(4,2,6)));
        assertEquals(TARGET.up(),Placement.snappedOrigin(parts,0,TARGET,EnumFacing.UP));
        assertEquals(TARGET.down(3),Placement.snappedOrigin(parts,0,TARGET,EnumFacing.DOWN));
        assertEquals(TARGET.east(3).down(),Placement.snappedOrigin(parts,0,TARGET,EnumFacing.EAST));
        assertEquals(TARGET.west(3).down(),Placement.snappedOrigin(parts,0,TARGET,EnumFacing.WEST));
        assertEquals(TARGET.north(4).down(),Placement.snappedOrigin(parts,0,TARGET,EnumFacing.NORTH));
        assertEquals(TARGET.south(4).down(),Placement.snappedOrigin(parts,0,TARGET,EnumFacing.SOUTH));
    }

    @Test void rotatingAnEvenWidthBlueprintKeepsBothPartsOutsideTheHitBlock() {
        var first=new BlockPos(-6,7,2);
        var last=new BlockPos(-3,10,8);
        var parts=com.google.common.collect.ImmutableList.of(part(first),part(last));
        var anchor=Placement.anchor(parts);
        assertEquals(new BlockPos(-5,7,5),anchor);
        for(int turns=0;turns<4;turns++) {
            var rotation=Placement.rotation(turns);
            var size=turns%2==0 ? new BlockPos(4,4,7) : new BlockPos(7,4,4);
            assertEquals(size,Placement.size(parts,turns));
            for(var face:EnumFacing.values()) {
                var origin=Placement.snappedOrigin(parts,turns,TARGET,face);
                var axis=face.getAxis();
                int sign=face.getAxisDirection().getOffset();
                var a=first.subtract(anchor).rotate(rotation).add(origin);
                var b=last.subtract(anchor).rotate(rotation).add(origin);
                int distanceA=sign*(axis(a,axis)-axis(TARGET,axis));
                int distanceB=sign*(axis(b,axis)-axis(TARGET,axis));
                String context="face="+face+", turns="+turns;
                assertEquals(1,Math.min(distanceA,distanceB),context);
                assertEquals(axis(size,axis),Math.max(distanceA,distanceB),context);
                if(axis!=EnumFacing.Axis.X) assertEquals(TARGET.getX(),origin.getX(),context);
                if(axis!=EnumFacing.Axis.Y) assertEquals(TARGET.getY()-1,origin.getY(),context);
                if(axis!=EnumFacing.Axis.Z) assertEquals(TARGET.getZ(),origin.getZ(),context);
            }
        }
    }
}
