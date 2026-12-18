package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.Placement;
import com.pureneko.buildswarm.network.Network;
import java.util.function.Predicate;
import lombok.var;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import net.minecraftforge.client.event.*;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.input.Keyboard;

@EventBusSubscriber(modid=BuildSwarm.ID,value=Side.CLIENT)
public final class ClientInput {
    private static int pickRequest,pickSlot=-1;
    private static boolean cancelHeld;
    private static void operated() {
        pickSlot=-1;
        ClientGui.operated();
    }
    private static boolean consume(KeyBinding binding) {
        if(!binding.isPressed()) return false;
        operated();
        return true;
    }
    // Drain events even when a screen opened or the player changed items. A held
    // key must not clear the projection restored by leaving COPY or DEMOLISH.
    static boolean pollCancel(KeyBinding binding) {
        boolean cancel=false;
        while(binding.isPressed()) cancel=!cancelHeld;
        cancelHeld=binding.getKeyCode()>0&&binding.isKeyDown();
        return binding.getKeyCode()>0&&cancel;
    }
    static void picked(NBTTagCompound response) {
        var mc=Minecraft.getMinecraft();
        if(response.getInteger("request")!=pickRequest||pickSlot<0) return;
        int slot=pickSlot;
        pickSlot=-1;
        if(!holding()||mc.currentScreen!=null||mc.player.inventory.currentItem!=slot||ClientState.mode!=ClientState.Mode.BUILD
            ||ClientState.pendingBuild!=0||response.getLong("revision")!=ClientState.serverRevision) return;
        var definition=ClientState.lookup(Legacy.id(response.getString("id")));
        if(definition==null||!definition.buildable()) return;
        ClientState.select(definition);
        ClientState.rotation=Math.floorMod(response.getInteger("rotation"),4);
        updateProjection();
    }
    public static boolean holding() { var p=Minecraft.getMinecraft().player; return p!=null&&p.getHeldItemMainhand().getItem()==BuildSwarm.RAY.get(); }
    public static boolean ctrl() { return Keyboard.isKeyDown(Keyboard.KEY_LCONTROL)||Keyboard.isKeyDown(Keyboard.KEY_RCONTROL); }

