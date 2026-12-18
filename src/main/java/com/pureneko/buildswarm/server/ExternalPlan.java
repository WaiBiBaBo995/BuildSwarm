package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.Config;
import com.pureneko.buildswarm.compat.Assemblies;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.data.ModernState;
import com.pureneko.buildswarm.external.ExternalBlueprint;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import lombok.var;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;

/** Convert untrusted interchange data into bounded, indivisible construction sections. */
final class ExternalPlan {
    private final Map<BlockPos,IBlockState> states=new LinkedHashMap<>();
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

    static List<Definition> resolve(EntityPlayerMP player,NBTTagCompound source) {
        var data=source.getIntArray("blocks");
        if(data.length==0||data.length%4!=0||data.length/4>ExternalBlueprint.MAX_BLOCKS) throw tooLarge();
        var planner=new ExternalPlan(data.length/4);
        var raw=source.getTagList("palette",10);
        if(raw.isEmpty()||raw.tagCount()>65536) throw invalid();
        var palette=new ArrayList<IBlockState>();
        for(var t:raw) {
            var tag=(NBTTagCompound)t;
            IBlockState state;
            try { state=ModernState.read(tag); }
            catch(IllegalArgumentException e) { throw new UserMessageException("personal.block",tag.getString("Name")); }
            if(state==null)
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

    private List<Definition> partition(EntityPlayerMP player,NBTTagCompound source) {
        var machines=ExternalMachines.match(player.getServerWorld(),states,source);
        for(var machine:machines) {
            var first=machine.cells().get(0).pos();
            for(var cell:machine.cells()) join(first,cell.pos());
        }
        states.forEach((pos,state)->{
            BlockPos partner=Legacy.partner(pos,state);
            if(partner!=null) join(pos,partner);
        });
        var decor=ImportedDecor.read(player,source,states);
        if(source.hasKey("Glue")||source.hasKey("glue")) throw invalid();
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
        for(var plan:machines) machineGroups.add(group(plan.cells().get(0).pos()));
        for(var pos:ordered) {
            int key=group(pos),first=head[key];
            if(first<0) continue;
            head[key]=-1;
            var min=pos; var max=pos;
            int n=0;
            for(int i=first;i>=0;i=next[i]) {
                var p=ordered.get(i);
                min=Placement.minimum(min,p); max=Placement.maximum(max,p); n++;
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
            section.min=Placement.minimum(section.min,min);
            section.max=Placement.maximum(section.max,max);
            if(machine) section=null;
        }
        for(var plan:machines) byGroup.get(group(plan.cells().get(0).pos())).assemblies.add(plan.assembly());
        return sections.stream().map(s->s.definition(player)).collect(java.util.stream.Collectors.toList());
    }

    private final class Section {
        boolean machine;
        final List<Cell> cells=new ArrayList<>();
        final List<Assembly> assemblies=new ArrayList<>();
        BlockPos min=new BlockPos(512,512,512),max=BlockPos.ORIGIN;
        boolean fits(BlockPos lo,BlockPos hi,int n) {
            var span=Placement.maximum(max,hi).subtract(Placement.minimum(min,lo));
            return n+cells.size()<=limit&&span.getX()<axis&&span.getY()<axis&&span.getZ()<axis;
        }
        Definition definition(EntityPlayerMP player) {
            PersonalTemplate.validatePairs(cells);
            Assemblies.validate(player.getServerWorld(),cells,assemblies);
            var costs=new ArrayList<>(StructureMaterials.fromTemplate(cells));
            if(costs.isEmpty()) throw invalid();
            return new Definition(BlueprintService.ORDINARY,"external",com.google.common.collect.ImmutableList.copyOf(cells),com.google.common.collect.ImmutableList.copyOf(costs),true,false,assemblies);
        }
    }
}
