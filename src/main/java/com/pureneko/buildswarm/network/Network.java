package com.pureneko.buildswarm.network;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.server.ServerActions;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.networking.v1.*;

public final class Network {
    public static Consumer<CompoundTag> clientReceiver = tag -> {};
    private static final PacketCompression.Reassembler REASSEMBLER=new PacketCompression.Reassembler();
    public record Request(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(BuildSwarm.id("request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,Request::tag,Request::new);
        @Override public Type<Request> type() { return TYPE; }
    }
    public record Update(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(BuildSwarm.id("update"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Update> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,Update::tag,Update::new);
        @Override public Type<Update> type() { return TYPE; }
    }
    public static Consumer<Request> sender;
    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE,Request.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Update.TYPE,Update.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE,(packet,ctx) -> ServerActions.handle(ctx.player(),packet.tag()));
    }
    public static void receive(Update packet) { REASSEMBLER.accept(packet.tag()).ifPresent(clientReceiver); }
    public static CompoundTag message(String op) { var t = new CompoundTag(); t.putString("op",op); return t; }
    public static void send(ServerPlayer player,CompoundTag tag) { if(player.connection!=null && ServerPlayNetworking.canSend(player, Update.TYPE)) for(var part:PacketCompression.encode(tag)) ServerPlayNetworking.send(player,new Update(part)); }
    public static void sendToTracking(ServerPlayer player,CompoundTag tag) {
        for (var observer : PlayerLookup.tracking(player)) send(observer,tag);
    }
    public static void request(CompoundTag tag) { sender.accept(new Request(tag)); }
}