    @SubscribeEvent public static void logout(net.minecraftforge.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent e) {
        Minecraft.getMinecraft().addScheduledTask(()->{ pickSlot=-1; ClientGui.resetHints(); ClientState.reset(); });
    }
    @SubscribeEvent public static void changedDimension(net.minecraftforge.event.world.WorldEvent.Unload e) {
        if(!e.getWorld().isRemote) return;
        pickSlot=-1;
        ClientGui.resetHints();
        RaySwitch.clearLocal();
        ClientState.snap=null;
        ClientState.clearHover();
        ClientState.jobs.clear(); ClientState.upcoming.clear(); ClientState.structures.clear(); HologramRenderer.reset();
    }
    @SubscribeEvent public static void tick(net.minecraftforge.fml.common.gameevent.TickEvent.ClientTickEvent e) {
        if (e.phase != net.minecraftforge.fml.common.gameevent.TickEvent.Phase.END) return;
        boolean cancel=pollCancel(ClientBootstrap.CANCEL);
        var mc=Minecraft.getMinecraft(); if(mc.world==null||mc.player==null) return; ClientState.tick++;
        RaySwitch.tick(mc.player);
        while(!ClientState.queued.isEmpty()) ClientState.receive(ClientState.queued.remove());
        while(consume(ClientBootstrap.DEVELOPER)) Network.request(Network.message("developer"));
        if(pickSlot!=mc.player.inventory.currentItem) pickSlot=-1;
        if(!holding()||mc.currentScreen!=null) {
            pickSlot=-1;
            if(!holding()) ClientGui.resetHints();
            ClientState.snap=null;
            ClientState.clearHover();
            if(ClientState.leftHeld) { ClientState.leftHeld=false; Network.request(Network.message("demo_stop")); }
            return;
        }
        if(cancel&&cancelAction()) operated();
        if(!mc.player.isSpectator()) QuickWheel.prepare();
        if(ClientState.tick%100==0&&ClientState.catalog.isEmpty()) Network.request(Network.message("sync"));
        while(consume(ClientBootstrap.LOCK)) if(ClientState.mode==ClientState.Mode.BUILD) ClientState.locked=ClientState.locked==null?ClientState.origin:null;
        while(consume(ClientBootstrap.MODE)) if(ClientState.mode==ClientState.Mode.BUILD) mc.displayGuiScreen(new ModeScreen());
        while(consume(ClientBootstrap.DEMOLISH)) if(ClientState.mode==ClientState.Mode.BUILD) { ClientState.switchMode(ClientState.Mode.DEMOLISH); ClientState.batchStart=null; Network.request(Network.message("demo_clear")); }
        while(consume(ClientBootstrap.UNDO)) Network.request(Network.message("undo"));
        while(consume(ClientBootstrap.COPY)) {
            if(ClientState.mode!=ClientState.Mode.COPY) { ClientState.switchMode(ClientState.Mode.COPY); ClientState.cornerA=ClientState.cornerB=null; ClientState.leftHeld=false; Network.request(Network.message("copy_begin")); }
            else if(ClientState.cornerA!=null&&ClientState.cornerB!=null) Network.request(Network.message("copy"));
        }
        while(consume(ClientBootstrap.PASTE)) ClientState.previewBlueprint();
        if(ClientState.mode==ClientState.Mode.DEMOLISH) {
            var hit=mc.player.rayTrace(Config.RANGE.get(),1.0f);
            if(hit!=null&&hit.typeOfHit==RayTraceResult.Type.BLOCK) {
                var pos=hit.getBlockPos();
                if(!pos.equals(ClientState.aimedPos)||ClientState.tick%5==0) Network.request(Network.message("demo_hover"));
                ClientState.aimedPos=pos;
            } else ClientState.clearHover();
        } else ClientState.clearHover();
        if(ClientState.mode==ClientState.Mode.BUILD && mc.currentScreen==null) {
            if(ClientState.locked!=null) {
                var f=EnumFacing.fromAngle(mc.player.rotationYaw);
                while(consume(ClientBootstrap.UP)) ClientState.locked=ClientState.locked.up();
                while(consume(ClientBootstrap.DOWN)) ClientState.locked=ClientState.locked.down();
                while(consume(ClientBootstrap.FORWARD)) ClientState.locked=ClientState.locked.offset(f);
                while(consume(ClientBootstrap.BACK)) ClientState.locked=ClientState.locked.offset(f.getOpposite());
                while(consume(ClientBootstrap.LEFT)) ClientState.locked=ClientState.locked.offset(f.rotateYCCW());
                while(consume(ClientBootstrap.RIGHT)) ClientState.locked=ClientState.locked.offset(f.rotateY());
            } else { ClientBootstrap.UP.isPressed(); ClientBootstrap.DOWN.isPressed(); ClientBootstrap.FORWARD.isPressed(); ClientBootstrap.BACK.isPressed(); ClientBootstrap.LEFT.isPressed(); ClientBootstrap.RIGHT.isPressed(); }
            updateProjection();
        } else ClientState.snap=null;
        if(ClientState.leftHeld&&ClientState.mode==ClientState.Mode.DEMOLISH&&ClientState.tick%2==0) {
            operated();
            if(ctrl()) { ClientState.selectionStroke=true; Network.request(Network.message("demo_select")); }
            else if(!ClientState.selectionStroke) Network.request(Network.message("demo_start"));
        }
    }
    private static void updateProjection() {
        if(ClientState.locked!=null) {
            ClientState.snap=null;
            ClientState.origin=ClientState.locked;
            return;
        }
        var mc=Minecraft.getMinecraft();
        boolean snap=ctrl();
        var hit=mc.player.rayTrace(Config.RANGE.get(),1.0f);
        if(hit==null) {
            Vec3d miss=mc.player.getPositionEyes(1).add(mc.player.getLook(1).scale(Config.RANGE.get()));
            hit=new RayTraceResult(RayTraceResult.Type.MISS,miss,null,new BlockPos(miss));
        }
        aim(hit,mc.player.getPositionEyes(1.0f),snap,pos->!mc.world.getBlockState(pos).getMaterial().isReplaceable(),mc.world);
    }

