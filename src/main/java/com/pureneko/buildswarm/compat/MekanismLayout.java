package com.pureneko.buildswarm.compat;

import com.pureneko.buildswarm.data.Cell;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/** Pure local templates shared by the menu and the authoritative server-side adapter. */
final class MekanismLayout {
    private final int width,height,depth,power,ports;
    private final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    private final Map<String,BlockState> palette=new HashMap<>();
    private static final String GEN="mekanismgenerators:";

    private MekanismLayout(int[] p) {
        width=p[0]; height=p[1]; depth=p[2]; power=p[3]; ports=p[4];
    }

    static List<Cell> cells(ResourceLocation id) {
        var layout=new MekanismLayout(MachinePresets.parameters(id));
        switch(MachinePresets.machine(id)) {
            case "tank" -> layout.tank();
            case "matrix" -> layout.matrix();
            case "boiler" -> layout.boiler();
            case "evaporation" -> layout.evaporation();
            case "sps" -> layout.sps();
            case "turbine" -> layout.turbine();
            case "fission" -> layout.fission();
            case "fusion" -> layout.fusion();
            default -> throw Assemblies.invalid();
        }
        return layout.blocks.entrySet().stream().map(e->new Cell(e.getKey(),e.getValue(),null)).toList();
    }

    private BlockState state(String name) {
        return palette.computeIfAbsent(name,key->BuiltInRegistries.BLOCK.getOptional(
            new ResourceLocation(key.contains(":")?key:"mekanism:"+key)).orElseThrow(
                ()->new IllegalArgumentException("Missing machine block "+key)).defaultBlockState());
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
        int[] sides=switch(ports) {
            case 1 -> new int[]{1,3,0,2};
            case 2 -> new int[]{2,1,3,0};
            default -> new int[]{0,1,3,2};
        };
        var candidates=new ArrayList<List<BlockPos>>();
        for(int side:sides) {
            var wall=new ArrayList<BlockPos>();
            int length=side%2==0?width:depth;
            for(int y=1;y<height-1;y++) for(int n=1;n<length-1;n++) {
                var pos=switch(side) {
                    case 0 -> new BlockPos(n,y,0);
                    case 1 -> new BlockPos(width-1,y,n);
                    case 2 -> new BlockPos(width-1-n,y,depth-1);
                    default -> new BlockPos(0,y,depth-1-n);
                };
                if(blocks.get(pos)==state(panel)) wall.add(pos);
            }
            candidates.add(wall);
        }
        for(int i=0;i<count;i++) {
            int first=ports==1?i%2:0;
            for(int k=0;k<4;k++) {
                var wall=candidates.get((first+k)%4);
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
        var tier=List.of("basic","advanced","elite","ultimate").get(power-1);
        for(int y=1;y<height-1;y++) for(int z=1;z<depth-1;z++) for(int x=1;x<width-1;x++) {
            boolean provider=height==3?x==1&&z==1:y==height-2;
            put(x,y,z,tier+(provider?"_induction_provider":"_induction_cell"));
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

    /** Each of the six faces has a stepped perimeter, with a smaller diamond for the fusion reactor. */
    private void rounded(int radius,String frame,String panel) {
        int c=width/2;
        for(int y=0;y<height;y++) for(int z=0;z<depth;z++) for(int x=0;x<width;x++) {
            int dx=Math.abs(x-c),dy=Math.abs(y-c),dz=Math.abs(z-c);
            if(Math.max(dx,Math.max(dy,dz))!=c) continue;
            int dist=dx+dy+dz-c;
            boolean edge=(dx==c?1:0)+(dy==c?1:0)+(dz==c?1:0)>1;
            if(dist<=radius) put(x,y,z,edge||dist==radius?frame:panel);
        }
    }

    private void sps() {
        rounded(4,"sps_casing","structural_glass");
        int y=3;
        for(int i=0;i<power;i++) {
            var direction=List.of(Direction.DOWN,Direction.UP,Direction.EAST,Direction.WEST).get(i);
            var pos=new BlockPos(3,y,3).relative(direction,3);
            blocks.put(pos,state("sps_port"));
            blocks.put(pos.relative(direction.getOpposite()),state("supercharged_coil"));
        }
        valves("structural_glass","sps_port",2);
    }

    private void turbine() {
        shell(GEN+"turbine_casing","structural_glass");
        int cx=width/2,cz=depth/2;
        // Native rotor clearance is floor((rotor count + 2) / 4) <= inner radius.
        int radius=(Math.min(width,depth)-3)/2;
        int max=Math.min(height-4,4*radius+1);
        int rotors=Math.max(1,max*power/4),complex=rotors+1;
        for(int y=1;y<=rotors;y++) put(cx,y,cz,GEN+"turbine_rotor");
        for(int x=1;x<width-1;x++) for(int z=1;z<depth-1;z++) {
            // Mekanism 10.4 validates only the centered square on the shorter axis.
            // A rectangular turbine with extra dispersers outside that square will not form.
            if(Math.abs(x-cx)<=radius&&Math.abs(z-cz)<=radius)
                put(x,complex,z,x==cx&&z==cz?GEN+"rotational_complex":"pressure_disperser");
            boolean coil=Math.abs(x-cx)+Math.abs(z-cz)<(rotors+3)/4;
            put(x,complex+1,z,GEN+(coil?"electromagnetic_coil":"saturating_condenser"));
            put(x,height-1,z,GEN+"turbine_vent");
        }
        valves("structural_glass",GEN+"turbine_valve",3);
    }

    private void fission() {
        shell(GEN+"fission_reactor_casing",GEN+"reactor_glass");
        int columns=Math.max(1,((width-2)*(depth-2)+1)/2*power/4);
        for(int z=1;z<depth-1;z++) for(int x=1;x<width-1;x++) {
            if((x+z)%2!=0||columns--<=0) continue;
            for(int y=1;y<height-2;y++) put(x,y,z,GEN+"fission_fuel_assembly");
            put(x,height-2,z,GEN+"control_rod_assembly");
        }
        valves(GEN+"reactor_glass",GEN+"fission_reactor_port",4);
    }

    private void fusion() {
        rounded(2,GEN+"fusion_reactor_frame",GEN+"reactor_glass");
        put(2,4,2,GEN+"fusion_reactor_controller");
        put(2,2,0,GEN+"laser_focus_matrix");
        valves(GEN+"reactor_glass",GEN+"fusion_reactor_port",power+3);
    }
}
