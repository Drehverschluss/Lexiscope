package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.network.MobRequest;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

/** NeoForge client entry point. This class is never loaded on a dedicated server. */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public class LexiscopeNeoForgeClient {
    public LexiscopeNeoForgeClient(IEventBus modEventBus, ModContainer modContainer) {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
            ClientPacketListener server = event.getPlayer().connection;
            ClientCodex.joined(server.hasChannel(MobRequest.TYPE) ? server::send : null);
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> ClientCodex.left());
    }
}
