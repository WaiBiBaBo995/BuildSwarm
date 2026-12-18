package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.Loader;

/** IE 0.12 stores the slave number on the tile. The paid blueprint contains only the footprint and facing. */
public final class IEDummyAdapter implements AssemblyAdapter {
    public static boolean knownDevice(ResourceLocation id) {
        if(id==null || !"immersiveengineering".equals(id.getNamespace())) return false;
        switch(id.getPath()) {
            case "cloche": case "sample_drill": case "blastfurnace_preheater":
            case "fluid_pump": case "turret_gun": case "turret_chem": return true;
            default: return false;
        }
    }
    public static boolean isDummy(ResourceLocation id) { return knownDevice(id)&&Loader.isModLoaded("immersiveengineering"); }
    public static boolean isDummy(IBlockState state) {
        return state!=null && Loader.isModLoaded("immersiveengineering") && DeviceAccess.type(state)!=null;
    }
    public static int height(ResourceLocation id) {
        switch(id.getPath()) {
            case "fluid_pump": case "turret_gun": case "turret_chem": return 2;
            default: return 3;
        }
    }
    public static int height(IBlockState state) { return height(DeviceAccess.type(state)); }
    public static EnumFacing canonicalFacing(ResourceLocation type,EnumFacing face) {
        if(type.getPath().equals("fluid_pump")||type.getPath().equals("sample_drill")) return EnumFacing.NORTH;
        return face;
    }
    public static IBlockState rotate(IBlockState state,Rotation rotation) {
        if(rotation==Rotation.NONE) return state;
        if(isDummy(state)) return DeviceAccess.face(state,canonicalFacing(DeviceAccess.type(state),rotation.rotate(DeviceAccess.face(state))));
        return state.withRotation(rotation);
    }
    public static List<Cell> preview(Assembly a) {
        if(!isDummy(a.type())||a.mirrored()||a.finish().isPresent()||!a.facing().getAxis().isHorizontal()) throw Assemblies.invalid();
        List<Cell> cells=new ArrayList<>();
        IBlockState state=DeviceAccess.state(a.type(),a.facing());
        for(int i=0;i<height(a.type());i++) cells.add(new Cell(a.origin().up(i),state,null));
        return cells;
    }
    public static Assembly identify(BlockPos pos,IBlockState state,Map<BlockPos,IBlockState> cells) {
        if(!isDummy(state)) return null;
        ResourceLocation id=DeviceAccess.type(state);
        BlockPos base=pos;
        while(id.equals(DeviceAccess.type(cells.get(base.down())))) base=base.down();
        base=base.up((pos.getY()-base.getY())/height(id)*height(id));
        for(int i=0;i<height(id);i++) if(!id.equals(DeviceAccess.type(cells.get(base.up(i))))) return null;
        return new Assembly(id,base,DeviceAccess.face(cells.get(base)),false,Optional.empty());
    }
    @Override public boolean accepts(ResourceLocation id) { return isDummy(id); }
    @Override public boolean owns(IBlockState state) { return isDummy(state); }
    @Override public boolean deferred() { return true; }
    @Override public List<Cell> layout(WorldServer level,Assembly a) { return preview(a); }
    @Override public Assembly locate(WorldServer level,BlockPos pos,IBlockState state) { return DeviceAccess.locate(level,pos,state); }
    @Override public boolean matches(WorldServer level,Assembly a,Cell cell) {
        return a.equals(locate(level,cell.pos(),level.getBlockState(cell.pos())));
    }
    @Override public boolean form(EntityPlayerMP player,Assembly a,List<Cell> cells) {
        return PlacementEvents.place(player,cells,EnumFacing.UP,()->DeviceAccess.form(player.getServerWorld(),a));
    }
    @Override public boolean hasContents(WorldServer level,BlockPos pos) { return DeviceAccess.hasInventory(level.getTileEntity(pos)); }
    @Override public boolean collectDrops(WorldServer level,Assembly a,List<Cell> cells,Consumer<ItemStack> drop) {
        return DeviceAccess.empty(level.getTileEntity(a.origin()),drop);
    }
}
