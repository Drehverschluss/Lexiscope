package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.learn.BossBarWatch;
import com.drehverschluss.lexiscope.learn.Encounters;
import com.drehverschluss.lexiscope.learn.WorldKnowledge;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.KillCounts;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import com.drehverschluss.lexiscope.places.TemplateSearch;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.progress.MobProgress;
import com.drehverschluss.lexiscope.progress.Progress;
import com.drehverschluss.lexiscope.progress.Tracker;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthCalculator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/** Everything the running server knows. All of it happens on the server thread, only the search for structures has a thread of its own. */
public final class CodexServer {
    /** Changes of the own progress are sent together, once in this many ticks. */
    private static final int NEWS = 20;

    @Nullable
    private static CodexServer running;

    private final MinecraftServer server;
    private final RequestLimit limit = new RequestLimit();
    private final WorldKnowledge knowledge;
    private final Encounters encounters;
    private final Progress progress;
    private final Tracker tracker;
    /** As calculated, without anything learned. Bosses are equally strong everywhere. */
    private final Map<EntityType<?>, Optional<Strength>> bosses = new HashMap<>();
    private Map<ResourceLocation, Set<ResourceLocation>> structures = Map.of();
    private Codex codex;
    private PlaceIndex places = PlaceIndex.EMPTY;
    private CodexList list = new CodexList(java.util.List.of());
    @Nullable
    private TemplateSearch search;

    private CodexServer(MinecraftServer server) {
        this.server = server;
        knowledge = WorldKnowledge.of(server);
        encounters = new Encounters(knowledge);
        progress = Progress.of(server);
        tracker = new Tracker(server, () -> codex, progress, this::met, server::getTickCount);
        build();
        search();
    }

    /** Starts on the first call. */
    public static CodexServer of(MinecraftServer server) {
        if (running == null || running.server != server) {
            stopped();
            running = new CodexServer(server);
        }
        return running;
    }

    public static void stopped() {
        if (running != null && running.search != null) running.search.cancel();
        running = null;
        BossBarWatch.clear();
    }

    // ------------------------------------------------------------ building

    private void build() {
        long start = System.nanoTime();
        ServerLevel level = server.overworld();
        codex = Codex.build(level, knowledge.bosses());
        bosses.clear();
        codex.mobs().stream().filter(CodexMob::isBoss).forEach(boss -> bosses.put(boss.type(), StrengthCalculator.calculate(boss, level, level.getSharedSpawnPos(), null)));
        buildPlaces();
        Constants.LOG.info("Lexiscope: {} bosses and {} mobs in {} ms", bosses.size(), codex.mobs().size() - bosses.size(), (System.nanoTime() - start) / 1_000_000);
    }

    private void buildPlaces() {
        places = PlaceIndex.build(server, structures, knowledge.places());
        list = CodexList.of(codex, places, boss -> bosses.getOrDefault(boss.type(), Optional.empty()).flatMap(Strength::level).map(level -> (int) Math.round(level.max())).orElse(0));
    }

    private void search() {
        if (search != null) search.cancel();
        search = new TemplateSearch(server);
        search.start(server, result -> {
            search = null;
            structures = result.structures();
            knowledge.playedWith(result.fingerprint());
            CodexList before = list;
            buildPlaces();
            if (!list.equals(before)) sendList();
        });
    }

    private void sendList() {
        server.getPlayerList().getPlayers().forEach(player -> Services.NETWORK.sendToPlayer(player, list));
    }

    /** After {@code /reload}, when files and tags are in place. */
    public void reloaded() {
        build();
        search();
        sendList();
    }

    // ------------------------------------------------------------ players

    /** While the player is joining, before the game counts anything. */
    public void joined(ServerPlayer player) {
        tracker.joined(player);
        if (!Services.NETWORK.sendToPlayer(player, list)) return;
        sendKills(player, codex.mobs().stream().map(CodexMob::id).toList(), true);
    }

