package com.pureneko.buildswarm.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid=BuildSwarm.ID,value=Dist.CLIENT)
public final class HologramRenderer {
    private static final float SKY_R=0x87/255f, SKY_G=0xCE/255f, SKY_B=0xEB/255f;
    // Show the entire selection, including the back of the box, without changing world depth.
    private static final RenderStateShard.DepthTestStateShard OVERLAY_DEPTH=
        new RenderStateShard.DepthTestStateShard("buildswarm_overlay",org.lwjgl.opengl.GL11.GL_ALWAYS) {
            @Override public void setupRenderState() { RenderSystem.disableDepthTest(); }
            @Override public void clearRenderState() { RenderSystem.enableDepthTest(); }
        };
    private static final RenderType FACES=RenderType.create("buildswarm_faces",DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.TRIANGLE_STRIP,1536,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER).setDepthTestState(OVERLAY_DEPTH)
            .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY).createCompositeState(false));
    private static final RenderType EDGES=RenderType.create("buildswarm_edges",DefaultVertexFormat.POSITION_COLOR_NORMAL,
        VertexFormat.Mode.LINES,1536,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER).setDepthTestState(OVERLAY_DEPTH)
            .setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY).createCompositeState(false));
    private static final long FLIGHT_MS=DroneMotion.FLIGHT_MS;
    private static final RenderType DRONE_LAYER=RenderType.entityCutout(BuildSwarm.id("textures/item/swarm_drone.png"));
    // Test against terrain, but don't let translucent, unbuilt cells occlude the lens or scan.
    private static final RenderType UPCOMING=RenderType.create("buildswarm_upcoming",DefaultVertexFormat.BLOCK,
        VertexFormat.Mode.QUADS,65536,false,true,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.RENDERTYPE_TRANSLUCENT_SHADER).setLightmapState(RenderStateShard.LIGHTMAP)
            .setTextureState(RenderStateShard.BLOCK_SHEET_MIPPED).setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setOutputState(RenderStateShard.TRANSLUCENT_TARGET).createCompositeState(false));
    private static final SwarmDroneModel DRONE_MODEL=new SwarmDroneModel();
    private record Flight(CompoundTag tag,long appeared,long returned,List<DroneMotion> drones,List<ScanBeam> beams) {}
    private static final Map<UUID,Flight> flights=new HashMap<>();
    private record MaterialFlight(UUID job,ItemStack item,MaterialMotion path,long start,long duration) {}
    private static final List<MaterialFlight> materials=new ArrayList<>();
    private static net.minecraft.client.multiplayer.ClientLevel lastLevel;
    static void reset() { Projection.clear(); flights.clear(); materials.clear(); RayEmitter.clear(); lastLevel=null; }
    static void materials(CompoundTag packet,net.minecraft.client.multiplayer.ClientLevel level) {
        if(lastLevel!=level) { reset(); lastLevel=level; }
        if(packet.contains("Dimension")&&!packet.getString("Dimension").equals(level.dimension().location().toString())) return;
        var owner=packet.hasUUID("Owner")?level.getPlayerByUUID(packet.getUUID("Owner")):null;
        Vec3 from=owner==null?point(packet,"From"):owner.position().add(0,owner.getBbHeight()*0.62,0);
        Vec3 to=point(packet,"To");
        UUID job=packet.hasUUID("Job")?packet.getUUID("Job"):UUID.randomUUID();
        long sequence=packet.getLong("Sequence"), now=System.nanoTime()/1_000_000, start=now;
        long duration=packet.contains("Ticks")?Math.clamp(packet.getInt("Ticks"),1,20)*50L:500;
        // Network bursts should neither launch a pile in one frame nor leave a backlog.
        for(var previous:materials) if(previous.job().equals(job)) start=Math.max(start,previous.start()+95);
        if(start-now>140) return;
        for(var entry:packet.getList("Items",net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if(materials.size()>=120) break;
            var item=ItemStack.parseOptional(level.registryAccess(),(CompoundTag)entry);
            if(!item.isEmpty()) {
                materials.add(new MaterialFlight(job,item,MaterialMotion.launch(from,to,sequence++),start,duration));
                start+=150;
            }
        }
    }
    private static Vec3 point(CompoundTag tag,String prefix) {
        return new Vec3(tag.getDouble(prefix+"X"),tag.getDouble(prefix+"Y"),tag.getDouble(prefix+"Z"));
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL&&ClientState.mode==ClientState.Mode.DEMOLISH&&ClientInput.holding()) {
            demolitionHighlights(event);
            return;
        }
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var mc=Minecraft.getInstance(); if(mc.level==null||mc.player==null) { reset(); return; }
        if(lastLevel!=mc.level) { reset(); lastLevel=mc.level; }
        var pose=event.getPoseStack(); var buffers=mc.renderBuffers().bufferSource(); var cam=event.getCamera().getPosition();
        if(ClientInput.holding()) {
            if(ClientState.mode==ClientState.Mode.BUILD&&ClientState.origin!=null&&!ClientState.parts().isEmpty()) {
                if(ClientState.snap!=null) {
                    // Draw the contact marker before the translucent blocks write depth.
                    highlightSnap(pose,buffers,cam,ClientState.snap);
                    buffers.endBatch(RenderType.lines());
                }
                ghost(event,pose,buffers,cam);
            } else Projection.clear();
            if(ClientState.mode==ClientState.Mode.COPY||(ClientState.mode==ClientState.Mode.BUILD&&ClientState.paste)) for(var summary:ClientState.structures) {
                var box=bounds(summary); boolean chosen=ClientState.selection.contains(summary.getUUID("Id"));
                if(event.getFrustum().isVisible(box)) line(pose,buffers,box,cam,chosen?1f:0.9f,chosen?0.30f:0.75f,chosen?0.10f:0.32f,0.9f);
            }
            if(ClientState.mode==ClientState.Mode.COPY&&ClientState.cornerA!=null) {
                var end=ClientState.cornerB==null?ClientState.cornerA:ClientState.cornerB;
                var a=ClientState.cornerA; var box=new AABB(Math.min(a.getX(),end.getX()),Math.min(a.getY(),end.getY()),Math.min(a.getZ(),end.getZ()),Math.max(a.getX(),end.getX())+1,Math.max(a.getY(),end.getY())+1,Math.max(a.getZ(),end.getZ())+1);
                line(pose,buffers,box,cam,1,1,1,1);
            }
        }
        drones(event,pose,buffers,cam);
        RayEmitter.clear();
        renderMaterials(pose,buffers,cam);
        buffers.endBatch(RenderType.translucent()); buffers.endBatch(RenderType.lines());
    }
    private static void demolitionHighlights(RenderLevelStageEvent event) {
        var pose=new PoseStack();
        pose.mulPose(event.getModelViewMatrix());
        var camera=event.getCamera().getPosition();
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        var hovered=ClientState.hoveredStructure();
        for(var summary:ClientState.structures) {
            var box=bounds(summary);
            if(!event.getFrustum().isVisible(box)) continue;
            var id=summary.getUUID("Id");
            boolean chosen=ClientState.selection.contains(id);
            if(!chosen&&!id.equals(hovered)) {
                line(pose,buffers,box,camera,0.9f,0.75f,0.32f,0.55f);
                continue;
            }
            var local=box.move(-camera.x,-camera.y,-camera.z);
            float green=chosen?0.16f:0.67f;
            LevelRenderer.addChainedFilledBoxVertices(pose,buffers.getBuffer(FACES),local.minX,local.minY,local.minZ,
                local.maxX,local.maxY,local.maxZ,1f,green,0.1f,0.12f);
            LevelRenderer.renderLineBox(pose,buffers.getBuffer(EDGES),local,1f,green,0.1f,0.95f);
        }
        buffers.endBatch(FACES);
        buffers.endBatch(EDGES);
        buffers.endBatch(RenderType.lines());
    }

    private static void highlightSnap(PoseStack pose,MultiBufferSource buffers,Vec3 camera,SnapTarget snap) {
        var lines=buffers.getBuffer(RenderType.lines());
        var center=Vec3.atCenterOf(snap.block()).relative(snap.surface(),0.506).subtract(camera);
        var normal=Vec3.atLowerCornerOf(snap.surface().getNormal());
        for(var side:Direction.values()) {
            if(side.getAxis()==snap.surface().getAxis()) continue;
            if(snap.edge()!=null && side!=snap.edge() && side!=snap.corner()) continue;
            var middle=center.relative(side,0.5);
            var half=normal.cross(Vec3.atLowerCornerOf(side.getNormal())).scale(0.5);
            edge(lines,pose,middle.subtract(half),middle.add(half),0xFF26FFFF);
        }
    }
    private static void ghost(RenderLevelStageEvent e,PoseStack pose,MultiBufferSource.BufferSource buffers,Vec3 camera) {
        var mc=Minecraft.getInstance();
        var parts=ClientState.parts();
        var projection=Projection.of(parts,ClientState.rotation);
        var size=ClientState.stride(projection.size);
        var layout=ClientState.batchStart==null?new int[]{0,0,1}
            :ClientInput.batchLayout(ClientState.batchStart,ClientState.origin,size,Config.MAX_BATCH.get());
        var origin=(ClientState.batchStart==null?ClientState.origin:ClientState.batchStart).subtract(projection.offset);
        int rendered=0;
        var frustum=e.getFrustum();
        var cursor=new BlockPos.MutableBlockPos();
        for(int i=0;i<layout[2];i++) {
            var start=origin.offset(i*layout[0]*size.getX(),0,i*layout[1]*size.getZ());
            for(var part:projection.parts) {
                var surface=part.surface;
                var box=surface.bounds.move(start);
                if(!frustum.isVisible(box)) continue;
                var obstruction=part.conflict(mc.level,start,box);
                boolean bad=obstruction!=null;
                line(pose,buffers,box,camera,bad?1f:SKY_R,bad?0.15f:SKY_G,bad?0.12f:SKY_B,0.85f);
                if(bad) line(pose,buffers,new AABB(obstruction).inflate(0.003),camera,1,0.1f,0.1f,1);
                part.model.origin(start);
                int joins=ClientState.gap()==0 ? surface.joins(size,layout,i) : 0;
                for(int j=0;j<surface.exposed.size() && rendered<32768;j++) {
                    var c=surface.exposed.get(j);
                    cursor.setWithOffset(c.pos(),start);
                    int view=PreviewSurface.view(camera.x-cursor.getX()-0.5,camera.y-cursor.getY()-0.5,camera.z-cursor.getZ()-0.5);
                    boolean conflict=bad&&!mc.level.getBlockState(cursor).canBeReplaced();
                    int faces=conflict?-1:surface.visible(j,view,joins);
                    if(faces==0) continue;
                    if(!frustum.isVisible(new AABB(cursor))) continue;
                    pose.pushPose();
                    pose.translate(cursor.getX()-camera.x,cursor.getY()-camera.y,cursor.getZ()-camera.z);
                    MultiBufferSource tinted=type->new Tint(buffers.getBuffer(RenderType.translucent()),
                            conflict?1f:SKY_R,conflict?0.10f:SKY_G,conflict?0.18f:SKY_B,0.38f);
                    part.model.draw(c,pose,tinted,faces);
                    pose.popPose();
                    rendered++;
                    if(conflict&&!cursor.equals(obstruction)) line(pose,buffers,new AABB(cursor).inflate(0.003),camera,1,0.1f,0.1f,1);
                }
            }
        }
    }
    private static void drones(RenderLevelStageEvent e,PoseStack pose,MultiBufferSource.BufferSource buffers,Vec3 camera) {
        var mc=Minecraft.getInstance(); long now=System.nanoTime()/1_000_000; Set<UUID> alive=new HashSet<>();
        for(var job:ClientState.jobs) {
            var id=job.getUUID("Id"); alive.add(id); var old=flights.get(id);
            if(old!=null&&old.returned()>0&&job.getInt("ReturnTicks")==0) old=null;
            long returning=job.getInt("ReturnTicks")>0?(old!=null&&old.returned()>0?old.returned():now-(24-job.getInt("ReturnTicks"))*50L):0;
            long appeared=old==null?now-(24-job.getInt("LaunchTicks"))*50L:old.appeared();
            if(old!=null&&old.tag().getBoolean("Paused")&&job.getInt("LaunchTicks")>0) {
                appeared=now-(24-job.getInt("LaunchTicks"))*50L;
            }
            if(job.getInt("LaunchTicks")==0) appeared=Math.min(appeared,now-FLIGHT_MS);
            var swarm=old==null?new ArrayList<DroneMotion>():old.drones();
            int count=Math.min(32,job.getInt("Drones"));
            while(swarm.size()<count) swarm.add(new DroneMotion(swarm.size(),count,job.getBoolean("AlongZ")));
            flights.put(id,new Flight(job,appeared,returning,swarm,old==null?new ArrayList<>():old.beams()));
        }
        for(var iterator=flights.entrySet().iterator();iterator.hasNext();) {
            var entry=iterator.next(); var flight=entry.getValue();
            if(!alive.contains(entry.getKey())&&flight.drones().isEmpty()) { iterator.remove(); continue; }
            if(!alive.contains(entry.getKey())&&flight.returned()==0) { flight=new Flight(flight.tag(),flight.appeared(),now,flight.drones(),flight.beams()); entry.setValue(flight); }
            if(flight.returned()!=0&&now-flight.returned()>=FLIGHT_MS) { if(!alive.contains(entry.getKey())) iterator.remove(); continue; }
            var tag=flight.tag();
            double x=tag.getDouble("X"),y=tag.getDouble("Y"),z=tag.getDouble("Z"),height=tag.getDouble("Height");
            var owner=mc.level.getPlayerByUUID(tag.getUUID("Owner"));
            var home=owner==null?new Vec3(x,y+2,z):owner.getPosition(e.getPartialTick().getGameTimeDeltaPartialTick(false)).add(0,1.2,0);
            int count=flight.drones().size();
            var upcoming=ClientState.upcoming.getOrDefault(entry.getKey(),List.of());
            boolean scanning=alive.contains(entry.getKey())&&flight.returned()==0&&tag.getInt("LaunchTicks")==0&&!tag.getBoolean("Paused")&&!upcoming.isEmpty();
            if(scanning) {
                var model=new PreviewBlocks(upcoming,true);
                for(var cell:upcoming) if(e.getFrustum().isVisible(new AABB(cell.pos()))&&mc.level.getBlockState(cell.pos()).canBeReplaced()) {
                    pose.pushPose(); pose.translate(cell.pos().getX()-camera.x,cell.pos().getY()-camera.y,cell.pos().getZ()-camera.z);
                    model.draw(cell,pose,type->new Tint(buffers.getBuffer(UPCOMING),1,0.68f,0.24f,0.28f));
                    pose.popPose();
                }
                buffers.endBatch(UPCOMING);
                double half=tag.getDouble("Width")/2;
                line(pose,buffers,new AABB(x-half,y,z-half,x+half,y+height,z+half),camera,1,0.6f,0.12f,0.26f);
            }
            int emitters=ScanSurface.emitters(count,upcoming.size());
            java.util.function.Predicate<Vec3> open=point->!mc.level.getBlockCollisions(null,AABB.ofSize(point,0.8,0.48,0.8)).iterator().hasNext();
            VertexConsumer vertices=null;
            for(int i=0;i<count;i++) {
                var drone=flight.drones().get(i);
                int group=i%emitters;
                Vec3 target=null;
                if(!upcoming.isEmpty()) {
                    target=Vec3.atCenterOf(ScanSurface.anchor(upcoming,group,emitters));
                } else if(drone.position==null) target=new Vec3(x,y+height,z);
                long appeared=tag.getBoolean("Paused")&&tag.getInt("LaunchTicks")>0
                    ?now-(24-tag.getInt("LaunchTicks"))*50L:flight.appeared();
                if(!drone.update(home,target,scanning,now,appeared,flight.returned(),open)) continue;
                var center=drone.center(now,tag.getBoolean("Paused"));
                if(!e.getFrustum().isVisible(SwarmDroneModel.bounds(center))) continue;
                if(vertices==null) vertices=buffers.getBuffer(DRONE_LAYER);
                DRONE_MODEL.render(pose,vertices,center,camera,drone,now,i);
            }
            // Finish the opaque batch before switching buffers for translucent scan fans.
            if(vertices!=null) buffers.endBatch(DRONE_LAYER);
            var beams=flight.beams();
            if(!scanning||(count==0&&(owner==null||!owner.getMainHandItem().is(BuildSwarm.RAY)))) {
                beams.clear();
                continue;
            }
            while(beams.size()<emitters) beams.add(new ScanBeam());
            for(int i=0;i<emitters;i++) {
                var source=count==0?RayEmitter.position(owner,e):SwarmDroneModel.lens(flight.drones().get(i),now,camera);
                beams.get(i).draw(mc.level,pose,buffers,e.getCamera(),source,upcoming,i,emitters,count>0,now,flight.appeared());
            }
            buffers.endBatch(ScanBeam.LAYER);
        }
    }
    private static void edge(VertexConsumer buffer,PoseStack pose,Vec3 a,Vec3 b,int color) {
        var d=b.subtract(a).normalize();
        for(var v:List.of(a,b)) buffer.addVertex(pose.last().pose(),(float)v.x,(float)v.y,(float)v.z)
            .setColor(color).setNormal(pose.last(),(float)d.x,(float)d.y,(float)d.z);
    }
    private static void renderMaterials(PoseStack pose,MultiBufferSource buffers,Vec3 camera) {
        var mc=Minecraft.getInstance(); long now=System.nanoTime()/1_000_000;
        for(var iterator=materials.iterator();iterator.hasNext();) {
            var particle=iterator.next(); double t=(now-particle.start())/(double)particle.duration();
            if(t<0) continue;
            if(t>=1) { iterator.remove(); continue; }
            var path=particle.path();
            var pos=path.at(t).subtract(camera);
            var axis=path.axis();
            pose.pushPose(); pose.translate(pos.x,pos.y,pos.z);
            pose.mulPose(Axis.YP.rotation(path.yaw()));
            pose.mulPose(new org.joml.Quaternionf().rotationAxis(MaterialMotion.rotation(t),(float)axis.x,(float)axis.y,(float)axis.z));
            float scale=MaterialMotion.scale(t,pos.length()); pose.scale(scale,scale,scale);
            mc.getItemRenderer().renderStatic(particle.item(),ItemDisplayContext.FIXED,15728880,OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);
            pose.popPose();
        }
    }
    private static AABB bounds(CompoundTag t) { var min=t.getIntArray("Min"); var max=t.getIntArray("Max"); return new AABB(min[0],min[1],min[2],max[0],max[1],max[2]); }
    private static void line(PoseStack pose,MultiBufferSource buffers,AABB box,Vec3 camera,float r,float g,float b,float a) { LevelRenderer.renderLineBox(pose,buffers.getBuffer(RenderType.lines()),box.move(-camera.x,-camera.y,-camera.z),r,g,b,a); }
    private record Tint(VertexConsumer target,float r,float g,float b,float a) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x,float y,float z) { target.addVertex(x,y,z); return this; }
        @Override public VertexConsumer setColor(int red,int green,int blue,int alpha) { target.setColor((int)(red*r),(int)(green*g),(int)(blue*b),(int)(alpha*a)); return this; }
        @Override public VertexConsumer setUv(float u,float v) { target.setUv(u,v); return this; }
        @Override public VertexConsumer setUv1(int u,int v) { target.setUv1(u,v); return this; }
        @Override public VertexConsumer setUv2(int u,int v) { target.setUv2(u,v); return this; }
        @Override public VertexConsumer setNormal(float x,float y,float z) { target.setNormal(x,y,z); return this; }
    }
}
