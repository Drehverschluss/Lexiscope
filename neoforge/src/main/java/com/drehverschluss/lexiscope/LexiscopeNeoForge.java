package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.server.CodexServer;
import com.drehverschluss.lexiscope.server.LexiscopeCommand;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * NeoForge entry point for both sides. It also runs on a dedicated server, so it must never touch client classes;
 * everything client-side belongs in {@link LexiscopeNeoForgeClient}.
 */
@Mod(Constants.MOD_ID)
public class LexiscopeNeoForge {
    /** Stays the same forever. A packet that changes its format gets a new id instead. */
    private static final String NETWORK_VERSION = "1";

    public LexiscopeNeoForge(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(RegisterPayloadHandlersEvent.class, LexiscopeNeoForge::registerPackets);
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event -> event.addListener(new EntryFiles()));
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> CodexServer.rebuild(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> CodexServer.stopped());
        // For one player who joins, or without a player after /reload, when files and tags are in place.
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            if (event.getPlayer() == null) CodexServer.reloaded(event.getPlayerList().getServer());
            else CodexServer.joined(event.getPlayer());
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> CodexServer.left(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> LexiscopeCommand.register(event.getDispatcher(), event.getBuildContext()));
    }

    /** Optional: joining always works, also if only one side has Lexiscope. */
    private static void registerPackets(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(NETWORK_VERSION).optional();
        registrar.playToClient(CodexList.TYPE, CodexList.STREAM_CODEC, (list, context) -> ClientCodex.receive(list));
        registrar.playToClient(MobDetails.TYPE, MobDetails.STREAM_CODEC, (details, context) -> ClientCodex.receive(details));
        registrar.playToServer(MobRequest.TYPE, MobRequest.STREAM_CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) CodexServer.asked(player, request);
        });
    }
}
