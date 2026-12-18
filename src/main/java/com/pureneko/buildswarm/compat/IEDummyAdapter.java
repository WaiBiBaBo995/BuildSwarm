package com.pureneko.buildswarm.compat;

import blusunrize.immersiveengineering.api.IEProperties;
import blusunrize.immersiveengineering.api.wires.*;
import blusunrize.immersiveengineering.common.blocks.IEBlockInterfaces.IHasDummyBlocks;
import blusunrize.immersiveengineering.common.blocks.metal.*;
import blusunrize.immersiveengineering.common.util.inventory.IIEInventory;
import com.pureneko.buildswarm.data.*;
import com.pureneko.buildswarm.server.WorldSafety;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.neoforged.fml.ModList;

/** IE devices placed from a single item. The block item creates the other cells at placement time. */
public final class IEDummyAdapter implements AssemblyAdapter {
    private static final String IE="immersiveengineering";
    private enum Shape {
        COLUMN, PAIR, DESK, COIL, MILL;

        List<BlockPos> offsets(Direction facing) {
            return switch(this) {
                case COLUMN -> List.of(BlockPos.ZERO,BlockPos.ZERO.above(),BlockPos.ZERO.above(2));
                case PAIR -> List.of(BlockPos.ZERO,BlockPos.ZERO.above());
                case DESK -> List.of(BlockPos.ZERO,BlockPos.ZERO.relative(facing.getClockWise()));
                case COIL -> List.of(BlockPos.ZERO,BlockPos.ZERO.relative(facing));
                case MILL -> {
                    var result=new ArrayList<BlockPos>(21);
                    result.add(BlockPos.ZERO);
                    for(int y=-2;y<=2;y++) for(int x=-2;x<=2;x++) {
                        if(x==0&&y==0||Math.abs(x)==2&&Math.abs(y)==2) continue;
                        result.add(facing.getAxis()==Direction.Axis.Z?new BlockPos(x,y,0):new BlockPos(0,y,x));
                    }
                    yield result;
                }
            };
        }
    }

    private static final Map<String,Shape> DEVICES=Map.ofEntries(
        Map.entry("cloche",Shape.COLUMN),Map.entry("sample_drill",Shape.COLUMN),
        Map.entry("blastfurnace_preheater",Shape.COLUMN),Map.entry("transformer",Shape.COLUMN),
        Map.entry("transformer_hv",Shape.COLUMN),Map.entry("fluid_pump",Shape.PAIR),
        Map.entry("current_transformer",Shape.PAIR),Map.entry("turret_gun",Shape.PAIR),
        Map.entry("turret_chem",Shape.PAIR),Map.entry("circuit_table",Shape.DESK),
        Map.entry("workbench",Shape.DESK),Map.entry("tesla_coil",Shape.COIL),Map.entry("watermill",Shape.MILL));

    public static boolean knownDevice(ResourceLocation type) {
        return type!=null&&IE.equals(type.getNamespace())&&DEVICES.containsKey(type.getPath());
    }

    // The pump and sample drill expose a decorative facing property, but neither has a
    // directional BE. IE also expects its unrotated pump inside the bottling machine.
    public static Direction canonicalFacing(ResourceLocation type,Direction facing) {
        return type!=null&&IE.equals(type.getNamespace())&&facing.getAxis().isHorizontal()
            &&(type.getPath().equals("fluid_pump")||type.getPath().equals("sample_drill"))?Direction.NORTH:facing;
    }

    public static boolean isDummy(ResourceLocation type) {
        return knownDevice(type)&&ModList.get()!=null&&ModList.get().isLoaded(IE);
    }

    private static ResourceLocation id(BlockState state) { return BuiltInRegistries.BLOCK.getKey(state.getBlock()); }
    private static boolean supported(BlockState state) {
        return state!=null&&state.hasBlockEntity()&&isDummy(id(state));
    }

    public static List<Assembly> examples() {
        if(ModList.get()==null||!ModList.get().isLoaded(IE)) return List.of();
        return DEVICES.keySet().stream().sorted().map(name->new Assembly(ResourceLocation.fromNamespaceAndPath(IE,name),
            BlockPos.ZERO,Direction.NORTH,false,Optional.empty())).toList();
    }

    public static Assembly atBase(BlockPos pos,BlockState state) {
        if(!supported(state)||Native.slave(state)) return null;
        return new Assembly(id(state),pos,Native.facing(state),Native.mirrored(state),Optional.empty());
    }

    /** IE disables vanilla rotation for most of these blocks. Rotate the whole assembly together. */
    public static BlockState rotate(BlockState state,Rotation rotation) {
        if(rotation==Rotation.NONE||!supported(state)) return state.rotate(rotation);
        return Native.direction(state,canonicalFacing(id(state),rotation.rotate(Native.facing(state))));
    }

    public static BlockState transform(BlockState state,Mirror mirror,Rotation rotation) {
        if(mirror==Mirror.NONE) return rotate(state,rotation);
        if(!supported(state)||DEVICES.get(id(state).getPath())==Shape.DESK)
            return rotate(state.mirror(mirror),rotation);
        return Native.direction(state,canonicalFacing(id(state),rotation.rotate(mirror.mirror(Native.facing(state)))));
    }

