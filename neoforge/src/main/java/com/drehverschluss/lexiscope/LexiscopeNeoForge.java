package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.ClientDrops;
import com.drehverschluss.lexiscope.compat.Connections;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.data.StepFiles;
import com.drehverschluss.lexiscope.drops.DropSources;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.DropItems;
import com.drehverschluss.lexiscope.network.DropsRequest;
import com.drehverschluss.lexiscope.network.KillCounts;
import com.drehverschluss.lexiscope.network.ListRequest;
import com.drehverschluss.lexiscope.network.LootView;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobDrops;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.network.TableRequest;
import com.drehverschluss.lexiscope.network.TableView;
import com.drehverschluss.lexiscope.network.Unlocked;
import com.drehverschluss.lexiscope.progress.Tracker;
import com.drehverschluss.lexiscope.server.CodexServer;
import com.drehverschluss.lexiscope.server.LexiscopeCommand;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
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
    /** What is already in the log. */
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    public LexiscopeNeoForge(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.SERVER, LexiscopeServerConfig.SPEC);
        modEventBus.addListener(RegisterPayloadHandlersEvent.class, LexiscopeNeoForge::registerPackets);
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event -> {
            event.addListener(new EntryFiles());
            event.addListener(new DropFiles());
            event.addListener(new RuleFiles());
            event.addListener(new GroupFiles());
            event.addListener(new StepFiles());
        });
        DropSources.add(new LootModifiers());
        Connections.connect();
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> CodexServer.of(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> CodexServer.stopped());
        // For one player who joins, or without a player after /reload, when files and tags are in place.
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            CodexServer codex = CodexServer.of(event.getPlayerList().getServer());
            if (event.getPlayer() == null) codex.reloaded();
            else codex.joined(event.getPlayer());
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) CodexServer.of(player.server).left(player);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> CodexServer.of(event.getServer()).tracker().stopping());
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            CodexServer codex = CodexServer.of(event.getServer());
            safely("tick", codex::tick);
        });
        watchFights();
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> LexiscopeCommand.register(event.getDispatcher(), event.getBuildContext()));
    }

    private static void watchFights() {
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, event -> {
            if (event.getNewDamage() > 0) tracker(event.getEntity()).ifPresent(tracker -> safely("damage", () -> tracker.damaged(event.getEntity(), event.getSource())));
        });
        // Last, and not for deaths that somebody has prevented
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDeathEvent.class, event -> tracker(event.getEntity()).ifPresent(tracker -> safely("death", () -> tracker.died(event.getEntity()))));
        NeoForge.EVENT_BUS.addListener(EntityLeaveLevelEvent.class, event -> tracker(event.getEntity()).ifPresent(tracker -> safely("leaving", () -> tracker.gone(event.getEntity()))));
    }

    /** Mobs and loot of other mods can do anything. An error there must neither stop the world nor throw a player out. */
    private static void safely(String where, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | LinkageError e) {
            if (FAILED.add(where)) Constants.LOG.error("Lexiscope: an error ({}), the game goes on. Further ones of this kind are not in the log", where, e);
        }
    }

    private static Optional<Tracker> tracker(Entity entity) {
        return entity.level() instanceof ServerLevel level && level.getServer().isRunning() ? Optional.of(CodexServer.of(level.getServer()).tracker()) : Optional.empty();
    }

    /** Optional: joining always works, also if only one side has Lexiscope. */
    private static void registerPackets(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(NETWORK_VERSION).optional();
        registrar.playToClient(CodexList.TYPE, CodexList.STREAM_CODEC, (list, context) -> ClientCodex.receive(list));
        registrar.playToClient(KillCounts.TYPE, KillCounts.STREAM_CODEC, (counts, context) -> ClientCodex.receive(counts));
        registrar.playToClient(MobDetails.TYPE, MobDetails.STREAM_CODEC, (details, context) -> ClientCodex.receive(details));
        registrar.playToClient(MobDrops.TYPE, MobDrops.STREAM_CODEC, (drops, context) -> ClientDrops.receive(drops));
        registrar.playToClient(DropItems.TYPE, DropItems.STREAM_CODEC, (items, context) -> ClientDrops.receive(items));
        registrar.playToClient(LootView.TYPE, LootView.STREAM_CODEC, (view, context) -> ClientDrops.receive(view));
        registrar.playToClient(TableView.TYPE, TableView.STREAM_CODEC, (table, context) -> ClientDrops.receive(table));
        registrar.playToServer(DropsRequest.TYPE, DropsRequest.STREAM_CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) safely("request", () -> CodexServer.of(player.server).asked(player, request));
        });
        registrar.playToServer(TableRequest.TYPE, TableRequest.STREAM_CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) safely("request", () -> CodexServer.of(player.server).asked(player, request));
        });
        registrar.playToClient(Unlocked.TYPE, Unlocked.STREAM_CODEC, (unlocked, context) -> ClientCodex.receive(unlocked));
        registrar.playToServer(ListRequest.TYPE, ListRequest.STREAM_CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) safely("request", () -> CodexServer.of(player.server).asked(player, request));
        });
        registrar.playToServer(MobRequest.TYPE, MobRequest.STREAM_CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) safely("request", () -> CodexServer.of(player.server).asked(player, request));
        });
    }
}
