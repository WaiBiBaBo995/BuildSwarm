package com.pureneko.buildswarm.compat;

import blusunrize.immersiveengineering.api.multiblocks.*;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockPartBlock;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.MultiblockOrientation;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import blusunrize.immersiveengineering.common.blocks.multiblocks.blockimpl.MultiblockBEHelperMaster;
import blusunrize.immersiveengineering.api.IEProperties;
import net.minecraft.nbt.*;
import com.pureneko.buildswarm.data.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Resolve the unformed bill from IE's registered templates. Never deserialize an IE master or dummy. */
final class ImmersiveAdapter implements AssemblyAdapter {
    private static final ResourceLocation HAMMER=ResourceLocation.parse("immersiveengineering:hammer");

    static ResourceLocation typeOf(BlockState state) {
        if(!(state.getBlock() instanceof MultiblockPartBlock<?>)) return null;
        for(var mb:MultiblockHandler.getMultiblocks())
            if(mb instanceof TemplateMultiblock&&mb.getBlock()==state.getBlock()) return mb.getUniqueName();
        return null;
    }

    /** During initial reload there is no ServerLevel yet. Read the same data-pack resource as IE,
     * discard block-entity payloads and let the native adapter verify the full layout at build time. */
    static void catalog(ResourceManager resources,HolderLookup.Provider lookup,List<Definition> output) {
        var adapter=new ImmersiveAdapter();
        var all=new HashMap<String,Definition>();
        for(var mb:MultiblockHandler.getMultiblocks()) {
            if(!(mb instanceof TemplateMultiblock template)||!adapter.accepts(mb.getUniqueName())) continue;
            var type=mb.getUniqueName();
            var path=template.getTemplateLocation().withPrefix("structure/").withSuffix(".nbt");
            try(var in=resources.open(path)) {
                var cells=Voxels.read(NbtIo.readCompressed(in,NbtAccounter.create(64L*1024*1024)),lookup)
                    .stream().map(c->new Cell(c.pos(),c.state(),null)).toList();
                var name=type.getPath().substring(type.getPath().lastIndexOf('/')+1);
                var ref=new Assembly(type,BlockPos.ZERO,Direction.NORTH,false,Optional.empty());
                var def=entry(name,cells,List.of(ref));
                all.put(name,def);
                output.add(def);
            } catch(Exception e) { com.pureneko.buildswarm.BuildSwarm.LOG.warn("Cannot read IE machine {}",type,e); }
        }
        var excavator=all.get("excavator");
        var wheel=all.get("bucket_wheel");
        if(wheel!=null&&excavator!=null) {
            var type=wheel.assemblies().getFirst().type();
            var offset=new BlockPos(1,1,1).subtract(MultiblockHandler.getByUniqueName(type).getTriggerOffset().rotate(Rotation.COUNTERCLOCKWISE_90));
            var cells=new ArrayList<>(excavator.cells());
            for(var c:wheel.cells()) cells.add(new Cell(c.pos().rotate(Rotation.COUNTERCLOCKWISE_90).offset(offset),
                c.state().rotate(Rotation.COUNTERCLOCKWISE_90),null));
            output.add(entry("excavator_full",List.copyOf(cells),List.of(
                new Assembly(type,offset,Direction.WEST,false,Optional.empty()),excavator.assemblies().getFirst())));
        }
    }

    private static Definition entry(String name,List<Cell> cells,List<Assembly> refs) {
        return new Definition(com.pureneko.buildswarm.BuildSwarm.id("immersiveengineering/"+name),
            "immersiveengineering",cells,StructureMaterials.fromTemplate(cells),true,false,refs);
    }

    @Override public boolean accepts(ResourceLocation type) {
        return type.getNamespace().equals("immersiveengineering") &&
            MultiblockHandler.getByUniqueName(type) instanceof TemplateMultiblock template &&
            template.getBlock() instanceof MultiblockPartBlock<?>;
    }

