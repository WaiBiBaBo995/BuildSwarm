package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.ClientConfig;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.external.ExternalBlueprint;
import com.pureneko.buildswarm.external.ExternalBlueprint.Region;
import com.pureneko.buildswarm.external.ImportableBlock;
import com.pureneko.buildswarm.network.Network;
import com.pureneko.buildswarm.util.UserMessageException;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.neoforged.fml.ModList;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import static com.pureneko.buildswarm.client.SwarmUi.*;

/** Local file selection, region cropping and missing block resolution. The server still checks every submitted cell. */
final class ExternalBlueprintScreen extends Screen {
    private enum Page { FILES,REGIONS,REPLACE }
    private final BuildScreen parent;
    private Page page=Page.FILES;
    private int x,y,w,h,left,right,footer,top,bottom,offset,otherOffset,split;
    private Component error;
    private Button next;
    private EditBox search;
    private boolean busy,scanned;
    private UUID pending;
    private int waitTicks;
    private Path folder;
    private List<Path> files=List.of(),filtered=List.of();
    private Path selected;
    private String filter="";
    private ExternalBlueprint file;
    private final Set<Region> enabled=new LinkedHashSet<>();
    private final int[] base=new int[3],end=new int[3];
    private final String[] crop=new String[6];
    private ExternalSelection selection;
    private List<String> unresolved;
    private String current;
    private List<Block> options=List.of(),matches=List.of();
    private Block target;
    private String highlighted;
    private ExternalSelection.Projection plan,elevation;

    ExternalBlueprintScreen(BuildScreen parent) {
        super(tr("title"));
        this.parent=parent;
        parent.library().beginImport();
    }

    private static Component tr(String key,Object... args) { return Component.translatable("buildswarm.external."+key,args); }
    private <T extends AbstractWidget> T control(T widget) {
        widget.active=!busy;
        return addRenderableWidget(widget);
    }

    @Override protected void init() {
        w=Math.min(540,width-12); h=Math.min(380,height-12);
        x=(width-w)/2; y=(height-h)/2;
        left=x+8; right=x+w-8; footer=y+h-27;
        int cancel=Math.min((w-22)/3,95);
        addRenderableWidget(button(left,footer,cancel,20,Component.translatable(page==Page.FILES?"gui.cancel":"gui.back"),false,b->onClose()));
        next=control(button(left+cancel+5,footer,right-left-cancel-5,20,tr(page==Page.FILES?"open":page==Page.REGIONS?"check":"preview"),
            true,b->proceed()));
        search=null;
        switch(page) {
            case FILES -> filesPage();
            case REGIONS -> regionsPage();
            case REPLACE -> replacePage();
        }
        refresh();
    }

    private void refresh() {
        next.active=!busy&&switch(page) {
            case FILES -> selected!=null;
            case REGIONS -> !enabled.isEmpty();
            case REPLACE -> selection.replacements.size()==unresolved.size();
        };
    }

    private void page(Page nextPage) {
        page=nextPage;
        error=null;
        pending=null;
        busy=false;
        offset=otherOffset=0;
        rebuildWidgets();
    }

    private void filesPage() {
        folder=minecraft.gameDirectory.toPath().resolve("schematics");
        int third=(right-left-8)/3;
        control(button(left,y+31,third,18,tr("browse"),false,b->browse()));
        control(button(left+third+4,y+31,third,18,tr("paste"),false,b->paste())).setTooltip(Tooltip.create(tr("paste_tip")));
        var held=control(button(left+2*third+8,y+31,right-left-2*third-8,18,tr("create"),false,b->offhand()));
        held.active&=ModList.get().isLoaded("create");
        held.setTooltip(Tooltip.create(tr("offhand")));
        search=control(input(font,left,y+53,right-left-65,18,tr("search")));
        search.setMaxLength(160);
        search.setValue(filter);
        search.setResponder(value->{filter=value;offset=0;filterFiles();});
        control(button(right-61,y+53,61,18,tr("refresh"),false,b->scan()));
        top=y+75; bottom=footer-27;
        if(!scanned) scan();
        else filterFiles();
    }

    private void scan() {
        scanned=true;
        try {
            if(!Files.isDirectory(folder)) files=List.of();
            else try(var stream=Files.find(folder,8,(path,attr)->attr.isRegularFile()&&!path.startsWith(folder.resolve("uploaded"))
                &&ExternalBlueprint.supported(path))) {
                files=stream.limit(4096).sorted(Comparator.comparing(this::label,String.CASE_INSENSITIVE_ORDER)).toList();
            }
            error=null;
        } catch(IOException|RuntimeException e) { files=List.of(); error=tr("scan_failed"); }
        filterFiles();
    }

