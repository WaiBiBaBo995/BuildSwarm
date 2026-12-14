package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.client.*;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import mezz.jei.api.*;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.inputs.IJeiGuiEventListener;
import mezz.jei.api.gui.widgets.*;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.*;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

@JeiPlugin
public final class JeiIntegration implements IModPlugin {
    public static final IRecipeType<Definition> TYPE=IRecipeType.create(BuildSwarm.ID,"construction",Definition.class);
    private static IJeiRuntime runtime;
    private static List<Definition> registered=List.of();
    @Override public Identifier getPluginUid() { return BuildSwarm.id("jei"); }
    @Override public void registerCategories(IRecipeCategoryRegistration r) { r.addRecipeCategories(new Category(r.getJeiHelpers().getGuiHelper())); }
    private record EditorBounds(Class<? extends Screen> screenClass,int guiLeft,int guiTop,int guiXSize,int guiYSize,
                                int screenWidth,int screenHeight) implements IGuiProperties {}

    @Override public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(StructureEditor.class,screen->screen.panelWidth()<=0?null:
            new EditorBounds(StructureEditor.class,screen.panelLeft(),0,screen.panelWidth(),screen.height,screen.width,screen.height));
        registration.addGhostIngredientHandler(StructureEditor.class,new IGhostIngredientHandler<StructureEditor>() {
            @Override public <I> List<Target<I>> getTargetsTyped(StructureEditor screen,ITypedIngredient<I> ingredient,boolean start) {
                var stack=ingredient.getItemStack();
                if(!screen.acceptsItems()||stack.isEmpty()) return List.of();
                return List.of(new Target<I>() {
                    @Override public Rect2i getArea() { return screen.dropArea(); }
                    @Override public void accept(I value) { screen.addItem(stack.get()); }
                });
            }
            @Override public void onComplete() {}
        });
    }
    @Override public void registerRecipes(IRecipeRegistration r) { registered=ClientState.catalog.values().stream().filter(Definition::buildable).toList(); r.addRecipes(TYPE,registered); }
    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration r) { r.addRecipeCatalysts(TYPE,BuildSwarm.RAY.get()); }
    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        if(net.neoforged.fml.ModList.get().isLoaded("ae2")) Ae2JeiTransfer.register(registration);
    }
    @Override public void onRuntimeAvailable(IJeiRuntime r) { runtime=r; refresh(); }
    @Override public void onRuntimeUnavailable() { runtime=null; registered=List.of(); }
    public static boolean available() { return runtime!=null; }
    public static boolean showRecipes(Material material) {
        if(runtime==null) return false;
        var factory=runtime.getJeiHelpers().getFocusFactory();
        List<IFocus<?>> outputs=new ArrayList<>();
        for(var stack:material.alternatives()) {
            // Missing tags can have a barrier placeholder. Never search for that icon.
            if(material.matches(stack)) outputs.add(factory.createFocus(RecipeIngredientRole.OUTPUT,
                VanillaTypes.ITEM_STACK,stack.copyWithCount(1)));
        }
        if(outputs.isEmpty()) return false;
        // JEI records the current screen as its parent and restores it on Escape.
        var parent=Minecraft.getInstance().screen;
        runtime.getRecipesGui().show(outputs);
        return Minecraft.getInstance().screen!=parent;
    }

    public static void refresh() {
        if(runtime==null) return;
        var next=ClientState.catalog.values().stream().filter(Definition::buildable).toList();
        if(next.equals(registered)) { runtime.getRecipeManager().unhideRecipes(TYPE,next); return; }
        runtime.getRecipeManager().hideRecipes(TYPE,registered); runtime.getRecipeManager().addRecipes(TYPE,next); runtime.getRecipeManager().unhideRecipes(TYPE,next); registered=next;
    }
    private static final class Category implements IRecipeCategory<Definition> {
        private final IDrawable icon;
        Category(IGuiHelper gui) { icon=gui.createDrawableItemStack(BuildSwarm.RAY.toStack()); }
        @Override public IRecipeType<Definition> getRecipeType() { return TYPE; }
        @Override public Component getTitle() { return Component.translatable("buildswarm.jei"); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 180; }
        @Override public int getHeight() {
            // Leave room for JEI tabs and navigation, including at 320 x 240 GUI resolution.
            return Math.min(204,Math.max(136,Minecraft.getInstance().getWindow().getGuiScaledHeight()-104));
        }
        private int rows() { return getHeight()<180?1:2; }
        private int gridTop() { return getHeight()-26-18*rows(); }
        @Override public void setRecipe(IRecipeLayoutBuilder b,Definition d,IFocusGroup focus) {
            b.moveRecipeTransferButton(getWidth()-14,getHeight()-15);
            for(var m:d.materials()) {
                b.addInputSlot().addItemStacks(m.alternatives()).addRichTooltipCallback((view,tooltip)->tooltip.add(Component.translatable("buildswarm.missing_material_entry",m.displayName(),m.count())));
            }
        }
        @Override public void draw(Definition d,IRecipeSlotsView slots,GuiGraphicsExtractor g,double mx,double my) {
            var font=Minecraft.getInstance().font;
            SwarmUi.box(g,0,0,getWidth(),getHeight(),SwarmUi.PANEL,SwarmUi.LINE);
            g.fill(1,1,getWidth()-1,16,SwarmUi.ROW);
            g.fill(1,1,4,16,SwarmUi.AMBER);
            g.text(font,font.plainSubstrByWidth(d.title().getString(),getWidth()-14),8,5,SwarmUi.TEXT,false);
            var controls=Component.translatable("buildswarm.preview_controls");
            float scale=Math.min(1f,(getWidth()-10f)/Math.max(1,font.width(controls)));
            g.pose().pushMatrix();
            g.pose().translate(getWidth()/2f,gridTop()-17);
            g.pose().scale(scale,scale);
            g.text(font,controls,-font.width(controls)/2,0,SwarmUi.MUTED,false);
            g.pose().popMatrix();
            g.fill(4,gridTop()-5,getWidth()-4,gridTop()-4,SwarmUi.LINE);
            g.text(font,Component.translatable("buildswarm.block_count",d.cells().size()),6,getHeight()-16,SwarmUi.CYAN,false);
        }
        @Override public void createRecipeExtras(IRecipeExtrasBuilder b,Definition d,IFocusGroup focus) {
            var widget=new PreviewWidget(d,gridTop()-41); b.addWidget(widget); b.addGuiEventListener(widget);
            var grid=b.addScrollGridWidget(b.getRecipeSlots().getSlots(RecipeIngredientRole.INPUT),9,rows());
            grid.setPosition((getWidth()-grid.getWidth())/2,gridTop());
        }
    }
    private static final class PreviewWidget implements IRecipeWidget,IJeiGuiEventListener {
        private static final int X=4,Y=19,WIDTH=172;
        private final int height;
        private final ScenePreview preview=new ScenePreview(); private final Definition definition;
        PreviewWidget(Definition d,int height) { definition=d; this.height=height; }
        @Override public ScreenPosition getPosition() { return new ScreenPosition(X,Y); }
        @Override public ScreenRectangle getArea() { return new ScreenRectangle(X,Y,WIDTH,height); }
        @Override public void drawWidget(GuiGraphicsExtractor g,double mx,double my) {
            SwarmUi.viewport(g,0,0,WIDTH,height);
            preview.draw(g,List.of(definition),0,0,WIDTH,height,false);
        }
        @Override public boolean mouseClicked(double x,double y,int button) { return button<=1; }
        @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) { preview.drag(dx,dy,button); return true; }
        @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) { preview.scroll(vertical); return true; }
    }
}
