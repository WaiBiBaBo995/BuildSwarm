package com.pureneko.buildswarm.client;

import com.google.common.collect.ImmutableList;
import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.compat.MachinePresets;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import java.util.stream.Collectors;
import lombok.var;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;

/** Reuse model-space data when the cursor moves. Never cache the world's block states. */
final class Projection {
    private static Projection cached;

    static Projection of(List<Definition> source,int turns) {
        if(cached==null||!cached.matches(source,turns)) cached=new Projection(source,turns);
        return cached;
    }
    static void clear() { cached=null; }

    private final List<Definition> source;
    private final int turns;
    final BlockPos offset,size;
    final Placement.Footprint footprint;
    final List<Part> parts;

    private Projection(List<Definition> definitions,int turns) {
        source=ImmutableList.copyOf(definitions);
        this.turns=turns;
        var rotation=Placement.rotation(turns);
        footprint=Placement.footprint(source,turns);
        offset=footprint.anchor().rotate(rotation);
        size=footprint.max().subtract(footprint.min()).add(1,1,1);
        var shapes=new ArrayList<Part>();
        for(var definition:source) {
            if(definition.cells().isEmpty()) continue;
            var local=turns==0?definition.cells():definition.cells().stream()
                .map(c->new Cell(c.pos().rotate(rotation),IEDummyAdapter.rotate(c.state(),rotation),null)).collect(Collectors.toList());
            shapes.add(new Part(local,Assembly.transform(definition.assemblies(),BlockPos.ORIGIN,rotation)));
        }
        parts=ImmutableList.copyOf(shapes);
    }

    boolean fits(WorldClient level,BlockPos origin) {
        var start=origin.subtract(offset);
        for(var part:parts) if(part.conflict(level,start,part.surface.bounds.offset(start))!=null) return false;
        return true;
    }

    private boolean matches(List<Definition> next,int angle) {
        if(turns!=angle||source.size()!=next.size()) return false;
        for(int i=0;i<source.size();i++) if(source.get(i)!=next.get(i)) return false;
        return true;
    }

    /** A translated local section can intersect up to eight world sections. Ignore air
     * sections and inspect occupied positions only in the remaining intersections.
     * This also handles builds one block above the ground, with no stale-world cache. */
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class MaskSection {
        int x;
        int y;
        int z;
        BitSet bits;

        BlockPos conflict(WorldClient world,BlockPos start) {
            int x0=start.getX()+x, y0=start.getY()+y, z0=start.getZ()+z;
            for(int cx=x0>>4;cx<=((x0+15)>>4);cx++) {
                int left=Math.max(0,(cx<<4)-x0), right=Math.min(16,((cx+1)<<4)-x0);
                for(int cz=z0>>4;cz<=((z0+15)>>4);cz++) {
                    var chunk=world.getChunkProvider().getLoadedChunk(cx,cz);
                    if(chunk==null) continue;
                    for(int cy=y0>>4;cy<=((y0+15)>>4);cy++) {
                        if(cy<0||cy>=16) continue;
                        var section=chunk.getBlockStorageArray()[cy];
                        if(section==null||section.isEmpty()) continue;
                        int bottom=Math.max(0,(cy<<4)-y0), top=Math.min(16,((cy+1)<<4)-y0);
                        for(int dy=bottom;dy<top;dy++) {
                            int from=(dy<<8)+(left<<4), end=(dy<<8)+(right<<4);
                            for(int i=bits.nextSetBit(from);i>=0 && i<end;i=bits.nextSetBit(i+1)) {
                                int wz=z0+(i&15);
                                if((wz>>4)!=cz) continue;
                                int wx=x0+((i>>4)&15), wy=y0+dy;
                                if(!section.get(wx&15,wy&15,wz&15).getMaterial().isReplaceable())
                                    return new BlockPos(wx,wy,wz);
                            }
                        }
                    }
                }
            }
            return null;
        }
    }

    static final class Part {
        final List<Cell> cells;
        final PreviewBlocks model;
        final PreviewSurface surface;
        private List<MaskSection> masks;
        private final List<BlockPos> emptyVolume=new ArrayList<>();

        Part(List<Cell> cells,List<Assembly> assemblies) {
            this.cells=cells;
            model=new PreviewBlocks(cells,true,assemblies);
            surface=model.surface();
            // Mekanism validates the air inside a casing as well as the placed blocks.
            if(assemblies.stream().anyMatch(a->MachinePresets.isMek(a.type()))) {
                var occupied=new BlockMask();
                for(var c:cells) occupied.add(c.pos());
                for(var a:assemblies) if(MachinePresets.isMek(a.type())) {
                    var p=MachinePresets.parameters(a.type());
                    int rotation=(a.facing().getHorizontalIndex()+2)%4;
                    var far=a.origin().add(new BlockPos(p[0]-1,p[1]-1,p[2]-1).rotate(Placement.rotation(rotation)));
                    for(var pos:BlockPos.getAllInBox(a.origin(),far))
                        if(!occupied.contains(pos)) emptyVolume.add(pos.toImmutable());
                }
            }
        }

        // The complete volume matters here, including conflicts behind the visible shell.
        BlockPos conflict(WorldClient world,BlockPos start,AxisAlignedBB box) {
            if(cells.size()>512 && emptySections(world,box)) return null;
            if(!emptyVolume.isEmpty()) {
                var check=new BlockPos.MutableBlockPos();
                for(var local:emptyVolume) {
                    check.setPos(local.add(start));
                    if(!world.isAirBlock(check)) return check.toImmutable();
                }
            }
            if(cells.size()>4096) {
                if(masks==null) {
                    var mask=new BlockMask();
                    for(var cell:cells) mask.add(cell.pos());
                    masks=new ArrayList<>(mask.sectionCount());
                    mask.forEachSection((key,bits)->masks.add(new MaskSection(
                        BlockPos.fromLong(key).getX()<<4,BlockPos.fromLong(key).getY()<<4,BlockPos.fromLong(key).getZ()<<4,bits)));
                }
                for(var mask:masks) {
                    var obstruction=mask.conflict(world,start);
                    if(obstruction!=null) return obstruction;
                }
                return null;
            }
            var cursor=new BlockPos.MutableBlockPos();
            for(var cell:cells) {
                cursor.setPos(cell.pos().getX()+start.getX(),cell.pos().getY()+start.getY(),cell.pos().getZ()+start.getZ());
                if(!world.getBlockState(cursor).getMaterial().isReplaceable()) return cursor.toImmutable();
            }
            return null;
        }

        private static boolean emptySections(WorldClient world,AxisAlignedBB box) {
            for(int x=(int)box.minX>>4;x<=((int)box.maxX-1)>>4;x++)
                for(int z=(int)box.minZ>>4;z<=((int)box.maxZ-1)>>4;z++) {
                    var chunk=world.getChunkProvider().getLoadedChunk(x,z);
                    if(chunk==null) continue;
                    for(int y=(int)box.minY>>4;y<=((int)box.maxY-1)>>4;y++) {
                        if(y>=0&&y<16&&chunk.getBlockStorageArray()[y]!=null&&!chunk.getBlockStorageArray()[y].isEmpty())
                            return false;
                    }
                }
            return true;
        }
    }
}
