package com.pureneko.buildswarm;

import com.pureneko.buildswarm.data.ModernState;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.oredict.OreDictionary;

public final class CraftingSmoke {
    public static void verify(WorldServer world) {
        verifyRecipes(world,new ItemStack(Items.GOLD_INGOT));
        int copper=0;
        for(ItemStack stack:OreDictionary.getOres("ingotCopper",false)) {
            verifyRecipes(world,stack);
            copper++;
        }
        for(IBlockState state:new IBlockState[]{
            Blocks.LOG2.getStateFromMeta(9), Blocks.WOOL.getStateFromMeta(4),
            Blocks.CONCRETE.getStateFromMeta(3), Blocks.STONE_SLAB.getStateFromMeta(15),
            Blocks.OAK_STAIRS.getDefaultState(), Blocks.PRISMARINE.getStateFromMeta(2)}) {
            if(ModernState.read(ModernState.write(state))!=state) throw new AssertionError("Changed block "+state);
        }
        BuildSwarm.LOG.info("BUILDSWARM_CRAFTING_OK gold and {} copper ingots, block states round-tripped",copper);
    }

    private static void verifyRecipes(WorldServer world,ItemStack metal) {
        InventoryCrafting grid=new InventoryCrafting(new Container() {
            @Override public boolean canInteractWith(EntityPlayer player) { return true; }
        },3,3);
        for(int i:new int[]{0,2,6,8}) grid.setInventorySlotContents(i,new ItemStack(Items.IRON_INGOT));
        for(int i:new int[]{1,7}) grid.setInventorySlotContents(i,metal.copy());
        for(int i:new int[]{3,5}) grid.setInventorySlotContents(i,new ItemStack(Items.REDSTONE));
        grid.setInventorySlotContents(4,new ItemStack(Blocks.GLASS));
        IRecipe ray=ForgeRegistries.RECIPES.getValue(BuildSwarm.id("constructor_ray"));
        if(ray==null||!ray.matches(grid,world)||ray.getCraftingResult(grid).getItem()!=BuildSwarm.RAY.get())
            throw new AssertionError("Constructor Ray recipe failed with "+metal);
        for(int i=4;i<9;i++) grid.setInventorySlotContents(i,ItemStack.EMPTY);
        IRecipe drones=ForgeRegistries.RECIPES.getValue(BuildSwarm.id("swarm_drone"));
        if(drones==null||!drones.matches(grid,world)||drones.getCraftingResult(grid).getItem()!=BuildSwarm.DRONE.get()
            || drones.getCraftingResult(grid).getCount()!=4)
            throw new AssertionError("Drone recipe failed with "+metal);
    }
}