    static void aim(RayTraceResult hit,Vec3d eye,boolean ctrl,Predicate<BlockPos> solid) {
        aim(hit,eye,ctrl,solid,null);
    }

    private static void aim(RayTraceResult hit,Vec3d eye,boolean ctrl,Predicate<BlockPos> solid,WorldClient world) {
        var parts=ClientState.parts();
        ClientState.snap=ctrl && ClientState.batchStart==null && !parts.isEmpty()
            ? SnapTarget.find(eye,hit,solid,ClientState.snap) : null;
        if(ClientState.snap==null) ClientState.origin=projectionTarget(hit,eye,ClientState.batchStart);
        else if(world==null) ClientState.origin=ClientState.snap.origin(parts,ClientState.rotation,solid);
        else {
            var projection=Projection.of(parts,ClientState.rotation);
            ClientState.origin=ClientState.snap.origin(projection.footprint,pos->projection.fits(world,pos));
        }
    }

    static BlockPos projectionTarget(RayTraceResult hit,Vec3d eye,BlockPos batchStart) {
        if(hit!=null && hit.typeOfHit==RayTraceResult.Type.BLOCK)
            return hit.getBlockPos().offset(hit.sideHit);
        if(batchStart==null || hit.typeOfHit!=RayTraceResult.Type.MISS) return null;

        // A miss ends at the configured reach. Project that endpoint onto the start
        // plane if the sight line is parallel, points away or would intersect beyond reach.
        var ray=hit.hitVec.subtract(eye);
        double height=batchStart.getY()-eye.y;
        double t=height*ray.y>0 ? Math.min(1.0,height/ray.y) : 1.0;
        return new BlockPos(eye.x+ray.x*t,batchStart.getY(),eye.z+ray.z*t);
    }

