package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.data.ModernState;
import com.pureneko.buildswarm.external.ExternalBlueprint;
import com.pureneko.buildswarm.external.ExternalBlueprint.Region;
import com.pureneko.buildswarm.external.ImportableBlock;
import com.pureneko.buildswarm.util.UserMessageException;
import it.unimi.dsi.fastutil.ints.Int2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.*;
import lombok.var;
import net.minecraft.block.*;
import net.minecraft.block.properties.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

/** Merge selected regions in relative coordinates. Conversions never change the source file or the original items. */
final class ExternalSelection {
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Entry {
        Region region;
        NBTTagCompound state;
        IBlockState resolved;

        String name() { return state.getString("Name"); }
    }
    private final List<Entry> entries=new ArrayList<>();
    private final Int2IntLinkedOpenHashMap cells=new Int2IntLinkedOpenHashMap();
    private final Map<Integer,NBTTagCompound> decorations=new LinkedHashMap<>();
    private final IntOpenHashSet fragments=new IntOpenHashSet();
    private IBlockState[] resolved;
    private boolean ready;
    private int remaining;
    private final int[] min,max;
    private final String name;
    final Map<String,Integer> missing=new LinkedHashMap<>();
    final Map<String,Block> replacements=new HashMap<>();
    private int removedGlue;

    ExternalSelection(String name,List<Region> regions,int[] min,int[] max) {
        this.name=name.length()<=256?name:name.substring(0,Character.isHighSurrogate(name.charAt(255))?255:256);
        this.min=min;
        this.max=max;
        for(int i=0;i<3;i++) {
            if(min[i]>max[i]) throw new UserMessageException("external.bounds");
            if(max[i]-min[i]>=ExternalBlueprint.MAX_AXIS) throw new UserMessageException("external.crop_limit");
        }
        cells.defaultReturnValue(-1);
        for(var region:regions) add(region);
        if(cells.isEmpty()) throw new UserMessageException("external.empty");
        for(int id:cells.values()) {
            var entry=entries.get(id);
            if(entry.resolved==null) missing.merge(entry.name(),1,Integer::sum);
        }
        review();
    }

    // Each axis has at most 512 positions after cropping.
    private int key(Region region,int x,int y,int z) {
        int a=region.x(x,z)-min[0],b=region.origin()[1]+y-min[1],c=region.z(x,z)-min[2];
        if(a<0||b<0||c<0||a>max[0]-min[0]||b>max[1]-min[1]||c>max[2]-min[2]) return -1;
        return a<<18|b<<9|c;
    }
    private static int[] xyz(int key) { return new int[]{key>>>18,key>>>9&511,key&511}; }

    private void add(Region region) {
        int[] lo=new int[3],hi=new int[3];
        for(int i=0;i<3;i++) {
            lo[i]=Math.max(0,min[i]-region.origin()[i]);
            hi[i]=Math.min(region.span(i)-1,max[i]-region.origin()[i]);
            if(lo[i]>hi[i]) return;
        }
        int[] ids=new int[region.palette().tagCount()];
        Arrays.fill(ids,-2);
        region.source().visit(lo,hi,(x,y,z,index)->{
            if(index<0||index>=ids.length) throw new UserMessageException("external.invalid");
            int key=key(region,x,y,z);
            if(key<0) return;
            if(ids[index]==-2) {
                var tag=region.palette().getCompoundTagAt(index);
                String name=tag.getString("Name");
                if("minecraft:air".equals(name)||"minecraft:cave_air".equals(name)||"minecraft:void_air".equals(name)
                    ||"minecraft:structure_void".equals(name)||"minecraft:water".equals(name)||"minecraft:lava".equals(name)) ids[index]=-1;
                else {
                    ids[index]=entries.size();
                    entries.add(new Entry(region,tag,resolve(region,tag,null)));
                }
            }
            if(ids[index]<0) return;
            int previous=cells.get(key);
            if(previous<0) cells.put(key,ids[index]);
            if(previous>=0&&previous!=ids[index]&&!entries.get(previous).state.equals(entries.get(ids[index]).state))
                throw new UserMessageException("external.overlap");
            if(cells.size()>ExternalBlueprint.MAX_BLOCKS) throw new UserMessageException("external.block_limit");
        });
        for(var value:region.decor()) {
            var tag=(NBTTagCompound)value;
            int[] pos=tag.getIntArray("pos");
            if(pos.length!=3) continue;
            int key=key(region,pos[0],pos[1],pos[2]);
            if(key>=0&&cells.containsKey(key)) decorations.putIfAbsent(key,tag);
        }
        removedGlue+=region.glue().tagCount();
    }

