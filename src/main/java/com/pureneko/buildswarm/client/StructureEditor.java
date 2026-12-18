package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.util.TagIO;
import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.Material;
import com.pureneko.buildswarm.data.StructureMaterials;
import com.pureneko.buildswarm.network.Network;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.platform.InputConstants;

import static com.pureneko.buildswarm.client.SwarmUi.*;

public final class StructureEditor extends Screen {
    private static final int MAX_COUNT=1_000_000;
    private static final int ROW_HEIGHT=20;
    private static final int CATEGORY_ROW=14;

    // Keep the text even when it is temporarily invalid, including across scrolling and mode changes.
    private static final class Row {
        final Material ingredient;
        String quantity;

        Row(Material material) {
            ingredient=material;
            quantity=Integer.toString(material.count());
        }

        int count() { return quantity.isEmpty()?0:Integer.parseInt(quantity); }
        boolean valid() { int count=count(); return count>=1&&count<=MAX_COUNT; }
        Material material() { return new Material(ingredient.id(),count(),ingredient.components()); }
    }

    private final Screen parent;
    private final boolean create;
    private final List<Row> manual=new ArrayList<>();
    private List<Row> automatic=List.of();
    private boolean autoValid,auto,hidden,saving;
    private long revision=ClientState.serverRevision;
    private String id,category="";
    private int left,panelWidth,margin,top,rows,offset;
    private EditBox categoryInput;
    private CategorySuggestions suggestions;
    private List<Identifier> matches=List.of();
    private boolean categoriesOpen;
    private int categoryRevision,categoryIndex,categoryOffset;
    private ItemStack drag=ItemStack.EMPTY;
    private Component error;

    StructureEditor(Screen parent,Definition entry) {
        this(parent,entry,List.of());
    }

    StructureEditor(Screen parent,Definition entry,List<Definition> preview) {
        super(tr(entry==null?"new":"edit"));
        this.parent=parent;
        create=entry==null;
        id=create?"":entry.id().toString();
        if(create) {
            for(var part:preview) part.materials().forEach(this::merge);
        } else {
            var settings=ClientState.editorData.get(entry.id());
            if(settings!=null) {
                auto=settings.getBooleanOr("auto",false);
                hidden=settings.getBooleanOr("hidden",false);
                if(settings.contains("manual")) {
                    var lookup=Minecraft.getInstance().level.registryAccess();
                    for(var material:Material.readList(settings,"manual",lookup)) manual.add(new Row(material));
                }
            }
        }
        var cells=create?preview.stream().flatMap(part->part.cells().stream()).toList():entry.cells();
        try {
            automatic=StructureMaterials.fromTemplate(cells).stream().map(Row::new).toList();
            autoValid=true;
        } catch(IllegalArgumentException unsupported) {
            autoValid=false;
        }
    }

    static Component tr(String key,Object... args) { return Component.translatable("buildswarm.editor."+key,args); }
    private static Component toggle(boolean enabled) { return Component.translatable(enabled?"options.on":"options.off"); }
    private List<Row> shown() { return auto?automatic:manual; }
    private int inventoryY() { return height-margin-104; }
    public int panelLeft() { return left; }
    public int panelWidth() { return panelWidth; }
    public Rect2i dropArea() { return new Rect2i(left+6,top,panelWidth-12,rows*ROW_HEIGHT); }
    public boolean acceptsItems() { return !auto&&!saving&&ClientState.developer; }

