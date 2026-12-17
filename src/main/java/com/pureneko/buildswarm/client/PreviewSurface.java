package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.phys.AABB;

/** Immutable local geometry. Filtering never changes the full list used by placement or conflict checks. */
final class PreviewSurface {
    final AABB bounds;
    final List<Cell> exposed;
    private final byte[] faces,wrapped;

    PreviewSurface(List<Cell> cells) {
        int x0=Integer.MAX_VALUE,y0=x0,z0=x0,x1=Integer.MIN_VALUE,y1=x1,z1=x1;
        for(var c:cells) {
            var p=c.pos();
            x0=Math.min(x0,p.getX()); x1=Math.max(x1,p.getX());
            y0=Math.min(y0,p.getY()); y1=Math.max(y1,p.getY());
            z0=Math.min(z0,p.getZ()); z1=Math.max(z1,p.getZ());
        }
        bounds=cells.isEmpty()?new AABB(BlockPos.ZERO):new AABB(x0,y0,z0,x1+1.0,y1+1.0,z1+1.0);
        int dx=x1-x0+3,dy=y1-y0+3,dz=z1-z0+3;
        if(cells.size()<64||dx>258||dy>258||dz>258||dx<3||dy<3||dz<3) {
            exposed=cells;
            faces=wrapped=null;
            return;
        }
        // One bit per grid position, padded to let the six lookups cross the edge safely.
        int plane=dx*dz;
        var solid=new BitSet(plane*dy);
        for(var c:cells) {
            var state=c.state();
            if(!state.hasBlockEntity() && state.getFluidState().isEmpty()
                && state.isSolidRender(EmptyBlockGetter.INSTANCE,c.pos())) {
                var p=c.pos();
                solid.set((p.getY()-y0+1)*plane+(p.getZ()-z0+1)*dx+p.getX()-x0+1);
            }
        }
        var visible=new ArrayList<Cell>();
        var mask=new byte[cells.size()];
        var neighboring=new byte[cells.size()];
        for(var c:cells) {
            var p=c.pos();
            int i=(p.getY()-y0+1)*plane+(p.getZ()-z0+1)*dx+p.getX()-x0+1;
            int open=solid.get(i) ? (solid.get(i-1)?0:1) | (solid.get(i+1)?0:2)
                | (solid.get(i-plane)?0:4) | (solid.get(i+plane)?0:8)
                | (solid.get(i-dx)?0:16) | (solid.get(i+dx)?0:32) : -1;
            if(open!=0) {
                mask[visible.size()]=(byte)open;
                // The next copy shares this face only if its opposite boundary is solid
                // at the same height and transverse coordinate.
                if(open>0) neighboring[visible.size()]=(byte)(
                    (p.getX()==x0&&solid.get(i+x1-x0)?1:0) | (p.getX()==x1&&solid.get(i-x1+x0)?2:0) |
                    (p.getZ()==z0&&solid.get(i+(z1-z0)*dx)?16:0) | (p.getZ()==z1&&solid.get(i-(z1-z0)*dx)?32:0));
                visible.add(c);
            }
        }
        exposed=List.copyOf(visible);
        faces=Arrays.copyOf(mask,visible.size());
        wrapped=Arrays.copyOf(neighboring,visible.size());
    }

    int joins(BlockPos size,int[] layout,int copy) {
        if(wrapped==null||layout[2]==1) return 0;
        int ahead,behind;
        if(layout[0]!=0 && bounds.getXsize()==size.getX()) {
            ahead=layout[0]>0?2:1;
            behind=3^ahead;
        } else if(layout[1]!=0 && bounds.getZsize()==size.getZ()) {
            ahead=layout[1]>0?32:16;
            behind=48^ahead;
        } else return 0;
        return (copy==0?0:behind)|(copy+1==layout[2]?0:ahead);
    }

    // Negative means a complex model. Zero means the cell cannot contribute a face.
    int visible(int index,int directions,int joins) {
        return faces==null||faces[index]<0 ? -1 : faces[index]&directions&~(wrapped[index]&joins);
    }

    static int view(double x,double y,double z) {
        return (x<0?1:2)|(y<0?4:8)|(z<0?16:32);
    }
}
