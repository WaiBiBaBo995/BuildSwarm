package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.*;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.item.GunData;
import com.pureneko.buildswarm.network.*;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.*;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

/** Gradle -Psmoke runClient. Uses a new singleplayer world and never opens an existing save. */
@Mod.EventBusSubscriber(modid=BuildSwarm.ID,value=Side.CLIENT)
public final class SwarmSmoke {
    private static final String WORLD="BuildSwarmSmoke-"+UUID.randomUUID();
    private static boolean started;
    private static volatile boolean finished;
    private static int age,checks,exitDelay=55;
    private static BlockPos forbidden;

    @SubscribeEvent public static void launch(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||!Boolean.getBoolean("buildswarm.smoke")) return;
        Minecraft client=Minecraft.getMinecraft();
        if(finished) { if(--exitDelay<=0) client.shutdown(); return; }
        if(!started&&client.currentScreen instanceof GuiMainMenu) {
            started=true;
            client.gameSettings.pauseOnLostFocus=false;
            client.gameSettings.renderDistanceChunks=3;
            client.launchIntegratedServer(WORLD,WORLD,new WorldSettings(101L,GameType.SURVIVAL,false,false,WorldType.FLAT).enableCommands());
        }
    }

    @SubscribeEvent public static void tick(TickEvent.WorldTickEvent event) {
        if(!started||finished||event.phase!=TickEvent.Phase.END||!(event.world instanceof WorldServer)) return;
        WorldServer level=(WorldServer)event.world;
        if(level.provider.getDimension()!=0||!WORLD.equals(level.getMinecraftServer().getFolderName())) return;
        if(level.playerEntities.isEmpty()) return;
        EntityPlayerMP player=(EntityPlayerMP)level.playerEntities.get(0);
        boolean ae=net.minecraftforge.fml.common.Loader.isModLoaded("appliedenergistics2");
        try {
            if(++age==1&&ae) AeSmoke.setup(player);
            if(age<(ae?80:24)) return;
            run(level,player);
            BuildSwarm.LOG.info("BUILDSWARM_SMOKE_OK checks={}",checks);
        } catch(Throwable error) {
            BuildSwarm.LOG.error("BUILDSWARM_SMOKE_FAILED after "+checks+" checks",error);
        }
        finished=true;
    }

    @SubscribeEvent public static void protect(BlockEvent.PlaceEvent event) {
        if(event.getPos().equals(forbidden)) event.setCanceled(true);
    }

    private static void check(boolean pass,String message) {
        if(!pass) throw new AssertionError(message);
        checks++;
    }

    private static void reject(Runnable action,String message) {
        try { action.run(); }
        catch(UserMessageException expected) { checks++; return; }
        throw new AssertionError(message);
    }

    private static BlueprintShare incoming(String text) {
        BlueprintShare.Upload upload=new BlueprintShare.Upload();
        Optional<BlueprintShare> decoded=Optional.empty();
        for(NBTTagCompound part:BlueprintShare.fragments(text,UUID.randomUUID())) decoded=upload.accept(part,1);
        return decoded.get();
    }

    // Original 1.21.1 v1 clipboard exports for a loose pair and a rotated catalogue bridge.
    private static final String ORDINARY="BuildSwarm:1:H4sIAAAAAAAA/0WOTW7CQAyFH4XAEJC66QE4AmsOgbhBZVInGTEZR7ZFz9NFt931SpyD4aeqpSfbsp++VwM1gvMwJnJeojqQutUAJivMj0mak5UlFK3xqMmzr5/zXUssRkrszjfvS8BsTwPjdYiZG6XWd+aSucDqg8rI6pGtfPWU2sIRdxkCVp8lhCbpOv5A1VIyDqisp5ERzJVi13vAvKUm5g5VFvUef7C3f5jQ6d2coj7Cz/LtHi5f35ef3812isWZ1aLke/wrPJDK9gQBAAA=";
    private static final String BRIDGE="BuildSwarm:1:H4sIAAAAAAAA/+NiYOBi4ChJzS3ISSxJ5WRgDUgsKinmYmBgYORmYM7NzAOymIGYEyQCYrMzsBZnJBakAtkKxVp3KsX3276tleZa1OyUUXxaalXH+sDNz+aeqLj4MSD2LwcDU2YKg1hSaWZOSnF5YlGuVUlqcUl8UlFmSnoqMwNrSWlRXjHEYA4GlrzE3FQGjmcLlz5bt1XBkJmBvSy1qDgzPw+sAAB/m6JYqAAAAA==";

    private static void interchange(EntityPlayerMP player) {
        BlueprintShare loose=incoming(ORDINARY);
        List<Definition> parts=PersonalTemplate.resolve(player,loose.template());
        check(parts.size()==1&&parts.get(0).cells().size()==2,"v1 import did not preserve ordinary blocks");
        NBTTagCompound invalid=loose.template().copy();
        invalid.getTagList("Parts",10).getCompoundTagAt(0).getTagList("palette",10)
            .getCompoundTagAt(0).setString("Name","missing:stone");
        reject(()->PersonalTemplate.normalize(player,invalid),"Unknown block accepted");
        NBTTagCompound forged=loose.template().copy();
        forged.getTagList("Parts",10).getCompoundTagAt(0).setTag("materials",new NBTTagList());
        reject(()->PersonalTemplate.resolve(player,forged),"Client-provided bill accepted");
        IBlockState stairs=Blocks.OAK_STAIRS.getDefaultState();
        List<Cell> source=Arrays.asList(new Cell(BlockPos.ORIGIN,stairs,null),new Cell(BlockPos.ORIGIN.east(),Blocks.GLASS.getDefaultState(),null));
        byte[] expected=incoming(BRIDGE).template().getTagList("Parts",10).getCompoundTagAt(0).getByteArray("shape");
        check(Arrays.equals(expected,PersonalTemplate.fingerprint(source,Collections.emptyList())),"Reference v1 digest changed");
    }

    private static int stock(EntityPlayerMP player) {
        int count=0;
        for(ItemStack stack:player.inventory.mainInventory)
            if(stack.getItem()==Item.getItemFromBlock(Blocks.WOOL)&&stack.getItemDamage()==14) count+=stack.getCount();
        return count;
    }

    private static void run(WorldServer level,EntityPlayerMP player) throws Exception {
        check(!player.isCreative(),"Expected survival mode");
        for(String id:Arrays.asList("platform","calibration_station","water_basin")) {
            Definition d=StructureCatalog.ALL.get(BuildSwarm.id(id));
            check(d!=null&&d.buildable()&&!d.cells().isEmpty(),"Missing example "+id);
        }
        interchange(player);
        BlockPos base=player.getPosition().add(5,10,0);
        level.getChunk(base);
        level.getChunk(base.east(6));
        check(level.isAirBlock(base),"Test area occupied");
        ItemStack gun=new ItemStack(BuildSwarm.RAY.get());
        player.setHeldItem(EnumHand.MAIN_HAND,gun);
        player.inventory.setInventorySlotContents(2,new ItemStack(Blocks.WOOL,8,14));
        GunData.drones(gun,2);
        Config.FREE_BLOCKS.set(0);
        IBlockState red=Blocks.WOOL.getStateFromMeta(14);
        List<Cell> cells=Arrays.asList(new Cell(BlockPos.ORIGIN,red,null),new Cell(BlockPos.ORIGIN.east(),red,null));
        List<Definition> parts=Collections.singletonList(new Definition(BlueprintService.ORDINARY,"blueprint",cells,
            StructureMaterials.fromBlocks(cells),true,false));
        SwarmSavedData data=SwarmSavedData.get(level);
        forbidden=base;
        reject(()->BuildService.start(player,parts,base,0,0,0,1),"Claim veto ignored");
        check(stock(player)==8&&GunData.drones(gun)==2&&data.jobs.isEmpty(),"Rejected job spent inventory");
        forbidden=null;
        BuildService.start(player,parts,base,0,0,0,1);
        check(stock(player)==6&&GunData.drones(gun)==1&&data.jobs.size()==1,"Incorrect survival payment");
        reject(()->BuildService.start(player,parts,base,0,0,0,1),"Duplicate job accepted");
        SwarmSavedData restored=new SwarmSavedData("smoke");
        restored.readFromNBT(data.writeToNBT(new NBTTagCompound()));
        check(restored.at(base)!=null&&restored.jobs.size()==1&&restored.jobs.get(0).parts.contains(restored.at(base).id),
            "Failed to restore job and reservations");
        BuildService.cancel(player,data.jobs.get(0).id);
        check(data.jobs.isEmpty()&&data.at(base)==null&&stock(player)==8&&GunData.drones(gun)==2,"Cancellation failed");
        BuildService.start(player,parts,base,0,0,0,1);
        finish(level,data);
        check(level.getBlockState(base)==red&&level.getBlockState(base.east())==red&&GunData.drones(gun)==2,"Placement failed");
        Config.BREAK_POLICY.set(Config.BreakPolicy.PROTECTED);
        check(MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,base,red,player)),"Protection ignored");
        NBTTagCompound captured=BlueprintService.capture(player,base,base.east());
        GunData.blueprint(gun,captured);
        NBTTagCompound template=PersonalTemplate.capture(player);
        NBTTagCompound roundtrip=incoming(BlueprintShare.text(new BlueprintShare("Smoke",template).encode())).template();
        check(roundtrip.equals(template)&&PersonalTemplate.resolve(player,roundtrip).get(0).cells().equals(cells),"Share round trip");
        ServerActions.Session session=new ServerActions.Session();
        session.preview=BlueprintService.resolve(player);
        NBTTagCompound edit=Network.message("editor_save");
        edit.setLong("revision",StructureCatalog.revision);
        edit.setBoolean("create",true);
        edit.setBoolean("auto",true);
        Material.writeList(edit,"manual",Collections.emptyList());
        edit.setString("category","smoke:examples");
        edit.setString("id","smoke:../escape");
        try { WorldStructurePack.save(player,session,edit); throw new AssertionError("Allowed editor traversal"); }
        catch(UserMessageException expected) { checks++; }
        edit.setString("id","smoke:wool");
        WorldStructurePack.save(player,session,edit);
        Definition edited=StructureCatalog.ALL.get(BuildSwarm.requireId("smoke:wool"));
        check(edited!=null&&edited.cells().equals(cells)&&edited.materials().equals(parts.get(0).materials()),"World editor failed");
        edit.setLong("revision",StructureCatalog.revision);
        try { WorldStructurePack.save(player,session,edit); throw new AssertionError("Duplicate editor export"); }
        catch(UserMessageException expected) { checks++; }
        BlueprintLibrary library=BlueprintLibrary.get(player);
        BlueprintLibrary.Entry entry=library.add("Smoke",template,2,BlueprintLibrary.thumbnail(parts));
        BlueprintLibrary loaded=new BlueprintLibrary("smoke");
        loaded.readFromNBT(library.writeToNBT(new NBTTagCompound()));
        check(loaded.find(entry.id()).template().equals(template),"Stored library changed geometry");
        NBTTagCompound quick=Network.message("quick_slots");
        quick.setString("action","set");
        quick.setString("id","buildswarm_personal:"+entry.id());
        quick.setInteger("page",1);
        quick.setInteger("slot",3);
        QuickSlots.handle(player,quick);
        check(QuickSlots.get(player).writeToNBT(new NBTTagCompound()).toString().contains(entry.id().toString()),"Quick slot lost");
        BuildService.undo(player);
        check(stock(player)==8&&level.isAirBlock(base)&&data.at(base)==null,"Undo refund failed");
        reject(()->BuildService.undo(player),"Double refund accepted");
        BuildService.start(player,parts,base,1,1,0,2);
        finish(level,data);
        check(stock(player)==4&&data.structures.size()==2,"Batch or rotation failed");
        Config.BREAK_POLICY.set(Config.BreakPolicy.WHOLE_REFUND);
        MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,base,red,player));
        check(stock(player)==6&&data.at(base)==null&&data.structures.size()==1,"Whole refund failed");
        check(ServerActions.dismantle(level,data.structures.values().iterator().next(),player)&&stock(player)==8,"Dismantle failed");
        BuildService.start(player,parts,base,0,0,0,1);
        finish(level,data);
        level.setBlockToAir(base);
        check(data.at(base)==null&&data.at(base.east())==null&&stock(player)==6,"Untracked replacement left a refundable bill");
        level.setBlockToAir(base.east());
        NBTTagCompound cursor=Network.message("drone_click");
        cursor.setInteger("menu",player.openContainer.windowId);
        cursor.setInteger("slot",36+player.inventory.currentItem);
        cursor.setInteger("droneSlot",0);
        cursor.setInteger("button",1);
        ServerActions.handle(player,cursor);
        check(GunData.drones(gun)==1&&player.inventory.getItemStack().getCount()==1,"Drone removal failed");
        ServerActions.handle(player,cursor);
        check(GunData.drones(gun)==2&&player.inventory.getItemStack().isEmpty(),"Drone reinsertion failed");
        if(net.minecraftforge.fml.common.Loader.isModLoaded("appliedenergistics2"))
            check(com.pureneko.buildswarm.compat.Ae2Integration.materials(player)==null,"Unlinked ME withdrawal");
        try {
            if(net.minecraftforge.fml.common.Loader.isModLoaded("immersiveengineering"))
                com.pureneko.buildswarm.compat.MachineSmoke.run(level,player);
        } finally {
            if(net.minecraftforge.fml.common.Loader.isModLoaded("mekanism")) mekanism(level,player);
            CraftingSmoke.verify(level);
            if(net.minecraftforge.fml.common.Loader.isModLoaded("appliedenergistics2")) AeSmoke.verify(player,parts,base);
        }
    }

    private static void mekanism(WorldServer level,EntityPlayerMP player) {
        GameType initial=player.interactionManager.getGameType();
        player.setGameType(GameType.CREATIVE);
        try {
            SwarmSavedData data=SwarmSavedData.get(level);
            int rotation=0;
            boolean passed=true;
            List<String> machines=new ArrayList<>(Arrays.asList("tank","matrix","boiler","evaporation"));
            if(net.minecraftforge.fml.common.Loader.isModLoaded("mekanismgenerators")) {
                machines.add("turbine");
                machines.add("fusion");
            }
            for(String kind:machines) for(int tier=0;tier<(kind.equals("turbine")||kind.equals("fusion")?4:1);tier++) try {
                net.minecraft.util.ResourceLocation base=BuildSwarm.id("mekanism/"+kind);
                Definition preset=StructureCatalog.ALL.get(com.pureneko.buildswarm.compat.MachinePresets.preset(base,tier));
                check(preset!=null&&preset.buildable(),"Missing machine "+kind);
                BlockPos origin=player.getPosition().add(7,10,7);
                int radius=com.pureneko.buildswarm.compat.MachinePresets.parameters(preset.id())[0]/2+1;
                for(BlockPos p:BlockPos.getAllInBox(origin.add(-radius,0,-radius),origin.add(radius,0,radius))) level.getChunk(p);
                ExternalMachineSmoke.verify(player,preset);
                BuildSwarm.LOG.info("Testing Mekanism {}",preset.id());
                BuildService.start(player,Collections.singletonList(preset),origin,rotation++%4,0,0,1);
                finish(level,data);
                StructureRecord record=data.at(origin);
                check(record!=null&&record.formed==1&&WorldSafety.machinesIntact(level,record),"Incomplete "+kind);
                boolean generator=kind.equals("turbine")||kind.equals("fusion");
                if(generator) GeneratorSmoke.verify(level,record,preset);
                BuildService.undo(player);
                if(generator) GeneratorSmoke.verifyRefund(level,record);
                check(record.cells.stream().allMatch(cell->level.isAirBlock(cell.pos())),"Undo failed for "+kind);
                BuildSwarm.LOG.info("BUILDSWARM_MEK_OK {} tier {}",kind,tier+1);
            } catch(RuntimeException|AssertionError e) {
                BuildSwarm.LOG.error("BUILDSWARM_MEK_FAILED "+kind+" tier "+(tier+1),e);
                passed=false;
                for(BuildJob job:new ArrayList<>(data.jobs)) BuildService.cancel(player,job.id);
            }
            check(passed,"Mekanism checks failed");
        } finally { player.setGameType(initial); }
    }

    private static void finish(WorldServer level,SwarmSavedData data) {
        for(int i=0;i<480&&!data.jobs.isEmpty();i++) BuildService.tick(level);
        check(data.jobs.isEmpty(),"Job did not complete");
    }
}
