package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Definition;
import com.pureneko.buildswarm.data.StructureCategory;
import java.util.*;
import java.util.stream.Collectors;
import lombok.var;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextComponentTranslation;

import static com.pureneko.buildswarm.client.SwarmUi.*;

final class BuildStructureList {
    private static final int SCROLLBAR=6;
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Row {
        StructureCategory group;
        Definition structure;
        int top;
        int height;
        int count;
    }

    private final int x,y,width,height,entryHeight,headerHeight;
    private final LinkedHashMap<ResourceLocation,Definition> visible=new LinkedHashMap<>();
    private final Set<ResourceLocation> collapsed=new HashSet<>();
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Thumbnail {
        ScenePreview view;
        Definition compact;

        Thumbnail(Definition original) {
            view=new ScenePreview();
            compact=ScenePreview.compact(original);
            view.yaw=45;
            view.pitch=25;
        }
    }
    private final Map<ResourceLocation,Thumbnail> thumbnails=new HashMap<>();
    private final List<Row> rows=new ArrayList<>();
    private String query;
    private ClientLibrary library;
    private int libraryRevision=-1;
    private static final ItemStack MAP=new ItemStack(net.minecraft.init.Items.MAP);
    private int revision=-1, contentHeight;
    private double scroll,dragOffset;
    private boolean dragging;

    BuildStructureList(int x,int y,int width,int height) {
        this.x=x; this.y=y; this.width=width; this.height=height;
        headerHeight=height<170?16:21;
        entryHeight=MathHelper.clamp((height-2*headerHeight)/3,30,51);
    }

    void restore(BuildStructureList previous) {
        if(previous==null) return;
        collapsed.addAll(previous.collapsed);
        scroll=previous.scroll;
        query=previous.query;
    }

    void reveal(ResourceLocation id) {
        collapsed.remove(ClientLibrary.GROUP);
        rebuild();
        for(var row:rows) if(row.structure()!=null&&row.structure().id().equals(id)) {
            if(row.top()+row.height()<=height) scroll=0;
            else if(row.top()<scroll||row.top()+row.height()>scroll+height)
                scroll=MathHelper.clamp(row.top()+row.height()-height,0,maxScroll());
            return;
        }
    }

    void update(String search,ClientLibrary library) {
        this.library=library;
        String normalized=search.trim().toLowerCase(Locale.ROOT);
        if(normalized.equals(query)&&revision==ClientState.catalogRevision&&libraryRevision==library.revision) return;
        libraryRevision=library.revision;
        if(!normalized.equals(query)) scroll=0;
        if(revision!=ClientState.catalogRevision) thumbnails.clear();
        query=normalized;
        revision=ClientState.catalogRevision;
        rebuild();
    }

    private void rebuild() {
        var groups=new LinkedHashMap<ResourceLocation,StructureCategory>();
        var members=new LinkedHashMap<ResourceLocation,LinkedHashSet<ResourceLocation>>();
        var assigned=new HashSet<ResourceLocation>();
        for(var group:ClientState.categories) {
            groups.put(group.id(),group);
            members.put(group.id(),new LinkedHashSet<>(group.structures()));
            assigned.addAll(group.structures());
        }
        for(var entry:ClientState.catalog.values()) {
            if(assigned.contains(entry.id())) continue;
            String category=entry.category();
            ResourceLocation id=category.trim().isEmpty()?null:Legacy.id(category.contains(":")?category:entry.id().getNamespace()+":"+category);
            groups.putIfAbsent(id,new StructureCategory(id,Integer.MAX_VALUE,Arrays.asList()));
            members.computeIfAbsent(id,ignored->new LinkedHashSet<>()).add(entry.id());
        }
        rows.clear();
        visible.clear();
        contentHeight=0;
        var privateGroup=new StructureCategory(ClientLibrary.GROUP,0,Arrays.asList());
        boolean all=ClientLibrary.tr("group").getUnformattedText().toLowerCase(Locale.ROOT).contains(query);
        var personal=library.entries.values().stream().filter(entry->all||entry.name().toLowerCase(Locale.ROOT).contains(query)).collect(Collectors.toList());
        if(all||!personal.isEmpty()) {
            rows.add(new Row(privateGroup,null,contentHeight,headerHeight,personal.size()));
            contentHeight+=headerHeight;
            if(!query.isEmpty()||!collapsed.contains(privateGroup.id())) for(var item:personal) {
                visible.put(item.row().id(),item.row());
                rows.add(new Row(privateGroup,item.row(),contentHeight,entryHeight,0));
                contentHeight+=entryHeight;
            }
        }
        for(var group:groups.values()) {
            String groupSearch=(group.title().getUnformattedText()+" "+Objects.toString(group.id(),"")).toLowerCase(Locale.ROOT);
            boolean groupMatches=groupSearch.contains(query);
            var matching=members.get(group.id()).stream().map(ClientState.catalog::get).filter(Objects::nonNull)
                .filter(definition->groupMatches||(definition.title().getUnformattedText()+" "+definition.id()).toLowerCase(Locale.ROOT).contains(query))
                .collect(Collectors.toList());
            if(matching.isEmpty()) continue;
            rows.add(new Row(group,null,contentHeight,headerHeight,matching.size()));
            contentHeight+=headerHeight;
            if(!query.isEmpty()||!collapsed.contains(group.id())) for(var entry:matching) {
                visible.put(entry.id(),entry);
                rows.add(new Row(group,entry,contentHeight,entryHeight,0));
                contentHeight+=entryHeight;
            }
        }
        scroll=MathHelper.clamp(scroll,0,maxScroll());
    }

    Definition visibleOrFirst(ResourceLocation id) {
        return visible.isEmpty()?null:visible.getOrDefault(id,visible.values().iterator().next());
    }

