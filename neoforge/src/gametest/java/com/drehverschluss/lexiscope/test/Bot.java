package com.drehverschluss.lexiscope.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** A real player on the server, only that nobody is at the other end. Every one is new, so no test remembers another one. */
final class Bot implements AutoCloseable {
    final ServerPlayer player;
    private final ServerLevel level;
    private final EmbeddedChannel channel;

    @SuppressWarnings("UnstableApiUsage")
    Bot(ServerLevel level, String name, Vec3 place) {
        this.level = level;
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, place.x, place.y, place.z, 0, 0);
        for (int i = 0; i < 61; i++) player.tick(); // new players can't be hurt for 60 ticks
    }

    /** Damage that always gets through. */
    static void hit(LivingEntity victim, DamageSource source, float damage) {
        victim.invulnerableTime = 0;
        victim.hurt(source, damage);
    }

    /** Everything Lexiscope has sent to this player since the last call. */
    List<CustomPacketPayload> received() {
        channel.runPendingTasks();
        List<CustomPacketPayload> all = new ArrayList<>();
        for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) read(packet, all);
        return all;
    }

    private static void read(Object packet, List<CustomPacketPayload> to) {
        if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload().type().id().getNamespace().equals("lexiscope")) to.add(custom.payload());
        else if (packet instanceof BundlePacket<?> bundle) bundle.subPackets().forEach(one -> read(one, to));
    }

    UUID id() {
        return player.getUUID();
    }

    void leave() {
        if (level.getServer().getPlayerList().getPlayer(id()) != null) player.connection.onDisconnect(new DisconnectionDetails(Component.literal("test")));
    }

    @Override
    public void close() {
        leave();
    }
}
