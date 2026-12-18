package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.util.UserMessageException;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.neoforged.fml.ModList;

final class ImportedGlue {
    private static final ResourceLocation GLUE=ResourceLocation.parse("create:super_glue");

    static boolean available() {
        return ModList.get().isLoaded("create")&&BuiltInRegistries.ITEM.containsKey(GLUE)
            &&BuiltInRegistries.ENTITY_TYPE.containsKey(GLUE);
    }
    // Reserve a use per bond, never an item per individual block.
    static Runnable payment(ServerPlayer player,List<StructureRecord> records) {
        int uses=records.stream().mapToInt(r->r.glue.size()).sum();
        if(uses==0||player.isCreative()) return ()->{};
        var item=BuiltInRegistries.ITEM.get(GLUE);
        var charges=new java.util.ArrayList<Runnable>();
        var inventory=player.getInventory();
        for(int i=0;i<inventory.getContainerSize()&&uses>0;i++) {
            if(i>=36&&i!=40) continue;
            var stack=inventory.getItem(i);
            if(!stack.is(item)||!stack.isDamageableItem()) continue;
            int count=Math.min(uses,stack.getMaxDamage()-stack.getDamageValue());
            if(count<=0) continue;
            uses-=count;
            charges.add(()->stack.hurtAndBreak(count,player.serverLevel(),player,it->{}));
        }
        if(uses>0) throw new UserMessageException("transfer.glue_missing",uses);
        return ()->{ charges.forEach(Runnable::run); inventory.setChanged(); };
    }

    static boolean place(ServerLevel level,List<StructureRecord> records) {
        for(var r:records) {
            if(r.glue.isEmpty()) continue;
            if(!available()) return false;
            while(r.glueIds.size()<r.glue.size()) {
                var region=r.glue.get(r.glueIds.size());
                // Do not glue neighboring constructions or unrelated existing blocks.
                for(var pos:net.minecraft.core.BlockPos.betweenClosed(region.min(),region.max()))
                    if(!r.footprint.contains(pos)&&!level.isEmptyBlock(pos)) return false;
                var entity=CreateBridge.create(level,region.bounds());
                if(!level.addFreshEntity(entity)) return false;
                r.glueIds.add(entity.getUUID());
            }
        }
        return true;
    }
    static void remove(ServerLevel level,StructureRecord record) {
        for(var id:record.glueIds) {
            var entity=level.getEntity(id);
            if(entity!=null&&GLUE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))) entity.discard();
        }
    }
    private static final class CreateBridge {
        static net.minecraft.world.entity.Entity create(ServerLevel level,net.minecraft.world.phys.AABB bounds) {
            return new com.simibubi.create.content.contraptions.glue.SuperGlueEntity(level,bounds);
        }
    }
}
