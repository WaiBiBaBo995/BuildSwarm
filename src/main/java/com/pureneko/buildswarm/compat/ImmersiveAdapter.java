package com.pureneko.buildswarm.compat;

import blusunrize.immersiveengineering.api.MultiblockHandler;
import blusunrize.immersiveengineering.api.MultiblockHandler.IMultiblock;
import blusunrize.immersiveengineering.common.IEContent;
import blusunrize.immersiveengineering.common.blocks.TileEntityMultiblockPart;
import blusunrize.immersiveengineering.common.blocks.stone.*;
import blusunrize.immersiveengineering.common.blocks.metal.*;
import net.minecraftforge.fluids.IFluidTank;
import blusunrize.immersiveengineering.api.tool.ConveyorHandler;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

/** IE 0.12 uses manual item grids and an explicit trigger instead of structure NBT. */
final class ImmersiveAdapter implements AssemblyAdapter {
    enum Template {
        COKE("CokeOven","coke_oven",BlockTypes_StoneDevices.COKE_OVEN),
        BLAST("BlastFurnace","blast_furnace",BlockTypes_StoneDevices.BLAST_FURNACE),
        ADVANCED("BlastFurnaceAdvanced","improved_blast_furnace",BlockTypes_StoneDevices.BLAST_FURNACE_ADVANCED),
        ALLOY("AlloySmelter","alloy_smelter",BlockTypes_StoneDevices.ALLOY_SMELTER),
        SILO("Silo","silo",BlockTypes_MetalMultiblock.SILO),
        TANK("SheetmetalTank","sheetmetal_tank",BlockTypes_MetalMultiblock.TANK),
        CRUSHER("Crusher","crusher",BlockTypes_MetalMultiblock.CRUSHER),
        ARC("ArcFurnace","arcfurnace",BlockTypes_MetalMultiblock.ARC_FURNACE),
        LIGHTNING("Lightningrod","lightning_rod",BlockTypes_MetalMultiblock.LIGHTNINGROD),
        ASSEMBLER("Assembler","assembler",BlockTypes_MetalMultiblock.ASSEMBLER),
        SQUEEZER("Squeezer","squeezer",BlockTypes_MetalMultiblock.SQUEEZER),
        FERMENTER("Fermenter","fermenter",BlockTypes_MetalMultiblock.FERMENTER),
        REFINERY("Refinery","refinery",BlockTypes_MetalMultiblock.REFINERY),
        DIESEL("DieselGenerator","diesel_generator",BlockTypes_MetalMultiblock.DIESEL_GENERATOR),
        MIXER("Mixer","mixer",BlockTypes_MetalMultiblock.MIXER),
        WORKBENCH("AutoWorkbench","auto_workbench",BlockTypes_MetalMultiblock.AUTO_WORKBENCH),
        BOTTLING("BottlingMachine","bottling_machine",BlockTypes_MetalMultiblock.BOTTLING_MACHINE),
        PRESS("MetalPress","metal_press",BlockTypes_MetalMultiblock.METAL_PRESS),
        EXCAVATOR("Excavator","excavator",BlockTypes_MetalMultiblock.EXCAVATOR),
        WHEEL("BucketWheel","bucket_wheel",BlockTypes_MetalMultiblock.BUCKET_WHEEL);