    private String label(Path path) { return folder.relativize(path).toString(); }
    private void filterFiles() {
        String q=filter.toLowerCase(Locale.ROOT);
        filtered=files.stream().filter(p->label(p).toLowerCase(Locale.ROOT).contains(q)).toList();
        if(selected==null||!filtered.contains(selected)) selected=filtered.isEmpty()?null:filtered.getFirst();
        refresh();
    }

    private void browse() {
        try(var stack=MemoryStack.stackPush()) {
            var extensions=stack.pointers(stack.UTF8("*.litematic"),stack.UTF8("*.nbt"),stack.UTF8("*.json"));
            String path=TinyFileDialogs.tinyfd_openFileDialog(title.getString(),folder.toAbsolutePath()+java.io.File.separator,
                extensions,"Litematica / Create / Building Gadgets 2",false);
            if(path!=null) read(Path.of(path));
        } catch(RuntimeException ex) { error=tr("invalid"); }
    }

    @Override public void onFilesDrop(List<Path> files) {
        if(page==Page.FILES&&!busy&&!files.isEmpty()) read(files.getFirst());
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if(page==Page.FILES&&!busy&&Screen.isPaste(key)) { paste(); return true; }
        return super.keyPressed(key,scan,modifiers);
    }
    private void read(Path path) { load(()->ExternalBlueprint.read(path)); }
    private void paste() {
        String json=minecraft.keyboardHandler.getClipboard();
        load(()->ExternalBlueprint.gadgets(json,"Building Gadgets 2"));
    }
    private void offhand() {
        start();
        var tag=Network.message("external_create");
        tag.putUUID("request",pending);
        Network.request(tag);
    }

