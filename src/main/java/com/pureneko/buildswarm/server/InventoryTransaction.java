package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.data.Material;
import com.pureneko.buildswarm.util.UserMessageException;
import java.util.*;
import lombok.var;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;

public final class InventoryTransaction {
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Need {
        int part;
        Material material;
    }
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Allocation {
        int source;
        int need;
        Flow.Edge edge;
    }
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class Ingredient {
        String id;
        NBTTagCompound components;
    }
    public static final class MissingMaterials extends UserMessageException {
        MissingMaterials(ITextComponent message) {
            super(message);
        }
    }
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    public static class Stock {
        ItemStack item;
        int available;
    }
    public interface ExternalMaterials {
        List<Stock> find(List<Material> requirements);
        int limit();
        int extract(Stock stock,int amount);
        int putBack(Stock stock,int amount);
    }
    @lombok.Value @lombok.experimental.Accessors(fluent=true)
    private static class ExternalCharge {
        Stock stock;
        int amount;
    }

    public static final class Payment {
        private final List<List<ItemStack>> parts;
        private final int[] removed;
        private final List<ExternalCharge> externalCharges;
        private final ExternalMaterials external;

        private Payment(List<List<ItemStack>> parts,int[] removed,List<ExternalCharge> externalCharges,ExternalMaterials external) {
            this.parts=parts;
            this.removed=removed;
            this.externalCharges=externalCharges;
            this.external=external;
        }

        public List<List<ItemStack>> parts() { return parts; }
    }

    public static Payment plan(EntityPlayerMP player,List<List<Material>> parts) {
        return plan(player,parts,null);
    }

    public static Payment plan(EntityPlayerMP player,List<List<Material>> parts,ExternalMaterials external) {
        List<Need> needs=new ArrayList<>();
        List<List<ItemStack>> paid=new ArrayList<>();
        for(int part=0;part<parts.size();part++) {
            paid.add(new ArrayList<>());
            for(var material:parts.get(part)) needs.add(new Need(part,material));
        }

        var requirements=needs.stream().map(Need::material).distinct().collect(java.util.stream.Collectors.toList());
        List<Stock> stocks=external==null||needs.isEmpty()?Collections.emptyList():external.find(requirements);
        var sources=new ArrayList<Stock>(stocks);
        var backpackSlots=new ArrayList<Integer>();
        for(int slot=0;slot<player.inventory.getSizeInventory();slot++) {
            if(slot>=36&&slot!=40) continue;
            var stack=player.inventory.getStackInSlot(slot);
            if(stack.isEmpty()||slot==player.inventory.currentItem&&(stack.getItem()==com.pureneko.buildswarm.BuildSwarm.RAY.get())) continue;
            backpackSlots.add(slot);
            sources.add(new Stock(stack,stack.getCount()));
        }

        int firstSupply=2,firstDemand=firstSupply+sources.size(),sink=firstDemand+needs.size();
        var flow=new Flow(sink+1);
        if(!stocks.isEmpty()) {
            flow.add(0,1,external.limit());
            for(int i=0;i<stocks.size();i++) flow.add(1,firstSupply+i,stocks.get(i).available());
        }

        var allocations=new ArrayList<Allocation>();
        var demands=new ArrayList<Flow.Edge>();
        long requested=0;
        for(int i=0;i<needs.size();i++) {
            var material=needs.get(i).material();
            requested+=material.count();
            for(int source=0;source<sources.size();source++) {
                var supply=sources.get(source);
                if(material.matches(supply.item())) {
                    var edge=flow.add(firstSupply+source,firstDemand+i,Math.min(supply.available(),material.count()));
                    allocations.add(new Allocation(source,i,edge));
                }
            }
            demands.add(flow.add(firstDemand+i,sink,material.count()));
        }
        // Augment the ME stock first. The residual graph can then move it between matching
        // requirements while adding backpack items, without discarding ME material already assigned.
        long supplied=flow.max(0,sink);
        if(supplied<requested) {
            for(int i=stocks.size();i<sources.size();i++) flow.add(0,firstSupply+i,sources.get(i).available());
            supplied+=flow.max(0,sink);
        }
        if(supplied!=requested) {
            var missing = new LinkedHashMap<Ingredient, Long>();
            for (int i = 0; i < demands.size(); i++) {
                int remaining = demands.get(i).remaining;
                var material = needs.get(i).material();
                if (remaining > 0) missing.merge(new Ingredient(material.id(), material.components()), (long)remaining, Long::sum);
            }
            var descriptions = missing.entrySet().stream().limit(3).map(entry -> {
                var ingredient = entry.getKey();
                var material = new Material(ingredient.id(), 1, ingredient.components());
                return new TextComponentTranslation("buildswarm.missing_material_entry", material.displayName(), entry.getValue());
            }).collect(java.util.stream.Collectors.toList());
            ITextComponent list = descriptions.get(0);
            for (int i = 1; i < descriptions.size(); i++) {
                list = new TextComponentTranslation("buildswarm.missing_material_join", list, descriptions.get(i));
            }
            if (missing.size() > descriptions.size()) {
                list = new TextComponentTranslation("buildswarm.missing_material_more", list, missing.size() - descriptions.size());
            }
            throw new MissingMaterials(new TextComponentTranslation("buildswarm.missing_material", list));
        }
        int[] removed=new int[player.inventory.getSizeInventory()];
        int[] externalUsed=new int[stocks.size()];
        for(var allocation:allocations) {
            int amount=allocation.edge().initial-allocation.edge().remaining;
            if(amount==0) continue;
            int source=allocation.source();
            if(source<stocks.size()) externalUsed[source]+=amount;
            else removed[backpackSlots.get(source-stocks.size())]+=amount;
            var item=sources.get(source).item();
            appendStacks(paid.get(needs.get(allocation.need()).part()),item,amount);
        }
        var charges=new ArrayList<ExternalCharge>();
        for(int i=0;i<stocks.size();i++) if(externalUsed[i]>0) charges.add(new ExternalCharge(stocks.get(i),externalUsed[i]));
        return new Payment(paid,removed,charges,external);
    }

