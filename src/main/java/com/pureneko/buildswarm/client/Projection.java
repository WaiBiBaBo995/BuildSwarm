package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.compat.IEDummyAdapter;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;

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
        source=List.copyOf(definitions);
        this.turns=turns;
        var rotation=Placement.rotation(turns);
        footprint=Placement.footprint(source,turns);
        offset=footprint.anchor().rotate(rotation);
        size=footprint.max().subtract(footprint.min()).offset(1,1,1);
        var shapes=new ArrayList<Part>();
        for(var definition:source) {
            if(definition.cells().isEmpty()) continue;
            var local=turns==0?definition.cells():definition.cells().stream()
                .map(c->new Cell(c.pos().rotate(rotation),IEDummyAdapter.rotate(c.state(),rotation),null)).toList();
            shapes.add(new Part(local,Assembly.transform(definition.assemblies(),BlockPos.ZERO,rotation)));
        }
        parts=List.copyOf(shapes);
    }

    boolean fits(ClientLevel level,BlockPos origin) {
        var start=origin.subtract(offset);
        for(var part:parts) if(part.conflict(level,start,part.surface.bounds.move(start))!=null) return false;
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
    private record MaskSection(int x,int y,int z,BitSet bits) {
        BlockPos conflict(ClientLevel world,BlockPos start) {
            int x0=start.getX()+x, y0=start.getY()+y, z0=start.getZ()+z;
            for(int cx=x0>>4;cx<=((x0+15)>>4);cx++) {
                int left=Math.max(0,(cx<<4)-x0), right=Math.min(16,((cx+1)<<4)-x0);
                for(int cz=z0>>4;cz<=((z0+15)>>4);cz++) {
                    var chunk=world.getChunkSource().getChunkNow(cx,cz);
                    if(chunk==null) continue;
                    for(int cy=y0>>4;cy<=((y0+15)>>4);cy++) {
                        if(world.isOutsideBuildHeight(cy<<4)) continue;
                        var section=chunk.getSection(world.getSectionIndex(cy<<4));
                        if(section.hasOnlyAir()) continue;
                        int bottom=Math.max(0,(cy<<4)-y0), top=Math.min(16,((cy+1)<<4)-y0);
                        for(int dy=bottom;dy<top;dy++) {
                            int from=(dy<<8)+(left<<4), end=(dy<<8)+(right<<4);
                            for(int i=bits.nextSetBit(from);i>=0 && i<end;i=bits.nextSetBit(i+1)) {
                                int wz=z0+(i&15);
                                if((wz>>4)!=cz) continue;
                                int wx=x0+((i>>4)&15), wy=y0+dy;
                                if(!section.getBlockState(wx&15,wy&15,wz&15).canBeReplaced())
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
            if(assemblies.stream().anyMatch(a->com.pureneko.buildswarm.compat.MachinePresets.isMek(a.type()))) {
                var occupied=new BlockMask();
                for(var c:cells) occupied.add(c.pos());
                for(var a:assemblies) if(com.pureneko.buildswarm.compat.MachinePresets.isMek(a.type())) {
                    var p=com.pureneko.buildswarm.compat.MachinePresets.parameters(a.type());
                    var rotation=switch(a.facing()) {
                        case EAST -> 1;
                        case SOUTH -> 2;
                        case WEST -> 3;
                        default -> 0;
                    };
                    var far=a.origin().offset(new BlockPos(p[0]-1,p[1]-1,p[2]-1).rotate(Placement.rotation(rotation)));
                    for(var pos:BlockPos.betweenClosed(a.origin(),far))
                        if(!occupied.contains(pos)) emptyVolume.add(pos.immutable());
                }
            }
        }

        // The complete volume matters here, including conflicts behind the visible shell.
        BlockPos conflict(ClientLevel world,BlockPos start,AABB box) {
            if(cells.size()>512 && emptySections(world,box)) return null;
            if(!emptyVolume.isEmpty()) {
                var check=new BlockPos.MutableBlockPos();
                for(var local:emptyVolume) {
                    check.setWithOffset(local,start);
                    if(!world.isEmptyBlock(check)) return check.immutable();
                }
            }
            if(cells.size()>4096) {
                if(masks==null) {
                    var mask=new BlockMask();
                    for(var cell:cells) mask.add(cell.pos());
                    masks=new ArrayList<>(mask.sectionCount());
                    mask.forEachSection((key,bits)->masks.add(new MaskSection(
                        SectionPos.x(key)<<4,SectionPos.y(key)<<4,SectionPos.z(key)<<4,bits)));
                }
                for(var mask:masks) {
                    var obstruction=mask.conflict(world,start);
                    if(obstruction!=null) return obstruction;
                }
                return null;
            }
            var cursor=new BlockPos.MutableBlockPos();
            for(var cell:cells) {
                cursor.setWithOffset(cell.pos(),start);
                if(!world.getBlockState(cursor).canBeReplaced()) return cursor.immutable();
            }
            return null;
        }

        private static boolean emptySections(ClientLevel world,AABB box) {
            for(int x=(int)box.minX>>4;x<=((int)box.maxX-1)>>4;x++)
                for(int z=(int)box.minZ>>4;z<=((int)box.maxZ-1)>>4;z++) {
                    var chunk=world.getChunkSource().getChunkNow(x,z);
                    if(chunk==null) continue;
                    for(int y=(int)box.minY>>4;y<=((int)box.maxY-1)>>4;y++) {
                        if(!world.isOutsideBuildHeight(y<<4) && !chunk.getSection(world.getSectionIndex(y<<4)).hasOnlyAir())
                            return false;
                    }
                }
            return true;
        }
    }
}
