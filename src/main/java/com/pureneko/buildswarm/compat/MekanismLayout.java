package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import mekanism.common.block.states.BlockStateBasic;
import mekanism.common.block.states.BlockStateBasic.BasicBlockType;
import mekanism.common.item.ItemBlockBasic;
import mekanism.common.tier.BaseTier;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

/** Pure local templates shared by the menu and the authoritative server-side adapter. */
public final class MekanismLayout {
    private final int width,height,depth,power,ports;
    private final Map<BlockPos,IBlockState> blocks=new LinkedHashMap<>();
    private final Map<String,IBlockState> palette=new HashMap<>();

    private MekanismLayout(int[] p) {
        width=p[0]; height=p[1]; depth=p[2]; power=p[3]; ports=p[4];
    }

    static List<Cell> cells(ResourceLocation id) {
        MekanismLayout layout=new MekanismLayout(MachinePresets.parameters(id));
        switch(MachinePresets.machine(id)) {
            case "tank": layout.tank(); break;
            case "matrix": layout.matrix(); break;
            case "boiler": layout.boiler(); break;
            case "evaporation": layout.evaporation(); break;
            case "turbine": layout.turbine(); break;
            case "fusion": layout.fusion(); break;
            default: throw Assemblies.invalid();
        }
        return layout.blocks.entrySet().stream().map(e->new Cell(e.getKey(),e.getValue(),null)).collect(java.util.stream.Collectors.toList());
    }

    private IBlockState state(String name) {
        return palette.computeIfAbsent(name,key->{
            if(key.startsWith("generators/")) return GeneratorParts.state(key.substring("generators/".length()));
            BasicBlockType part=BasicBlockType.valueOf(key.toUpperCase(Locale.ROOT));
            IBlockState state=part.blockType.getBlock().getStateFromMeta(part.meta);
            if(tiered(part)) state=state.withProperty(BlockStateBasic.tierProperty,BaseTier.values()[power-1]);
            return state;
        });
    }

    private static boolean tiered(BasicBlockType part) {
        return part==BasicBlockType.INDUCTION_CELL||part==BasicBlockType.INDUCTION_PROVIDER;
    }

    public static ItemStack material(IBlockState state) {
        BasicBlockType part=BasicBlockType.get(state);
        if(part==null) return ItemStack.EMPTY;
        ItemStack stack=part.getStack(1);
        if(tiered(part)) {
            BaseTier tier=state.getValue(BlockStateBasic.tierProperty);
            if(tier==BaseTier.CREATIVE) throw new IllegalArgumentException("Invalid induction tier");
            ((ItemBlockBasic)stack.getItem()).setBaseTier(stack,tier);
        }
        return stack;
    }

    public static String partName(IBlockState state) {
        BasicBlockType part=BasicBlockType.get(state);
        if(part==null) return MachinePresets.hasGenerators()?GeneratorParts.name(state):"";
        String name=part.name().toLowerCase(Locale.ROOT);
        return tiered(part)?state.getValue(BlockStateBasic.tierProperty).getName()+"_"+name:name;
    }

    private void put(int x,int y,int z,String name) { blocks.put(new BlockPos(x,y,z),state(name)); }

    private void shell(String frame,String panel) {
        for(int y=0;y<height;y++) for(int z=0;z<depth;z++) for(int x=0;x<width;x++) {
            int faces=(x==0||x==width-1?1:0)+(z==0||z==depth-1?1:0)+(y==0||y==height-1?1:0);
            if(faces>0) put(x,y,z,faces==1?panel:frame);
        }
    }

