package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthCalculator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;

/** The codex of the running server. Everything here happens on the server thread. */
public final class CodexServer {
    private static final RequestLimit LIMIT = new RequestLimit();
    private static final Map<EntityType<?>, Optional<Strength>> BOSSES = new HashMap<>();
    @Nullable
    private static Codex codex;

    private CodexServer() {}

    public static Codex codex(MinecraftServer server) {
        if (codex == null) rebuild(server);
        return codex;
    }

    /** At the start and after {@code /reload}, when files and tags are in place. */
    public static void rebuild(MinecraftServer server) {
        long start = System.nanoTime();
        ServerLevel level = server.overworld();
        codex = Codex.build(level);
        BOSSES.clear();
        codex.mobs().stream().filter(CodexMob::isBoss).forEach(boss -> BOSSES.put(boss.type(), StrengthCalculator.calculate(boss, level, level.getSharedSpawnPos(), null)));
        Constants.LOG.info("Lexiscope: {} bosses and {} mobs in {} ms", BOSSES.size(), codex.mobs().size() - BOSSES.size(), (System.nanoTime() - start) / 1_000_000);
    }

    /** After {@code /reload}: everybody gets the new list. */
    public static void reloaded(MinecraftServer server) {
        rebuild(server);
        CodexList list = CodexList.of(codex);
        server.getPlayerList().getPlayers().forEach(player -> Services.NETWORK.sendToPlayer(player, list));
    }

    public static void joined(ServerPlayer player) {
        Services.NETWORK.sendToPlayer(player, CodexList.of(codex(player.server)));
    }

    public static void left(UUID player) {
        LIMIT.forget(player);
    }

    public static void stopped() {
        codex = null;
        BOSSES.clear();
        LIMIT.clear();
    }

    public static void asked(ServerPlayer player, MobRequest request) {
        if (LIMIT.allows(player.getUUID(), player.server.getTickCount())) answer(player, request).ifPresent(details -> Services.NETWORK.sendToPlayer(player, details));
    }

    /** Empty for everything that is not in the list. Nothing is created or calculated then. */
    public static Optional<MobDetails> answer(ServerPlayer player, MobRequest request) {
        return BuiltInRegistries.ENTITY_TYPE.getHolder(request.mob()).flatMap(type -> codex(player.server).get(type.value()))
                .map(mob -> new MobDetails(request.mob(), strength(mob, player.serverLevel(), player.blockPosition(), player)));
    }

    /** Bosses are equally strong everywhere, a normal mob is calculated for the place. */
    public static Optional<Strength> strength(CodexMob mob, ServerLevel level, BlockPos place, @Nullable ServerPlayer player) {
        return mob.isBoss() ? BOSSES.getOrDefault(mob.type(), Optional.empty()) : StrengthCalculator.calculate(mob, level, place, player);
    }
}
