package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.*;
import java.util.*;
import lombok.var;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.opengl.GL11;

@EventBusSubscriber(modid=BuildSwarm.ID,value=Side.CLIENT)
public final class HologramRenderer {
    private static final long FLIGHT_MS=DroneMotion.FLIGHT_MS;
    private static final SwarmDroneModel DRONE_MODEL=new SwarmDroneModel();
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Flight {
        NBTTagCompound tag;
        long appeared,returned;
        List<DroneMotion> drones;
    }
    private static final Map<UUID,Flight> flights=new HashMap<>();
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class MaterialFlight {
        UUID job;
        ItemStack item;
        MaterialMotion path;
        long start,duration;
    }
    private static final List<MaterialFlight> materials=new ArrayList<>();
    private static WorldClient lastLevel;
    static void reset() { Projection.clear(); flights.clear(); materials.clear(); lastLevel=null; }
    static void materials(NBTTagCompound packet,WorldClient level) {
        if(lastLevel!=level) { reset(); lastLevel=level; }
        if(packet.hasKey("Dimension")&&!packet.getString("Dimension").equals(String.valueOf(level.provider.getDimension()))) return;
        var owner=packet.hasUniqueId("Owner")?level.getPlayerEntityByUUID(packet.getUniqueId("Owner")):null;
        Vec3d from=owner==null?point(packet,"From"):owner.getPositionVector().add(0,owner.height*0.62,0);
        Vec3d to=point(packet,"To");
        UUID job=packet.hasUniqueId("Job")?packet.getUniqueId("Job"):UUID.randomUUID();
        long sequence=packet.getLong("Sequence"), now=System.nanoTime()/1_000_000, start=now;
        long duration=packet.hasKey("Ticks")?MathHelper.clamp(packet.getInteger("Ticks"),1,20)*50L:500;
        // Network bursts should neither launch a pile in one frame nor leave a backlog.
        for(var previous:materials) if(previous.job().equals(job)) start=Math.max(start,previous.start()+95);
        if(start-now>140) return;
        for(var entry:packet.getTagList("Items",10)) {
            if(materials.size()>=120) break;
            var item=new ItemStack((NBTTagCompound)entry);
            if(!item.isEmpty()) {
                materials.add(new MaterialFlight(job,item,MaterialMotion.launch(from,to,sequence++),start,duration));
                start+=150;
            }
        }
    }
    private static Vec3d point(NBTTagCompound tag,String prefix) {
        return new Vec3d(tag.getDouble(prefix+"X"),tag.getDouble(prefix+"Y"),tag.getDouble(prefix+"Z"));
    }
    private static Vec3d interpolated(Entity e,float t) {
        return new Vec3d(e.lastTickPosX+(e.posX-e.lastTickPosX)*t,
            e.lastTickPosY+(e.posY-e.lastTickPosY)*t,e.lastTickPosZ+(e.posZ-e.lastTickPosZ)*t);
    }

