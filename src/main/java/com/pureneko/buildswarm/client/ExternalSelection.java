package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.external.ExternalBlueprint;
import com.pureneko.buildswarm.external.ExternalBlueprint.Region;
import com.pureneko.buildswarm.external.ImportableBlock;
import com.pureneko.buildswarm.util.UserMessageException;
import it.unimi.dsi.fastutil.ints.Int2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Merge selected regions in relative coordinates. Conversions never change the source file or the original items. */
final class ExternalSelection {
    private record Entry(Region region,CompoundTag state,BlockState resolved) {
        String name() { return state.getStringOr("Name",""); }
    }
    private final List<Entry> entries=new ArrayList<>();
    private final Int2IntLinkedOpenHashMap cells=new Int2IntLinkedOpenHashMap();
    private final Map<Integer,CompoundTag> decorations=new LinkedHashMap<>();
    private final IntOpenHashSet fragments=new IntOpenHashSet();
    private BlockState[] resolved;
    private int remaining;
    private final int[] min,max;
    private final String name;
    final Map<String,Integer> missing=new LinkedHashMap<>();
    final Map<String,Block> replacements=new HashMap<>();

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
        int[] ids=new int[region.palette().size()];
        Arrays.fill(ids,-2);
        region.source().visit(lo,hi,(x,y,z,index)->{
            if(index<0||index>=ids.length) throw new UserMessageException("external.invalid");
            int key=key(region,x,y,z);
            if(key<0) return;
            if(ids[index]==-2) {
                var tag=region.palette().getCompoundOrEmpty(index);
                String name=tag.getStringOr("Name","");
                if(switch(name) {
                    case "minecraft:air","minecraft:cave_air","minecraft:void_air","minecraft:structure_void",
                         "minecraft:water","minecraft:lava" -> true;
                    default -> false;
                }) ids[index]=-1;
                else {
                    ids[index]=entries.size();
                    entries.add(new Entry(region,tag,resolve(region,tag,null)));
                }
            }
            if(ids[index]<0) return;
            int previous=cells.putIfAbsent(key,ids[index]);
            if(previous>=0&&previous!=ids[index]&&!entries.get(previous).state.equals(entries.get(ids[index]).state))
                throw new UserMessageException("external.overlap");
            if(cells.size()>ExternalBlueprint.MAX_BLOCKS) throw new UserMessageException("external.block_limit");
        });
        for(var value:region.decor()) {
            var tag=(CompoundTag)value;
            int[] pos=tag.getIntArray("pos").orElseThrow();
            if(pos.length!=3) continue;
            int key=key(region,pos[0],pos[1],pos[2]);
            if(key>=0&&cells.containsKey(key)) decorations.putIfAbsent(key,tag);
        }
    }

    private static BlockState resolve(Region region,CompoundTag data,Block replacement) {
        var id=Identifier.tryParse(data.getStringOr("Name",""));
        var block=replacement!=null?replacement:id==null?null:BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if(block==null||!block.isEnabled(Minecraft.getInstance().level.enabledFeatures())) return null;
        var state=block.defaultBlockState();
        var properties=data.getCompoundOrEmpty("Properties");
        for(var name:properties.keySet()) {
            var property=block.getStateDefinition().getProperty(name);
            var value=property==null?null:property(state,property,properties.getStringOr(name,""));
            if(value!=null) state=value;
            else if(replacement==null) return null;
        }
        if(state.hasProperty(BlockStateProperties.WATERLOGGED)) state=state.setValue(BlockStateProperties.WATERLOGGED,false);
        if(!ImportableBlock.ordinary(state)) {
            if(replacement==null) return null;
            // A property transferred from a rejected source must not reintroduce a forbidden state.
            state=replacement.defaultBlockState();
        }
        return state.mirror(region.mirror()).rotate(region.rotation());
    }

    private static <T extends Comparable<T>> BlockState property(BlockState state,Property<T> prop,String name) {
        return prop.getValue(name).map(value->state.setValue(prop,value)).orElse(null);
    }

    int count() { return remaining; }
    int fragments() { return fragments.size(); }

    record Projection(int width,int height,byte[] pixels) {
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
        if(replacements.size()!=missing.size()) return;
        resolved=new BlockState[entries.size()];
        for(int i=0;i<entries.size();i++) {
            var entry=entries.get(i);
            if(entry.resolved()!=null) resolved[i]=entry.resolved();
            else {
                var replacement=replacements.get(entry.name());
                if(replacement==null) throw new UserMessageException("external.unresolved");
                if(replacement!=Blocks.AIR) resolved[i]=resolve(entry.region,entry.state,replacement);
            }
        }
        remaining=0;
        for(var it=cells.int2IntEntrySet().fastIterator();it.hasNext();) {
            var cell=it.next();
            var state=resolved[cell.getIntValue()];
            if(state==null||state.isAir()) continue;
            if(intact(cell.getIntKey(),state)) remaining++;
            else fragments.add(cell.getIntKey());
        }
    }

    private BlockState neighbor(int key,Direction direction) {
        int x=(key>>>18)+direction.getStepX(),y=(key>>>9&511)+direction.getStepY(),z=(key&511)+direction.getStepZ();
        if(x<0||y<0||z<0||x>=512||y>=512||z>=512) return null;
        int entry=cells.get(x<<18|y<<9|z);
        return entry<0?null:resolved[entry];
    }

    private boolean intact(int key,BlockState state) {
        if(state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            var half=state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
            var other=neighbor(key,half==DoubleBlockHalf.LOWER?Direction.UP:Direction.DOWN);
            if(other==null||other.getBlock()!=state.getBlock()||other.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==half)
                return false;
            return !(state.getBlock() instanceof DoorBlock)||other.setValue(DoorBlock.HALF,half).equals(state);
        }
        if(state.hasProperty(BedBlock.PART)) {
            var part=state.getValue(BedBlock.PART);
            var facing=state.getValue(BedBlock.FACING);
            var other=neighbor(key,part==BedPart.FOOT?facing:facing.getOpposite());
            return other!=null&&other.getBlock()==state.getBlock()&&other.getValue(BedBlock.PART)!=part
                &&other.getValue(BedBlock.FACING)==facing;
        }
        if(state.getBlock() instanceof ChestBlock&&state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE) {
            var other=neighbor(key,ChestBlock.getConnectedDirection(state));
            return state.setValue(ChestBlock.TYPE,state.getValue(ChestBlock.TYPE).getOpposite()).equals(other);
        }
        return true;
    }

    private static boolean decorative(BlockState state,CompoundTag data) {
        var block=state.getBlock();
        if(block instanceof SignBlock) return data.contains("front")||data.contains("back");
        if(block instanceof AbstractBannerBlock) return data.contains("patterns");
        return false;
    }

    CompoundTag encode() {
        if(resolved==null||replacements.size()!=missing.size()) throw new UserMessageException("external.unresolved");
        var result=new CompoundTag();
        result.putString("name",name);
        var palette=new ListTag();
        var indices=new HashMap<BlockState,Integer>();
        var decor=new ListTag();
        int[] blocks=new int[remaining*4];
        int n=0;
        for(var it=cells.int2IntEntrySet().fastIterator();it.hasNext();) {
            var cell=it.next();
            var state=resolved[cell.getIntValue()];
            if(state==null||state.isAir()||fragments.contains(cell.getIntKey())) continue;
            int k=cell.getIntKey();
            blocks[n++]=k>>>18;
            blocks[n++]=k>>>9&511;
            blocks[n++]=k&511;
            blocks[n++]=indices.computeIfAbsent(state,s->{palette.add(com.pureneko.buildswarm.data.Voxels.writeState(s));return palette.size()-1;});
            var data=decorations.get(k);
            if(data!=null&&decorative(state,data)) {
                var copy=data.copy();
                copy.putIntArray("pos",xyz(k));
                decor.add(copy);
            }
        }
        if(n==0) throw new UserMessageException("external.empty");
        result.put("palette",palette);
        result.putIntArray("blocks",n==blocks.length?blocks:Arrays.copyOf(blocks,n));
        result.put("decor",decor);
        return result;
    }
}
