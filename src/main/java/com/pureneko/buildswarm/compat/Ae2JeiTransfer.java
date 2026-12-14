package com.pureneko.buildswarm.compat;

import appeng.menu.me.items.PatternEncodingTermMenu;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.network.Network;
import java.util.Optional;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.recipe.transfer.*;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;

final class Ae2JeiTransfer implements IRecipeTransferHandler<PatternEncodingTermMenu,Definition> {
    static void register(IRecipeTransferRegistration registration) {
        registration.addRecipeTransferHandler(new Ae2JeiTransfer(),JeiIntegration.TYPE);
    }

    @Override public Class<PatternEncodingTermMenu> getContainerClass() { return PatternEncodingTermMenu.class; }
    @Override public Optional<MenuType<PatternEncodingTermMenu>> getMenuType() { return Optional.of(PatternEncodingTermMenu.TYPE); }
    @Override public IRecipeType<Definition> getRecipeType() { return JeiIntegration.TYPE; }

    @Override public IRecipeTransferError transferRecipe(PatternEncodingTermMenu menu,Definition definition,IRecipeSlotsView slots,
            Player player,boolean maxTransfer,boolean doTransfer) {
        if(doTransfer) {
            var request=Network.message("ae_transfer");
            request.putInt("menu",menu.containerId);
            request.putString("structure",definition.id().toString());
            Network.request(request);
        }
        return null;
    }
}