    enum MouseAction { PASS, IGNORE, CANCEL, MENU, CORNER_A, CORNER_B, BUILD, DEMOLISH, PICK }
    static MouseAction mouseAction(int button,boolean shift,boolean control,boolean alt,boolean drone) {
        var mode=ClientState.mode;
        boolean building=mode==ClientState.Mode.BUILD;
        boolean active=!building||!ClientState.parts().isEmpty();
        if(button==1) {
            if(shift) return mode==ClientState.Mode.COPY?MouseAction.CORNER_B:MouseAction.MENU;
            if(building&&drone) return MouseAction.PASS;
            if(!active) return MouseAction.MENU;
        } else if(button==0) {
            if(!active) return MouseAction.PASS;
            if(shift&&mode==ClientState.Mode.COPY) return MouseAction.CORNER_A;
            if(control&&mode==ClientState.Mode.DEMOLISH) return MouseAction.DEMOLISH;
            if((control||alt)&&building) return MouseAction.BUILD;
        }
        var key=ClientBootstrap.CANCEL;
        if(active&&key.getKeyCode()<0&&key.getKeyCode()==button-100
                &&key.getKeyModifier().isActive(key.getKeyConflictContext())) return MouseAction.CANCEL;
        if(button==0&&building) return MouseAction.BUILD;
        if(button==0&&mode==ClientState.Mode.DEMOLISH) return MouseAction.DEMOLISH;
        if(button==2&&building) return MouseAction.PICK;
        return button==0||button==1?MouseAction.IGNORE:MouseAction.PASS;
    }
    @SubscribeEvent public static void mouse(MouseEvent e) {
        var mc=Minecraft.getMinecraft();
        if(e.getButton()<0||mc.currentScreen!=null||!holding()) return;
        // Always let vanilla release its keys, even after installing the last offhand drone.
        if(!e.isButtonstate()) {
            if(e.getButton()==0&&ClientState.leftHeld) {
                operated();
                ClientState.leftHeld=false; ClientState.selectionStroke=false; ClientState.demolitionCount=0;
                Network.request(Network.message("demo_stop"));
            }
            return;
        }
        boolean control=ctrl(),alt=Screen.hasAltDown();
        var action=mouseAction(e.getButton(),Screen.hasShiftDown(),control,alt,mc.player.getHeldItemOffhand().getItem()==BuildSwarm.DRONE.get());
        if(action==MouseAction.PASS||action==MouseAction.PICK&&mc.player.isSpectator()) return;
        e.setCanceled(true);
        if(action==MouseAction.IGNORE) return;
        operated();
        switch(action) {
            case CANCEL: cancelAction(); break;
            case MENU: mc.displayGuiScreen(new BuildScreen()); break;
            case CORNER_A: corner(false); break;
            case CORNER_B: corner(true); break;
            case BUILD: build(alt); break;
            case DEMOLISH:
                ClientState.leftHeld=true; ClientState.selectionStroke=control;
                Network.request(Network.message(control?"demo_select":"demo_start"));
                break;
            case PICK:
                // Intercept before vanilla's shorter-range pick-block check, including misses.
                if(ClientState.pendingBuild!=0) return;
                pickSlot=mc.player.inventory.currentItem;
                var pick=Network.message("pick_structure");
                pick.setInteger("request",++pickRequest);
                Network.request(pick);
                break;
        }
    }
    private static void corner(boolean second) { var t=Network.message("corner"); t.setBoolean("second",second); Network.request(t); }
    private static void build(boolean continueProjection) {
        if(ClientState.origin==null||ClientState.pendingBuild!=0) return;
        if(ClientState.batch&&ClientState.batchStart==null) {
            ClientState.batchStart=ClientState.origin;
            ClientState.snap=null;
            return;
        }
        var t=Network.message("build"); t.setLong("origin",(ClientState.batchStart==null?ClientState.origin:ClientState.batchStart).toLong()); t.setInteger("rotation",ClientState.rotation);
        t.setInteger("gap",ClientState.gap());
        var layout=batchLayout(); t.setInteger("dx",layout[0]); t.setInteger("dz",layout[1]); t.setInteger("count",layout[2]);
        if(ClientState.personalProjection!=null) t.setUniqueId("personal",ClientState.personalProjection);
        ClientState.pendingBuild=++ClientState.buildRequest;
        ClientState.continueProjection=continueProjection;
        t.setBoolean("continueProjection",ClientState.continueProjection);
        t.setInteger("request",ClientState.pendingBuild); Network.request(t);
    }
    public static int[] batchLayout() {
        if(ClientState.batchStart==null||ClientState.origin==null||ClientState.parts().isEmpty()) return new int[]{0,0,1};
        return batchLayout(ClientState.batchStart,ClientState.origin,ClientState.stride(Placement.size(ClientState.parts(),ClientState.rotation)),Config.MAX_BATCH.get());
    }
    static int[] batchLayout(BlockPos start,BlockPos end,BlockPos size,int maxCount) {
        var delta=end.subtract(start);
        boolean x=Math.abs(delta.getX())>=Math.abs(delta.getZ()); int dx=x?Integer.signum(delta.getX()):0,dz=x?0:Integer.signum(delta.getZ());
        int count=1+(x?Math.abs(delta.getX())/Math.max(1,size.getX()):Math.abs(delta.getZ())/Math.max(1,size.getZ())); return new int[]{dx,dz,Math.min(maxCount,count)};
    }
    @SubscribeEvent public static void scroll(MouseEvent e) {
        if(e.getDwheel()==0) return;
        var mc=Minecraft.getMinecraft();
        if(!holding()||mc.currentScreen!=null||ClientState.mode!=ClientState.Mode.BUILD) return;
        if(Screen.hasAltDown()&&!mc.player.isSpectator()) {
            operated();
            e.setCanceled(true);
            if(ClientState.pendingBuild==0) mc.displayGuiScreen(new QuickWheel());
        } else if(!ClientState.parts().isEmpty()) {
            operated();
            ClientState.rotation=Math.floorMod(ClientState.rotation+(e.getDwheel()>0?-1:1),4);
            updateProjection();
            e.setCanceled(true);
        }
    }
    static boolean cancelAction() {
        if(ClientState.mode==ClientState.Mode.BUILD) {
            if(ClientState.parts().isEmpty()) return false;
            ClientState.clearProjection();
        } else {
            boolean demolishing=ClientState.mode==ClientState.Mode.DEMOLISH;
            ClientState.switchMode(ClientState.Mode.BUILD);
            if(demolishing) Network.request(Network.message("demo_clear"));
        }
        return true;
    }
}
