package com.drehverschluss.lexiscope.platform.services;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Sends packets from the server. */
public interface INetworkHelper {
    /** Sends nothing to a player without Lexiscope, then the result is false. */
    boolean sendToPlayer(ServerPlayer player, CustomPacketPayload packet);
}