    private static IBlockState resolve(Region region,NBTTagCompound data,Block replacement) {
        IBlockState state;
        if(replacement==null) {
            if(Legacy.id(data.getString("Name"))==null) return null;
            try { state=ModernState.read(data); }
            catch(RuntimeException unsupported) { return null; }
            if(state==null||(!ImportableBlock.ordinary(state)&&Assemblies.owner(state)==null)) return null;
        } else {
            state=replacement.getDefaultState();
            var properties=data.getCompoundTag("Properties");
            for(var property:state.getPropertyKeys()) if(properties.hasKey(property.getName()))
                state=property(state,property,properties.getString(property.getName()));
            if(!ImportableBlock.ordinary(state)) state=replacement.getDefaultState();
        }
        return IEDummyAdapter.rotate(state.withMirror(region.mirror()),region.rotation());
    }

    private static <T extends Comparable<T>> IBlockState property(IBlockState state,IProperty<T> prop,String value) {
        return prop.parseValue(value).transform(v->state.withProperty(prop,v)).or(state);
    }

    int count() { return remaining; }
    boolean ready() { return ready; }
    int fragments() { return fragments.size(); }
    int removedGlue() { return removedGlue; }

    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    static class Projection {
        int width;
        int height;
        byte[] pixels;

        void mark(int col,int row,byte value) {
            int i=row*width+col;
            if(pixels[i]<value) pixels[i]=value;
        }
    }

    // Mark all layers, including hidden blocks. Downsampling always favors a highlighted cell.
    Projection projection(String type,boolean elevation,int width,int height) {
        int axis=elevation?1:2;
        int sx=max[0]-min[0]+1,sy=max[axis]-min[axis]+1;
        double scale=Math.min(1,Math.min(width/(double)sx,height/(double)sy));
        int w=Math.max(1,(int)Math.round(sx*scale)),h=Math.max(1,(int)Math.round(sy*scale));
        var map=new Projection(w,h,new byte[w*h]);
        for(var it=cells.int2IntEntrySet().fastIterator();it.hasNext();) {
            var cell=it.next();
            int key=cell.getIntKey(),x=key>>>18,y=elevation?sy-1-(key>>>9&511):key&511;
            var entry=entries.get(cell.getIntValue());
            boolean marked=entry.resolved()==null&&type.equals(entry.name());
            map.mark(x*w/sx,y*h/sy,(byte)(marked?2:1));
        }
        return map;
    }

    // Check the final cropped, transformed and remapped selection. A clipped door must never
    // discard other complete doors sharing its palette entry.
    void review() {
        fragments.clear();
        ready=false;
        if(replacements.size()!=missing.size()) return;
        resolved=new IBlockState[entries.size()];
        var machines=new BitSet(entries.size());
        for(int i=0;i<entries.size();i++) {
            var entry=entries.get(i);
            if(entry.resolved()!=null) resolved[i]=entry.resolved();
            else {
                var replacement=replacements.get(entry.name());
                if(replacement==null) throw new UserMessageException("external.unresolved");
                if(replacement!=Blocks.AIR) resolved[i]=resolve(entry.region,entry.state,replacement);
            }
            if(resolved[i]!=null&&IEDummyAdapter.isDummy(resolved[i]))
                machines.set(i);
        }
        if(!machines.isEmpty()) checkMachines(machines);
        remaining=0;
        for(var it=cells.int2IntEntrySet().fastIterator();it.hasNext();) {
            var cell=it.next();
            var state=resolved[cell.getIntValue()];
            if(state==null||state.getBlock()==Blocks.AIR) continue;
            if(intact(cell.getIntKey(),state)) remaining++;
            else fragments.add(cell.getIntKey());
        }
        ready=true;
    }

