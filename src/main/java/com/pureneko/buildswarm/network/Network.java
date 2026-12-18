package com.pureneko.buildswarm.network;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.server.ServerActions;
import io.netty.buffer.ByteBuf;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.network.*;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

public final class Network {
    public static Consumer<NBTTagCompound> clientReceiver=tag->{};
    private static final PacketCompression.Reassembler REASSEMBLER=new PacketCompression.Reassembler();
    private static SimpleNetworkWrapper channel;

    public abstract static class Packet implements IMessage {
        NBTTagCompound tag;
        @Override public void fromBytes(ByteBuf buf) {
            tag=Objects.requireNonNull(ByteBufUtils.readTag(buf));
        }
        @Override public void toBytes(ByteBuf buf) { ByteBufUtils.writeTag(buf,tag); }
    }
    public static final class Request extends Packet {
        public Request() {}
        Request(NBTTagCompound tag) { this.tag=tag; }
    }
    public static final class Update extends Packet {
        public Update() {}
        Update(NBTTagCompound tag) { this.tag=tag; }
    }

    public static void register() {
        channel=NetworkRegistry.INSTANCE.newSimpleChannel(BuildSwarm.ID);
        channel.registerMessage((IMessageHandler<Request,IMessage>)(packet,ctx)->{
            EntityPlayerMP sender=ctx.getServerHandler().player;
            sender.getServerWorld().addScheduledTask(()->{
                if(!sender.hasDisconnected()) ServerActions.handle(sender,packet.tag);
            });
            return null;
        },Request.class,0,Side.SERVER);
        channel.registerMessage((IMessageHandler<Update,IMessage>)(packet,ctx)->{
            FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(
                ()->REASSEMBLER.accept(packet.tag).ifPresent(clientReceiver));
            return null;
        },Update.class,1,Side.CLIENT);
    }
    public static NBTTagCompound message(String op) {
        NBTTagCompound t=new NBTTagCompound(); t.setString("op",op); return t;
    }
    public static void send(EntityPlayerMP player,NBTTagCompound tag) {
        if(player.connection==null || player instanceof FakePlayer) return;
        for(NBTTagCompound part:PacketCompression.encode(tag)) channel.sendTo(new Update(part),player);
    }
    public static void sendToTracking(EntityPlayerMP player,NBTTagCompound tag) {
        for(NBTTagCompound part:PacketCompression.encode(tag)) channel.sendToAllTracking(new Update(part),player);
    }
    public static void request(NBTTagCompound tag) { channel.sendToServer(new Request(tag)); }
}