    @Override protected void init() {
        panelWidth=Math.clamp(width-182,214,292);
        left=(width-panelWidth)/2;
        margin=Math.max(3,(height-396)/2);
        top=margin+(create?75:53);
        rows=Math.max(1,(inventoryY()-top-16)/ROW_HEIGHT);
        offset=Math.clamp(offset,0,Math.max(0,shown().size()-rows));
        int half=(panelWidth-16)/2;
        int right=left+panelWidth/2+2;
        if(create) {
            var name=input(left+6,margin+30,half,id,"id");
            categoryInput=input(right,margin+30,half,category,"category");
            categoriesOpen=false;
            refreshCategories();
            name.setResponder(text->{
                id=text;
                updateSuggestion();
            });
            categoryInput.setResponder(text->{
                if(category.equals(text)) return;
                category=text;
                updateSuggestion();
                showCategories();
            });
        }
        button(left+6,top-23,half,tr("auto",toggle(auto)),b->{
            auto=!auto;
            drag=ItemStack.EMPTY;
            offset=0;
            error=null;
            rebuildWidgets();
        });
        button(right,top-23,half,tr("visibility",toggle(hidden)),b->{
            hidden=!hidden;
            rebuildWidgets();
        });
        for(int i=0;i<rows&&offset+i<shown().size();i++) {
            int index=offset+i;
            var row=shown().get(index);
            int y=top+i*ROW_HEIGHT;
            var quantity=input(left+panelWidth-94,y,57,row.quantity,"quantity");
            quantity.setEditable(acceptsItems());
            quantity.setMaxLength(7);
            quantity.setTextColor(row.valid()?TEXT:RED);
            if(!auto) {
                quantity.setResponder(text->{
                    if(!text.matches("[0-9]*")) { quantity.setValue(row.quantity); return; }
                    row.quantity=text;
                    quantity.setTextColor(row.valid()?TEXT:RED);
                });
                button(left+panelWidth-33,y,23,Component.literal("×"),b->{
                    manual.remove(index);
                    error=null;
                    rebuildWidgets();
                });
            }
        }
        button(left+6,height-margin-24,half,Component.translatable("gui.cancel"),b->onClose());
        var save=addRenderableWidget(SwarmUi.button(right,height-margin-24,half,18,tr(saving?"saving":"save"),true,b->save(false)));
        save.active=!saving;
    }

    private void button(int x,int y,int width,Component label,Button.OnPress action) {
        var button=addRenderableWidget(SwarmUi.button(x,y,width,18,label,false,action));
        button.active=!saving;
    }

    private EditBox input(int x,int y,int width,String value,String hint) {
        var field=SwarmUi.input(font,x,y,width,17,tr(hint));
        field.setMaxLength(256);
        field.setValue(value);
        field.setEditable(!saving);
        return addRenderableWidget(field);
    }

    private void refreshCategories() {
        suggestions=CategorySuggestions.collect(ClientState.categories,ClientState.catalog.values());
        categoryRevision=ClientState.catalogRevision;
        updateSuggestion();
        if(categoriesOpen) showCategories();
        else closeCategories();
    }

    @Override public void tick() {
        if(create&&categoryRevision!=ClientState.catalogRevision) refreshCategories();
    }

    private void updateSuggestion() {
        String suffix=suggestions.suffix(id,category);
        int room=categoryInput.getInnerWidth()-font.width(category)-2;
        categoryInput.setSuggestion(suffix==null||room<=0?null:font.plainSubstrByWidth(suffix,room));
    }

    private void showCategories() {
        matches=suggestions.matching(category);
        categoryIndex=categoryOffset=0;
        if(matches.isEmpty()) {
            closeCategories();
            return;
        }
        categoriesOpen=true;
        categoryInput.setTooltip(null);
    }

    private void closeCategories() {
        categoriesOpen=false;
        categoryInput.setTooltip(Tooltip.create(tr("category_hint")));
    }

    private int categoryTop() { return categoryInput.getY()+categoryInput.getHeight()+2; }
    private int categoryRows() {
        return Math.min(matches.size(),Math.clamp((inventoryY()-14-categoryTop())/CATEGORY_ROW,1,6));
    }
    private int categoryAt(double x,double y) {
        if(!categoriesOpen||x<left+6||x>=left+panelWidth-6||y<categoryTop()) return -1;
        int row=(int)(y-categoryTop())/CATEGORY_ROW;
        return row<categoryRows()?categoryOffset+row:-1;
    }

