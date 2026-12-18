package com.pureneko.buildswarm.compat;

import appeng.container.implementations.ContainerPatternTerm;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.network.Network;
import mezz.jei.api.IModRegistry;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.recipe.transfer.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

final class Ae2JeiTransfer implements IRecipeTransferHandler<ContainerPatternTerm> {
    private final IRecipeTransferHandlerHelper errors;
    private Ae2JeiTransfer(IRecipeTransferHandlerHelper errors) { this.errors=errors; }
    static void register(IModRegistry registry) {
        registry.getRecipeTransferRegistry().addRecipeTransferHandler(
            new Ae2JeiTransfer(registry.getJeiHelpers().recipeTransferHandlerHelper()),JeiIntegration.TYPE);
    }
    @Override public Class<ContainerPatternTerm> getContainerClass() { return ContainerPatternTerm.class; }
    @Override public IRecipeTransferError transferRecipe(ContainerPatternTerm container,IRecipeLayout layout,
            EntityPlayer player,boolean maxTransfer,boolean doTransfer) {
        Definition definition=JeiIntegration.definition(layout);
        if(definition==null) return errors.createInternalError();
        if(doTransfer) {
            NBTTagCompound request=Network.message("ae_transfer");
            request.setInteger("menu",container.windowId);
            request.setString("structure",definition.id().toString());
            Network.request(request);
        }
        return null;
    }
}
