package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.*;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.BlockState;

/** Server-side adapter. A template must resolve exclusively from a verified local definition. */
public interface AssemblyAdapter {
    boolean accepts(ResourceLocation type);
    boolean owns(BlockState state);
    Assembly locate(ServerLevel level, BlockPos pos, BlockState state);
    List<Cell> layout(ServerLevel level, Assembly assembly);
    boolean matches(ServerLevel level, Assembly assembly, Cell cell);
    boolean form(ServerPlayer player, Assembly assembly, List<Cell> layout);

    /** Run after independent neighbors have formed, even across multiple build records. */
    default boolean formsNeighbors(Assembly assembly) { return false; }
    default void afterAssembly(ServerLevel level,Assembly assembly) {}
    /** For an item that creates its complete footprint atomically, defer writes until form(). */
    default boolean deferred() { return false; }
    default boolean charge(BlockState state) { return true; }
    default boolean hasContents(ServerLevel level,BlockPos pos) { return false; }
    /** Whether a confirmed demolition can remove this machine without losing inaccessible items. */
    default boolean canDismantle(ServerLevel level,Assembly assembly) { return true; }
    /** Return true if the adapter handled all contents, including inaccessible processing slots. */
    default boolean collectDrops(ServerLevel level,Assembly assembly,List<Cell> layout,
                                 java.util.function.Consumer<net.minecraft.world.item.ItemStack> drop) { return false; }
    default void prepareRemoval(ServerLevel level, Assembly assembly, List<Cell> layout) {}
}
