package com.pureneko.buildswarm.compat;

import lombok.var;
import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldServer;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.common.Loader;

/** Canonical machine identities. Nothing in an id can specify a block, NBT or a price. */
public final class MachinePresets {
    private MachinePresets() {}
    static final String PREFIX="mekanism/";
    private static final String IE="immersiveengineering/";
    private static final String[] NAMES={"tank","matrix","boiler","evaporation","sps","turbine","fission","fusion"};
    private static final int[][] BOUNDS={
        {3,3,3,18,18,18}, {3,3,3,18,18,18}, {3,5,3,18,18,18}, {4,3,4,4,18,4},
        {7,7,7,7,7,7}, {5,5,5,17,18,17}, {3,4,3,18,18,18}, {5,5,5,5,5,5}
    };
    private static final int[][] WIDTH={{3,5,9,18},{3,5,7,18},{3,5,9,18},{4,4,4,4},
            {7,7,7,7},{5,7,11,17},{3,5,9,18},{5,5,5,5}};
    private static final int[][] HEIGHT={{3,5,9,18},{4,5,9,18},{5,8,12,18},{3,6,12,18},
            {7,7,7,7},{5,9,14,18},{4,6,10,18},{5,5,5,5}};

    static String machine(ResourceLocation id) {
        if(id==null||!id.getNamespace().equals(BuildSwarm.ID)||!id.getPath().startsWith(PREFIX)) return "";
        var path=id.getPath();
        int end=path.indexOf('/',PREFIX.length());
        return path.substring(PREFIX.length(),end<0?path.length():end);
    }
    private static int index(ResourceLocation id) {
        var name=machine(id);
        for(int i=0;i<NAMES.length;i++) if(NAMES[i].equals(name)) return i;
        return -1;
    }
    public static boolean isMek(ResourceLocation id) {
        return index(id)>=0&&parse(id)!=null;
    }
    public static ResourceLocation immersiveType(net.minecraft.block.state.IBlockState state) {
        return Loader.isModLoaded("immersiveengineering")?ImmersiveAdapter.typeOf(state):null;
    }
    public static boolean isMachine(ResourceLocation id) {
        return isMek(id)||(id!=null&&id.getNamespace().equals(BuildSwarm.ID)&&id.getPath().startsWith(IE));
    }
    public static String nameKey(ResourceLocation id) {
        return isMek(id)?"buildswarm.structure.mekanism."+machine(id):id.getNamespace()+".structure."+id.getPath().replace('/','.');
    }
    public static ITextComponent title(ResourceLocation id) {
        var name=new TextComponentTranslation(nameKey(id));
        if(!isMek(id)) return name;
        var a=parameters(id);
        return name.appendText(" "+a[0]+"×"+a[1]+"×"+a[2]+" · "+a[3]+(char)('A'+a[4]));
    }
    public static int[] limits(ResourceLocation id) {
        int[] result=Arrays.copyOf(BOUNDS[index(id)],8);
        result[6]=1; result[7]=4;
        return result;
    }
    public static ResourceLocation variant(ResourceLocation base,int x,int y,int z,int power,int ports) {
        int i=index(base);
        if(i<0) throw new IllegalArgumentException("Unknown machine");
        return BuildSwarm.id(PREFIX+NAMES[i]+"/"+x+"_"+y+"_"+z+"_"+power+"_"+ports);
    }
    public static ResourceLocation preset(ResourceLocation base,int tier) {
        int i=index(base);
        return variant(base,WIDTH[i][tier],HEIGHT[i][tier],WIDTH[i][tier],tier+1,0);
    }
    public static int[] parameters(ResourceLocation id) {
        int[] params=index(id)<0?null:parse(id);
        if(params==null) throw Assemblies.invalid();
        return params;
    }
    private static int[] parse(ResourceLocation id) {
        if(id.getPath().length()>48) return null;
        String[] parts=id.getPath().substring(id.getPath().lastIndexOf('/')+1).split("_",-1);
        if(parts.length!=5) return null;
        int[] values=new int[5],bounds=limits(id);
        for(int i=0;i<5;i++) {
            if(parts[i].length()>2) return null;
            try { values[i]=Integer.parseInt(parts[i]); } catch(NumberFormatException e) { return null; }
            if(i<3&&(values[i]<bounds[i]||values[i]>bounds[i+3])) return null;
        }
        if(values[3]<1||values[3]>4||values[4]<0||values[4]>2||
            machine(id).equals("matrix")&&values[0]==3&&values[1]==3&&values[2]==3||
            machine(id).equals("turbine")&&((values[0]&1)==0||(values[2]&1)==0||
                (values[1]-2)/4>(Math.min(values[0],values[2])-3)/2)||
            !variant(id,values[0],values[1],values[2],values[3],values[4]).equals(id)) return null;
        return values;
    }
    static boolean available(ResourceLocation id) {
        int i=index(id);
        return i>=0&&Loader.isModLoaded("mekanism")&&(i<4||(i==5||i==7)&&hasGenerators());
    }
    static boolean hasGenerators() {
        return Loader.isModLoaded("mekanismgenerators");
    }
    public static net.minecraft.item.ItemStack rotorBlade(net.minecraft.block.state.IBlockState state) {
        return hasGenerators()&&GeneratorParts.rotor(state)?GeneratorParts.blade():net.minecraft.item.ItemStack.EMPTY;
    }
    private static Definition generate(ResourceLocation id) {
        var cells=MekanismLayout.cells(id);
        return new Definition(id,index(id)<5?"mekanism":"mekanismgenerators",cells,
            StructureMaterials.fromTemplate(cells),true,false,
            com.google.common.collect.ImmutableList.of(new Assembly(id,BlockPos.ORIGIN,EnumFacing.NORTH,false,Optional.empty())));
    }
    /** Fixed presets obey data-pack overrides. Variants use the exact bill of generated blocks. */
    public static Definition resolve(ResourceLocation id) {
        if(id==null) return null;
        var fixed=StructureCatalog.ALL.get(id);
        if(fixed!=null||StructureCatalog.templateIds.contains(id)) return fixed;
        return custom(id);
    }
    /** Missing fixed IDs may have been hidden or disabled on a remote server. Never synthesize them. */
    public static Definition custom(ResourceLocation id) {
        if(!isMek(id)||!available(id)) return null;
        for(int tier=0;tier<4;tier++) if(preset(id,tier).equals(id)) return null;
        try { return generate(id); }
        catch(RuntimeException | LinkageError ex) { return null; }
    }
    public static List<Definition> catalog() {
        var result=new ArrayList<Definition>();
        if(Loader.isModLoaded("immersiveengineering")) {
            try { ImmersiveAdapter.catalog(result); }
            catch(LinkageError | RuntimeException e) { BuildSwarm.LOG.warn("Failed to load IE templates",e); }
        }
        for(var name:NAMES) {
            var base=BuildSwarm.id(PREFIX+name);
            if(!available(base)) continue;
            for(int i=0;i<4;i++) {
                var id=preset(base,i);
                try { result.add(generate(id)); }
                catch(LinkageError | RuntimeException ex) { BuildSwarm.LOG.warn("Skipping unavailable preset {}",id,ex); }
            }
        }
        return result;
    }
    public static net.minecraft.item.ItemStack material(net.minecraft.block.state.IBlockState state) {
        if(Loader.isModLoaded("immersiveengineering")&&state.getBlock().getRegistryName().getNamespace().equals("immersiveengineering"))
            return ImmersiveAdapter.material(state);
        if(Loader.isModLoaded("mekanism")&&state.getBlock().getRegistryName().getNamespace().equals("mekanism"))
            return MekanismLayout.material(state);
        if(hasGenerators()&&state.getBlock().getRegistryName().getNamespace().equals("mekanismgenerators"))
            return GeneratorParts.material(state);
        return net.minecraft.item.ItemStack.EMPTY;
    }
    public static boolean hasContents(WorldServer level,BlockPos pos) {
        return Loader.isModLoaded("mekanism")&&MekanismAdapter.contents(level,pos);
    }
    public static boolean prepare(WorldServer level,Assemblies.Plan plan) {
        return MekanismAdapter.prepare(level,plan);
    }
    public static boolean clearInterior(WorldServer level,Assemblies.Plan plan) {
        if(!isMek(plan.assembly().type())) return true;
        return MekanismAdapter.clearInterior(level,plan);
    }
}