    @Override public boolean owns(BlockState state) {
        return state.getBlock() instanceof MultiblockPartBlock<?>;
    }

    @Override public Assembly locate(ServerLevel level,BlockPos pos,BlockState state) {
        if(!(level.getBlockEntity(pos) instanceof IMultiblockBE<?> entity)) return null;
        var helper=entity.getHelper();
        var orientation=new MultiblockOrientation(state,helper.getMultiblock().mirrorable());
        var local=helper.getPositionInMB();
        if(local==null) return null;
        for(var mb:MultiblockHandler.getMultiblocks()) {
            if(mb instanceof TemplateMultiblock && mb.getBlock()==state.getBlock() && accepts(mb.getUniqueName()))
                return new Assembly(mb.getUniqueName(),pos.subtract(orientation.getAbsoluteOffset(local)),
                    orientation.front(),orientation.mirrored(),Optional.empty());
        }
        return null;
    }

    private static TemplateMultiblock template(Assembly a) {
        if(!(MultiblockHandler.getByUniqueName(a.type()) instanceof TemplateMultiblock template)
            || a.finish().isPresent() || !a.facing().getAxis().isHorizontal() || a.mirrored()&&(!template.canBeMirrored()||!template.getBlock().defaultBlockState().hasProperty(IEProperties.MIRRORED)))
            throw Assemblies.invalid();
        return template;
    }

