package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.client.*;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import mezz.jei.api.*;
import mezz.jei.api.gui.*;
import mezz.jei.api.ingredients.*;
import mezz.jei.api.recipe.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.Loader;
import org.lwjgl.input.Mouse;

@JEIPlugin
public final class JeiIntegration implements IModPlugin {
    static final String TYPE=BuildSwarm.ID+".construction";
    private static final int PAGE_SIZE=18;
    private static IJeiRuntime runtime;
    private static final List<Recipe> registered=new ArrayList<>();
    private static final Map<IRecipeLayout,Definition> layouts=new WeakHashMap<>();
    static Definition definition(IRecipeLayout layout) { return layouts.get(layout); }

    @Override public void registerCategories(IRecipeCategoryRegistration r) {
        runtime=null;
        registered.clear();
        layouts.clear();
        r.addRecipeCategories(new Category(r.getJeiHelpers().getGuiHelper()));
    }
    @Override public void register(IModRegistry registry) {
        registry.addRecipeCatalyst(new ItemStack(BuildSwarm.RAY.get()),TYPE);
        registry.addGuiScreenHandler(StructureEditor.class,screen->screen.panelWidth()<=0?null:new IGuiProperties() {
            public Class<? extends GuiScreen> getGuiClass() { return StructureEditor.class; }
            public int getGuiLeft() { return screen.panelLeft(); }
            public int getGuiTop() { return 0; }
            public int getGuiXSize() { return screen.panelWidth(); }
            public int getGuiYSize() { return screen.height; }
            public int getScreenWidth() { return screen.width; }
            public int getScreenHeight() { return screen.height; }
        });
        registry.addGhostIngredientHandler(StructureEditor.class,new IGhostIngredientHandler<StructureEditor>() {
            @Override public <I> List<Target<I>> getTargets(StructureEditor screen,I value,boolean start) {
                if(!screen.acceptsItems()||!(value instanceof ItemStack)) return Collections.emptyList();
                return Collections.singletonList(new Target<I>() {
                    @Override public java.awt.Rectangle getArea() { return screen.dropArea(); }
                    @Override public void accept(I value) { screen.addItem((ItemStack)value); }
                });
            }
            @Override public void onComplete() {}
        });
        if(Loader.isModLoaded("appliedenergistics2")) Ae2JeiTransfer.register(registry);
    }
    @Override public void onRuntimeAvailable(IJeiRuntime r) { runtime=r; refresh(); }

    public static boolean available() { return runtime!=null; }
    public static boolean showRecipes(Material material) {
        if(runtime==null) return false;
        GuiScreen parent=Minecraft.getMinecraft().currentScreen;
        for(ItemStack stack:material.alternatives()) {
            if(!material.matches(stack)) continue;
            ItemStack single=stack.copy();
            single.setCount(1);
            runtime.getRecipesGui().show(runtime.getRecipeRegistry().createFocus(IFocus.Mode.OUTPUT,single));
            if(Minecraft.getMinecraft().currentScreen!=parent) return true;
        }
        return false;
    }
    public static void refresh() {
        if(runtime==null) return;
        IRecipeRegistry registry=runtime.getRecipeRegistry();
        registered.removeIf(recipe->{
            Definition replacement=ClientState.catalog.get(recipe.source.id());
            if(recipe.source.equals(replacement)) return false;
            registry.removeRecipe(recipe,TYPE);
            return true;
        });
        for(Definition source:ClientState.catalog.values()) {
            if(!source.buildable()||registered.stream().anyMatch(r->r.source.id().equals(source.id()))) continue;
            for(int i=0;i<Math.max(1,source.materials().size());i+=PAGE_SIZE) {
                Recipe recipe=new Recipe(source,i);
                registry.addRecipe(recipe,TYPE);
                registered.add(recipe);
            }
        }
    }

    private static final class Category implements IRecipeCategory<Recipe> {
        private final IDrawable background,icon;
        Category(IGuiHelper gui) {
            background=gui.createBlankDrawable(168,134);
            icon=gui.createDrawableIngredient(new ItemStack(BuildSwarm.RAY.get()));
        }
        @Override public String getUid() { return TYPE; }
        @Override public String getTitle() { return I18n.format("buildswarm.jei"); }
        @Override public String getModName() { return "BuildSwarm"; }
        @Override public IDrawable getBackground() { return background; }
        @Override public IDrawable getIcon() { return icon; }
        @Override public void setRecipe(IRecipeLayout layout,Recipe recipe,IIngredients ingredients) {
            layouts.put(layout,recipe.source);
            layout.setRecipeTransferButton(151,117);
            IGuiItemStackGroup group=layout.getItemStacks();
            for(int i=0;i<recipe.materials.size();i++) group.init(i,true,3+i%9*18,80+i/9*18);
            group.set(ingredients);
            group.addTooltipCallback((index,input,stack,tooltip)->{
                Material m=recipe.materials.get(index);
                tooltip.add(I18n.format("buildswarm.missing_material_entry",m.displayName().getUnformattedText(),m.count()));
            });
        }
    }

    /** JEI 4 has no scrolling grid. Split long lists across recipe pages without splitting the transfer. */
    private static final class Recipe implements IRecipeWrapper {
        final Definition source;
        final List<Material> materials;
        final int page;
        final ScenePreview preview=new ScenePreview();
        private int lastX,lastY;
        private boolean dragging;
        Recipe(Definition source,int first) {
            this.source=source;
            page=first/PAGE_SIZE+1;
            materials=source.materials().subList(first,Math.min(first+PAGE_SIZE,source.materials().size()));
        }
        @Override public void getIngredients(IIngredients ingredients) {
            List<List<ItemStack>> stacks=new ArrayList<>();
            for(Material m:materials) stacks.add(m.alternatives());
            ingredients.setInputLists(VanillaTypes.ITEM,stacks);
        }
        @Override public void drawInfo(Minecraft mc,int width,int height,int mx,int my) {
            boolean over=mx>=2&&mx<width-2&&my>=14&&my<78;
            if(over&&dragging&&(Mouse.isButtonDown(0)||Mouse.isButtonDown(1)))
                preview.drag(mx-lastX,my-lastY,Mouse.isButtonDown(0)?0:1);
            else dragging=false;
            lastX=mx; lastY=my;
            GuiGraphics g=new GuiGraphics();
            SwarmUi.box(g,0,0,width,78,SwarmUi.PANEL,SwarmUi.LINE);
            mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(source.title().getUnformattedText(),width-10),5,4,SwarmUi.TEXT);
            preview.draw(g,Collections.singletonList(source),2,15,width-4,61,true);
            int pages=(source.materials().size()+PAGE_SIZE-1)/PAGE_SIZE;
            String suffix=pages>1?"  "+page+" / "+pages:"";
            mc.fontRenderer.drawString(I18n.format("buildswarm.block_count",source.cells().size())+suffix,5,120,0xFF345D65);
            net.minecraft.client.renderer.GlStateManager.enableDepth();
        }
        @Override public boolean handleClick(Minecraft mc,int x,int y,int button) {
            if(x<2||x>=166||y<14||y>=78||button>1) return false;
            dragging=true; lastX=x; lastY=y;
            return true;
        }
    }
}
