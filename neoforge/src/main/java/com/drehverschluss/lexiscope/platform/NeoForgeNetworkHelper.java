package com.drehverschluss.lexiscope.platform;

import com.drehverschluss.lexiscope.platform.services.INetworkHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public class NeoForgeNetworkHelper implements INetworkHelper {
    @Override
    public boolean sendToPlayer(ServerPlayer player, CustomPacketPayload packet) {
        if (player.connection == null || !player.connection.hasChannel(packet)) return false;
        player.connection.send(packet);
        return true;
    }
}
