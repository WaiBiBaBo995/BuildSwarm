package com.pureneko.buildswarm.network;

import com.pureneko.buildswarm.BuildSwarm;
import com.pureneko.buildswarm.server.ServerActions;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class Network {
    public static Consumer<CompoundTag> clientReceiver = tag -> {};
    private static final PacketCompression.Reassembler REASSEMBLER = new PacketCompression.Reassembler();
    private static final String PROTOCOL = "11";
    private static SimpleChannel channel;

    public record Request(CompoundTag tag) {}
    public record Update(CompoundTag tag) {}

    public static void register() {
        channel = NetworkRegistry.newSimpleChannel(BuildSwarm.id("main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
        channel.messageBuilder(Request.class, 0, NetworkDirection.PLAY_TO_SERVER)
            .encoder((packet, buf) -> buf.writeNbt(packet.tag()))
            .decoder(buf -> new Request(Objects.requireNonNull(buf.readNbt())))
            .consumerMainThread((packet, ctx) -> {
                var player = ctx.get().getSender();
                if (player != null) ServerActions.handle(player, packet.tag());
            }).add();
        channel.messageBuilder(Update.class, 1, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((packet, buf) -> buf.writeNbt(packet.tag()))
            .decoder(buf -> new Update(Objects.requireNonNull(buf.readNbt())))
            .consumerMainThread((packet, ctx) -> REASSEMBLER.accept(packet.tag()).ifPresent(clientReceiver))
            .add();
    }
    public static CompoundTag message(String op) { var t = new CompoundTag(); t.putString("op",op); return t; }
    public static void send(ServerPlayer player, CompoundTag tag) {
        if (player.connection == null || player instanceof net.minecraftforge.common.util.FakePlayer) return;
        for (var part : PacketCompression.encode(tag)) channel.send(PacketDistributor.PLAYER.with(() -> player), new Update(part));
    }
    public static void sendToTracking(ServerPlayer player, CompoundTag tag) {
        channel.send(PacketDistributor.TRACKING_ENTITY.with(() -> player), new Update(tag));
    }
    public static void request(CompoundTag tag) { channel.sendToServer(new Request(tag)); }
}