    static void receiveCreate(CompoundTag tag) {
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof ExternalBlueprintScreen screen)||!tag.hasUUID("request")
            ||!tag.getUUID("request").equals(screen.pending)) return;
        try {
            if(tag.contains("error")) screen.retry(Component.Serializer.fromJson(tag.getString("error"),mc.level.registryAccess()));
            else screen.loaded(ExternalBlueprint.create(tag.getCompound("source")));
        } catch(RuntimeException invalid) { screen.retry(tr("invalid")); }
    }

    private void start() {
        busy=true; error=null; pending=UUID.randomUUID(); waitTicks=0;
        rebuildWidgets();
    }
    @FunctionalInterface private interface Read { ExternalBlueprint get() throws IOException; }
    private void load(Read task) {
        start();
        var request=pending;
        CompletableFuture.supplyAsync(()->{
            try { return task.get(); }
            catch(IOException e) { throw new UserMessageException("external.invalid"); }
        },Util.ioPool()).whenCompleteAsync((file,failure)->{
            if(minecraft.screen!=this||!request.equals(pending)) return;
            if(failure==null) loaded(file);
            else retry(failure.getCause() instanceof UserMessageException e?e.component():tr("invalid"));
        },minecraft);
    }
    private void retry(Component message) {
        busy=false; pending=null; error=message; rebuildWidgets();
    }
    @Override public void tick() {
        if(busy&&++waitTicks>600) retry(Component.translatable("buildswarm.error.wait"));
    }
    private void loaded(ExternalBlueprint opened) {
        file=opened;
        enabled.clear(); enabled.addAll(file.regions());
        Arrays.fill(base,Integer.MAX_VALUE);
        Arrays.fill(end,Integer.MIN_VALUE);
        for(var region:enabled) for(int i=0;i<3;i++) {
            base[i]=Math.min(base[i],region.origin()[i]);
            end[i]=Math.max(end[i],region.origin()[i]+region.span(i)-1);
        }
        fit();
        page(Page.REGIONS);
    }

    private void fit() {
        for(int i=0;i<3;i++) {
            int a=end[i],b=base[i];
            for(var region:enabled) {
                a=Math.min(a,region.origin()[i]);
                b=Math.max(b,region.origin()[i]+region.span(i)-1);
            }
            crop[i]=Integer.toString(a-base[i]);
            crop[i+3]=Integer.toString(b-base[i]);
        }
    }

    private void regionsPage() {
        int side=Math.min((right-left)/4,72);
        control(button(left,y+31,side,18,tr("all"),false,b->{
            enabled.clear();enabled.addAll(file.regions());fit();rebuildWidgets();
        }));
        control(button(left+side+4,y+31,side,18,tr("none"),false,b->{enabled.clear();refresh();}));
        control(button(right-side-10,y+31,side+10,18,tr("fit"),false,b->{if(!enabled.isEmpty()){fit();rebuildWidgets();}}));
        top=y+53; bottom=footer-88;
        int label=Math.min(58,(right-left)/5);
        int field=(right-left-label-8)/3;
        for(int i=0;i<6;i++) {
            int k=i;
            var box=control(input(font,left+label+(i%3)*(field+4),bottom+16+(i/3)*22,field,18,
                Component.literal("XYZ".substring(i%3,i%3+1))));
            box.setMaxLength(9);
            box.setFilter(s->s.chars().allMatch(Character::isDigit));
            box.setValue(crop[i]);
            box.setResponder(s->{crop[k]=s;error=null;});
            box.setTooltip(Tooltip.create(tr("crop_tip")));
        }
    }

    private void check() {
        int[] lo=new int[3],hi=new int[3];
        for(int i=0;i<3;i++) {
            lo[i]=Integer.parseInt(crop[i])+base[i];
            hi[i]=Integer.parseInt(crop[i+3])+base[i];
            if(lo[i]>hi[i]||hi[i]>end[i]) throw new UserMessageException("external.bounds");
        }
        selection=new ExternalSelection(file.name(),file.regions().stream().filter(enabled::contains).toList(),lo,hi);
        if(selection.missing.isEmpty()&&selection.removedGlue()==0) { submit(); return; }
        unresolved=List.copyOf(selection.missing.keySet());
        current=unresolved.isEmpty()?null:unresolved.getFirst();
        if(options.isEmpty()&&current!=null) options=BuiltInRegistries.BLOCK.stream().filter(b->b.asItem()!=Items.AIR
            &&b.isEnabled(minecraft.level.enabledFeatures())&&ImportableBlock.ordinary(b.defaultBlockState())
            &&Assemblies.owner(b.defaultBlockState())==null).toList();
        target=null;
        page(Page.REPLACE);
    }

    private void replacePage() {
        top=y+57; bottom=footer-48;
        highlighted=null;
        split=left+(right-left)/2;
        if(unresolved.isEmpty()) return;
        String query=target==null?"":id(target);
        search=control(input(font,split+3,y+33,right-split-3,18,tr("find_block")));
        search.setMaxLength(256);
        search.setValue(query);
        search.setResponder(this::filterBlocks);
        filterBlocks(query);
        int bw=(right-left-12)/4;
        for(int i=0;i<4;i++) {
            boolean skip=i<2,all=i%2==1;
            control(button(left+(bw+4)*i,bottom+4,bw,18,tr(skip?all?"skip_all":"skip":all?"replace_all":"replace"),false,
                b->map(skip,all)));
        }
    }

    private static String id(Block block) { return BuiltInRegistries.BLOCK.getKey(block).toString(); }
    private void filterBlocks(String text) {
        otherOffset=0;
        String q=text.strip().toLowerCase(Locale.ROOT);
        matches=options.stream().filter(b->q.isBlank()||id(b).contains(q)||b.getName().getString().toLowerCase(Locale.ROOT).contains(q)).toList();
        var key=ResourceLocation.tryParse(q);
        target=key==null?null:BuiltInRegistries.BLOCK.getOptional(key).filter(matches::contains).orElse(null);
        if(target==null&&matches.size()==1) target=matches.getFirst();
    }

    private void map(boolean skip,boolean all) {
        var block=skip?Blocks.AIR:target;
        if(block==null) { error=tr("choose"); return; }
        if(all) {
            for(String name:unresolved) selection.replacements.putIfAbsent(name,block);
        } else selection.replacements.put(current,block);
        error=null;
        try { selection.review(); }
        catch(UserMessageException invalid) { error=invalid.component(); next.active=false; return; }
        String remaining=unresolved.stream().filter(s->!selection.replacements.containsKey(s)).findFirst().orElse(null);
        if(remaining!=null) {
            current=remaining;
            int row=unresolved.indexOf(current);
            if(row<offset||row>=offset+rows()) offset=row;
        }
        refresh();
    }

    private void proceed() {
        if(!next.active) return;
        try {
            switch(page) {
                case FILES -> read(selected);
                case REGIONS -> check();
                case REPLACE -> submit();
            }
        } catch(UserMessageException e) { error=e.component(); }
        catch(NumberFormatException e) { error=tr("bounds"); }
        catch(RuntimeException e) { error=tr("invalid"); }
    }
    private void submit() {
        if(selection.fragments()==0) {
            ExternalImport.submit(parent,selection.encode());
            return;
        }
        if(selection.count()==0) throw new UserMessageException("external.only_fragments");
        minecraft.setScreen(new ConfirmScreen(skip->{
            if(skip) ExternalImport.submit(parent,selection.encode());
            else {
                page=Page.REGIONS;
                offset=otherOffset=0;
                error=null;
                minecraft.setScreen(this);
            }
        },tr("fragments_title",selection.fragments()),tr("fragments_explain",selection.count()),
            tr("skip_fragments"),tr("recrop")));
    }
    @Override public void onClose() {
        if(page==Page.FILES) { pending=null; minecraft.setScreen(parent); }
        else page(page==Page.REGIONS?Page.FILES:Page.REGIONS);
    }
    @Override public boolean isPauseScreen() { return false; }

    private int rows() { return Math.max(1,(bottom-top-4)/18); }
    private int total() {
        return switch(page) {
            case FILES -> filtered.size();
            case REGIONS -> file.regions().size();
            case REPLACE -> unresolved.size();
        };
    }
    private boolean inside(double mx,double my) { return !busy&&mx>=left&&mx<right&&my>=top+2&&my<top+2+rows()*18; }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(button==0&&inside(mx,my)) {
            boolean options=page==Page.REPLACE&&mx>=split&&!unresolved.isEmpty();
            int i=(options?otherOffset:offset)+(int)(my-top-2)/18;
            if(i>=(options?matches.size():total())) return false;
            ClientSound.click(); error=null;
            setFocused(null);
            if(options) target=matches.get(i);
            else switch(page) {
                case FILES -> selected=filtered.get(i);
                case REGIONS -> {
                    var r=file.regions().get(i);
                    if(!enabled.remove(r)) enabled.add(r);
                    if(!enabled.isEmpty()) { fit();rebuildWidgets(); }
                }
                case REPLACE -> current=unresolved.get(i);
            }
            refresh();
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }

    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical) {
        if(!inside(mx,my)) return super.mouseScrolled(mx,my,horizontal,vertical);
        int step=(int)Math.signum(vertical)*Math.min(3,rows());
        if(page==Page.REPLACE&&mx>=split) otherOffset=Math.clamp(otherOffset-step,0,Math.max(0,matches.size()-rows()));
        else offset=Math.clamp(offset-step,0,Math.max(0,total()-rows()));
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        if(ClientConfig.UI_BLUR.get()) renderBlurredBackground(delta);
        g.fill(0,0,width,height,0x99070D13);
        int hovered=offset+(my-top-2)/18;
        boolean showMap=page==Page.REPLACE&&inside(mx,my)&&mx<split-3&&hovered<unresolved.size();
        var heading=page==Page.FILES?title:tr(page==Page.REGIONS?"regions":"missing",file.name());
        if(showMap) {
            var key=unresolved.get(hovered);
            var mapped=selection.replacements.get(key);
            heading=Component.literal(selection.missing.get(key)+" × "+key+(mapped==null?"":" → "+(mapped==Blocks.AIR?tr("skip").getString():id(mapped))));
        }
        window(g,font,x,y,w,h,heading);
        Component hint;
        if(page==Page.FILES) {
            list(g,mx,my,false);
            if(filtered.isEmpty()) g.drawCenteredString(font,tr("no_files"),width/2,(top+bottom)/2-4,MUTED);
            hint=tr("files",files.size());
        } else if(page==Page.REGIONS) {
            list(g,mx,my,false);
            g.drawCenteredString(font,Component.literal(enabled.size()+" / "+file.regions().size()),left+(right-left)*3/5,y+36,CYAN);
            int label=Math.min(58,(right-left)/5),field=(right-left-label-8)/3;
            for(int i=0;i<3;i++) g.drawCenteredString(font,"XYZ".substring(i,i+1),left+label+(field+4)*i+field/2,bottom+4,MUTED);
            g.drawString(font,tr("min"),left,bottom+21,TEXT,false);
            g.drawString(font,tr("max"),left,bottom+43,TEXT,false);
            hint=tr("crop_tip");
        } else {
            if(!unresolved.isEmpty()) {
                g.drawString(font,tr("remaining",unresolved.size()-selection.replacements.size()),left,y+38,AMBER,false);
                list(g,mx,my,false);
                if(showMap) highlight(g,unresolved.get(hovered));
                else list(g,mx,my,true);
            } else g.drawCenteredString(font,tr("ready",selection.count()),width/2,(top+bottom)/2,CYAN);
            hint=selection.removedGlue()>0?tr("glue",selection.removedGlue()):tr("mapping");
        }
        var lines=font.split(error!=null?error:busy?ClientLibrary.tr("loading"):hint,right-left);
        for(int i=0;i<Math.min(2,lines.size());i++) g.drawString(font,lines.get(i),left,footer-22+i*10,error!=null?RED:MUTED,false);
        for(var control:renderables) control.render(g,mx,my,delta);
    }

    private void highlight(GuiGraphics g,String type) {
        int a=split+3,width=right-a,half=(width-9)/2,height=bottom-top-22;
        if(!type.equals(highlighted)) {
            highlighted=type;
            plan=selection.projection(type,false,half,height);
            elevation=selection.projection(type,true,half,height);
        }
        box(g,a,top,width,bottom-top,DEEP,LINE);
        g.fill(a+width/2,top+3,a+width/2+1,bottom-3,LINE);
        for(int i=0;i<2;i++) {
            int x=a+3+i*(half+3);
            var map=i==0?plan:elevation;
            String axes=i==0?"X / Z":"X / Y";
            g.drawCenteredString(font,axes,x+half/2,top+5,RED);
            double scale=Math.min(half/(double)map.width(),height/(double)map.height());
            int x0=x+(half-(int)(map.width()*scale))/2;
            int y0=top+17+(height-(int)(map.height()*scale))/2;
            // Coalesce horizontal runs to keep the draw cost bounded by the thumbnail's size.
            for(int row=0;row<map.height();row++) {
                int index=row*map.width();
                for(int col=0;col<map.width();) {
                    int value=map.pixels()[index+col],end=col+1;
                    while(end<map.width()&&map.pixels()[index+end]==value) end++;
                    if(value!=0) g.fill(x0+(int)(col*scale),y0+(int)(row*scale),
                        x0+(int)(end*scale),y0+(int)((row+1)*scale),value==2?RED:0xFF546D7A);
                    col=end;
                }
            }
        }
    }

    private void list(GuiGraphics g,int mx,int my,boolean targets) {
        int count=targets?matches.size():total();
        int limit=Math.max(0,count-rows());
        if(targets) otherOffset=Math.min(otherOffset,limit);
        else offset=Math.min(offset,limit);
        int start=targets?otherOffset:offset;
        int a=targets?split+3:left,b=page==Page.REPLACE&&!targets?split-3:right;
        box(g,a,top,b-a,bottom-top,DEEP,LINE);
        if(limit>0) {
            int height=bottom-top-4;
            int thumb=Math.max(5,height*rows()/count);
            int pos=top+2+(height-thumb)*start/limit;
            g.fill(b-4,pos,b-2,pos+thumb,CYAN);
        }
        for(int r=0;r<rows()&&r+start<count;r++) {
            int i=start+r,ty=top+2+r*18;
            boolean hover=mx>=a&&mx<b&&my>=ty&&my<ty+18;
            boolean active;
            String text;
            int color=TEXT;
            int tx=a+6;
            if(targets) {
                var block=matches.get(i);
                active=target==block;
                text=block.getName().getString()+"  "+id(block);
                g.renderItem(block.asItem().getDefaultInstance(),tx,ty+1);
                tx+=19;
            } else if(page==Page.FILES) {
                active=filtered.get(i).equals(selected);
                text=label(filtered.get(i));
            } else if(page==Page.REGIONS) {
                var region=file.regions().get(i);
                active=enabled.contains(region);
                text=(active?"[+]  ":"[ ]  ")+region.name()+"   "+region.span(0)+" × "+region.span(1)+" × "+region.span(2);
                color=active?CYAN:MUTED;
            } else {
                var key=unresolved.get(i);
                active=key.equals(current);
                Block mapped=selection.replacements.get(key);
                color=mapped==null?RED:mapped==Blocks.AIR?MUTED:CYAN;
                text=selection.missing.get(key)+" × "+key+(mapped==null?"":" → "+(mapped==Blocks.AIR?tr("skip").getString():id(mapped)));
            }
            if(active||hover) g.fill(a+2,ty,b-5,ty+17,hover?HOVER:ROW);
            if(active) g.fill(a+2,ty,a+4,ty+17,AMBER);
            g.drawString(font,font.plainSubstrByWidth(text,b-tx-7),tx,ty+5,color,false);
            if(hover&&(page!=Page.REPLACE||targets)&&font.width(text)>b-tx-7) setTooltipForNextRenderPass(Component.literal(text));
        }
    }
}