    @SubscribeEvent public static void render(RenderWorldLastEvent event) {
        var mc=Minecraft.getMinecraft();
        if(mc.world==null||mc.player==null||mc.getRenderViewEntity()==null) { reset(); return; }
        if(lastLevel!=mc.world) { reset(); lastLevel=mc.world; }
        if(!ClientInput.holding()&&flights.isEmpty()&&ClientState.jobs.isEmpty()&&materials.isEmpty()) return;
        Vec3d camera=interpolated(mc.getRenderViewEntity(),event.getPartialTicks());
        Frustum frustum=new Frustum();
        frustum.setPosition(camera.x,camera.y,camera.z);
        GlStateManager.pushMatrix();
        GlStateManager.translate(-camera.x,-camera.y,-camera.z);
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770,771,1,0);
        GlStateManager.depthMask(false);
        GlStateManager.glLineWidth(2f);
        try {
            if(ClientInput.holding()) {
                if(ClientState.mode==ClientState.Mode.BUILD&&ClientState.origin!=null&&!ClientState.parts().isEmpty()) {
                    if(ClientState.snap!=null) highlightSnap(ClientState.snap);
                    ghost(camera,frustum);
                } else Projection.clear();
                boolean demolition=ClientState.mode==ClientState.Mode.DEMOLISH;
                if(demolition||ClientState.mode==ClientState.Mode.COPY||ClientState.paste) {
                    for(var tag:ClientState.structures) {
                        int[] lo=tag.getIntArray("Min"),hi=tag.getIntArray("Max");
                        if(lo.length!=3||hi.length!=3) continue;
                        AxisAlignedBB box=new AxisAlignedBB(lo[0],lo[1],lo[2],hi[0],hi[1],hi[2]);
                        if(!frustum.isBoundingBoxInFrustum(box)) continue;
                        var id=tag.getUniqueId("Id");
                        boolean selected=ClientState.selection.contains(id);
                        boolean active=selected||id.equals(ClientState.hoveredStructure());
                        if(demolition&&active) {
                            GlStateManager.disableTexture2D();
                            GlStateManager.disableDepth();
                            RenderGlobal.renderFilledBox(box,1,selected?.16F:.67F,.1F,.13F);
                        }
                        line(box,1,selected?.16F:.76F,active?.1F:.32F,active?.95F:.55F);
                        GlStateManager.enableDepth();
                    }
                }
                if(ClientState.mode==ClientState.Mode.COPY&&ClientState.cornerA!=null) {
                    var a=ClientState.cornerA;
                    var end=ClientState.cornerB==null?a:ClientState.cornerB;
                    line(new AxisAlignedBB(a).union(new AxisAlignedBB(end)),1,1,1,1);
                }
            }
            drones(event,camera,frustum);
            renderMaterials(camera);
        } finally {
            GlStateManager.glLineWidth(1);
            GlStateManager.enableTexture2D();
            GlStateManager.enableDepth();
            GlStateManager.enableCull();
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.color(1,1,1,1);
            GlStateManager.popMatrix();
        }
    }

    private static void line(AxisAlignedBB box,float r,float g,float b,float a) {
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        RenderGlobal.drawSelectionBoundingBox(box,r,g,b,a);
        GlStateManager.enableTexture2D();
    }

    private static void vertex(Vec3d v) { GL11.glVertex3d(v.x,v.y,v.z); }
    private static void highlightSnap(SnapTarget snap) {
        Vec3d center=Legacy.shift(Legacy.center(snap.block()),snap.surface(),.506);
        Vec3d normal=new Vec3d(snap.surface().getDirectionVec());
        GlStateManager.disableTexture2D();
        GlStateManager.color(.15f,1,1,1);
        GL11.glBegin(GL11.GL_LINES);
        for(EnumFacing side:EnumFacing.values()) {
            if(side.getAxis()==snap.surface().getAxis()) continue;
            if(snap.edge()!=null&&side!=snap.edge()&&side!=snap.corner()) continue;
            Vec3d middle=Legacy.shift(center,side,.5);
            Vec3d half=normal.crossProduct(new Vec3d(side.getDirectionVec())).scale(.5);
            vertex(middle.subtract(half)); vertex(middle.add(half));
        }
        GL11.glEnd();
        GlStateManager.color(1,1,1,1);
        GlStateManager.enableTexture2D();
    }

    private static void ghost(Vec3d camera,Frustum frustum) {
        var mc=Minecraft.getMinecraft();
        var projection=Projection.of(ClientState.parts(),ClientState.rotation);
        var size=ClientState.stride(projection.size);
        int[] layout=ClientInput.batchLayout();
        var origin=(ClientState.batchStart==null?ClientState.origin:ClientState.batchStart).subtract(projection.offset);
        int rendered=0;
        for(int i=0;i<layout[2];i++) {
            var start=origin.add(i*layout[0]*size.getX(),0,i*layout[1]*size.getZ());
            for(var part:projection.parts) {
                var surface=part.surface;
                var box=surface.bounds.offset(start);
                if(!frustum.isBoundingBoxInFrustum(box)) continue;
                var obstruction=part.conflict(mc.world,start,box);
                boolean bad=obstruction!=null;
                line(box,bad?1F:.53F,bad?.15F:.8F,bad?.12F:.92F,.85F);
                if(bad) line(new AxisAlignedBB(obstruction).grow(.003),1,.1f,.1f,1);
                part.model.origin(start);
                int joins=ClientState.gap()==0?surface.joins(size,layout,i):0;
                GlStateManager.pushMatrix();
                GlStateManager.translate(start.getX(),start.getY(),start.getZ());
                BufferBuilder out=PreviewBlocks.begin();
                for(int j=0;j<surface.exposed.size()&&rendered<32768;j++) {
                    var c=surface.exposed.get(j);
                    var cursor=start.add(c.pos());
                    int view=PreviewSurface.view(camera.x-cursor.getX()-.5,camera.y-cursor.getY()-.5,camera.z-cursor.getZ()-.5);
                    boolean conflict=bad&&!mc.world.getBlockState(cursor).getMaterial().isReplaceable();
                    int faces=conflict?-1:surface.visible(j,view,joins);
                    if(faces==0||!frustum.isBoundingBoxInFrustum(new AxisAlignedBB(cursor))) continue;
                    part.model.draw(out,c,faces,conflict?0x80FF2633:0x6687CEEB);
                    rendered++;
                }
                PreviewBlocks.end();
                GlStateManager.popMatrix();
            }
        }
    }
    private static void drones(RenderWorldLastEvent e,Vec3d camera,Frustum frustum) {
        var mc=Minecraft.getMinecraft(); long now=System.nanoTime()/1_000_000; Set<UUID> alive=new HashSet<>();
        for(var job:ClientState.jobs) {
            var id=job.getUniqueId("Id"); alive.add(id); var old=flights.get(id);
            if(old!=null&&old.returned()>0&&job.getInteger("ReturnTicks")==0) old=null;
            long returning=job.getInteger("ReturnTicks")>0?(old!=null&&old.returned()>0?old.returned():now-(24-job.getInteger("ReturnTicks"))*50L):0;
            long appeared=old==null?now-(24-job.getInteger("LaunchTicks"))*50L:old.appeared();
            if(old!=null&&old.tag().getBoolean("Paused")&&job.getInteger("LaunchTicks")>0) {
                appeared=now-(24-job.getInteger("LaunchTicks"))*50L;
            }
            if(job.getInteger("LaunchTicks")==0) appeared=Math.min(appeared,now-FLIGHT_MS);
            var swarm=old==null?new ArrayList<DroneMotion>():old.drones();
            int count=Math.min(32,job.getInteger("Drones"));
            while(swarm.size()<count) swarm.add(new DroneMotion(swarm.size(),count,job.getBoolean("AlongZ")));
            flights.put(id,new Flight(job,appeared,returning,swarm));
        }
        for(var iterator=flights.entrySet().iterator();iterator.hasNext();) {
            var entry=iterator.next(); var flight=entry.getValue();
            if(!alive.contains(entry.getKey())&&flight.drones().isEmpty()) { iterator.remove(); continue; }
            if(!alive.contains(entry.getKey())&&flight.returned()==0) { flight=new Flight(flight.tag(),flight.appeared(),now,flight.drones()); entry.setValue(flight); }
            if(flight.returned()!=0&&now-flight.returned()>=FLIGHT_MS) { if(!alive.contains(entry.getKey())) iterator.remove(); continue; }
            var tag=flight.tag();
            double x=tag.getDouble("X"),y=tag.getDouble("Y"),z=tag.getDouble("Z"),height=tag.getDouble("Height");
            var owner=mc.world.getPlayerEntityByUUID(tag.getUniqueId("Owner"));
            var home=owner==null?new Vec3d(x,y+2,z):interpolated(owner,e.getPartialTicks()).add(0,1.2,0);
            int count=flight.drones().size();
            var upcoming=ClientState.upcoming.getOrDefault(entry.getKey(),Collections.emptyList());
            boolean scanning=alive.contains(entry.getKey())&&flight.returned()==0&&tag.getInteger("LaunchTicks")==0&&!tag.getBoolean("Paused")&&!upcoming.isEmpty();
            if(scanning) {
                var model=new PreviewBlocks(upcoming,true,Collections.emptyList());
                BufferBuilder out=PreviewBlocks.begin();
                for(var cell:upcoming) if(frustum.isBoundingBoxInFrustum(new AxisAlignedBB(cell.pos()))&&mc.world.getBlockState(cell.pos()).getMaterial().isReplaceable())
                    model.draw(out,cell,-1,0x59FFB04A);
                PreviewBlocks.end();
                double half=tag.getDouble("Width")/2;
                line(new AxisAlignedBB(x-half,y,z-half,x+half,y+height,z+half),1,.6F,.12F,.26F);
            }
            int emitters=ScanSurface.emitters(count,upcoming.size());
            java.util.function.Predicate<Vec3d> open=p->!mc.world.collidesWithAnyBlock(new AxisAlignedBB(
                p.x-.4,p.y-.24,p.z-.4,p.x+.4,p.y+.24,p.z+.4));
            for(int i=0;i<count;i++) {
                var drone=flight.drones().get(i);
                int group=i%emitters;
                Vec3d target=null;
                if(!upcoming.isEmpty()) {
                    target=Legacy.center(ScanSurface.anchor(upcoming,group,emitters));
                } else if(drone.position==null) target=new Vec3d(x,y+height,z);
                long appeared=tag.getBoolean("Paused")&&tag.getInteger("LaunchTicks")>0
                    ?now-(24-tag.getInteger("LaunchTicks"))*50L:flight.appeared();
                if(!drone.update(home,target,scanning,now,appeared,flight.returned(),open)) continue;
                var center=drone.center(now,tag.getBoolean("Paused"));
                if(!frustum.isBoundingBoxInFrustum(new AxisAlignedBB(new BlockPos(center)).grow(1))) continue;
                GlStateManager.depthMask(true);
                DRONE_MODEL.render(center,camera,drone,now,i);
                GlStateManager.depthMask(false);
            }
            if(!scanning||count==0&&(owner==null||owner.getHeldItemMainhand().getItem()!=BuildSwarm.RAY.get())) continue;
            for(int i=0;i<emitters;i++) {
                Vec3d source;
                if(count==0) {
                    Vec3d look=owner.getLook(e.getPartialTicks());
                    Vec3d side=look.crossProduct(new Vec3d(0,1,0)).normalize();
                    source=owner.getPositionEyes(e.getPartialTicks()).add(look.scale(.75))
                        .add(side.scale(owner.getPrimaryHand()==EnumHandSide.LEFT?-.28:.28)).add(0,-.21,0);
                } else {
                    var drone=flight.drones().get(i);
                    if(drone.position==null) continue;
                    source=SwarmDroneModel.lens(drone,now,camera);
                }
                ScanSurface surface=ScanSurface.select(mc.world,upcoming,i,emitters,source,camera,count>0);
                Vec3d middle=surface.line(ScanSurface.phase(now-flight.appeared(),i));
                scan(source,middle.subtract(surface.across()),middle.add(surface.across()));
            }
        }
    }

    private static void scan(Vec3d source,Vec3d a,Vec3d b) {
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770,1,1,0);
        GlStateManager.color(1,.49f,.12f,.35f);
        GL11.glBegin(GL11.GL_TRIANGLES);
        vertex(source); vertex(a); vertex(b);
        GL11.glEnd();
        GlStateManager.color(1,.75f,.25f,.94f);
        GL11.glBegin(GL11.GL_LINE_LOOP);
        vertex(source); vertex(a); vertex(b);
        GL11.glEnd();
        GlStateManager.color(1,1,1,1);
        GlStateManager.tryBlendFuncSeparate(770,771,1,0);
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
    }

    private static void renderMaterials(Vec3d camera) {
        var mc=Minecraft.getMinecraft();
        long now=System.nanoTime()/1_000_000;
        for(var iterator=materials.iterator();iterator.hasNext();) {
            var particle=iterator.next(); double t=(now-particle.start())/(double)particle.duration();
            if(t<0) continue;
            if(t>=1) { iterator.remove(); continue; }
            var path=particle.path();
            var pos=path.at(t);
            var axis=path.axis();
            GlStateManager.pushMatrix();
            GlStateManager.translate(pos.x,pos.y,pos.z);
            GlStateManager.rotate((float)Math.toDegrees(path.yaw()),0,1,0);
            GlStateManager.rotate((float)Math.toDegrees(MaterialMotion.rotation(t)),(float)axis.x,(float)axis.y,(float)axis.z);
            float scale=MaterialMotion.scale(t,pos.distanceTo(camera));
            GlStateManager.scale(scale,scale,scale);
            mc.getRenderItem().renderItem(particle.item(),ItemCameraTransforms.TransformType.FIXED);
            GlStateManager.popMatrix();
        }
    }
}
