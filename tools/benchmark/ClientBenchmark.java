package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.benchmark.Scenario;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent.*;
import org.lwjgl.glfw.GLFW;
import static com.pureneko.buildswarm.benchmark.Scenario.*;

@EventBusSubscriber(modid=BuildSwarm.ID,value=Dist.CLIENT)
public final class ClientBenchmark {
    private static final List<Scenario> RUNS=Scenario.runs();
    private static final int BASE_Y=Boolean.getBoolean("buildswarm.benchGround") ? -60 : 0;
    private static final boolean MACHINES=Boolean.getBoolean("buildswarm.benchMachines");
    private static final int CAMERA_Y=MACHINES?-56:BASE_Y+26;
    private static Minecraft mc;
    private static boolean started,ready,done;
    private static long startedAt,previous,peak,firstFrame;
    private static final List<Long> frames=new ArrayList<>();
    private static List<Definition> parts=List.of();
    private static int ticks,stage=-2;
    private static Scenario scenario;
    private static String mode;
    private static void fail(Throwable error) {
        done=true;
        System.out.println("[SWARM_BENCH] FAILED "+error);
        error.printStackTrace();
        mc.stop();
    }
    @SubscribeEvent public static void tick(ClientTickEvent event) {
        if(event.phase!=Phase.END) return;
        if(done||!Boolean.getBoolean("buildswarm.benchmark")) return;
        mc=Minecraft.getInstance();
        try {
            if(++ticks>24000) throw new IllegalStateException("timeout stage="+stage);
            if(ticks==1) {
                mc.options.pauseOnLostFocus=false;
                mc.options.enableVsync().set(false);
                mc.options.framerateLimit().set(260);
                mc.options.renderDistance().set(10);
                mc.options.simulationDistance().set(6);
                mc.options.guiScale().set(2);
                GLFW.glfwHideWindow(mc.getWindow().getWindow());
                GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
                mc.resizeDisplay();
            }
            if(!started && mc.screen instanceof TitleScreen title && mc.getOverlay()==null) {
                started=true;
                String name="SwarmBench"+System.currentTimeMillis();
                var settings=new LevelSettings(name,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(name,settings,new WorldOptions(8853,false,false),
                    r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if(!started||mc.level==null||mc.player==null||ClientState.catalog.isEmpty()||mc.getSingleplayerServer()==null) return;
            if(!ready&&mc.screen==null) {
                ready=true;
                var server=mc.getSingleplayerServer();
                var id=mc.player.getUUID();
                server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    // Peaceful flat worlds still spawn bats under the preceding build.
                    // Keep living-entity checks active. Change this isolated live world only.
                    if(Boolean.getBoolean("buildswarm.benchLive")) {
                        player.serverLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
                    }
                    player.getInventory().setItem(0,BuildSwarm.RAY.get().getDefaultInstance());
                    player.teleportTo(0.5,CAMERA_Y,-79.5);
                    player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                    player.setNoGravity(true);
                    player.getAbilities().flying=true;
                    player.onUpdateAbilities();
                    player.containerMenu.broadcastChanges();
                });
            }
            // Avoid a race between join / first contact with the ground and the flight packet.
            if(ready && mc.player.getZ()<-70) {
                mc.player.setNoGravity(true);
                mc.player.getAbilities().flying=true;
                mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                mc.player.setPos(0.5,CAMERA_Y,-79.5);
                mc.player.setYRot(0);
                mc.player.setXRot(MACHINES?31:0);
                if(!MACHINES&&stage==-2&&mc.screen==null&&ClientInput.holding()&&!Boolean.getBoolean("buildswarm.benchLive")) next();
            }
        } catch(Throwable t) { fail(t); }
    }

    private static void next() {
        if(++stage>=RUNS.size()*2) {
            if(Boolean.getBoolean("buildswarm.benchChecks")) {
                try {
                    Class.forName("com.pureneko.buildswarm.client.ProjectionChecks").getMethod("run").invoke(null);
                } catch(ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
            }
            done=true;
            System.out.println("[SWARM_BENCH] CLIENT PASS");
            mc.stop();
            return;
        }
        if(stage==-1) {
            scenario=RUNS.get(0);
            mode="idle";
        } else if(stage%2==0) {
            scenario=RUNS.get(stage/2);
            mode="menu";
            var cells=scenario.generate();
            var price=StructureMaterials.fromBlocks(cells);
            parts=List.of(new Definition(BuildSwarm.id("benchmark"),"blueprint",cells,price,true,false));
            ClientState.clearProjection();
            mc.setScreen(new BlueprintScreen(parts,new CompoundTag()));
        } else {
            mc.setScreen(null);
            mode="world";
            ClientState.mode=ClientState.Mode.BUILD;
            ClientState.blueprint=parts;
            ClientState.paste=true;
            ClientState.batch=scenario.count()>1;
            ClientState.batchStart=ClientState.batch ? new BlockPos(-31,BASE_Y,32) : null;
            ClientState.origin=ClientState.locked=new BlockPos(ClientState.batch?32:0,BASE_Y,32);
            ClientState.rotation=0;
            if(ClientInput.batchLayout()[2]!=scenario.count()) throw new AssertionError("wrong copy count");
        }
        mc.player.setYRot(0);
        mc.player.setXRot(0);
        scenario.log("enter=%s width=%d height=%d cameraY=%d baseY=%d",mode,mc.getWindow().getWidth(),mc.getWindow().getHeight(),CAMERA_Y,BASE_Y);
        previous=0; peak=0; firstFrame=0; frames.clear();
        Scenario.startSample();
        startedAt=System.nanoTime();
    }

    @SubscribeEvent public static void post(RenderTickEvent event) {
        if(event.phase!=Phase.END) return;
        if(stage==-2||done) return;
        try {
            long now=System.nanoTime();
            if(firstFrame==0) firstFrame=now-startedAt;
            if(now-startedAt<(stage<0?5_000_000_000L:1_000_000_000L)) return;
            if(mc.player.distanceToSqr(.5,CAMERA_Y,-79.5)>.01 || Math.abs(mc.player.getXRot())>.01 || Math.abs(mc.player.getYRot())>.01)
                throw new IllegalStateException("camera moved "+mc.player.position());
            if(mode.equals("world")&&(!ClientInput.holding()||ClientState.origin==null||ClientState.parts().isEmpty()))
                throw new IllegalStateException("lost projection");
            if(mode.equals("menu")&&!(mc.screen instanceof BlueprintScreen)) throw new IllegalStateException("lost screen");
            if(previous!=0) frames.add(now-previous);
            previous=now; peak=Math.max(peak,heap());
            if(frames.size()<40 || now-startedAt<(stage<0?8_000_000_000L:4_000_000_000L)) return;
            double ms=ms(frames.stream().mapToLong(Long::longValue).sum());
            scenario.log("mode=%s frames=%d fps=%.2f frame50=%.3f frame95=%.3f frame99=%.3f frameMax=%.3f heapMiB=%d firstFrameMs=%.3f over50=%d%s",
                mode,frames.size(),frames.size()*1000/ms,percentile(frames,.5),percentile(frames,.95),percentile(frames,.99),percentile(frames,1),peak,
                ms(firstFrame),frames.stream().filter(n->n>50_000_000L).count(),Scenario.sample());
            if(stage>=0&&Boolean.getBoolean("buildswarm.benchScreens")) {
                String file=scenario.name()+"-"+mode+".png";
                try(var image=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    var folder=java.nio.file.Files.createDirectories(java.nio.file.Path.of("screenshots"));
                    image.writeToFile(folder.resolve(file));
                }
            }
            next();
        } catch(Throwable t) { fail(t); }
    }
}
