package com.drehverschluss.lexiscope.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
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

    @SuppressWarnings("UnstableApiUsage")
    Bot(ServerLevel level, String name, Vec3 place) {
        this.level = level;
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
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