    public static List<Cell> preview(Assembly a) {
        if(!isDummy(a.type())||a.finish().isPresent()) throw Assemblies.invalid();
        var shape=DEVICES.get(a.type().getPath());
        if(shape!=Shape.COIL&&!a.facing().getAxis().isHorizontal()) throw Assemblies.invalid();
        var block=BuiltInRegistries.BLOCK.getOptional(a.type()).orElseThrow(Assemblies::invalid);
        var base=Native.base(block.defaultBlockState(),a);
        var part=Native.part(base);
        var cells=new ArrayList<Cell>();
        for(var offset:shape.offsets(a.facing()))
            cells.add(new Cell(a.origin().offset(offset),offset.equals(BlockPos.ZERO)?base:part,null));
        return List.copyOf(cells);
    }

    /** Match a complete footprint from block states only. No uploaded block entity is trusted. */
    public static Assembly identify(BlockPos pos,BlockState state,Map<BlockPos,BlockState> cells) {
        if(!supported(state)) return null;
        var shape=DEVICES.get(id(state).getPath());
        for(var offset:shape.offsets(Native.facing(state))) {
            if(Native.slave(state)==offset.equals(BlockPos.ZERO)) continue;
            var origin=pos.subtract(offset);
            var base=cells.get(origin);
            if(base==null||!base.is(state.getBlock())) continue;
            var a=atBase(origin,base);
            if(a==null||a.facing()!=Native.facing(state)) continue;
            boolean complete=true;
            for(var c:preview(a)) if(!same(cells.get(c.pos()),c.state())) { complete=false; break; }
            if(complete) return a;
        }
        return null;
    }

    private static boolean same(BlockState state,BlockState expected) {
        if(state==null) return false;
        if(state.getOptionalValue(BlockStateProperties.WATERLOGGED).orElse(false))
            state=state.setValue(BlockStateProperties.WATERLOGGED,false);
        return state==expected;
    }

    @Override public boolean accepts(ResourceLocation type) { return isDummy(type); }
    @Override public boolean owns(BlockState state) { return supported(state); }
    @Override public boolean charge(BlockState state) { return !Native.slave(state); }
    @Override public boolean deferred() { return true; }
    @Override public List<Cell> layout(ServerLevel level,Assembly a) { return preview(a); }
    @Override public Assembly locate(ServerLevel level,BlockPos pos,BlockState state) {
        if(!supported(state)) return null;
        var origin=Native.origin(level,pos,state);
        if(origin==null||!level.hasChunkAt(origin)) return null;
        var base=level.getBlockState(origin);
        if(!base.is(state.getBlock())) return null;
        var a=atBase(origin,base);
        if(a==null) return null;
        boolean found=false;
        for(var c:preview(a)) {
            if(!level.hasChunkAt(c.pos())||!matches(level,a,c)) return null;
            if(c.pos().equals(pos)) found=true;
        }
        return found?a:null;
    }

    @Override public boolean matches(ServerLevel level,Assembly a,Cell c) {
        return same(level.getBlockState(c.pos()),c.state())&&a.origin().equals(Native.origin(level,c.pos(),c.state()));
    }

    @Override public boolean form(ServerPlayer player,Assembly a,List<Cell> cells) {
        var level=player.serverLevel();
        var side=DEVICES.get(a.type().getPath())==Shape.COIL?a.facing():Direction.UP;
        return PlacementEvents.item(player,cells,side,()->{
            for(var c:cells) if(!level.hasChunkAt(c.pos())||!level.getBlockState(c.pos()).canBeReplaced()) return false;
            if(!Native.place(player,a,cells,side)) return false;
            for(var c:cells) {
                if(!matches(level,a,c)) return false;
                var be=level.getBlockEntity(c.pos());
                be.setChanged();
                level.sendBlockUpdated(c.pos(),c.state(),c.state(),Block.UPDATE_CLIENTS);
            }
            return true;
        });
    }

    @Override public boolean hasContents(ServerLevel level,BlockPos pos) {
        return Native.contents(level,level.getBlockEntity(pos));
    }

    @Override public boolean canDismantle(ServerLevel level,Assembly a) {
        for(var c:preview(a)) if(!level.hasChunkAt(c.pos())||Native.wired(level,level.getBlockEntity(c.pos()))) return false;
        return true;
    }

    @Override public boolean collectDrops(ServerLevel level,Assembly a,List<Cell> layout,Consumer<ItemStack> drop) {
        // Usually only the master has stock. A mod may also have written a dummy's local
        // inventory. Clear each occupied slot as it is paid, even if a view aliases the master.
        for(var c:layout) Native.spill(level.getBlockEntity(c.pos()),drop);
        return true;
    }