    // Fill the requested face first. Small builds with limited wall area spill to neighboring faces.
    private void valves(String panel,String valve,int count) {
        int[] sides=ports==1?new int[]{1,3,0,2}:ports==2?new int[]{2,1,3,0}:new int[]{0,1,3,2};
        List<List<BlockPos>> candidates=new ArrayList<List<BlockPos>>();
        for(int side:sides) {
            List<BlockPos> wall=new ArrayList<BlockPos>();
            int length=side%2==0?width:depth;
            for(int y=1;y<height-1;y++) for(int n=1;n<length-1;n++) {
                BlockPos pos;
                switch(side) {
                    case 0: pos=new BlockPos(n,y,0); break;
                    case 1: pos=new BlockPos(width-1,y,n); break;
                    case 2: pos=new BlockPos(width-1-n,y,depth-1); break;
                    default: pos=new BlockPos(0,y,depth-1-n);
                }
                if(blocks.get(pos)==state(panel)) wall.add(pos);
            }
            candidates.add(wall);
        }
        for(int i=0;i<count;i++) {
            int first=ports==1?i%2:0;
            for(int k=0;k<4;k++) {
                List<BlockPos> wall=candidates.get((first+k)%4);
                if(!wall.isEmpty()) { blocks.put(wall.remove(0),state(valve)); break; }
            }
        }
    }

    private void tank() {
        shell("dynamic_tank","structural_glass");
        valves("structural_glass","dynamic_valve",2*power);
    }

    private void matrix() {
        shell("induction_casing","structural_glass");
        for(int y=1;y<height-1;y++) for(int z=1;z<depth-1;z++) for(int x=1;x<width-1;x++) {
            boolean provider=height==3?x==1&&z==1:y==height-2;
            put(x,y,z,provider?"induction_provider":"induction_cell");
        }
        valves("structural_glass","induction_port",2);
    }

    private void boiler() {
        shell("boiler_casing","structural_glass");
        int divider=height-3;
        int heating=Math.max(1,((width-2)*(depth-2)*(divider-1)*power)/4);
        for(int y=1;y<=divider;y++) for(int z=1;z<depth-1;z++) for(int x=1;x<width-1;x++)
            if(y==divider) put(x,y,z,"pressure_disperser");
            else if(heating-->0) put(x,y,z,"superheating_element");
        valves("structural_glass","boiler_valve",4);
    }

    private void evaporation() {
        String casing="thermal_evaporation_block";
        shell(casing,casing);
        for(int z=1;z<depth-1;z++) for(int x=1;x<width-1;x++) blocks.remove(new BlockPos(x,height-1,z));
        put(1,1,0,"thermal_evaporation_controller");
        valves(casing,"thermal_evaporation_valve",power+1);
    }

    private void turbine() {
        shell("generators/turbine_casing","structural_glass");
        int cx=width/2,cz=depth/2,radius=(Math.min(width,depth)-3)/2;
        int rotors=Math.max(1,(height-4)*power/4),divider=rotors+1;
        for(int y=1;y<=rotors;y++) put(cx,y,cz,"generators/turbine_rotor");
        for(int x=1;x<width-1;x++) for(int z=1;z<depth-1;z++) {
            // The native 9.x protocol requires a centered square, even in a rectangular casing.
            if(Math.max(Math.abs(x-cx),Math.abs(z-cz))<=radius)
                put(x,divider,z,x==cx&&z==cz?"generators/rotational_complex":"pressure_disperser");
            boolean coil=Math.abs(x-cx)+Math.abs(z-cz)<(rotors+3)/4;
            put(x,divider+1,z,coil?"generators/electromagnetic_coil":"generators/saturating_condenser");
            put(x,height-1,z,"generators/turbine_vent");
        }
        valves("structural_glass","generators/turbine_valve",3);
    }

    private void fusion() {
        for(int y=0;y<5;y++) for(int z=0;z<5;z++) for(int x=0;x<5;x++) {
            int dx=Math.abs(x-2),dy=Math.abs(y-2),dz=Math.abs(z-2);
            if(Math.max(dx,Math.max(dy,dz))!=2||dx+dy+dz>4) continue;
            put(x,y,z,dx+dy+dz==4?"generators/reactor_frame":"generators/reactor_glass");
        }
        put(2,4,2,"generators/reactor_controller");
        put(2,2,0,"generators/laser_focus_matrix");
        valves("generators/reactor_glass","generators/reactor_port",power+3);
    }
}
