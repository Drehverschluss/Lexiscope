package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.KillCounts;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobRequest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.EntityType;

/** What the client knows from the server it is on. Empty again after leaving. Only used on the client thread, and without client classes so that the network code can name it. */
public final class ClientCodex {
    /** An answer that takes longer is lost (the server drops requests that come too fast), then the next one may ask again. */
    private static final long PATIENCE = 1000;

    public enum State {
        /** In no world. */
        OFFLINE,
        /** The server does not have Lexiscope, there will never be a list. */
        NOT_ON_SERVER,
        /** The server has Lexiscope, the list is on its way. */
        WAITING,
        READY
    }

    private static State state = State.OFFLINE;
    private static List<CodexList.Line> lines = List.of();
    private static final Map<EntityType<?>, MobDetails> DETAILS = new HashMap<>();
    private static final Map<EntityType<?>, Integer> KILLS = new HashMap<>();
    private static final Map<EntityType<?>, Long> ASKED = new HashMap<>();
    @Nullable
    private static Consumer<CustomPacketPayload> server;

    private ClientCodex() {}

    /** @param toServer sends a packet, null if the server does not have Lexiscope */
    public static void joined(@Nullable Consumer<CustomPacketPayload> toServer) {
        left();
        server = toServer;
        state = toServer == null ? State.NOT_ON_SERVER : State.WAITING;
    }

    public static void left() {
        state = State.OFFLINE;
        server = null;
        lines = List.of();
        KILLS.clear();
        DETAILS.clear();
        ASKED.clear();
        ClientDrops.clear();
    }

    /** A new list also means that files have changed, so the old details are gone. */
    public static void receive(CodexList list) {
        lines = list.lines();
        DETAILS.clear();
        ASKED.clear();
        ClientDrops.clear();
        state = State.READY;
    }

    public static void receive(MobDetails details) {
        BuiltInRegistries.ENTITY_TYPE.getHolder(details.mob()).ifPresent(type -> {
            DETAILS.put(type.value(), details);
            ASKED.remove(type.value());
        });
    }

    public static void receive(KillCounts counts) {
        counts.kills().forEach((mob, kills) -> BuiltInRegistries.ENTITY_TYPE.getHolder(mob).ifPresent(type -> KILLS.put(type.value(), kills)));
    }

    /** How often the own player has defeated this mob. For a boss that is a victory, also if somebody else had the last hit. */
    public static int kills(EntityType<?> type) {
        return KILLS.getOrDefault(type, 0);
    }

    public static State state() {
        return state;
    }

    /** Bosses first (by tier), then the other mobs. */
    public static List<CodexList.Line> lines() {
        return lines;
    }

    /** What the last answer said. For normal mobs that is true for the place the player was at, so {@link #ask} again whenever one is selected. */
    public static Optional<MobDetails> details(EntityType<?> type) {
        return Optional.ofNullable(DETAILS.get(type));
    }

    /** Asks the server, unless an answer is already on its way. */
    public static void ask(EntityType<?> type) {
        long now = Util.getMillis();
        Long before = ASKED.get(type);
        if (server == null || before != null && now - before < PATIENCE) return;
        ASKED.put(type, now);
        server.accept(MobRequest.of(type));
    }

    /** Nothing happens on a server without Lexiscope. */
    static void send(CustomPacketPayload packet) {
        if (server != null) server.accept(packet);
    }
}