    private void chooseCategory(int index) {
        categoryInput.setValue(matches.get(index).toString());
        closeCategories();
        ClientSound.click();
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key=event.key();
        if(create&&!saving&&categoryInput.isFocused()) {
            if(key==InputConstants.KEY_ESCAPE&&categoriesOpen) {
                closeCategories();
                return true;
            }
            if(key==InputConstants.KEY_DOWN||key==InputConstants.KEY_UP) {
                if(!categoriesOpen) showCategories();
                else {
                    categoryIndex=Math.clamp(categoryIndex+(key==InputConstants.KEY_DOWN?1:-1),0,matches.size()-1);
                    categoryOffset=Math.clamp(categoryOffset,categoryIndex-categoryRows()+1,categoryIndex);
                }
                return true;
            }
            if(categoriesOpen&&(key==InputConstants.KEY_RETURN||key==InputConstants.KEY_NUMPADENTER)) {
                chooseCategory(categoryIndex);
                return true;
            }
            if(key==InputConstants.KEY_TAB) {
                String suffix=suggestions.suffix(id,category);
                if(suffix!=null) categoryInput.setValue(category+suffix);
                closeCategories();
                if(suffix!=null) return true;
            }
        }
        return super.keyPressed(event);
    }

    private int merge(Material incoming) {
        int remaining=incoming.count();
        for(int i=0;i<manual.size();i++) {
            var row=manual.get(i);
            var item=row.ingredient;
            if(!item.id().equals(incoming.id())||!item.components().equals(incoming.components())||!row.valid()) continue;
            int count=row.count();
            int add=Math.min(remaining,MAX_COUNT-count);
            row.quantity=Integer.toString(count+add);
            remaining-=add;
            if(remaining==0) return i;
        }
        manual.add(new Row(new Material(incoming.id(),remaining,incoming.components())));
        return manual.size()-1;
    }

    // Inventory slots and JEI are both sources for ghost ingredients. Never move a real stack.
    public void addItem(ItemStack stack) {
        if(stack.isEmpty()||!acceptsItems()) return;
        int added=merge(Material.exact(stack.copyWithCount(1)));
        if(added<offset||added>=offset+rows) offset=added;
        error=null;
        rebuildWidgets();
    }

    private void save(boolean confirmFree) {
        if(saving||!ClientState.developer) return;
        if(create&&(id.isBlank()||Identifier.tryParse(id.strip())==null)) {
            error=tr("invalid_id");
            return;
        }
        if(auto&&!autoValid) {
            error=tr("unsupported");
            return;
        }
        for(int i=0;i<manual.size();i++) {
            if(!manual.get(i).valid()) {
                auto=false;
                offset=i;
                error=tr("bad_count");
                rebuildWidgets();
                return;
            }
        }
        if(!auto&&manual.isEmpty()&&!confirmFree) {
            minecraft.gui.setScreen(new ConfirmScreen(yes->{
                minecraft.gui.setScreen(ClientState.developer?this:null);
                if(yes) save(true);
            },tr("confirm_free"),tr("confirm_free_detail")));
            return;
        }
        var request=Network.message("editor_save");
        request.putBoolean("create",create);
        request.putLong("revision",revision);
        request.putString("id",id.strip());
        request.putString("category",category.strip());
        request.putBoolean("auto",auto);
        request.putBoolean("hidden",hidden);
        if(confirmFree) request.putBoolean("confirmFree",true);
        try {
            Material.writeList(request,"manual",manual.stream().map(Row::material).toList(),minecraft.level.registryAccess());
            if(!fitsPacket(request)) {
                error=tr("too_large");
                return;
            }
        } catch(IOException tooLarge) {
            error=tr("too_large");
            return;
        } catch(RuntimeException invalid) {
            error=tr("invalid_material");
            return;
        }
        saving=true;
        error=null;
        rebuildWidgets();
        Network.request(request);
    }

    private static boolean fitsPacket(CompoundTag request) throws IOException {
        // ServerboundCustomPayloadPacket limits payloads to 32767 bytes. Count the encoded NBT,
        // not the number of items, since a single stack may itself contain an entire blueprint.
        try(var output=new DataOutputStream(OutputStream.nullOutputStream())) {
            NbtIo.writeAnyTag(request,output);
            return output.size()<=Short.MAX_VALUE;
        }
    }