    private static void appendStacks(List<ItemStack> target,ItemStack item,int amount) {
        while(amount>0) {
            int count=Math.min(amount,Math.max(1,item.getMaxStackSize()));
            ItemStack copy=item.copy(); copy.setCount(count); target.add(copy);
            amount-=count;
        }
    }
    private static final class Flow {
        private static final class Edge { int to,reverse,remaining,initial; Edge(int to,int reverse,int capacity) { this.to=to; this.reverse=reverse; remaining=initial=capacity; } }
        private final List<List<Edge>> edges=new ArrayList<>(); private final int[] level,next;
        Flow(int n) { for(int i=0;i<n;i++) edges.add(new ArrayList<>()); level=new int[n]; next=new int[n]; }
        Edge add(int from,int to,int capacity) { var a=new Edge(to,edges.get(to).size(),capacity); var b=new Edge(from,edges.get(from).size(),0); edges.get(from).add(a); edges.get(to).add(b); return a; }
        long max(int source,int sink) {
            long result=0; while(true) {
                Arrays.fill(level,-1); Arrays.fill(next,0); var queue=new ArrayDeque<Integer>(); queue.add(source); level[source]=0;
                while(!queue.isEmpty()) { int from=queue.remove(); for(var e:edges.get(from)) if(e.remaining>0&&level[e.to]<0) { level[e.to]=level[from]+1; queue.add(e.to); } }
                if(level[sink]<0) return result; int sent; while((sent=send(source,sink,Integer.MAX_VALUE))>0) result+=sent;
            }
        }
        int send(int from,int sink,int available) {
            if(from==sink) return available;
            for(;next[from]<edges.get(from).size();next[from]++) { var e=edges.get(from).get(next[from]); if(e.remaining<=0||level[e.to]!=level[from]+1) continue; int n=send(e.to,sink,Math.min(available,e.remaining)); if(n>0) { e.remaining-=n; edges.get(e.to).get(e.reverse).remaining+=n; return n; } } return 0;
        }
    }
    public static void commit(EntityPlayerMP player,Payment payment) {
        var extracted=new ArrayList<ExternalCharge>();
        try {
            for(var charge:payment.externalCharges) {
                int amount=payment.external.extract(charge.stock(),charge.amount());
                if(amount>0) extracted.add(new ExternalCharge(charge.stock(),amount));
                if(amount!=charge.amount()) throw new UserMessageException("ae.extract_failed");
            }
        } catch(RuntimeException failure) {
            var recovery=new ArrayList<ItemStack>();
            for(var charge:com.google.common.collect.Lists.reverse(extracted)) {
                int returned=0;
                try {
                    returned=payment.external.putBack(charge.stock(),charge.amount());
                } catch(RuntimeException rollbackError) {
                    failure.addSuppressed(rollbackError);
                }
                appendStacks(recovery,charge.stock().item(),charge.amount()-returned);
            }
            if(!recovery.isEmpty()) refund(player,recovery);
            if(failure instanceof UserMessageException) throw (UserMessageException)failure;
            com.pureneko.buildswarm.BuildSwarm.LOG.error("ME payment failed",failure);
            throw new UserMessageException("ae.extract_failed");
        }
        for(int slot=0;slot<payment.removed.length;slot++) {
            if(payment.removed[slot]>0) player.inventory.getStackInSlot(slot).shrink(payment.removed[slot]);
        }
        player.inventory.markDirty();
        player.openContainer.detectAndSendChanges();
    }
    public static void refund(EntityPlayerMP player,List<ItemStack> stacks) {
        for(var stored : stacks) {
            var stack = stored.copy(); player.inventory.addItemStackToInventory(stack); if(!stack.isEmpty()) player.dropItem(stack,false);
        } player.openContainer.detectAndSendChanges();
    }
}
