package com.pureneko.buildswarm.data;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

public final class StructureMaterials {
    private StructureMaterials() {}

    public static List<Material> fromTemplate(List<Cell> cells) {
        Map<BlockPos, BlockState> states = new HashMap<>();
        for (var cell : cells) {
            if (!cell.state().isAir() && states.putIfAbsent(cell.pos(), cell.state()) != null) {
                throw invalid(cell, "multiple blocks at this position");
            }
        }
        for (var cell : cells) {
            var state = cell.state();
            if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                var half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
                var partner = states.get(half == DoubleBlockHalf.UPPER ? cell.pos().below() : cell.pos().above());
                if (partner == null || partner.getBlock() != state.getBlock() || partner.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == half) {
                    throw invalid(cell, "missing matching half of a double-height block");
                }
            }
            if (state.hasProperty(BedBlock.PART)) {
                var part = state.getValue(BedBlock.PART);
                var facing = state.getOptionalValue(BedBlock.FACING).orElseThrow(() -> invalid(cell, "bed has no facing"));
                var partner = states.get(cell.pos().relative(part == BedPart.FOOT ? facing : facing.getOpposite()));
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
        for (var cell : cells) {
            var state = cell.state();
            if (state.isAir() || state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.UPPER
                || state.getOptionalValue(BedBlock.PART).orElse(null) == BedPart.HEAD) continue;

            if (state.getBlock() instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR) {
                add(costs, Items.FLOWER_POT, 1, cell);
                add(costs, pot.getPotted().asItem(), 1, cell);
            } else {
                add(costs, state.getBlock().asItem(), itemCount(state), cell);
            }
        }
        return costs.entrySet().stream().map(entry -> new Material(
            BuiltInRegistries.ITEM.getKey(entry.getKey()).toString(), entry.getValue(), DataComponentPatch.EMPTY
        )).toList();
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