    void result(CompoundTag response) {
        saving=false;
        if(response.getBooleanOr("ok",false)) {
            minecraft.gui.setScreen(parent);
            return;
        }
        if(response.contains("revision")) revision=response.getLongOr("revision",0L);
        error=TagIO.fromJson(response.getStringOr("error",""),minecraft.level.registryAccess());
        rebuildWidgets();
    }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        if(com.pureneko.buildswarm.ClientConfig.UI_BLUR.get()) extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        g.fill(0,0,width,height,0x5A070D13);
        window(g,font,left,margin,panelWidth,height-2*margin,title);
        if(!create) {
            String label=font.plainSubstrByWidth(id,panelWidth-font.width(title)-45);
            g.text(font,label,left+panelWidth-8-font.width(label),margin+8,CYAN,false);
        }
        var area=dropArea();
        var list=shown();
        boolean dropping=!drag.isEmpty()&&area.contains(mx,my);
        box(g,area.getX()-1,top-1,area.getWidth()+2,area.getHeight()+2,DEEP,dropping?CYAN:LINE);
        ItemStack tooltip=ItemStack.EMPTY;
        for(int i=0;i<rows&&offset+i<list.size();i++) {
            var material=list.get(offset+i).ingredient;
            int y=top+i*ROW_HEIGHT;
            var icon=material.icon();
            g.fill(left+6,y,left+panelWidth-6,y+18,ROW);
            g.item(icon,left+8,y+1);
            g.text(font,font.plainSubstrByWidth(material.displayName().getString(),panelWidth-125),left+28,y+5,TEXT,false);
            if(mx>=left+6&&mx<left+panelWidth-95&&my>=y&&my<y+18) tooltip=icon;
        }
        if(list.size()>rows) {
            int x=left+panelWidth-9;
            int h=Math.max(6,area.getHeight()*rows/list.size());
            int y=top+offset*(area.getHeight()-h)/(list.size()-rows);
            g.fill(x,y,x+3,y+h,AMBER);
        }
        if(list.isEmpty()||(acceptsItems()&&list.size()<rows)) {
            var caption=tr(auto?"unsupported":"drop");
            int start=top+list.size()*ROW_HEIGHT;
            int available=area.getHeight()-list.size()*ROW_HEIGHT;
            String hint=font.plainSubstrByWidth(caption.getString(),area.getWidth()-8);
            int center=start+available/2;
            if(!auto&&available>=45) {
                int c=width/2;
                g.fill(c-5,center-7,c+6,center-5,CYAN);
                g.fill(c,center-12,c+2,center-1,CYAN);
                center+=10;
            }
            g.text(font,hint,width/2-font.width(hint)/2,center-4,auto?RED:dropping?CYAN:MUTED,false);
        }
        for(int slot=0;slot<36;slot++) {
            int x=width/2-81+slot%9*18;
            int y=inventoryY()+slot/9*18+(slot>=27?3:0);
            boolean hovered=mx>=x&&mx<x+17&&my>=y&&my<y+17;
            boolean hot=hovered&&acceptsItems();
            box(g,x,y,17,17,hot?HOVER:slot>=27?ROW:DEEP,hot?CYAN:LINE);
            var stack=minecraft.player.getInventory().getItem((slot+9)%36);
            g.item(stack,x+1,y+1);
            g.itemDecorations(font,stack,x+1,y+1);
            if(hovered) tooltip=stack;
        }
        if(error!=null) {
            g.text(font,font.plainSubstrByWidth(error.getString(),panelWidth-12),left+6,inventoryY()-12,RED,false);
            if(mx>=left&&mx<left+panelWidth&&my>=inventoryY()-13&&my<inventoryY()) g.setTooltipForNextFrame(font,error,mx,my);
        } else {
            var note=acceptsItems()&&list.size()>=rows?tr("drop"):Component.translatable("container.inventory");
            String text=font.plainSubstrByWidth(note.getString(),panelWidth-12);
            int center=width/2,cut=font.width(text)/2+6,lineY=inventoryY()-8;
            if(center-cut>left+6) {
                g.fill(left+6,lineY,center-cut,lineY+1,LINE);
                g.fill(center+cut,lineY,left+panelWidth-6,lineY+1,LINE);
            }
            g.text(font,text,center-font.width(text)/2,lineY-4,MUTED,false);
        }
        int hoveredCategory=categoryAt(mx,my);
        super.extractRenderState(g,mx,hoveredCategory>=0?-1:my,partial);
        int edge=left+panelWidth/2;
        if(auto) g.fill(left+6,top-7,edge-2,top-5,CYAN);
        if(hidden) g.fill(edge+2,top-7,left+panelWidth-6,top-5,AMBER);
        if(categoriesOpen) drawCategories(g,mx,my,hoveredCategory);
        if(!drag.isEmpty()) g.item(drag,mx-8,my-8);
        else if(hoveredCategory<0&&!tooltip.isEmpty()) g.setTooltipForNextFrame(font,tooltip,mx,my);
    }

    private void drawCategories(GuiGraphicsExtractor g,int mx,int my,int hovered) {
        int x=left+6,y=categoryTop(),w=panelWidth-12,count=categoryRows(),h=count*CATEGORY_ROW;
        g.pose().pushMatrix();
        g.nextStratum();
        box(g,x-1,y-1,w+2,h+2,DEEP,CYAN);
        for(int i=0;i<count;i++) {
            int index=categoryOffset+i,top=y+i*CATEGORY_ROW;
            boolean selected=index==categoryIndex;
            if(selected||index==hovered) g.fill(x,top,x+w,top+CATEGORY_ROW,index==hovered?HOVER:ROW);
            if(selected) g.fill(x,top,x+2,top+CATEGORY_ROW,AMBER);
            String id=matches.get(index).toString();
            g.text(font,font.plainSubstrByWidth(id,w-12),x+5,top+3,selected?AMBER:TEXT,false);
        }
        if(matches.size()>count) {
            int thumb=Math.max(5,h*count/matches.size());
            int start=y+categoryOffset*(h-thumb)/(matches.size()-count);
            g.fill(x+w-3,start,x+w,start+thumb,MUTED);
        }
        g.pose().popMatrix();
        if(hovered>=0) {
            String id=matches.get(hovered).toString();
            if(font.width(id)>w-12) g.setTooltipForNextFrame(font,Component.literal(id),mx,my);
        }
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick) {
        double x=event.x(),y=event.y(); int button=ClientInput.buttonIndex(event.button());
        if(create&&!saving) {
            int index=categoryAt(x,y);
            if(index>=0) {
                if(button==0) chooseCategory(index);
                return true;
            }
            if(button==0&&categoryInput.isMouseOver(x,y)) {
                super.mouseClicked(event,doubleClick);
                showCategories();
                return true;
            }
            if(categoriesOpen) {
                closeCategories();
                clearFocus();
            }
        }
        int sx=(int)x-(width/2-81),sy=(int)y-inventoryY();
        if(sy>=54&&sy<57) return false;
        if(sy>=57) sy-=3;
        if(button==0&&acceptsItems()&&sx>=0&&sx<162&&sy>=0&&sy<72) {
            int slot=(sy/18*9+sx/18+9)%36;
            drag=minecraft.player.getInventory().getItem(slot).copy();
            return !drag.isEmpty();
        }
        return super.mouseClicked(event,doubleClick);
    }

    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double x=event.x(),y=event.y(); int button=ClientInput.buttonIndex(event.button());
        if(button==0&&!drag.isEmpty()) {
            if(dropArea().contains((int)x,(int)y)) addItem(drag);
            drag=ItemStack.EMPTY;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if(categoriesOpen&&(categoryAt(x,y)>=0||categoryInput.isMouseOver(x,y))) {
            int count=categoryRows();
            categoryOffset=Math.clamp(categoryOffset-(int)Math.signum(dy),0,matches.size()-count);
            categoryIndex=Math.clamp(categoryIndex,categoryOffset,categoryOffset+count-1);
            return true;
        }
        if(!saving&&dropArea().contains((int)x,(int)y)) {
            int next=Math.clamp(offset-(int)Math.signum(dy),0,Math.max(0,shown().size()-rows));
            if(offset!=next) {
                offset=next;
                rebuildWidgets();
            }
            return true;
        }
        return super.mouseScrolled(x,y,dx,dy);
    }

    @Override public void onClose() { if(!saving) minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
