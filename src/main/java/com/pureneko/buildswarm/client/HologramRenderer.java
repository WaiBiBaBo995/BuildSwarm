package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.util.TagIO;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.CompareOp;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelPartFeatureRenderer;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.util.ARGB;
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
    private static final RenderPipeline FACE_PIPELINE=RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
        .withLocation(BuildSwarm.id("pipeline/faces")).withCull(false).withDepthStencilState(Optional.empty()).build();
    private static final RenderPipeline EDGE_PIPELINE=RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
        .withLocation(BuildSwarm.id("pipeline/edges")).withDepthStencilState(Optional.empty()).build();
    private static final RenderType FACES=RenderType.create("buildswarm_faces",RenderSetup.builder(FACE_PIPELINE).createRenderSetup());
    private static final RenderType EDGES=RenderType.create("buildswarm_edges",RenderSetup.builder(EDGE_PIPELINE).createRenderSetup());
    private static final long FLIGHT_MS=DroneMotion.FLIGHT_MS;
    private static final RenderType DRONE_LAYER=RenderTypes.entityCutout(BuildSwarm.id("textures/item/swarm_drone.png"));
    private static final RenderPipeline UPCOMING_PIPELINE=RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
        .withLocation(BuildSwarm.id("pipeline/upcoming")).withShaderDefine("ALPHA_CUTOUT",0.01f)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL,false)).build();
    private static final RenderType UPCOMING=RenderType.create("buildswarm_upcoming",RenderSetup.builder(UPCOMING_PIPELINE)
        .useLightmap().withTexture("Sampler0",TextureAtlas.LOCATION_BLOCKS).sortOnUpload().createRenderSetup());

    static void registerPipelines(net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent event) {
        event.registerPipeline(FACE_PIPELINE);
        event.registerPipeline(EDGE_PIPELINE);
        event.registerPipeline(UPCOMING_PIPELINE);
    }

    private static final SwarmDroneModel DRONE_MODEL=new SwarmDroneModel();
    private record Flight(CompoundTag tag,long appeared,long returned,List<DroneMotion> drones,List<ScanBeam> beams) {}
    private static final Map<UUID,Flight> flights=new HashMap<>();
    private record MaterialFlight(UUID job,ItemStack item,MaterialMotion path,long start,long duration) {}
    private static final List<MaterialFlight> materials=new ArrayList<>();
    private static net.minecraft.client.multiplayer.ClientLevel lastLevel;
    static void reset() { Projection.clear(); flights.clear(); materials.clear(); RayEmitter.clear(); lastLevel=null; }
    static void materials(CompoundTag packet,net.minecraft.client.multiplayer.ClientLevel level) {
        if(lastLevel!=level) { reset(); lastLevel=level; }
        if(packet.contains("Dimension")&&!packet.getStringOr("Dimension","").equals(level.dimension().identifier().toString())) return;
        var owner=TagIO.hasUUID(packet,"Owner")?level.getPlayerByUUID(TagIO.getUUID(packet,"Owner")):null;
        Vec3 from=owner==null?point(packet,"From"):owner.position().add(0,owner.getBbHeight()*0.62,0);
        Vec3 to=point(packet,"To");
        UUID job=TagIO.hasUUID(packet,"Job")?TagIO.getUUID(packet,"Job"):UUID.randomUUID();
        long sequence=packet.getLongOr("Sequence",0L), now=System.nanoTime()/1_000_000, start=now;
        long duration=packet.contains("Ticks")?Math.clamp(packet.getIntOr("Ticks",0),1,20)*50L:500;
        // Network bursts should neither launch a pile in one frame nor leave a backlog.
        for(var previous:materials) if(previous.job().equals(job)) start=Math.max(start,previous.start()+95);
        if(start-now>140) return;
        for(var entry:packet.getListOrEmpty("Items")) {
            if(materials.size()>=120) break;
            var item=TagIO.parseOptional(level.registryAccess(),(CompoundTag)entry);
            if(!item.isEmpty()) {
                materials.add(new MaterialFlight(job,item,MaterialMotion.launch(from,to,sequence++),start,duration));
                start+=150;
            }
        }
    }
    private static Vec3 point(CompoundTag tag,String prefix) {
        return new Vec3(tag.getDoubleOr(prefix+"X",0),tag.getDoubleOr(prefix+"Y",0),tag.getDoubleOr(prefix+"Z",0));
    }
    @SubscribeEvent public static void highlights(RenderLevelStageEvent.AfterLevel event) {
        if(ClientState.mode==ClientState.Mode.DEMOLISH&&ClientInput.holding()) demolitionHighlights(event);
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent.AfterTranslucentBlocks event) {
        var mc=Minecraft.getInstance(); if(mc.level==null||mc.player==null) { reset(); return; }
        if(lastLevel!=mc.level) { reset(); lastLevel=mc.level; }
        var pose=event.getPoseStack(); var buffers=mc.renderBuffers().bufferSource(); var cam=event.getLevelRenderState().cameraRenderState.pos;
        if(ClientInput.holding()) {
            if(ClientState.mode==ClientState.Mode.BUILD&&ClientState.origin!=null&&!ClientState.parts().isEmpty()) {
                if(ClientState.snap!=null) {
                    // Draw the contact marker before the translucent blocks write depth.
                    highlightSnap(pose,buffers,cam,ClientState.snap);
                    buffers.endBatch(RenderTypes.lines());
                }
                ghost(event,pose,buffers,cam);
            } else Projection.clear();
            if(ClientState.mode==ClientState.Mode.COPY||(ClientState.mode==ClientState.Mode.BUILD&&ClientState.paste)) for(var summary:ClientState.structures) {
                var box=bounds(summary); boolean chosen=ClientState.selection.contains(TagIO.getUUID(summary,"Id"));
                if(event.getLevelRenderState().cameraRenderState.cullFrustum.isVisible(box)) line(pose,buffers,box,cam,chosen?1f:0.9f,chosen?0.30f:0.75f,chosen?0.10f:0.32f,0.9f);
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
        buffers.endLastBatch();
        buffers.endBatch(RenderTypes.translucentMovingBlock()); buffers.endBatch(RenderTypes.lines());
    }
    private static void demolitionHighlights(RenderLevelStageEvent event) {
        var pose=new PoseStack();
        pose.mulPose(new org.joml.Matrix4f(event.getModelViewMatrix()));
        var camera=event.getLevelRenderState().cameraRenderState.pos;
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        var hovered=ClientState.hoveredStructure();
        for(var summary:ClientState.structures) {
            var box=bounds(summary);
            if(!event.getLevelRenderState().cameraRenderState.cullFrustum.isVisible(box)) continue;
            var id=TagIO.getUUID(summary,"Id");
            boolean chosen=ClientState.selection.contains(id);
            if(!chosen&&!id.equals(hovered)) {
                line(pose,buffers,box,camera,0.9f,0.75f,0.32f,0.55f);
                continue;
            }
            var local=box.move(-camera.x,-camera.y,-camera.z);
            float green=chosen?0.16f:0.67f;
            fillBox(pose,buffers.getBuffer(FACES),local,ARGB.colorFromFloat(0.12f,1f,green,0.1f));
            ShapeRenderer.renderShape(pose,buffers.getBuffer(EDGES),Shapes.create(local),0,0,0,
                ARGB.colorFromFloat(0.95f,1f,green,0.1f),2f);
        }
        buffers.endBatch(FACES);
        buffers.endBatch(EDGES);
        buffers.endBatch(RenderTypes.lines());
    }

    private static final int[] FACES_ORDER={0,1,3,2, 4,6,7,5, 0,4,5,1, 2,3,7,6, 0,2,6,4, 1,5,7,3};
    private static void fillBox(PoseStack pose,VertexConsumer out,AABB box,int color) {
        for(int i:FACES_ORDER) out.addVertex(pose.last(),
            (float)((i&1)==0?box.minX:box.maxX),(float)((i&2)==0?box.minY:box.maxY),
            (float)((i&4)==0?box.minZ:box.maxZ)).setColor(color);
    }

    private static void highlightSnap(PoseStack pose,MultiBufferSource buffers,Vec3 camera,SnapTarget snap) {
        var lines=buffers.getBuffer(RenderTypes.lines());
        var center=Vec3.atCenterOf(snap.block()).relative(snap.surface(),0.506).subtract(camera);
        var normal=Vec3.atLowerCornerOf(snap.surface().getUnitVec3i());
        for(var side:Direction.values()) {
            if(side.getAxis()==snap.surface().getAxis()) continue;
            if(snap.edge()!=null && side!=snap.edge() && side!=snap.corner()) continue;
            var middle=center.relative(side,0.5);
            var half=normal.cross(Vec3.atLowerCornerOf(side.getUnitVec3i())).scale(0.5);
            edge(lines,pose,middle.subtract(half),middle.add(half),0xFF26FFFF);
        }
    }
    private static void ghost(RenderLevelStageEvent e,PoseStack pose,MultiBufferSource.BufferSource buffers,Vec3 camera) {
        var mc=Minecraft.getInstance();
        var parts=ClientState.parts();
        var projection=Projection.of(parts,ClientState.rotation);
        var size=projection.size;
        var layout=ClientState.batchStart==null?new int[]{0,0,1}
            :ClientInput.batchLayout(ClientState.batchStart,ClientState.origin,size,Config.MAX_BATCH.get());
        var origin=(ClientState.batchStart==null?ClientState.origin:ClientState.batchStart).subtract(projection.offset);
        int rendered=0;
        var frustum=e.getLevelRenderState().cameraRenderState.cullFrustum;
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
                int joins=surface.joins(size,layout,i);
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
                    MultiBufferSource tinted=type->new Tint(buffers.getBuffer(type),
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
            var id=TagIO.getUUID(job,"Id"); alive.add(id); var old=flights.get(id);
            if(old!=null&&old.returned()>0&&job.getIntOr("ReturnTicks",0)==0) old=null;
            long returning=job.getIntOr("ReturnTicks",0)>0?(old!=null&&old.returned()>0?old.returned():now-(24-job.getIntOr("ReturnTicks",0))*50L):0;
            long appeared=old==null?now-(24-job.getIntOr("LaunchTicks",0))*50L:old.appeared();
            if(old!=null&&old.tag().getBooleanOr("Paused",false)&&job.getIntOr("LaunchTicks",0)>0) {
                appeared=now-(24-job.getIntOr("LaunchTicks",0))*50L;
            }
            if(job.getIntOr("LaunchTicks",0)==0) appeared=Math.min(appeared,now-FLIGHT_MS);
            var swarm=old==null?new ArrayList<DroneMotion>():old.drones();
            int count=Math.min(32,job.getIntOr("Drones",0));
            while(swarm.size()<count) swarm.add(new DroneMotion(swarm.size(),count,job.getBooleanOr("AlongZ",false)));
            flights.put(id,new Flight(job,appeared,returning,swarm,old==null?new ArrayList<>():old.beams()));
        }
        for(var iterator=flights.entrySet().iterator();iterator.hasNext();) {
            var entry=iterator.next(); var flight=entry.getValue();
            if(!alive.contains(entry.getKey())&&flight.drones().isEmpty()) { iterator.remove(); continue; }
            if(!alive.contains(entry.getKey())&&flight.returned()==0) { flight=new Flight(flight.tag(),flight.appeared(),now,flight.drones(),flight.beams()); entry.setValue(flight); }
            if(flight.returned()!=0&&now-flight.returned()>=FLIGHT_MS) { if(!alive.contains(entry.getKey())) iterator.remove(); continue; }
            var tag=flight.tag();
            double x=tag.getDoubleOr("X",0d),y=tag.getDoubleOr("Y",0d),z=tag.getDoubleOr("Z",0d),height=tag.getDoubleOr("Height",0d);
            var owner=mc.level.getPlayerByUUID(TagIO.getUUID(tag,"Owner"));
            var home=owner==null?new Vec3(x,y+2,z):owner.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)).add(0,1.2,0);
            int count=flight.drones().size();
            var upcoming=ClientState.upcoming.getOrDefault(entry.getKey(),List.of());
            boolean scanning=alive.contains(entry.getKey())&&flight.returned()==0&&tag.getIntOr("LaunchTicks",0)==0&&!tag.getBooleanOr("Paused",false)&&!upcoming.isEmpty();
            if(scanning) {
                var model=new PreviewBlocks(upcoming,true);
                for(var cell:upcoming) if(e.getLevelRenderState().cameraRenderState.cullFrustum.isVisible(new AABB(cell.pos()))&&mc.level.getBlockState(cell.pos()).canBeReplaced()) {
                    pose.pushPose(); pose.translate(cell.pos().getX()-camera.x,cell.pos().getY()-camera.y,cell.pos().getZ()-camera.z);
                    model.draw(cell,pose,type->new Tint(buffers.getBuffer(type==RenderTypes.translucentMovingBlock()?UPCOMING:type),1,0.68f,0.24f,0.28f));
                    pose.popPose();
                }
                buffers.endBatch(UPCOMING);
                double half=tag.getDoubleOr("Width",0d)/2;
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
                long appeared=tag.getBooleanOr("Paused",false)&&tag.getIntOr("LaunchTicks",0)>0
                    ?now-(24-tag.getIntOr("LaunchTicks",0))*50L:flight.appeared();
                if(!drone.update(home,target,scanning,now,appeared,flight.returned(),open)) continue;
                var center=drone.center(now,tag.getBooleanOr("Paused",false));
                if(!e.getLevelRenderState().cameraRenderState.cullFrustum.isVisible(SwarmDroneModel.bounds(center))) continue;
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
                beams.get(i).draw(mc.level,pose,buffers,mc.gameRenderer.getMainCamera(),source,upcoming,i,emitters,count>0,now,flight.appeared());
            }
            buffers.endBatch(ScanBeam.LAYER);
        }
    }
    private static void edge(VertexConsumer buffer,PoseStack pose,Vec3 a,Vec3 b,int color) {
        var d=b.subtract(a).normalize();
        for(var v:List.of(a,b)) buffer.addVertex(pose.last().pose(),(float)v.x,(float)v.y,(float)v.z)
            .setColor(color).setNormal(pose.last(),(float)d.x,(float)d.y,(float)d.z).setLineWidth(2f);
    }
    private static final ModelFeatureRenderer MODEL_RENDERER=new ModelFeatureRenderer();
    private static final ModelPartFeatureRenderer PART_RENDERER=new ModelPartFeatureRenderer();
    private static final ItemFeatureRenderer ITEM_RENDERER=new ItemFeatureRenderer();
    private static void renderMaterials(PoseStack pose,MultiBufferSource.BufferSource buffers,Vec3 camera) {
        if(materials.isEmpty()) return;
        var nodes=new SubmitNodeStorage();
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
            var state=new ItemStackRenderState();
            mc.getItemModelResolver().updateForTopItem(state,particle.item(),ItemDisplayContext.FIXED,mc.level,null,0);
            state.submit(pose,nodes,15728880,OverlayTexture.NO_OVERLAY,0);
            pose.popPose();
        }
        for(var batch:nodes.getSubmitsPerOrder().values()) {
            var outlines=mc.renderBuffers().outlineBufferSource();
            var breaking=mc.renderBuffers().crumblingBufferSource();
            MODEL_RENDERER.renderSolid(batch,buffers,outlines,breaking);
            PART_RENDERER.renderSolid(batch,buffers,outlines,breaking);
            ITEM_RENDERER.renderSolid(batch,buffers,outlines);
            MODEL_RENDERER.renderTranslucent(batch,buffers,outlines,breaking);
            PART_RENDERER.renderTranslucent(batch,buffers,outlines,breaking);
            ITEM_RENDERER.renderTranslucent(batch,buffers,outlines);
        }
        buffers.endBatch();
    }
    private static AABB bounds(CompoundTag t) { var min=t.getIntArray("Min").orElseThrow(); var max=t.getIntArray("Max").orElseThrow(); return new AABB(min[0],min[1],min[2],max[0],max[1],max[2]); }
    private static void line(PoseStack pose,MultiBufferSource buffers,AABB box,Vec3 camera,float r,float g,float b,float a) { ShapeRenderer.renderShape(pose,buffers.getBuffer(RenderTypes.lines()),Shapes.create(box),-camera.x,-camera.y,-camera.z,ARGB.colorFromFloat(a,r,g,b),2f); }
    private record Tint(VertexConsumer target,float r,float g,float b,float a) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x,float y,float z) { target.addVertex(x,y,z); return this; }
        @Override public VertexConsumer setColor(int red,int green,int blue,int alpha) { target.setColor((int)(red*r),(int)(green*g),(int)(blue*b),(int)(alpha*a)); return this; }
        @Override public VertexConsumer setColor(int color) { return setColor(ARGB.red(color),ARGB.green(color),ARGB.blue(color),ARGB.alpha(color)); }
        @Override public VertexConsumer setLineWidth(float width) { target.setLineWidth(width); return this; }
        @Override public VertexConsumer setUv(float u,float v) { target.setUv(u,v); return this; }
        @Override public VertexConsumer setUv1(int u,int v) { target.setUv1(u,v); return this; }
        @Override public VertexConsumer setUv2(int u,int v) { target.setUv2(u,v); return this; }
        @Override public VertexConsumer setNormal(float x,float y,float z) { target.setNormal(x,y,z); return this; }
    }
}