        final String key;
        final ResourceLocation type;
        final int metadata;
        final boolean metal;
        Template(String key,String name,BlockTypes_MetalMultiblock block) {
            this.key="IE:"+key;
            this.type=new ResourceLocation("immersiveengineering",name);
            metadata=block.getMeta();
            metal=true;
        }
        boolean storage() { return this==TANK || this==SILO; }
        BlockPos anchor() {
            switch(this) {
                case ALLOY: return BlockPos.ORIGIN;
                case EXCAVATOR: return new BlockPos(1,1,0);
                case WHEEL: return new BlockPos(0,3,3);
                case PRESS: return new BlockPos(0,1,1);
                case SILO: case TANK: return new BlockPos(1,0,1);
                case CRUSHER: return new BlockPos(2,1,1);
                case ARC: return new BlockPos(2,1,2);
                case REFINERY: return new BlockPos(2,1,0);
                case DIESEL: return new BlockPos(1,1,2);
                default: return new BlockPos(1,1,1);
            }
        }
        BlockPos trigger(Assembly a) {
            switch(this) {
                case EXCAVATOR: case WHEEL: case ALLOY: case PRESS: case FERMENTER: case SQUEEZER: case REFINERY: case MIXER: return a.origin();
                case SILO: case TANK: return a.origin().up().offset(a.facing());
                case ARC: return a.origin().down().offset(a.facing(),2);
                case DIESEL: return a.origin().offset(a.facing(),2);
                default: return a.origin().offset(a.facing());
            }
        }
        Template(String key,String name,BlockTypes_StoneDevices block) {
            metal=false;
            this.key="IE:"+key;
            this.type=new ResourceLocation("immersiveengineering",name);
            metadata=block.getMeta();
        }
        IMultiblock template() {
            for(IMultiblock entry:MultiblockHandler.getMultiblocks()) if(key.equals(entry.getUniqueName())) return entry;
            throw Assemblies.invalid();
        }
        List<Cell> cells(Assembly assembly) {
            if((assembly.mirrored() && (!metal || storage())) || assembly.finish().isPresent() || !assembly.facing().getAxis().isHorizontal()) throw Assemblies.invalid();
            IMultiblock template=template();
            ItemStack[][][] manual=template.getStructureManual();
            List<Cell> result=new ArrayList<>();
            int index=0;
            Rotation rotation=Placement.rotation(assembly.facing().getHorizontalIndex()-EnumFacing.NORTH.getHorizontalIndex());
            for(int y=0;y<manual.length;y++) for(int z=0;z<manual[y].length;z++) for(int x=0;x<manual[y][z].length;x++) {
                ItemStack stack=manual[y][z][x];
                int entry=index++;
                if(stack==null || stack.isEmpty()) continue;
                IBlockState state=template.getBlockstateFromStack(entry,stack);
                if(state==null) throw Assemblies.invalid();
                BlockPos anchor=anchor();
                int lateral=anchor.getX()-x;
                BlockPos p=new BlockPos(assembly.mirrored()?-lateral:lateral,y-anchor.getY(),z-anchor.getZ());
                result.add(new Cell(p.rotate(rotation).add(assembly.origin()),state.withRotation(rotation),null));
            }
            return result;
        }
    }
    static ItemStack material(IBlockState state) {
        return state.getBlock()==IEContent.blockConveyor
            ?ConveyorHandler.getConveyorStack("immersiveengineering:conveyor"):ItemStack.EMPTY;
    }
    static void catalog(List<Definition> result) {
        for(Template spec:Template.values()) {
            BlockPos anchor=spec.anchor();
            Assembly ref=new Assembly(spec.type,anchor,EnumFacing.NORTH,false,Optional.empty());
            try {
                List<Cell> cells=spec.cells(ref);
                result.add(new Definition(BuildSwarm.id("immersiveengineering/"+spec.type.getPath()),"immersiveengineering",
                    cells,StructureMaterials.fromTemplate(cells),true,false,Collections.singletonList(ref)));
            } catch(RuntimeException ex) { BuildSwarm.LOG.warn("Unavailable IE template {}",spec.key,ex); }
        }
        // Form the wheel as a separate, protected assembly before IE checks for its materials.
        try {
            Assembly body=new Assembly(Template.EXCAVATOR.type,new BlockPos(1,3,0),EnumFacing.NORTH,false,Optional.empty());
            Assembly wheel=new Assembly(Template.WHEEL.type,body.origin().south(4),body.facing(),false,Optional.empty());
            List<Cell> cells=Template.EXCAVATOR.cells(body);
            cells.addAll(Template.WHEEL.cells(wheel));
            result.add(new Definition(BuildSwarm.id("immersiveengineering/excavator_full"),"immersiveengineering",
                cells,StructureMaterials.fromTemplate(cells),true,false,Arrays.asList(wheel,body)));
        } catch(RuntimeException ex) { BuildSwarm.LOG.warn("Unavailable IE excavator with wheel",ex); }
    }
    static ResourceLocation typeOf(IBlockState state) {
        boolean metal=state.getBlock()==IEContent.blockMetalMultiblock;
        if(!metal && state.getBlock()!=IEContent.blockStoneDevice) return null;
        int meta=state.getBlock().getMetaFromState(state);
        for(Template spec:Template.values()) if(spec.metal==metal && spec.metadata==meta) return spec.type;
        return null;
    }
    private static Template templateFor(ResourceLocation type) {
        for(Template spec:Template.values()) if(type.equals(spec.type)) return spec;
        throw Assemblies.invalid();
    }
    @Override public boolean accepts(ResourceLocation type) {
        for(Template spec:Template.values()) if(type.equals(spec.type)) return true;
        return false;
    }
    @Override public boolean owns(IBlockState state) {
        // A formed metal multiblock cannot be charged as a loose decorative block.
        return typeOf(state)!=null || state.getBlock()==IEContent.blockMetalMultiblock;
    }
    @Override public Assembly locate(WorldServer world,BlockPos pos,IBlockState state) {
        ResourceLocation type=typeOf(state);
        TileEntity tile=world.getTileEntity(pos);
        if(type==null || !(tile instanceof TileEntityMultiblockPart)) return null;
        TileEntityMultiblockPart<?> part=(TileEntityMultiblockPart<?>)tile;
        if(!part.formed || part.offset.length!=3) return null;
        BlockPos origin=pos.add(-part.offset[0],-part.offset[1],-part.offset[2]);
        Template spec=templateFor(type);
        EnumFacing face=part.getFacing();
        if(spec==Template.WHEEL) face=face.rotateY();
        if(spec.metal&&!spec.storage()) face=face.getOpposite();
        return new Assembly(type,origin,face,part.mirrored,Optional.empty());
    }
    @Override public List<Cell> layout(WorldServer level,Assembly a) { return templateFor(a.type()).cells(a); }
    @Override public boolean matches(WorldServer level,Assembly a,Cell cell) {
        Assembly found=locate(level,cell.pos(),level.getBlockState(cell.pos()));
        return found!=null && found.origin().equals(a.origin()) && found.type().equals(a.type());
    }
    @Override public boolean formsNeighbors(Assembly a) {
        return a.type().equals(Template.EXCAVATOR.type);
    }
    @Override public boolean form(EntityPlayerMP player,Assembly a,List<Cell> cells) {
        Template spec=templateFor(a.type());
        IMultiblock template=spec.template();
        BlockPos trigger=spec.trigger(a);
        return PlacementEvents.place(player,cells,a.facing(),()->{
            if(MultiblockHandler.fireMultiblockFormationEventPre(player,template,trigger,ItemStack.EMPTY).isCanceled()) return false;
            float yaw=player.rotationYaw;
            try {
                player.rotationYaw=a.facing().getOpposite().getHorizontalAngle();
                // IE stores the belt variant and direction on the tile, outside its metadata.
                EnumFacing belt=a.facing().getOpposite();
                if(spec==Template.BOTTLING) belt=a.mirrored()?belt.rotateYCCW():belt.rotateY();
                for(Cell cell:cells) if(cell.state().getBlock()==IEContent.blockConveyor) {
                    TileEntity tile=player.getServerWorld().getTileEntity(cell.pos());
                    if(!(tile instanceof TileEntityConveyorBelt)) return false;
                    TileEntityConveyorBelt conveyor=(TileEntityConveyorBelt)tile;
                    conveyor.setConveyorSubtype(ConveyorHandler.getConveyor(new ResourceLocation("immersiveengineering:conveyor"),tile));
                    conveyor.setFacing(belt);
                    conveyor.markDirty();
                }
                if(spec==Template.EXCAVATOR) {
                    // IE would also form a nearby unclaimed wheel without checking its permissions.
                    BlockPos center=a.origin().offset(a.facing().getOpposite(),4);
                    WorldServer world=player.getServerWorld();
                    if(!world.isBlockLoaded(center)||Template.WHEEL.template().isBlockTrigger(world.getBlockState(center))) return false;
                }
                EnumFacing triggerSide=spec==Template.PRESS||spec==Template.WHEEL?belt.rotateYCCW():a.facing();
                return template.createStructure(player.getServerWorld(),trigger,triggerSide,player);
            } finally { player.rotationYaw=yaw; }
        });
    }
    @Override public void prepareRemoval(WorldServer level,Assembly a,List<Cell> layout) {
        for(Cell cell:layout) {
            TileEntity tile=level.getTileEntity(cell.pos());
            if(tile instanceof TileEntityMultiblockPart) ((TileEntityMultiblockPart<?>)tile).formed=false;
        }
    }
    @Override public boolean hasContents(WorldServer level,BlockPos pos) {
        TileEntity tile=level.getTileEntity(pos);
        if(tile instanceof TileEntityCokeOven && ((TileEntityCokeOven)tile).tank.getFluidAmount()>0) return true;
        if(tile instanceof TileEntityBucketWheel && ((TileEntityBucketWheel)tile).digStacks.stream().anyMatch(s->!s.isEmpty())) return true;
        if(tile instanceof TileEntityMetalPress && !((TileEntityMetalPress)tile).mold.isEmpty()) return true;
        if(tile instanceof TileEntitySilo && ((TileEntitySilo)tile).storageAmount>0) return true;
        if(tile instanceof TileEntitySheetmetalTank && ((TileEntitySheetmetalTank)tile).tank.getFluidAmount()>0) return true;
        if(tile instanceof TileEntityLightningrod && ((TileEntityLightningrod)tile).getFluxStorage().getEnergyStored()>0) return true;
        if(tile instanceof TileEntityMultiblockMetal) {
            TileEntityMultiblockMetal<?,?> master=(TileEntityMultiblockMetal<?,?>)tile;
            if(!master.processQueue.isEmpty() || master.energyStorage.getEnergyStored()>0) return true;
            IFluidTank[] tanks=master.getInternalTanks();
            if(tanks!=null) for(IFluidTank tank:tanks) if(tank!=null && tank.getFluidAmount()>0) return true;
        }
        return DeviceAccess.hasInventory(tile);
    }
    @Override public boolean canDismantle(WorldServer level,Assembly a) {
        return !templateFor(a.type()).metal || !hasContents(level,a.origin());
    }
    @Override public boolean collectDrops(WorldServer level,Assembly a,List<Cell> cells,Consumer<ItemStack> drop) {
        return DeviceAccess.empty(level.getTileEntity(a.origin()),drop);
    }
}