    boolean contains(double mouseX,double mouseY) {
        return mouseX>=x&&mouseX<x+width&&mouseY>=y&&mouseY<y+height;
    }

    private int scrollbarX() { return x+width-SCROLLBAR; }
    private int maxScroll() { return Math.max(0,contentHeight-height); }
    private int thumbHeight() { return Math.max(14,height*height/Math.max(1,contentHeight)); }
    private int thumbTop() { return y+(int)Math.round(scroll*(height-thumbHeight())/Math.max(1,maxScroll())); }

    void render(GuiGraphics g,Font font,Definition focused,int mouseX,int mouseY) {
        int offset=(int)scroll, right=maxScroll()>0?scrollbarX()-3:x+width;
        g.enableScissor(x,y,right,y+height);
        for(var row:rows) {
            int top=y+row.top()-offset, bottom=top+row.height();
            if(bottom<=y) continue;
            if(top>=y+height) break;
            boolean hover=mouseX>=x&&mouseX<right&&mouseY>=Math.max(top,y)&&mouseY<Math.min(bottom,y+height);
            if(row.structure()==null) {
                if(hover&&query.isEmpty()) g.fill(x,top,right,bottom,HOVER);
                int middle=top+headerHeight/2;
                g.fill(x+4,middle,x+11,middle+1,CYAN);
                if(query.isEmpty()&&collapsed.contains(row.group().id())) g.fill(x+7,middle-3,x+8,middle+4,CYAN);
                String count=String.valueOf(row.count());
                g.drawString(font,count,right-font.width(count)-5,middle-4,MUTED,false);
                var label=ClientLibrary.GROUP.equals(row.group().id())?ClientLibrary.tr("group"):row.group().title();
                g.drawString(font,font.plainSubstrByWidth(label.getUnformattedText(),right-x-font.width(count)-24),
                    x+16,middle-4,CYAN,false);
                continue;
            }
            var entry=row.structure();
            boolean selected=focused!=null&&entry.id().equals(focused.id());
            g.fill(x,top+1,right,bottom-1,selected?0xFF423528:hover?HOVER:ROW);
            if(selected||hover) g.fill(x,top+1,x+2,bottom-1,selected?AMBER:MUTED);
            int miniature=Math.min(56,Math.max(27,width/3));
            int titleX=x+miniature+7;
            var settings=ClientState.editorData.get(entry.id());
            boolean hidden=settings!=null&&settings.getBoolean("hidden");
            int center=top+entryHeight/2;
            var own=library.entries.get(entry.id());
            g.drawString(font,font.plainSubstrByWidth(library.title(entry).getUnformattedText(),right-titleX-3),titleX,center-10,
                own==null&&!entry.buildable()?RED:selected?AMBER:TEXT,false);
            var caption=hidden?StructureEditor.tr("hidden"):new TextComponentTranslation("buildswarm.block_count",own!=null?own.blocks():entry.cells().size());
            g.drawString(font,font.plainSubstrByWidth(caption.getUnformattedText(),right-titleX-3),titleX,center+2,hidden?AMBER:MUTED,false);
            if(own!=null&&entry.cells().isEmpty()) {
                g.renderItem(MAP,x+4+(miniature-16)/2,center-8);
                continue;
            }
            var thumbnail=thumbnails.computeIfAbsent(entry.id(),ignored->new Thumbnail(entry));
            thumbnail.view().draw(g,Arrays.asList(thumbnail.compact()),x+4,top+2,miniature,entryHeight-4,false);
        }
        g.disableScissor();
        if(maxScroll()>0) {
            int sx=scrollbarX(), thumb=thumbTop();
            g.fill(sx,y,x+width,y+height,DEEP);
            g.fill(sx+1,thumb,x+width-1,thumb+thumbHeight(),dragging?AMBER:MUTED);
        }
    }

    Definition entryAt(double mouseX,double mouseY) {
        if(!contains(mouseX,mouseY)||maxScroll()>0&&mouseX>=scrollbarX()-3) return null;
        double local=mouseY-y+(int)scroll;
        for(var row:rows) if(local>=row.top()&&local<row.top()+row.height()) return row.structure();
        return null;
    }

    boolean click(double mouseX,double mouseY,java.util.function.Consumer<Definition> select) {
        if(!contains(mouseX,mouseY)) return false;
        if(mouseX>=scrollbarX()&&maxScroll()>0) {
            int top=thumbTop();
            dragOffset=mouseY>=top&&mouseY<top+thumbHeight()?mouseY-top:thumbHeight()/2.0;
            dragging=true;
            drag(mouseY);
            return true;
        }
        if(maxScroll()>0&&mouseX>=scrollbarX()-3) return true;
        double local=mouseY-y+(int)scroll;
        for(var row:rows) {
            if(local<row.top()||local>=row.top()+row.height()) continue;
            if(row.structure()!=null) select.accept(row.structure());
            else if(query.isEmpty()) {
                if(!collapsed.add(row.group().id())) collapsed.remove(row.group().id());
                rebuild();
            }
            break;
        }
        return true;
    }

    boolean drag(double mouseY) {
        if(!dragging) return false;
        scroll=MathHelper.clamp((mouseY-y-dragOffset)/Math.max(1,height-thumbHeight())*maxScroll(),0,maxScroll());
        return true;
    }

    boolean release() {
        boolean wasDragging=dragging;
        dragging=false;
        return wasDragging;
    }

    boolean scroll(double mouseX,double mouseY,double amount) {
        if(amount==0||!contains(mouseX,mouseY)) return false;
        scroll=MathHelper.clamp(scroll-amount*entryHeight,0,maxScroll());
        return true;
    }
}
