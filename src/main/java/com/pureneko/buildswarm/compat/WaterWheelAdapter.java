package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.server.WorldSafety;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import static com.pureneko.buildswarm.data.Assembly.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Create owns the eight invisible structure cells. Never copy kinetics, source UUIDs or flow scores. */
final class WaterWheelAdapter implements AssemblyAdapter {
    private final Block wheel=block(WHEEL);
    private final Block part=block(WHEEL_PART);

    WaterWheelAdapter() {
        if(!wheel.defaultBlockState().hasProperty(AXIS)||!part.defaultBlockState().hasProperty(FACING))
            throw Assemblies.invalid();
    }

    static Block block(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(()->new UserMessageException("personal.block",id.toString()));
    }

    @Override public boolean accepts(ResourceLocation type) { return type.equals(WHEEL); }
    @Override public boolean owns(BlockState state) { return state.is(wheel)||state.is(part); }
    @Override public boolean charge(BlockState state) { return !state.is(part); }
    @Override public boolean deferred() { return true; }

    @Override public Assembly locate(ServerLevel level,BlockPos pos,BlockState state) {
        // A corner points at an edge, which in turn points at the axle. Never follow a cycle.
        for(int i=0;i<2 && state.is(part);i++) {
            pos=pos.relative(state.getValue(FACING));
            if(!level.hasChunkAt(pos)) return null;
            state=level.getBlockState(pos);
        }
        if(!state.is(wheel)) return null;
        var entity=level.getBlockEntity(pos);
        if(entity==null) return null;
        var material=entity.saveWithFullMetadata(level.registryAccess()).getCompound("Material");
        var wood=ResourceLocation.tryParse(material.getString("Name"));
        if(wood==null) wood=BuiltInRegistries.BLOCK.getKey(Blocks.SPRUCE_PLANKS);
        var facing=Direction.fromAxisAndDirection(state.getValue(AXIS),Direction.AxisDirection.POSITIVE);
        return new Assembly(WHEEL,pos,facing,false,Optional.of(wood));
    }

    @Override public List<Cell> layout(ServerLevel level,Assembly assembly) {
        if(assembly.mirrored()||assembly.finish().isEmpty()||
            !block(assembly.finish().get()).defaultBlockState().is(BlockTags.PLANKS))
            throw Assemblies.invalid();
        var center=assembly.origin();
        var axis=assembly.facing().getAxis();
        var cells=new ArrayList<Cell>(9);
        cells.add(new Cell(center,wheel.defaultBlockState().setValue(AXIS,axis),null));
        for(var side:Direction.values()) if(side.getAxis()!=axis) {
            var turn=side.getClockWise(axis);
            var edge=center.relative(side);
            cells.add(new Cell(edge,part.defaultBlockState().setValue(FACING,side.getOpposite()),null));
            cells.add(new Cell(edge.relative(turn),part.defaultBlockState().setValue(FACING,turn.getOpposite()),null));
        }
        return List.copyOf(cells);
    }

    @Override public boolean matches(ServerLevel level,Assembly assembly,Cell cell) {
        var state=level.getBlockState(cell.pos());
        if(cell.pos().equals(assembly.origin()))
            return state.is(wheel)&&state.getValue(AXIS)==assembly.facing().getAxis()&&level.getBlockEntity(cell.pos())!=null;
        return state==cell.state();
    }

    @Override public boolean form(ServerPlayer player,Assembly assembly,List<Cell> layout) {
        var level=player.serverLevel();
        return PlacementEvents.item(player,layout,assembly.facing(),()->install(level,assembly,layout));
    }

    private boolean install(ServerLevel level,Assembly assembly,List<Cell> layout) {
        var center=assembly.origin();
        var state=layout.get(0).state();
        var negative=assembly.facing().getOpposite();
        if(wheel.getStateDefinition().getProperty("extension") instanceof BooleanProperty extension)
            state=state.setValue(extension,level.getBlockState(center.relative(negative)).is(wheel));
        WorldSafety.place(level,new Cell(center,state,null));
        var entity=level.getBlockEntity(center);
        if(entity==null||!level.getBlockState(center).is(wheel)) return false;
        var tag=entity.saveWithFullMetadata(level.registryAccess());
        tag.put("Material",NbtUtils.writeBlockState(block(assembly.finish().orElseThrow()).defaultBlockState()));
        entity.loadWithComponents(tag,level.registryAccess());
        entity.setChanged();
        level.sendBlockUpdated(center,state,state,Block.UPDATE_CLIENTS);
        // Run Create's own structure tick now, within the reserved footprint. Its scheduled
        // tick next turn is idempotent and recalculates flow from water at the destination.
        state.tick(level,center,level.getRandom());
        return true;
    }

    @Override public void afterAssembly(ServerLevel level,Assembly assembly) {
        // Batch order is independent of axle direction. The negative neighbor may have
        // been placed later in this job. Use vanilla shape notifications for a wheel
        // on the positive side, which may belong to an earlier job.
        var center=assembly.origin();
        var state=level.getBlockState(center);
        if(state.is(wheel) && wheel.getStateDefinition().getProperty("extension") instanceof BooleanProperty extension) {
            boolean joined=level.getBlockState(center.relative(assembly.facing().getOpposite())).is(wheel);
            if(state.getValue(extension)!=joined) {
                state=state.setValue(extension,joined);
                WorldSafety.place(level,new Cell(center,state,null));
            }
            var positive=center.relative(assembly.facing());
            if(level.hasChunkAt(positive)&&level.getBlockState(positive).is(wheel))
                level.neighborShapeChanged(assembly.facing().getOpposite(),state,positive,center,Block.UPDATE_CLIENTS,512);
        }
    }

    @Override public void prepareRemoval(ServerLevel level,Assembly assembly,List<Cell> layout) {
        // Removing an edge first makes Create destroy and drop the center a second time.
        var center=assembly.origin();
        level.removeBlockEntity(center);
        level.setBlock(center,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
    }
}
