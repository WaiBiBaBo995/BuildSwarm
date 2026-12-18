package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.external.ExternalBlueprint;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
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
        var data=source.getIntArray("blocks");
        if(data.length==0||data.length%4!=0||data.length/4>ExternalBlueprint.MAX_BLOCKS) throw tooLarge();
        var planner=new ExternalPlan(data.length/4);
        var raw=source.getList("palette",Tag.TAG_COMPOUND);
        if(raw.isEmpty()||raw.size()>65536) throw invalid();
        var palette=new ArrayList<BlockState>();
        for(var t:raw) {
            var tag=(CompoundTag)t;
            var state=NbtUtils.readBlockState(player.registryAccess().lookupOrThrow(Registries.BLOCK),tag);
            if(!tag.equals(NbtUtils.writeBlockState(state))||!state.getBlock().isEnabled(player.serverLevel().enabledFeatures()))
                throw invalid();
            // Formed parts must be consumed by a validated adapter before any billing.
            palette.add(Assemblies.owner(state)==null?PersonalTemplate.readState(player,tag):state);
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
        var machines=ExternalMachines.match(player.serverLevel(),states,source);
        for(var machine:machines) {
            var first=machine.cells().getFirst().pos();
            for(var cell:machine.cells()) join(first,cell.pos());
        }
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
        var glue=new LinkedHashMap<GlueBox,BlockPos>();
        long budget=2_000_000;
        for(var box:GlueBox.read(source)) {
            if(!ImportedGlue.available()||outside(box.min())||outside(box.max())) throw invalid();
            var span=box.max().subtract(box.min());
            if(span.getX()>=axis||span.getY()>=axis||span.getZ()>=axis) throw tooLarge();
            budget-=(long)(span.getX()+1)*(span.getY()+1)*(span.getZ()+1);
            if(budget<0) throw tooLarge();
            BlockPos anchor=null;
            int n=0;
            for(var pos:BlockPos.betweenClosed(box.min(),box.max())) if(states.containsKey(pos)) {
                if(anchor==null) anchor=pos.immutable();
                else join(anchor,pos);
                n++;
            }
            if(n<2) throw invalid();
            glue.put(box,anchor);
        }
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
        var byGroup=new HashMap<Integer,Section>();
        var machineGroups=new HashSet<Integer>();
        for(var plan:machines) machineGroups.add(group(plan.cells().getFirst().pos()));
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
            boolean machine=machineGroups.contains(key);
            if(!machine&&(section==null||!section.fits(min,max,n))) {
                section=null;
                // A pair on a section boundary may have opened a new section early.
                for(int j=sections.size()-1;j>=Math.max(0,sections.size()-8);j--) {
                    var previous=sections.get(j);
                    if(!previous.machine&&previous.fits(min,max,n)) { section=previous; break; }
                }
            }
            if(machine||section==null) {
                section=new Section();
                section.machine=machine;
                if(!section.fits(min,max,n)) throw tooLarge();
                sections.add(section);
                PersonalTemplate.checkBatch(sections.size(),1);
            }
            if(n>1||machine) byGroup.put(key,section);
            for(int i=first;i>=0;i=next[i]) {
                var p=ordered.get(i);
                section.cells.add(new Cell(p,states.get(p),decor.get(p)));
            }
            section.min=BlockPos.min(section.min,min);
            section.max=BlockPos.max(section.max,max);
            if(machine) section=null;
        }
        for(var plan:machines) byGroup.get(group(plan.cells().getFirst().pos())).assemblies.add(plan.assembly());
        for(var entry:glue.entrySet()) byGroup.get(group(entry.getValue())).glue.add(entry.getKey());
        return sections.stream().map(s->s.definition(player)).toList();
    }

    private final class Section {
        boolean machine;
        final List<Cell> cells=new ArrayList<>();
        final List<Assembly> assemblies=new ArrayList<>();
        final List<GlueBox> glue=new ArrayList<>();
        BlockPos min=new BlockPos(512,512,512),max=BlockPos.ZERO;
        boolean fits(BlockPos lo,BlockPos hi,int n) {
            var span=BlockPos.max(max,hi).subtract(BlockPos.min(min,lo));
            return n+cells.size()<=limit&&span.getX()<axis&&span.getY()<axis&&span.getZ()<axis;
        }
        Definition definition(ServerPlayer player) {
            PersonalTemplate.validatePairs(cells);
            Assemblies.validate(player.serverLevel(),cells,assemblies);
            var costs=new ArrayList<>(StructureMaterials.fromTemplate(cells));
            var skins=new TreeMap<String,Integer>();
            for(var cell:cells) if(cell.nbt()!=null&&cell.nbt().contains("Material"))
                skins.merge(cell.nbt().getCompound("Item").getString("id"),1,Integer::sum);
            skins.forEach((id,count)->costs.add(new Material(id,count,net.minecraft.core.component.DataComponentPatch.EMPTY)));
            if(costs.isEmpty()) throw invalid();
            return new Definition(BlueprintService.ORDINARY,"external",List.copyOf(cells),List.copyOf(costs),true,false,assemblies,glue);
        }
    }
}
