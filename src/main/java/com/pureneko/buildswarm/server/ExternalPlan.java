package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.external.ExternalBlueprint;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Convert untrusted interchange data into bounded, indivisible construction sections. */
final class ExternalPlan {
    private final Map<BlockPos,BlockState> states=new LinkedHashMap<>();
    private final Map<BlockPos,Integer> indices=new HashMap<>();
    private final int[] parent;
    private final int axis=Config.MAX_AXIS.get();
    private final int limit;
    private ExternalPlan(int n) {
        parent=new int[n];
        for(int i=0;i<n;i++) parent[i]=i;
        int drones=Config.DRONE_SLOTS.get()*64;
        limit=(int)Math.min(Config.MAX_BLOCKS.get(),(long)drones*Config.BLOCKS_PER_DRONE.get()+Config.FREE_BLOCKS.get());
    }
    private static UserMessageException invalid() { return new UserMessageException("personal.invalid"); }
    private static UserMessageException tooLarge() { return new UserMessageException("error.structure_size"); }
    private static boolean outside(BlockPos p) {
        int cap=ExternalBlueprint.MAX_AXIS;
        return p.getX()<0||p.getY()<0||p.getZ()<0||p.getX()>=cap||p.getY()>=cap||p.getZ()>=cap;
    }
    private int root(int id) {
        while(id!=parent[id]) {
            parent[id]=parent[parent[id]];
            id=parent[id];
        }
        return id;
    }
    private int group(BlockPos pos) {
        var id=indices.get(pos);
        if(id==null) throw invalid();
        return root(id);
    }
    private void join(BlockPos a,BlockPos b) {
        int x=group(a),y=group(b);
        if(x!=y) parent[Math.max(x,y)]=Math.min(x,y);
    }

    static List<Definition> resolve(ServerPlayer player,CompoundTag source) {
        var data=source.getIntArray("blocks").orElseGet(()->new int[0]);
        if(data.length==0||data.length%4!=0||data.length/4>ExternalBlueprint.MAX_BLOCKS) throw tooLarge();
        var planner=new ExternalPlan(data.length/4);
        var raw=source.getListOrEmpty("palette");
        if(raw.isEmpty()||raw.size()>65536) throw invalid();
        var palette=new ArrayList<BlockState>();
        for(var t:raw) {
            if(!(t instanceof CompoundTag tag)) throw invalid();
            palette.add(PersonalTemplate.readState(player,tag));
        }
        for(int i=0;i<data.length;i+=4) {
            var pos=new BlockPos(data[i],data[i+1],data[i+2]);
            int index=data[i+3];
            if(outside(pos)||index<0||index>=palette.size()||planner.states.put(pos,palette.get(index))!=null) throw invalid();
            planner.indices.put(pos,i/4);
        }
        return planner.partition(player,source);
    }

    private List<Definition> partition(ServerPlayer player,CompoundTag source) {
        states.forEach((pos,state)->{
            if(state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF))
                join(pos,state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.LOWER?pos.above():pos.below());
            if(state.hasProperty(BedBlock.PART)) {
                var dir=state.getValue(BedBlock.FACING);
                join(pos,pos.relative(state.getValue(BedBlock.PART)==BedPart.FOOT?dir:dir.getOpposite()));
            }
            if(state.getBlock() instanceof ChestBlock&&state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE)
                join(pos,pos.relative(ChestBlock.getConnectedDirection(state)));
        });
        var decor=ImportedDecor.read(player,source,states);
        // Spatial order keeps adjacent blocks together. A group can straddle a grid line
        // without being split: the next section starts at that entire group's bounds.
        var ordered=new ArrayList<>(states.keySet());
        ordered.sort(Comparator.comparingInt((BlockPos p)->p.getY()/axis)
            .thenComparingInt(p->p.getZ()/axis).thenComparingInt(p->p.getX()/axis)
            .thenComparing(BlockPos::compareTo));
        int[] head=new int[parent.length],next=new int[parent.length];
        Arrays.fill(head,-1);
        for(int i=ordered.size()-1;i>=0;i--) {
            int key=group(ordered.get(i));
            next[i]=head[key]; head[key]=i;
        }
        var sections=new ArrayList<Section>();
        Section section=null;
        for(var pos:ordered) {
            int key=group(pos),first=head[key];
            if(first<0) continue;
            head[key]=-1;
            var min=pos; var max=pos;
            int n=0;
            for(int i=first;i>=0;i=next[i]) {
                var p=ordered.get(i);
                min=BlockPos.min(min,p); max=BlockPos.max(max,p); n++;
            }
            if(section==null||!section.fits(min,max,n)) {
                section=null;
                // A pair on a section boundary may have opened a new section early.
                for(int j=sections.size()-1;j>=Math.max(0,sections.size()-8);j--) {
                    var previous=sections.get(j);
                    if(previous.fits(min,max,n)) { section=previous; break; }
                }
            }
            if(section==null) {
                section=new Section();
                if(!section.fits(min,max,n)) throw tooLarge();
                sections.add(section);
                PersonalTemplate.checkBatch(sections.size(),1);
            }
            for(int i=first;i>=0;i=next[i]) {
                var p=ordered.get(i);
                section.cells.add(new Cell(p,states.get(p),decor.get(p)));
            }
            section.min=BlockPos.min(section.min,min);
            section.max=BlockPos.max(section.max,max);
        }
        return sections.stream().map(Section::definition).toList();
    }

    private final class Section {
        final List<Cell> cells=new ArrayList<>();
        BlockPos min=new BlockPos(512,512,512),max=BlockPos.ZERO;
        boolean fits(BlockPos lo,BlockPos hi,int n) {
            var span=BlockPos.max(max,hi).subtract(BlockPos.min(min,lo));
            return n+cells.size()<=limit&&span.getX()<axis&&span.getY()<axis&&span.getZ()<axis;
        }
        Definition definition() {
            PersonalTemplate.validatePairs(cells);
            List<Material> costs;
            try { costs=StructureMaterials.fromTemplate(cells); }
            catch(IllegalArgumentException ex) { throw invalid(); }
            if(costs.isEmpty()) throw invalid();
            return new Definition(BlueprintService.ORDINARY,"external",List.copyOf(cells),List.copyOf(costs),true,false);
        }
    }
}