    public void left(ServerPlayer player) {
        tracker.left(player);
        limit.forget(player.getUUID());
    }

    public void tick() {
        if (server.getTickCount() % NEWS != 0) return;
        tracker.endOldFights();
        Set<ResourceLocation> found = BossBarWatch.look(codex);
        if (!found.isEmpty()) {
            found.forEach(mob -> {
                Constants.LOG.info("Lexiscope: {} has a boss bar in a fight, so it is a boss from now on", mob);
                knowledge.learnBoss(mob);
            });
            build();
            sendList();
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Set<ResourceLocation> news = tracker.takeNews(player.getUUID());
            if (!news.isEmpty()) sendKills(player, news, false);
        }
    }

    private void sendKills(ServerPlayer player, Iterable<ResourceLocation> mobs, boolean onlyKnown) {
        Map<Integer, Integer> kills = new HashMap<>();
        for (ResourceLocation mob : mobs) {
            int count = progress.view(player.getUUID(), mob).kills();
            if (count > 0 || !onlyKnown) kills.put(BuiltInRegistries.ENTITY_TYPE.getId(BuiltInRegistries.ENTITY_TYPE.get(mob)), count);
        }
        Services.NETWORK.sendToPlayer(player, new KillCounts(kills));
    }

    public void asked(ServerPlayer player, MobRequest request) {
        if (limit.allows(player.getUUID(), server.getTickCount())) answer(player, request).ifPresent(details -> Services.NETWORK.sendToPlayer(player, details));
    }

    /** Empty for everything that is not in the list. Nothing is created or calculated then. */
    public Optional<MobDetails> answer(ServerPlayer player, MobRequest request) {
        return BuiltInRegistries.ENTITY_TYPE.getHolder(request.mob()).flatMap(type -> codex.get(type.value())).map(mob -> new MobDetails(request.mob(),
                strength(mob, player.serverLevel(), player.blockPosition(), player), MobDetails.Places.of(places.of(mob.id()), isSearching()), progress.view(player.getUUID(), mob.id())));
    }

    // ------------------------------------------------------------ meeting mobs

    /** A player and a mob have hurt each other. */
    private void met(Mob mob, ServerPlayer player) {
        if (!encounters.isNew(mob)) return;
        codex.get(mob.getType()).ifPresent(entry -> {
            calculated(entry, player.serverLevel(), mob.blockPosition(), player).ifPresent(strength -> encounters.compare(entry, mob, strength));
            // While the search is running, somebody else may still know it.
            if (entry.isBoss() && !isSearching() && places.of(entry.id()).isEmpty()) Encounters.structureAt(mob).ifPresent(place -> {
                knowledge.learnPlace(entry.id(), place);
                buildPlaces();
                sendList();
            });
        });
    }

    private Optional<Strength> calculated(CodexMob mob, ServerLevel level, BlockPos place, @Nullable ServerPlayer player) {
        return mob.isBoss() ? bosses.getOrDefault(mob.type(), Optional.empty()) : StrengthCalculator.calculate(mob, level, place, player);
    }

    // ------------------------------------------------------------ asking

    /** Bosses are equally strong everywhere, a normal mob is calculated for the place. */
    public Optional<Strength> strength(CodexMob mob, ServerLevel level, BlockPos place, @Nullable ServerPlayer player) {
        return calculated(mob, level, place, player).map(knowledge.adjustment(mob.id())::apply);
    }

    public Codex codex() {
        return codex;
    }

    public PlaceIndex places() {
        return places;
    }

    public CodexList list() {
        return list;
    }

    /** Places in structures may still be missing. */
    public boolean isSearching() {
        return search != null;
    }

    public MobProgress.View progress(java.util.UUID player, ResourceLocation mob) {
        return progress.view(player, mob);
    }

    public Tracker tracker() {
        return tracker;
    }

    public WorldKnowledge knowledge() {
        return knowledge;
    }
}
