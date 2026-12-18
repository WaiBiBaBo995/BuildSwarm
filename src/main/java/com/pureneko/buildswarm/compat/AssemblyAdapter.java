package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.*;
import java.util.List;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldServer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.block.state.IBlockState;

/** Server-side adapter. A template must resolve exclusively from a verified local definition. */
public interface AssemblyAdapter {
    boolean accepts(ResourceLocation type);
    boolean owns(IBlockState state);
    Assembly locate(WorldServer level, BlockPos pos, IBlockState state);
    List<Cell> layout(WorldServer level, Assembly assembly);
    boolean matches(WorldServer level, Assembly assembly, Cell cell);
    boolean form(EntityPlayerMP player, Assembly assembly, List<Cell> layout);

    /** Run after independent neighbors have formed, even across multiple build records. */
    default boolean formsNeighbors(Assembly assembly) { return false; }
    default void afterAssembly(WorldServer level,Assembly assembly) {}
    /** For an item that creates its complete footprint atomically, defer writes until form(). */
    default boolean deferred() { return false; }
    default boolean charge(IBlockState state) { return true; }
    default boolean hasContents(WorldServer level,BlockPos pos) { return false; }
    /** Whether a confirmed demolition can remove this machine without losing inaccessible items. */
    default boolean canDismantle(WorldServer level,Assembly assembly) { return true; }
    /** Return true if the adapter handled all contents, including inaccessible processing slots. */
    default boolean collectDrops(WorldServer level,Assembly assembly,List<Cell> layout,
                                 java.util.function.Consumer<net.minecraft.item.ItemStack> drop) { return false; }
    default void prepareRemoval(WorldServer level, Assembly assembly, List<Cell> layout) {}
}
