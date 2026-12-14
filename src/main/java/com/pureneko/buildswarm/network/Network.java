package com.pureneko.buildswarm.network;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.server.ServerActions;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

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
    public static void register(RegisterPayloadHandlersEvent event) {
        // Both peers must distinguish a review from a projection and support structure picking.
        var r = event.registrar("10");
        r.playToServer(Request.TYPE,Request.CODEC,(packet,ctx) -> ctx.enqueueWork(() -> {
            if(ctx.player() instanceof ServerPlayer player) ServerActions.handle(player,packet.tag());
        }));
        r.playToClient(Update.TYPE,Update.CODEC,(packet,ctx) -> ctx.enqueueWork(() -> REASSEMBLER.accept(packet.tag()).ifPresent(clientReceiver)));
    }
    public static CompoundTag message(String op) { var t = new CompoundTag(); t.putString("op",op); return t; }
    public static void send(ServerPlayer player,CompoundTag tag) { if(player.connection.hasChannel(Update.TYPE)) for(var part:PacketCompression.encode(tag)) PacketDistributor.sendToPlayer(player,new Update(part)); }
    public static void sendToTracking(ServerPlayer player,CompoundTag tag) {
        PacketDistributor.sendToPlayersTrackingEntity(player,new Update(tag));
    }
    public static void request(CompoundTag tag) { net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new Request(tag)); }
}