    // An assembly may span several regions. Consume each occupied position once so that
    // adjacent machines cannot share a slave, and clipped machines fail before upload.
    private void checkMachines(BitSet machines) {
        var pending=new LinkedHashMap<BlockPos,IBlockState>();
        for(var it=cells.int2IntEntrySet().fastIterator();it.hasNext();) {
            var cell=it.next();
            if(!machines.get(cell.getIntValue())) continue;
            int k=cell.getIntKey();
            pending.put(new BlockPos(k>>>18,k>>>9&511,k&511),resolved[cell.getIntValue()]);
        }
        while(!pending.isEmpty()) {
            var first=pending.entrySet().iterator().next();
            var pos=first.getKey();
            var state=first.getValue();
            var ref=IEDummyAdapter.identify(pos,state,pending);
            if(ref!=null) for(var part:IEDummyAdapter.preview(ref)) pending.remove(part.pos());
            if(pending.containsKey(pos))
                throw new UserMessageException("external.incomplete_machine",state.getBlock().getLocalizedName());
        }
    }

    private IBlockState neighbor(int key,EnumFacing direction) {
        int x=(key>>>18)+direction.getXOffset(),y=(key>>>9&511)+direction.getYOffset(),z=(key&511)+direction.getZOffset();
        if(x<0||y<0||z<0||x>=512||y>=512||z>=512) return null;
        int entry=cells.get(x<<18|y<<9|z);
        return entry<0?null:resolved[entry];
    }

    private boolean intact(int key,IBlockState state) {
        if(state.getBlock() instanceof BlockDoor) {
            var half=state.getValue(BlockDoor.HALF);
            var other=neighbor(key,half==BlockDoor.EnumDoorHalf.LOWER?EnumFacing.UP:EnumFacing.DOWN);
            return other!=null&&other.getBlock()==state.getBlock()&&other.getValue(BlockDoor.HALF)!=half;
        }
        if(state.getBlock() instanceof BlockDoublePlant) {
            var half=state.getValue(BlockDoublePlant.HALF);
            var other=neighbor(key,half==BlockDoublePlant.EnumBlockHalf.LOWER?EnumFacing.UP:EnumFacing.DOWN);
            return other!=null&&other.getBlock()==state.getBlock()&&other.getValue(BlockDoublePlant.HALF)!=half;
        }
        if(state.getBlock() instanceof BlockBed) {
            var part=state.getValue(BlockBed.PART);
            var facing=state.getValue(BlockBed.FACING);
            var other=neighbor(key,part==BlockBed.EnumPartType.FOOT?facing:facing.getOpposite());
            return other!=null&&other.getBlock()==state.getBlock()&&other.getValue(BlockBed.PART)!=part
                &&other.getValue(BlockBed.FACING)==facing;
        }
        return true;
    }

    private static boolean decorative(IBlockState state,NBTTagCompound data) {
        Block block=state.getBlock();
        if(block instanceof BlockSign) return data.hasKey("front");
        return block instanceof BlockBanner&&data.hasKey("patterns");
    }

    NBTTagCompound encode() {
        if(!ready||replacements.size()!=missing.size()) throw new UserMessageException("external.unresolved");
        var result=new NBTTagCompound();
        result.setString("name",name);
        var palette=new NBTTagList();
        var indices=new HashMap<IBlockState,Integer>();
        var decor=new NBTTagList();
        var boxes=new NBTTagList();
        int[] blocks=new int[remaining*4];
        int n=0;
        for(var it=cells.int2IntEntrySet().fastIterator();it.hasNext();) {
            var cell=it.next();
            var state=resolved[cell.getIntValue()];
            if(state==null||state.getBlock()==Blocks.AIR||fragments.contains(cell.getIntKey())) continue;
            int k=cell.getIntKey();
            blocks[n++]=k>>>18;
            blocks[n++]=k>>>9&511;
            blocks[n++]=k&511;
            blocks[n++]=indices.computeIfAbsent(state,s->{palette.appendTag(ModernState.write(s));return palette.tagCount()-1;});
            var data=decorations.get(k);
            if(data!=null&&decorative(state,data)) {
                var copy=data.copy();
                copy.setIntArray("pos",xyz(k));
                decor.appendTag(copy);
            }
        }
        if(n==0) throw new UserMessageException("external.empty");
        result.setTag("palette",palette);
        result.setIntArray("blocks",n==blocks.length?blocks:Arrays.copyOf(blocks,n));
        result.setTag("decor",decor);
        result.setTag("glue",boxes);
        return result;
    }
}
