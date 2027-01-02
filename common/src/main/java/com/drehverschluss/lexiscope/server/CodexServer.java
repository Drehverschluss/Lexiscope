package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.Sight;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.drops.DropBook;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.Equipment;
import com.drehverschluss.lexiscope.learn.Adjustment;
import com.drehverschluss.lexiscope.learn.BossBarWatch;
import com.drehverschluss.lexiscope.learn.Encounters;
import com.drehverschluss.lexiscope.learn.WorldKnowledge;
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
import com.drehverschluss.lexiscope.places.Here;
import com.drehverschluss.lexiscope.places.Homes;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import com.drehverschluss.lexiscope.places.Spot;
import com.drehverschluss.lexiscope.places.TemplateSearch;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.progress.MobProgress;
import com.drehverschluss.lexiscope.progress.Progress;
import com.drehverschluss.lexiscope.progress.Tracker;
import com.drehverschluss.lexiscope.scan.ScannerMod;
import com.drehverschluss.lexiscope.strength.Strength;
import com.drehverschluss.lexiscope.strength.StrengthCalculator;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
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
    /** So long in every tick the drops may take until all loot tables are read. A tick has 50 ms. */
    private static final long DROPS_NANOS = 2_000_000;

    @Nullable
    private static CodexServer running;

    private final MinecraftServer server;
    private final RequestLimit limit = new RequestLimit();
    private final WorldKnowledge knowledge;
    private final Encounters encounters;
    private final Progress progress;
    private final Tracker tracker;
    /** A boss has the values of its own place, wherever somebody asks for them. */
    private final Map<EntityType<?>, Homes> homes = new HashMap<>();
    /** The highest one before anybody is there, for the order of the list. */
    private final Map<EntityType<?>, Integer> levels = new HashMap<>();
    /** See {@link StrengthSources#state}. */
    private String calculation = "";
    private Map<ResourceLocation, Set<ResourceLocation>> structures = Map.of();
    private Codex codex;
    private PlaceIndex places = PlaceIndex.EMPTY;
    private DropBook drops;
    /** With everything in it, see {@link Unlocking#list} for the one a player gets. */
    private CodexList list = new CodexList(List.of(), Optional.empty(), false);
    private final Unlocking unlocking;
    /** What every player was told last. The numbers of its lines are only true for the place the player was at. */
    private final Map<UUID, Told> told = new HashMap<>();
    @Nullable
    private TemplateSearch search;

    /** @param withNumbers the player was told the chances as well */
    private record Told(CodexMob mob, Drops drops, boolean withNumbers) {}

    private CodexServer(MinecraftServer server) {
        this.server = server;
        knowledge = WorldKnowledge.of(server);
        encounters = new Encounters(knowledge);
        progress = Progress.of(server);
        tracker = new Tracker(server, () -> codex, progress, this::met, server::getTickCount);
        unlocking = new Unlocking(server, () -> codex, () -> places, progress, tracker);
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
        Equipment.forget();
        BossBarWatch.clear();
    }

    /** For the mod with the scanners. It lives longer than a world. */
    public static final ScannerMod.Listener SCANNERS = new ScannerMod.Listener() {
        @Override
        public void raised(ServerPlayer player) {
            of(player.server).unlocking.listener.raised(player);
        }

        @Override
        public void reset(ServerPlayer player) {
            of(player.server).unlocking.listener.reset(player);
        }
    };

    // ------------------------------------------------------------ building

    private void build() {
        long start = System.nanoTime();
        codex = Codex.build(server.overworld(), knowledge.bosses());
        buildPlaces();
        drops = new DropBook(server, codex);
        told.clear();
        Constants.LOG.info("Lexiscope: {} bosses and {} mobs in {} ms", homes.size(), codex.mobs().size() - homes.size(), (System.nanoTime() - start) / 1_000_000);
    }

    private void buildPlaces() {
        places = PlaceIndex.build(server, structures, knowledge.places());
        buildBosses();
        buildList();
        unlocking.rebuilt();
    }

    private void buildBosses() {
        homes.clear();
        levels.clear();
        codex.mobs().stream().filter(CodexMob::isBoss).forEach(boss -> {
            Mob mob = Codex.create(boss.type(), server.overworld());
            if (mob == null) return;
            homes.put(boss.type(), Homes.of(server, boss, places.of(boss.id()), spots -> StrengthSources.different(mob, spots)));
            Codex.discard(mob);
            // Everything once now: a connection that does not work is noticed here and not when the first player asks.
            calculated(boss, server.overworld(), server.overworld().getSharedSpawnPos(), null, Adjustment.NONE).flatMap(Strength::level).ifPresent(level -> levels.put(boss.type(), (int) Math.round(level.max())));
        });
        calculation = StrengthSources.state();
        if (knowledge.calculatedWith(calculation)) Constants.LOG.info("Lexiscope: the values of mobs are calculated in another way than before, so their real values are learned again");
    }

    private void buildList() {
        unlocking.readSettings();
        list = CodexList.of(codex, places, boss -> levels.getOrDefault(boss.type(), 0), unlocking.byKills(), unlocking.byScan());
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
        server.getPlayerList().getPlayers().forEach(this::sendList);
    }

    /** With the kills: in a new list a special entry can have the number of another one. */
    private void sendList(ServerPlayer player) {
        if (Services.NETWORK.sendToPlayer(player, unlocking.list(player, list))) sendKills(player, codex.entries(), true);
    }

    /** After {@code /reload}, when files and tags are in place. */
    public void reloaded() {
        unlocking.forgetReport();
        build();
        search();
        sendList();
    }

    // ------------------------------------------------------------ players

    /** While the player is joining, before the game counts anything. */
    public void joined(ServerPlayer player) {
        tracker.joined(player);
        unlocking.joined(player);
        sendList(player);
    }

    public void left(ServerPlayer player) {
        tracker.left(player);
        limit.forget(player.getUUID());
        told.remove(player.getUUID());
        unlocking.left(player);
    }

    public void tick() {
        drops.work(DROPS_NANOS);
        // Not everybody in the same tick.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (Math.floorMod(server.getTickCount() + player.getUUID().hashCode(), NEWS) == 0) tellNews(player);
        if (server.getTickCount() % NEWS != 0) return;
        tracker.endOldFights();
        checkSettings();
        Set<ResourceLocation> found = BossBarWatch.look(codex);
        if (!found.isEmpty()) {
            found.forEach(mob -> {
                Constants.LOG.info("Lexiscope: {} has a boss bar in a fight, so it is a boss from now on", mob);
                knowledge.learnBoss(mob);
            });
            build();
            sendList();
        }
    }

    /** Once a second: what scanners and kills have shown, and what has changed by it. */
    public void tellNews(ServerPlayer player) {
        unlocking.update(player);
        List<CodexMob> news = tracker.takeNews(player.getUUID()).stream().flatMap(id -> codex.get(id).stream()).toList();
        if (unlocking.isOtherList(player)) sendList(player);
        else if (!news.isEmpty()) sendKills(player, news, false);
        List<CodexMob> unlocked = news.isEmpty() ? List.of() : unlocking.unlocked(player, news);
        if (!unlocked.isEmpty()) Services.NETWORK.sendToPlayer(player, new Unlocked(unlocked.getFirst().key(), unlocked.size() - 1));
    }

    /** Somebody may have changed them while the server runs, with the command or in the file. */
    public void checkSettings() {
        boolean isNew = !StrengthSources.state().equals(calculation);
        if (!unlocking.readSettings() && !isNew) return;
        if (isNew) buildBosses();
        buildList();
        sendList();
    }

    private void sendKills(ServerPlayer player, Iterable<CodexMob> mobs, boolean onlyKnown) {
        Map<Integer, Integer> kills = new HashMap<>();
        for (CodexMob mob : mobs) {
            if (!unlocking.sight(player, mob, false).has(Sight.Part.NAME)) continue;
            int count = progress.view(player.getUUID(), mob.id()).kills();
            if (count > 0 || !onlyKnown) kills.put(mob.key(), count);
        }
        Services.NETWORK.sendToPlayer(player, new KillCounts(kills));
    }

    public void asked(ServerPlayer player, MobRequest request) {
        if (limit.allows(player.getUUID(), server.getTickCount())) answer(player, request).ifPresent(details -> Services.NETWORK.sendToPlayer(player, details));
    }

    public void asked(ServerPlayer player, DropsRequest request) {
        if (limit.allows(player.getUUID(), server.getTickCount())) answer(player, request).forEach(packet -> Services.NETWORK.sendToPlayer(player, packet));
    }

    public void asked(ServerPlayer player, TableRequest request) {
        if (limit.allows(player.getUUID(), server.getTickCount())) answer(player, request).forEach(packet -> Services.NETWORK.sendToPlayer(player, packet));
    }

    public void asked(ServerPlayer player, ListRequest request) {
        if (!limit.allows(player.getUUID(), server.getTickCount())) return;
        unlocking.wants(player, request.all());
        if (unlocking.isOtherList(player)) sendList(player);
    }

    /** Back to zero. What the mod with the scanners still knows comes back from there. @param mob null for everything */
    public void reset(UUID player, @Nullable ResourceLocation mob) {
        tracker.reset(player, mob);
        unlocking.lookAgain(player);
    }

    // ------------------------------------------------------------ what a player may know

    /** The entry, unless the player may not even know that it is there. Then it is the same as an entry that does not exist. */
    private Optional<CodexMob> visible(ServerPlayer player, int key, boolean all) {
        return codex.get(key).filter(mob -> unlocking.sight(player, mob, all).has(Sight.Part.NAME));
    }

    private static Drops shown(Drops drops, Sight sight) {
        return sight.has(Sight.Part.CHANCES) ? drops : drops.withoutNumbers();
    }

    /** What the player was told if it is about the same mob, otherwise for the place where the player is now. */
    private Optional<Drops> told(ServerPlayer player, CodexMob mob, Sight sight) {
        Told last = told.get(player.getUUID());
        // Somebody may have left creative mode since then.
        boolean isFine = last != null && last.mob.equals(mob) && (!last.withNumbers || sight.has(Sight.Part.CHANCES));
        return isFine ? Optional.of(last.drops) : drops.of(mob, here(player, mob)).map(drops -> shown(drops, sight));
    }

    /** What the drops of a mob are asked for: the place of the player, or the one where a boss lives. */
    private Here here(ServerPlayer player, CodexMob mob) {
        Homes home = homes.get(mob.type());
        return !mob.isBoss() || home == null ? Here.of(player, mob.type()) : Here.ofBoss(player, mob.type(), home.spots(server, player));
    }

    /** The level equipment from this mob gets, if a file in {@code drop_rules} says so. */
    private static Optional<Range> powerLevel(CodexMob mob, Here here) {
        int tier = here.worldTier().orElse(0);
        // Scripts never see what these drop.
        if (DropBook.isOutOfReach(mob)) return Optional.empty();
        if (mob.isBoss()) return RuleFiles.powerLevel().flatMap(rule -> rule.ofBoss(mob.tier(), tier, here.lootLevel()));
        return here.mobLevel().flatMap(levels -> RuleFiles.powerLevel().map(rule -> rule.ofMob(levels, tier, here.lootLevel())));
    }

    /** Nothing for a wrong request, and nothing about loot tables for players who may not see them. */
    public List<CustomPacketPayload> answer(ServerPlayer player, DropsRequest request) {
        Optional<CodexMob> mob = visible(player, request.mob(), request.all());
        if (mob.isEmpty() || request.what() < 0 || request.what() >= DropsRequest.What.values().length) return List.of();
        DropsRequest.What what = DropsRequest.What.values()[request.what()];
        if (what == DropsRequest.What.TABLES && !Unlocking.mayReadTables(player)) return List.of();
        Sight sight = unlocking.sight(player, mob.get(), request.all() || what == DropsRequest.What.TABLES);
        Here here = here(player, mob.get());
        Optional<Drops> known = what == DropsRequest.What.DROPS ? drops.of(mob.get(), here).map(drops -> shown(drops, sight)) : told(player, mob.get(), sight);
        if (known.isEmpty()) return what == DropsRequest.What.DROPS ? List.of(MobDrops.notReady(request.mob())) : List.of();
        List<?> all = what == DropsRequest.What.ROW ? known.get().rows() : known.get().lines();
        if (request.index() < 0 || (what == DropsRequest.What.ROW || what == DropsRequest.What.MADE) && request.index() >= all.size()) return List.of();
        // What is still hidden is only asked for by changed clients.
        if (what == DropsRequest.What.MADE && !sight.has(Sight.Part.OWN_DROPS) || what == DropsRequest.What.ROW && !sight.hasRow(MobDrops.Row.part(known.get().rows().get(request.index())))) return List.of();
        if (what == DropsRequest.What.DROPS) told.put(player.getUUID(), new Told(mob.get(), known.get(), sight.has(Sight.Part.CHANCES)));
        return List.copyOf(switch (what) {
            case DROPS -> {
                Optional<Range> power = powerLevel(mob.get(), here);
                yield MobDrops.of(request.mob(), request.all(), known.get(), sight, !mob.get().isBoss() && (known.get().asksPlace() || power.isPresent()) ? Optional.of(here.view()) : Optional.empty(), power);
            }
            case ROW -> DropItems.of(request.mob(), request.index(), known.get().rows().get(request.index()));
            case MADE -> DropItems.of(request.mob(), request.index(), known.get().lines().get(request.index()).made());
            case TABLES -> List.of(LootView.of(request.mob(), known.get(), table -> drops.problems(table, mob.get()).size()));
        });
    }

    public List<CustomPacketPayload> answer(ServerPlayer player, TableRequest request) {
        Optional<CodexMob> mob = codex.get(request.mob());
        ResourceLocation table = ResourceLocation.tryParse(request.table());
        if (mob.isEmpty() || table == null || !Unlocking.mayReadTables(player)) return List.of();
        return List.copyOf(TableView.of(request.mob(), request.table(), drops.entries(table, mob.get(), here(player, mob.get())), drops.problems(table, mob.get())));
    }

    /** Empty for everything that is not in the list of this player. Nothing is created or calculated then. */
    public Optional<MobDetails> answer(ServerPlayer player, MobRequest request) {
        return visible(player, request.mob(), request.all()).map(mob -> {
            Sight sight = unlocking.sight(player, mob, request.all());
            boolean isStrong = sight.has(Sight.Part.STRENGTH), hidesMore = false;
            Optional<Strength> strength = isStrong && mob.special().isEmpty() ? strength(mob, player.serverLevel(), player.blockPosition(), player) : Optional.empty();
            if (!sight.has(Sight.Part.MORE_PLAYERS) && strength.flatMap(Strength::perPlayer).isPresent()) {
                hidesMore = true;
                strength = strength.map(Strength::withoutMorePlayers);
            }
            return new MobDetails(request.mob(), strength, mob.isBoss() || strength.isEmpty() || strength.get().sources().isEmpty() ? Optional.empty() : Optional.of(Here.of(player, mob.type()).view()),
                    isStrong ? mob.special().flatMap(special -> special.file().content().marker()).flatMap(GroupFiles.Marker::persistentData).map(marker -> StrengthSources.extras(marker, player)).orElse(List.of()) : List.of(),
                    MobDetails.Places.of(places.of(mob.id()), mob.special().isEmpty() && isSearching()), progress.view(player.getUUID(), mob.id()), sight, hidesMore, unlocking.finds(player, mob));
        });
    }

    // ------------------------------------------------------------ meeting mobs

    /** A player and a mob have hurt each other. */
    private void met(Mob mob, ServerPlayer player) {
        if (!encounters.isNew(mob)) return;
        codex.get(mob.getType()).ifPresent(entry -> {
            StrengthCalculator.plain(entry, Spot.at(player.serverLevel(), mob.blockPosition()), player).ifPresent(strength -> encounters.compare(entry, mob, strength));
            // While the search is running, somebody else may still know it.
            if (entry.isBoss() && !isSearching() && places.of(entry.id()).isEmpty()) Encounters.structureAt(mob).ifPresent(place -> {
                knowledge.learnPlace(entry.id(), place);
                buildPlaces();
                sendList();
            });
        });
    }

    private Optional<Strength> calculated(CodexMob mob, ServerLevel level, BlockPos place, @Nullable ServerPlayer player, Adjustment learned) {
        Homes home = homes.get(mob.type());
        return StrengthCalculator.calculate(mob, home == null ? List.of(Spot.at(level, place)) : home.spots(server, player), player, learned);
    }

    // ------------------------------------------------------------ asking

    /** A boss for its own place, a normal mob for the given one. Both for the World Tier of the player and as many players as there are now. */
    public Optional<Strength> strength(CodexMob mob, ServerLevel level, BlockPos place, @Nullable ServerPlayer player) {
        return calculated(mob, level, place, player, knowledge.adjustment(mob.id()));
    }

    public Codex codex() {
        return codex;
    }

    public PlaceIndex places() {
        return places;
    }

    public DropBook drops() {
        return drops;
    }

    /** With everything in it, no matter who is asking. */
    public CodexList list() {
        return list;
    }

    /** What is sent to this player. */
    public CodexList list(ServerPlayer player) {
        return unlocking.list(player, list);
    }

    /** Places in structures may still be missing. */
    public boolean isSearching() {
        return search != null;
    }

    public MobProgress.View progress(UUID player, ResourceLocation mob) {
        return progress.view(player, mob);
    }

    public Tracker tracker() {
        return tracker;
    }

    public WorldKnowledge knowledge() {
        return knowledge;
    }
}
