package com.pureneko.buildswarm.client;

import com.pureneko.buildswarm.util.TagIO;
import com.mojang.blaze3d.platform.InputConstants;
import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.Placement;
import com.pureneko.buildswarm.network.Network;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.*;

public final class ClientInput {
    private static int pickRequest,pickSlot=-1;
    private static boolean cancelHeld;
    private static void operated() {
        pickSlot=-1;
        ClientGui.operated();
    }
    private static boolean consume(KeyMapping binding) {
        if(!binding.consumeClick()) return false;
        operated();
        return true;
    }
    static void picked(CompoundTag response) {
        var mc=Minecraft.getInstance();
        if(response.getIntOr("request",0)!=pickRequest||pickSlot<0) return;
        int slot=pickSlot;
        pickSlot=-1;
        if(!holding()||mc.gui.screen()!=null||mc.player.getInventory().getSelectedSlot()!=slot||ClientState.mode!=ClientState.Mode.BUILD
            ||ClientState.pendingBuild!=0||response.getLongOr("revision",0L)!=ClientState.serverRevision) return;
        var definition=ClientState.catalog.get(Identifier.tryParse(response.getStringOr("id","")));
        if(definition==null||!definition.buildable()) return;
        ClientState.select(definition);
        ClientState.rotation=Math.floorMod(response.getIntOr("rotation",0),4);
        updateProjection();
    }
    public static boolean holding() { var p=Minecraft.getInstance().player; return p!=null&&p.getMainHandItem().is(BuildSwarm.RAY); }
    public static boolean ctrl() { return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL); }
    public static void logout() { pickSlot=-1; cancelHeld=false; ClientGui.resetHints(); ClientState.reset(); }
    public static void stopTracking(net.minecraft.world.entity.Entity entity) {
        if(entity instanceof net.minecraft.client.player.AbstractClientPlayer player) RaySwitch.forget(player.getUUID());
    }
    public static void changedDimension() {
        pickSlot=-1;
        ClientGui.resetHints();
        RaySwitch.clearLocal();
        ClientState.snap=null;
        ClientState.clearHover();
        ClientState.jobs.clear(); ClientState.upcoming.clear(); ClientState.structures.clear(); HologramRenderer.reset();
    }
    public static void tick() {
        // Mouse presses are resolved before vanilla dispatch. Drop pass-through clicks and keyboard repeats.
        boolean cancel=false;
        while(ClientBootstrap.CANCEL.consumeClick()) cancel=!cancelHeld&&cancelButton()==-1;
        cancelHeld=ClientBootstrap.CANCEL.isDown();
        var mc=Minecraft.getInstance(); if(mc.level==null||mc.player==null) return; ClientState.tick++;
        RaySwitch.tick(mc.player);
        while(!ClientState.queued.isEmpty()) ClientState.receive(ClientState.queued.remove());
        while(consume(ClientBootstrap.DEVELOPER)) Network.request(Network.message("developer"));
        if(pickSlot!=mc.player.getInventory().getSelectedSlot()) pickSlot=-1;
        if(!holding()||mc.gui.screen()!=null) {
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
        while(consume(ClientBootstrap.MODE)) if(ClientState.mode==ClientState.Mode.BUILD) mc.gui.setScreen(new ModeScreen());
        while(consume(ClientBootstrap.DEMOLISH)) if(ClientState.mode==ClientState.Mode.BUILD) { ClientState.switchMode(ClientState.Mode.DEMOLISH); ClientState.batchStart=null; Network.request(Network.message("demo_clear")); }
        while(consume(ClientBootstrap.UNDO)) Network.request(Network.message("undo"));
        while(consume(ClientBootstrap.COPY)) {
            if(ClientState.mode!=ClientState.Mode.COPY) { ClientState.switchMode(ClientState.Mode.COPY); ClientState.cornerA=ClientState.cornerB=null; ClientState.leftHeld=false; Network.request(Network.message("copy_begin")); }
            else if(ClientState.cornerA!=null&&ClientState.cornerB!=null) Network.request(Network.message("copy"));
        }
        while(consume(ClientBootstrap.PASTE)) ClientState.previewBlueprint();
        if(ClientState.mode==ClientState.Mode.DEMOLISH) {
            var hit=mc.player.pick(Config.RANGE.get(),1.0f,false);
            if(hit instanceof BlockHitResult block&&hit.getType()==HitResult.Type.BLOCK) {
                var pos=block.getBlockPos();
                if(!pos.equals(ClientState.aimedPos)||ClientState.tick%5==0) Network.request(Network.message("demo_hover"));
                ClientState.aimedPos=pos;
            } else ClientState.clearHover();
        } else ClientState.clearHover();
        if(ClientState.mode==ClientState.Mode.BUILD && mc.gui.screen()==null) {
            if(ClientState.locked!=null) {
                var f=Direction.fromYRot(mc.player.getYRot());
                while(consume(ClientBootstrap.UP)) ClientState.locked=ClientState.locked.above();
                while(consume(ClientBootstrap.DOWN)) ClientState.locked=ClientState.locked.below();
                while(consume(ClientBootstrap.FORWARD)) ClientState.locked=ClientState.locked.relative(f);
                while(consume(ClientBootstrap.BACK)) ClientState.locked=ClientState.locked.relative(f.getOpposite());
                while(consume(ClientBootstrap.LEFT)) ClientState.locked=ClientState.locked.relative(f.getCounterClockWise());
                while(consume(ClientBootstrap.RIGHT)) ClientState.locked=ClientState.locked.relative(f.getClockWise());
            } else { ClientBootstrap.UP.consumeClick(); ClientBootstrap.DOWN.consumeClick(); ClientBootstrap.FORWARD.consumeClick(); ClientBootstrap.BACK.consumeClick(); ClientBootstrap.LEFT.consumeClick(); ClientBootstrap.RIGHT.consumeClick(); }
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
        var mc=Minecraft.getInstance();
        boolean snap=InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
            || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
        var hit=mc.player.pick(Config.RANGE.get(),1.0f,false);
        aim(hit,mc.player.getEyePosition(1.0f),snap,pos->!mc.level.getBlockState(pos).canBeReplaced(),mc.level);
    }

    static void aim(HitResult hit,Vec3 eye,boolean ctrl,Predicate<BlockPos> solid) {
        aim(hit,eye,ctrl,solid,null);
    }

    private static void aim(HitResult hit,Vec3 eye,boolean ctrl,Predicate<BlockPos> solid,net.minecraft.client.multiplayer.ClientLevel world) {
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

    static BlockPos projectionTarget(HitResult hit,Vec3 eye,BlockPos batchStart) {
        if(hit instanceof BlockHitResult block && hit.getType()==HitResult.Type.BLOCK)
            return block.getBlockPos().relative(block.getDirection());
        if(batchStart==null || hit.getType()!=HitResult.Type.MISS) return null;

        // A miss ends at the configured reach. Project that endpoint onto the start
        // plane if the sight line is parallel, points away or would intersect beyond reach.
        var ray=hit.getLocation().subtract(eye);
        double height=batchStart.getY()-eye.y;
        double t=height*ray.y>0 ? Math.min(1.0,height/ray.y) : 1.0;
        return BlockPos.containing(eye.x+ray.x*t,batchStart.getY(),eye.z+ray.z*t);
    }

    static int cancelButton() {
        var key=KeyMappingHelper.getBoundKeyOf(ClientBootstrap.CANCEL);
        return key.getType()==InputConstants.Type.MOUSE ? key.getValue() : -1;
    }

    enum MouseAction { PASS, BLOCK, MENU, CORNER_A, CORNER_B, CANCEL, PICK, BUILD, DEMOLISH }

    static MouseAction mouseAction(int button,int cancelButton,ClientState.Mode mode,boolean projecting,
                                   boolean shift,boolean control,boolean alt) {
        boolean left=button==InputConstants.MOUSE_BUTTON_LEFT,right=button==InputConstants.MOUSE_BUTTON_RIGHT;
        boolean active=mode!=ClientState.Mode.BUILD||projecting;
        if(right&&shift) return mode==ClientState.Mode.COPY ? MouseAction.CORNER_B : MouseAction.MENU;
        if(left&&shift&&mode==ClientState.Mode.COPY) return MouseAction.CORNER_A;
        if(left&&control&&mode==ClientState.Mode.DEMOLISH) return MouseAction.DEMOLISH;
        if(left&&(alt||control)&&mode==ClientState.Mode.BUILD&&projecting) return MouseAction.BUILD;
        if(active&&button==cancelButton) return MouseAction.CANCEL;
        if(right) return active ? MouseAction.BLOCK : MouseAction.MENU;
        if(button==InputConstants.MOUSE_BUTTON_MIDDLE&&mode==ClientState.Mode.BUILD) return MouseAction.PICK;
        if(!left||!active) return MouseAction.PASS;
        return switch(mode) {
            case BUILD -> MouseAction.BUILD;
            case DEMOLISH -> MouseAction.DEMOLISH;
            case COPY -> MouseAction.BLOCK;
        };
    }

    public static void mouse(int button,int action,int mods,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        var mc=Minecraft.getInstance(); if(mc.gui.screen()!=null||mc.gui.overlay()!=null||!holding()) return;
        boolean alt=(mods&InputConstants.MOD_ALT)!=0;
        boolean control=ClientState.mode==ClientState.Mode.DEMOLISH ? ctrl() : (mods&InputConstants.MOD_CONTROL)!=0;
        var intent=mouseAction(button,cancelButton(),ClientState.mode,!ClientState.parts().isEmpty(),mc.hasShiftDown(),control,alt);
        if(intent==MouseAction.PASS||intent==MouseAction.PICK&&mc.player.isSpectator()) return;
        ci.cancel();
        if(button==InputConstants.MOUSE_BUTTON_LEFT&&action==InputConstants.RELEASE) {
            if(ClientState.leftHeld) { operated(); Network.request(Network.message("demo_stop")); }
            ClientState.leftHeld=false; ClientState.selectionStroke=false; ClientState.demolitionCount=0; return;
        }
        if(action!=InputConstants.PRESS||intent==MouseAction.BLOCK||intent==MouseAction.PICK&&ClientState.pendingBuild!=0) return;
        operated();
        switch(intent) {
            case MENU -> mc.gui.setScreen(new BuildScreen());
            case CORNER_A, CORNER_B -> corner(intent==MouseAction.CORNER_B);
            case CANCEL -> cancelAction();
            case BUILD -> build(alt);
            case DEMOLISH -> {
                ClientState.leftHeld=true;
                ClientState.selectionStroke=control;
                Network.request(Network.message(control?"demo_select":"demo_start"));
            }
            case PICK -> {
                pickSlot=mc.player.getInventory().getSelectedSlot();
                var pick=Network.message("pick_structure");
                pick.putInt("request",++pickRequest);
                Network.request(pick);
            }
        }
    }
    private static void corner(boolean second) { var t=Network.message("corner"); t.putBoolean("second",second); Network.request(t); }
    private static void build(boolean continueProjection) {
        if(ClientState.origin==null||ClientState.pendingBuild!=0) return;
        if(ClientState.batch&&ClientState.batchStart==null) {
            ClientState.batchStart=ClientState.origin;
            ClientState.snap=null;
            return;
        }
        var t=Network.message("build"); t.putLong("origin",(ClientState.batchStart==null?ClientState.origin:ClientState.batchStart).asLong()); t.putInt("rotation",ClientState.rotation);
        var layout=batchLayout(); t.putInt("dx",layout[0]); t.putInt("dz",layout[1]); t.putInt("count",layout[2]);
        if(ClientState.personalProjection!=null) TagIO.putUUID(t,"personal",ClientState.personalProjection);
        ClientState.pendingBuild=++ClientState.buildRequest;
        ClientState.continueProjection=continueProjection;
        t.putBoolean("continueProjection",ClientState.continueProjection);
        t.putInt("request",ClientState.pendingBuild); Network.request(t);
    }
    public static int[] batchLayout() {
        if(ClientState.batchStart==null||ClientState.origin==null||ClientState.parts().isEmpty()) return new int[]{0,0,1};
        return batchLayout(ClientState.batchStart,ClientState.origin,Placement.size(ClientState.parts(),ClientState.rotation),Config.MAX_BATCH.get());
    }
    static int[] batchLayout(BlockPos start,BlockPos end,BlockPos size,int maxCount) {
        var delta=end.subtract(start);
        boolean x=Math.abs(delta.getX())>=Math.abs(delta.getZ()); int dx=x?Integer.signum(delta.getX()):0,dz=x?0:Integer.signum(delta.getZ());
        int count=1+(x?Math.abs(delta.getX())/Math.max(1,size.getX()):Math.abs(delta.getZ())/Math.max(1,size.getZ())); return new int[]{dx,dz,Math.min(maxCount,count)};
    }
    public static void scroll(double scroll,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if(scroll==0) return;
        var mc=Minecraft.getInstance();
        if(!holding()||mc.gui.screen()!=null||ClientState.mode!=ClientState.Mode.BUILD) return;
        if(mc.hasAltDown()&&!mc.player.isSpectator()) {
            operated();
            ci.cancel();
            if(ClientState.pendingBuild==0) mc.gui.setScreen(new QuickWheel());
        } else if(!ClientState.parts().isEmpty()) {
            operated();
            ClientState.rotation=Math.floorMod(ClientState.rotation+(scroll>0?-1:1),4);
            updateProjection();
            ci.cancel();
        }
    }
    public static void key(int key,int action) {
        if(!holding()||Minecraft.getInstance().gui.screen()!=null) return;
        if((key==InputConstants.KEY_LCONTROL||key==InputConstants.KEY_RCONTROL)
            && action!=InputConstants.REPEAT && ClientState.mode==ClientState.Mode.BUILD) {
            if(ClientState.locked==null&&ClientState.batchStart==null&&!ClientState.parts().isEmpty()) operated();
            updateProjection();
        }
    }
    static int buttonIndex(int button) {
        return button==InputConstants.MOUSE_BUTTON_LEFT ? 0 : button==InputConstants.MOUSE_BUTTON_RIGHT ? 1 : 2;
    }
    static boolean cancelAction() {
        switch(ClientState.mode) {
            case COPY -> ClientState.finishCopy();
            case DEMOLISH -> {
                ClientState.switchMode(ClientState.Mode.BUILD);
                Network.request(Network.message("demo_clear"));
            }
            case BUILD -> {
                if(ClientState.parts().isEmpty()) return false;
                ClientState.clearProjection();
            }
        }
        return true;
    }
}
