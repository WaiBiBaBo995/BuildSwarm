package com.pureneko.buildswarm.data;

import com.pureneko.buildswarm.compat.Assemblies;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

public final class StructureMaterials {
    private static final net.minecraft.resources.ResourceLocation TURBINE_ROTOR=net.minecraft.resources.ResourceLocation.parse("mekanismgenerators:turbine_rotor");
    private static final net.minecraft.resources.ResourceLocation TURBINE_BLADE=net.minecraft.resources.ResourceLocation.parse("mekanismgenerators:turbine_blade");
    private StructureMaterials() {}

    public static List<Material> fromTemplate(List<Cell> cells) {
        return fromTemplate(cells,new BlockMask());
    }

    /** A personal blueprint can share a single duplicate check across its parts. */
    public static List<Material> fromTemplate(List<Cell> cells,BlockMask occupied) {
        // Only beds and double-height blocks ever look up a partner.
        var states = new Long2ObjectOpenHashMap<BlockState>();
        for (var cell : cells) {
            var state = cell.state();
            if (state.isAir()) continue;
            if (!occupied.add(cell.pos())) throw invalid(cell, "multiple blocks at this position");
            if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || state.hasProperty(BedBlock.PART))
                states.put(cell.pos().asLong(), state);
        }
        if (states.isEmpty()) return fromBlocks(cells);
        for (var cell : cells) {
            var state = cell.state();
            if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                var half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
                var partner = states.get((half == DoubleBlockHalf.UPPER ? cell.pos().below() : cell.pos().above()).asLong());
                if (partner == null || partner.getBlock() != state.getBlock() || partner.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == half) {
                    throw invalid(cell, "missing matching half of a double-height block");
                }
            }
            if (state.hasProperty(BedBlock.PART)) {
                var part = state.getValue(BedBlock.PART);
                var facing = state.getOptionalValue(BedBlock.FACING).orElseThrow(() -> invalid(cell, "bed has no facing"));
                var partner = states.get(cell.pos().relative(part == BedPart.FOOT ? facing : facing.getOpposite()).asLong());
                if (partner == null || partner.getBlock() != state.getBlock()
                    || partner.getValue(BedBlock.PART) == part || partner.getValue(BedBlock.FACING) != facing) {
                    throw invalid(cell, "missing matching part of a bed");
                }
            }
        }
        return fromBlocks(cells);
    }

    public static List<Material> fromBlocks(List<Cell> cells) {
        Map<Item, Integer> costs = new LinkedHashMap<>();
        if (cells.size() < 512) {
            for (var cell : cells) count(costs, cell, 1);
        } else {
            // The bill depends only on the block state. Resolve each state once, preserving
            // first occurrence order for the material list, including potted plants.
            var groups = new LinkedHashMap<BlockState, Group>();
            for (var cell : cells) {
                var group = groups.get(cell.state());
                if (group == null) groups.put(cell.state(), new Group(cell));
                else group.copies++;
            }
            for (var group : groups.values()) count(costs, group.first, group.copies);
        }
        return costs.entrySet().stream().map(entry -> new Material(
            BuiltInRegistries.ITEM.getKey(entry.getKey()).toString(), entry.getValue(), DataComponentPatch.EMPTY
        )).toList();
    }

    private static final class Group {
        final Cell first;
        int copies = 1;
        Group(Cell first) { this.first = first; }
    }

    private static void count(Map<Item, Integer> costs, Cell cell, int copies) {
        var state = cell.state();
        if (state.isAir() || state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.UPPER
            || state.getOptionalValue(BedBlock.PART).orElse(null) == BedPart.HEAD) return;

        var adapter = Assemblies.owner(state);
        if (adapter != null && !adapter.charge(state)) return;
        if (state.getBlock() instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR) {
            add(costs, Items.FLOWER_POT, copies, cell);
            add(costs, pot.getPotted().asItem(), copies, cell);
        } else {
            add(costs, state.getBlock().asItem(), Math.multiplyExact(itemCount(state), copies), cell);
            if(adapter!=null&&TURBINE_ROTOR.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock())))
                add(costs,BuiltInRegistries.ITEM.get(TURBINE_BLADE),Math.multiplyExact(2,copies),cell);
        }
    }

    private static int itemCount(BlockState state) {
        if (state.getOptionalValue(SlabBlock.TYPE).orElse(null) == SlabType.DOUBLE) return 2;
        if (state.hasProperty(CandleBlock.CANDLES)) return state.getValue(CandleBlock.CANDLES);
        if (state.hasProperty(BlockStateProperties.FLOWER_AMOUNT)) return state.getValue(BlockStateProperties.FLOWER_AMOUNT);
        if (state.hasProperty(SeaPickleBlock.PICKLES)) return state.getValue(SeaPickleBlock.PICKLES);
        if (state.hasProperty(TurtleEggBlock.EGGS)) return state.getValue(TurtleEggBlock.EGGS);
        return state.getOptionalValue(SnowLayerBlock.LAYERS).orElse(1);
    }

    private static void add(Map<Item, Integer> costs, Item item, int count, Cell cell) {
        if (item == Items.AIR) throw invalid(cell, "block has no corresponding item");
        if (costs.merge(item, count, Integer::sum) > 1_000_000) {
            throw invalid(cell, "material count exceeds the recipe limit for " + BuiltInRegistries.ITEM.getKey(item));
        }
    }

    private static IllegalArgumentException invalid(Cell cell, String reason) {
        return new IllegalArgumentException(BuiltInRegistries.BLOCK.getKey(cell.state().getBlock())
            + " at " + cell.pos().toShortString() + ": " + reason);
    }
}