    @Override public void prepareRemoval(ServerLevel level,Assembly a,List<Cell> layout) {
        // IE's onRemove invokes breakDummies. Start at the master, never destroy every cell for loot.
        if(layout.stream().allMatch(c->matches(level,a,c))) {
            level.setBlock(a.origin(),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        } else {
            // A veto may interrupt placement before IE assigns its offsets. Those partial entities
            // cannot safely call breakDummies: their default master can lie outside our reservation.
            for(var c:layout) if(level.getBlockState(c.pos()).is(c.state().getBlock())) level.removeBlockEntity(c.pos());
        }
    }

    /** Keep every reference to IE classes in the optional bridge. */
    private static final class Native {
        static boolean slave(BlockState state) { return state.getValue(IEProperties.MULTIBLOCKSLAVE); }
        static boolean mirrored(BlockState state) { return state.getOptionalValue(IEProperties.MIRRORED).orElse(false); }
        static DirectionProperty property(BlockState state) {
            return state.hasProperty(IEProperties.FACING_ALL)?IEProperties.FACING_ALL:IEProperties.FACING_HORIZONTAL;
        }
        static Direction facing(BlockState state) { return state.getValue(property(state)); }
        static BlockState direction(BlockState state,Direction facing) { return state.setValue(property(state),facing); }
        static BlockState base(BlockState state,Assembly a) {
            var result=direction(state,a.facing()).setValue(IEProperties.MULTIBLOCKSLAVE,false);
            if(result.hasProperty(IEProperties.MIRRORED)) return result.setValue(IEProperties.MIRRORED,a.mirrored());
            if(a.mirrored()) throw Assemblies.invalid();
            return result;
        }
        static BlockState part(BlockState state) { return state.setValue(IEProperties.MULTIBLOCKSLAVE,true); }

        static BlockPos origin(ServerLevel level,BlockPos pos,BlockState state) {
            if(!(level.getBlockEntity(pos) instanceof IHasDummyBlocks part)||part.isDummy()!=slave(state)) return null;
            if(!part.isDummy()) return pos;
            // IE's coil master() checks below even for wall/ceiling placement. Its placeDummies
            // and breakDummies both use the clicked face instead.
            if(part instanceof TeslaCoilBlockEntity) return pos.relative(facing(state).getOpposite());
            return part.master() instanceof BlockEntity master?master.getBlockPos():null;
        }

        static boolean place(ServerPlayer player,Assembly a,List<Cell> cells,Direction side) {
            var level=player.serverLevel();
            var base=cells.get(0);
            var hit=new BlockHitResult(Vec3.atCenterOf(a.origin()),side,a.origin(),false);
            var ctx=new BlockPlaceContext(player,InteractionHand.MAIN_HAND,new ItemStack(base.state().getBlock()),hit);
            WorldSafety.place(level,base);
            if(!(level.getBlockEntity(a.origin()) instanceof IHasDummyBlocks master)||master.isDummy()) return false;
            if(DEVICES.get(a.type().getPath())==Shape.DESK) {
                // IE's desk chooses a free side from cursor position. Both halves are state-only,
                // so install the reserved right half directly and never probe a neighbor.
                WorldSafety.place(level,cells.get(1));
            } else master.placeDummies(ctx,base.state());
            if(master instanceof TurretBlockEntity<?> turret) turret.onBEPlaced(ctx);
            return true;
        }

        static boolean wired(ServerLevel level,BlockEntity be) {
            if(!(be instanceof IImmersiveConnectable connector)) return false;
            var network=GlobalWireNetwork.getNetwork(level);
            for(var point:connector.getConnectionPoints()) {
                var local=network.getNullableLocalNet(point);
                if(local==null) continue;
                var wires=local.getConnections(point);
                if(wires!=null&&wires.stream().anyMatch(wire->!wire.isInternal())) return true;
            }
            return false;
        }

        static boolean contents(ServerLevel level,BlockEntity be) {
            if(!(be instanceof IHasDummyBlocks)) return false;
            if(be instanceof IIEInventory inv&&inv.getInventory().stream().anyMatch(s->!s.isEmpty())) return true;
            if(be instanceof SampleDrillBlockEntity drill&&!drill.sample.isEmpty()) return true;
            if(be instanceof ClocheBlockEntity cloche)
                return !cloche.tank.isEmpty()||cloche.energyStorage.getEnergyStored()>0||cloche.fertilizerAmount>0;
            if(be instanceof TurretChemBlockEntity turret&&!turret.tank.isEmpty()) return true;
            if(wired(level,be)) return true;
            // The pump's private tank uses a nested Fluid stack on NeoForge and a flat
            // Amount on Forge. The storage may be inaccessible from the unsided capability.
            var data=be.saveWithFullMetadata(level.registryAccess());
            var tank=data.getCompound("tank");
            return data.getInt("energy")>0||tank.getInt("Amount")>0||tank.contains("Fluid");
        }

        static void spill(BlockEntity be,Consumer<ItemStack> drop) {
            if(be instanceof IIEInventory inv) {
                var inventory=inv.getInventory();
                for(int i=0;i<inventory.size();i++) {
                    var stack=inventory.set(i,ItemStack.EMPTY);
                    if(!stack.isEmpty()) drop.accept(stack);
                }
            }
            if(be instanceof SampleDrillBlockEntity drill&&!drill.sample.isEmpty()) {
                var sample=drill.sample;
                drill.sample=ItemStack.EMPTY;
                drop.accept(sample);
            }
        }
    }
}