    @Override public List<Cell> layout(ServerLevel level,Assembly a) {
        var template=template(a);
        var orientation=new MultiblockOrientation(a.facing(),a.mirrored());
        var mirror=a.mirrored()?Mirror.FRONT_BACK:Mirror.NONE;
        var rotation=switch(a.facing()) {
            case SOUTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
        var cells=new ArrayList<Cell>();
        for(var block:template.getStructure(level)) {
            var pos=a.origin().offset(orientation.getAbsoluteOffset(block.pos()));
            var state=block.state().mirror(mirror).rotate(rotation);
            cells.add(new Cell(pos,state,null));
        }
        if(a.mirrored()) {
            // IE tests the unmirrored arrangement first. A symmetric template around the
            // trigger cannot produce a mirrored machine, even if it exposes that property.
            var other=new MultiblockOrientation(a.facing(),false);
            var trigger=template.getTriggerOffset();
            var base=a.origin().offset(orientation.getAbsoluteOffset(trigger)).subtract(other.getAbsoluteOffset(trigger));
            var states=new HashMap<BlockPos,BlockState>();
            for(var c:cells) states.put(c.pos(),c.state());
            if(template.getStructure(level).stream().allMatch(info->
                states.get(base.offset(other.getAbsoluteOffset(info.pos())))==info.state().rotate(rotation)))
                throw Assemblies.invalid();
        }
        return List.copyOf(cells);
    }

    @Override public boolean matches(ServerLevel level,Assembly a,Cell cell) {
        var state=level.getBlockState(cell.pos());
        if(!state.is(template(a).getBlock()) || !(level.getBlockEntity(cell.pos()) instanceof IMultiblockBE<?> entity))
            return false;
        var helper=entity.getHelper();
        var orientation=new MultiblockOrientation(state,helper.getMultiblock().mirrorable());
        var local=helper.getPositionInMB();
        return local!=null && orientation.front()==a.facing() && orientation.mirrored()==a.mirrored()
            && cell.pos().equals(a.origin().offset(orientation.getAbsoluteOffset(local)));
    }

    @Override public boolean formsNeighbors(Assembly assembly) {
        return assembly.type().getPath().equals("multiblocks/excavator");
    }

    @Override public boolean form(ServerPlayer player,Assembly a,List<Cell> cells) {
        var level=player.serverLevel();
        var template=template(a);
        // IE 12 compensates for the improved furnace's historical reversed front in
        // replaceStructureBlock. Aim the native click at the opposite side of its master.
        boolean reversed=template instanceof blusunrize.immersiveengineering.common.blocks.multiblocks.ImprovedBlastfurnaceMultiblock;
        var orientation=new MultiblockOrientation(a.facing(),a.mirrored());
        var triggerOffset=template.getTriggerOffset();
        if(reversed) {
            var master=template.getMasterFromOriginOffset();
            triggerOffset=new BlockPos(2*master.getX()-triggerOffset.getX(),triggerOffset.getY(),2*master.getZ()-triggerOffset.getZ());
        }
        var trigger=a.origin().offset(orientation.getAbsoluteOffset(triggerOffset));
        var side=reversed?a.facing():a.facing().getOpposite();
        // Only this template may form. HammerItem's fallback would rotate/configure unrelated blocks.
        var hammer=new ItemStack(BuiltInRegistries.ITEM.getOptional(HAMMER).orElseThrow());
        if(!template.isBlockTrigger(level.getBlockState(trigger),side,level) ||
            MultiblockHandler.postMultiblockFormationEvent(player,template,trigger,hammer).isCanceled()) return false;
        if(!PlacementEvents.template(player,cells,side,template.getBlock(),()->template.createStructure(level,trigger,side,player))) return false;
        for(var cell:cells) if(!matches(level,a,cell)) return false;
        MultiblockAdvancementTrigger.INSTANCE.get().trigger(player,template,hammer);
        return true;
    }

    @Override public boolean hasContents(ServerLevel level,BlockPos pos) {
        if(!(level.getBlockEntity(pos) instanceof IMultiblockBE<?> entity)
            || !(entity.getHelper() instanceof MultiblockBEHelperMaster<?> master)) return false;
        // Some processing queues and sided ports are invisible to an unsided capability.
        // Inspect the local master's save data only. It is never added to a blueprint.
        var data=new CompoundTag();
        master.saveAdditional(data,level.registryAccess());
        return containsResources(data);
    }

    private static boolean containsResources(Tag data) {
        if(data instanceof CompoundTag row) {
            if(row.contains("id",Tag.TAG_STRING)) {
                var id=ResourceLocation.tryParse(row.getString("id"));
                if(id!=null && !id.getPath().equals("air") && (BuiltInRegistries.ITEM.containsKey(id)||row.getInt("amount")>0)) return true;
            }
            if(row.getInt("Amount")>0&&row.contains("FluidName")) return true;
            for(String key:row.getAllKeys()) {
                if(key.equalsIgnoreCase("energy")&&row.getLong(key)>0) return true;
                if(containsResources(row.get(key))) return true;
            }
        } else if(data instanceof ListTag entries) {
            for(var entry:entries) if(containsResources(entry)) return true;
        }
        return false;
    }

    @Override public boolean collectDrops(ServerLevel level,Assembly assembly,List<Cell> layout,java.util.function.Consumer<ItemStack> drop) {
        for(var cell:layout) {
            if(level.getBlockEntity(cell.pos()) instanceof IMultiblockBE<?> entity
                && entity.getHelper() instanceof MultiblockBEHelperMaster<?> master) {
                // Use only the inventory part of IE's loot logic. The ledger refunds the building materials.
                dropInventory(master,drop);
                break;
            }
        }
        return true;
    }

    private static <S extends IMultiblockState> void dropInventory(MultiblockBEHelperMaster<S> master,
                                                                   java.util.function.Consumer<ItemStack> drop) {
        for(var component:master.getComponentInstances()) component.dropExtraItems(drop);
        master.getMultiblock().logic().dropExtraItems(master.getState(),drop);
    }

    @Override public void prepareRemoval(ServerLevel level,Assembly a,List<Cell> layout) {
        // Suppress IE's own multiblock teardown while the ledger removes every cell and refunds once.
        for(var cell:layout) if(level.getBlockEntity(cell.pos()) instanceof IMultiblockBE<?> entity)
            entity.getHelper().markDisassembling();
    }
}
