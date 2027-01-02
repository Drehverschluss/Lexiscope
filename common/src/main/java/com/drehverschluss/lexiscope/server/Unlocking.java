package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.Sight;
import com.drehverschluss.lexiscope.codex.Sight.Part;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.data.StepFiles;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.CodexList.Clue;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.progress.Progress;
import com.drehverschluss.lexiscope.progress.Tracker;
import com.drehverschluss.lexiscope.quests.QuestBook;
import com.drehverschluss.lexiscope.quests.QuestBook.Entry;
import com.drehverschluss.lexiscope.quests.Quests;
import com.drehverschluss.lexiscope.quests.ServerQuests;
import com.drehverschluss.lexiscope.scan.ScannerMod;
import com.drehverschluss.lexiscope.scan.Scanners;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;

/**
 * Who may see what: normal mobs by kills, bosses by scanners, both only if the server wants it. Everybody unlocks alone. The only place that decides it, so that nothing
 * that is hidden ever gets into a packet.
 */
final class Unlocking {
    /** Structures and biomes where weak danger scanners do not work. */
    private static final String BELOW_GROUND = "below_ground";
    /** Some marks of special mobs only stand in what is saved of them, that takes a while to write. So many new mobs are looked at for each player and second. */
    private static final int MOST_LOOKS = 20;

    private final MinecraftServer server;
    private final Supplier<Codex> codex;
    private final Supplier<PlaceIndex> places;
    private final Progress progress;
    private final Tracker tracker;
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private final Map<ResourceLocation, Clue> clues = new HashMap<>();
    /** The structures of every boss. */
    private final Map<ResourceLocation, Set<ResourceLocation>> homes = new HashMap<>();
    private final Map<Mob, List<CodexMob>> groups = new WeakHashMap<>();
    private boolean byKills, byScanner;
    /** Does a danger scanner count like a kill, and the lowest tier of one that works below ground, 0 if none does. */
    private boolean byScan;
    private int underground;
    /** Is it in the log already that nothing can be scanned. */
    private boolean isReported;

    /** What is remembered about a player who is online. */
    private static final class Viewer {
        /** Everything the player has discovered. */
        private Map<ResourceLocation, ScannerMod.Tiers> structures = Map.of();
        /** What the player had unlocked a moment ago. */
        private final Map<ResourceLocation, Sight> before = new HashMap<>();
        /** The view of loot tables is open. */
        private boolean wantsAll;
        /** Something may be new, and the player should hear of it. */
        private boolean isStale = true, isLoud;
        @Nullable
        private Told told;
    }

    /** What the last list was made of. @param bosses for each one what of it is in the list @param quests as in the list */
    private record Told(boolean all, Map<ResourceLocation, Integer> bosses, Map<Integer, Quests.Count> quests) {}

    private static final int NAMED = 1, WITH_LEVEL = 2, FOUND = 4;

    Unlocking(MinecraftServer server, Supplier<Codex> codex, Supplier<PlaceIndex> places, Progress progress, Tracker tracker) {
        this.server = server;
        this.codex = codex;
        this.places = places;
        this.progress = progress;
        this.tracker = tracker;
    }

    // ------------------------------------------------------------ settings

    boolean byKills() {
        return byKills;
    }

    /** Normal mobs: a danger scanner counts like the first kill. */
    boolean byScan() {
        return byScan;
    }

    /** @return true if something is different now */
    boolean readSettings() {
        boolean active = Scanners.areActive(), kills = Services.PLATFORM.mobsByKills(), wanted = Services.PLATFORM.bossesByScanner(), scanner = wanted && active, scan = kills && active;
        if (wanted && !scanner && !isReported) Constants.LOG.warn("Lexiscope: bosses should be unlocked by scanners, but {}. So everything about them is open",
                Scanners.isThere() ? "the scanners of Journeyscope are turned off" : "there is no Journeyscope 0.3.0 or newer");
        isReported = wanted && !scanner;
        int below = Scanners.undergroundDangerTier();
        if (kills == byKills && scanner == byScanner && scan == byScan && below == underground) return false;
        byKills = kills;
        byScanner = scanner;
        byScan = scan;
        underground = below;
        clues.replaceAll((id, before) -> codex.get().get(id).map(this::clue).orElse(before));
        lookAgain();
        return true;
    }

    /** After {@code /reload}: says it again if nothing can be scanned. */
    void forgetReport() {
        isReported = false;
    }

    /** The bosses or their places are others now. */
    void rebuilt() {
        clues.clear();
        groups.clear();
        homes.clear();
        for (CodexMob mob : codex.get().mobs()) if (mob.isBoss()) {
            clues.put(mob.id(), clue(mob));
            homes.put(mob.id(), structures(mob.id()));
        }
        lookAgain();
    }

    /** Nobody gets a message for what is unlocked by this. */
    private void lookAgain() {
        viewers.values().forEach(viewer -> {
            viewer.isStale = true;
            viewer.isLoud = false;
        });
    }

    private Clue clue(CodexMob boss) {
        List<Place> all = places.get().of(boss.id()).map(PlaceIndex.Known::places).orElse(List.of());
        boolean isBelow = !all.isEmpty() && all.stream().allMatch(this::isBelowGround);
        return new Clue(isBelow ? underground : 1, all.stream().anyMatch(place -> place.type() == Place.Kind.STRUCTURE));
    }

    private boolean isBelowGround(Place place) {
        if (place.type() == Place.Kind.SUMMONED) return false;
        ServerLevel level = place.dimension().map(id -> server.getLevel(ResourceKey.create(Registries.DIMENSION, id))).orElse(null);
        // The Nether: what looks like its surface is its roof.
        if (level != null && level.dimensionType().hasCeiling()) return true;
        return switch (place.type()) {
            case STRUCTURE -> isTagged(Registries.STRUCTURE, place.id().orElseThrow());
            case BIOME -> isTagged(Registries.BIOME, place.id().orElseThrow());
            default -> false;
        };
    }

    private <T> boolean isTagged(ResourceKey<? extends Registry<T>> registry, ResourceLocation id) {
        return server.registryAccess().registryOrThrow(registry).getHolder(ResourceKey.create(registry, id))
                .map(holder -> holder.is(TagKey.create(registry, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, BELOW_GROUND)))).orElse(false);
    }

    private Set<ResourceLocation> structures(ResourceLocation mob) {
        return places.get().of(mob).map(known -> known.places().stream().filter(place -> place.type() == Place.Kind.STRUCTURE).flatMap(place -> place.id().stream()).collect(Collectors.toSet())).orElse(Set.of());
    }

    // ------------------------------------------------------------ players

    void joined(ServerPlayer player) {
        viewers.put(player.getUUID(), new Viewer());
    }

    void left(ServerPlayer player) {
        viewers.remove(player.getUUID());
    }

    private Viewer viewer(ServerPlayer player) {
        return viewers.computeIfAbsent(player.getUUID(), key -> new Viewer());
    }

    /** Loot tables are for whoever makes the pack. The button is hidden for everybody else, but a changed client could still ask. */
    static boolean mayReadTables(ServerPlayer player) {
        return player.hasPermissions(2) || player.isCreative();
    }

    /** @param all the view of loot tables is open, that only counts for whoever may see it */
    void wants(ServerPlayer player, boolean all) {
        viewer(player).wantsAll = all;
    }

    private boolean seesAll(ServerPlayer player) {
        return player.isCreative() || viewer(player).wantsAll && mayReadTables(player);
    }

    /** What a player has unlocked, also if everything is open right now. */
    private Sight earned(UUID player, CodexMob mob) {
        if (mob.isBoss()) return byScanner ? progress.ofBoss(player, mob.id(), StepFiles.ofBosses()) : Sight.ALL;
        return byKills ? Sight.afterKills(mob.steps(), progress.known(player, mob.id())) : Sight.ALL;
    }

    /** @param all as in a request */
    Sight sight(ServerPlayer player, CodexMob mob, boolean all) {
        return seesAll(player) || all && mayReadTables(player) ? Sight.ALL : earned(player.getUUID(), mob);
    }

    /** Empty if there is no map, or if the structures of this mob are never on it. */
    Optional<List<ScannerMod.Find>> finds(ServerPlayer player, CodexMob mob) {
        if (!Scanners.isThere()) return Optional.empty();
        List<ResourceLocation> structures = structures(mob.id()).stream().filter(structure -> !Scanners.isHidden(structure)).toList();
        return structures.isEmpty() ? Optional.empty() : Optional.of(structures.stream().flatMap(structure -> Scanners.finds(player, structure).stream()).toList());
    }

    // ------------------------------------------------------------ the list

    /** Only the names and levels a player may know. Hidden bosses have nothing but their tier, and all of the same kind are the same. */
    CodexList list(ServerPlayer player, CodexList full) {
        Viewer viewer = viewer(player);
        Told now = viewer.told = told(player);
        List<Line> lines = new ArrayList<>(), hidden = new ArrayList<>();
        for (Line line : full.lines()) {
            int parts = line.boss() ? now.bosses.getOrDefault(line.id(), 0) : 0;
            if (!line.boss()) lines.add(line);
            else if ((parts & NAMED) == 0) hidden.add(Line.hidden(0, line.tier(), clues.get(line.id())));
            else lines.add(line.seen((parts & WITH_LEVEL) != 0, (parts & FOUND) != 0, now.all || !byScanner || earned(player.getUUID(), codex.get().get(line.id()).orElseThrow()).equals(Sight.ALL) ? Optional.empty() : Optional.of(clues.get(line.id()))));
        }
        // In an order that only depends on what is sent anyway.
        hidden.sort(Comparator.comparingInt(Line::tier).thenComparing(line -> line.clue().orElseThrow().inStructure()).thenComparing(line -> line.clue().orElseThrow().least()));
        for (int i = 0; i < hidden.size(); i++) lines.add(Line.hidden(i, hidden.get(i).tier(), hidden.get(i).clue().orElseThrow()));
        return new CodexList(List.copyOf(lines), now.all || !byScanner ? Optional.empty() : Optional.of(StepFiles.ofBosses()), full.scans(), now.quests);
    }

    /** Is there anything in the list of this player that was not in the last one. */
    boolean isOtherList(ServerPlayer player) {
        return !told(player).equals(viewer(player).told);
    }

    private Told told(ServerPlayer player) {
        boolean all = seesAll(player);
        Viewer viewer = viewer(player);
        Map<ResourceLocation, Integer> bosses = new HashMap<>();
        for (ResourceLocation id : clues.keySet()) {
            CodexMob boss = codex.get().get(id).orElse(null);
            if (boss == null) continue;
            Sight sight = all ? Sight.ALL : earned(player.getUUID(), boss);
            int parts = (sight.has(Part.NAME) ? NAMED : 0) | (sight.has(Part.STRENGTH) ? WITH_LEVEL : 0);
            if (parts != 0 && !viewer.structures.isEmpty() && homes.get(id).stream().anyMatch(viewer.structures::containsKey)) parts |= FOUND;
            bosses.put(id, parts);
        }
        // Whoever sees everything of an open server gets the same list as everybody else.
        return new Told(all && byScanner, bosses, byScanner && !all ? hiddenQuests(player, bosses) : Map.of());
    }

    /** Only how many there are and how many are done. One that also belongs to a boss the player knows is already counted on the client. */
    private Map<Integer, Quests.Count> hiddenQuests(ServerPlayer player, Map<ResourceLocation, Integer> bosses) {
        QuestBook book = ServerQuests.book(server, player).orElse(null);
        if (book == null) return Map.of();
        Map<Integer, List<Entry>> hidden = new HashMap<>();
        Map<Integer, Set<String>> known = new HashMap<>();
        bosses.forEach((id, parts) -> {
            CodexMob boss = codex.get().get(id).orElseThrow();
            if (boss.tier() == 0) return;
            List<Entry> quests = Quests.of(book, boss.type(), boss.files().flatMap(files -> files.entry().quests()).orElse(List.of()));
            if ((parts & NAMED) == 0) hidden.computeIfAbsent(boss.tier(), tier -> new ArrayList<>()).addAll(quests);
            else quests.forEach(quest -> known.computeIfAbsent(boss.tier(), tier -> new HashSet<>()).add(quest.id()));
        });
        Map<Integer, Quests.Count> counts = new HashMap<>();
        hidden.forEach((tier, quests) -> {
            quests.removeIf(quest -> known.getOrDefault(tier, Set.of()).contains(quest.id()));
            Quests.Count count = Quests.count(quests);
            if (count.all() > 0) counts.put(tier, count);
        });
        return Map.copyOf(counts);
    }

    // ------------------------------------------------------------ scanning

    final ScannerMod.Listener listener = new ScannerMod.Listener() {
        @Override
        public void raised(ServerPlayer player) {
            Viewer viewer = viewer(player);
            viewer.isLoud |= !viewer.isStale;
            viewer.isStale = true;
        }

        @Override
        public void reset(ServerPlayer player) {
            tracker.forgetScanners(player.getUUID());
            lookAgain(player.getUUID());
        }
    };

    void lookAgain(UUID player) {
        Viewer viewer = viewers.get(player);
        if (viewer != null) viewer.isStale = true;
    }

    /** Once a second for every player: takes over what is new and looks at the mobs around. */
    void update(ServerPlayer player) {
        Viewer viewer = viewer(player);
        if (viewer.isStale) {
            viewer.isStale = false;
            viewer.structures = Scanners.tiers(player);
            if (byScanner) for (CodexMob mob : codex.get().mobs()) if (mob.isBoss()) takeOver(player, mob, viewer.structures);
            if (!viewer.isLoud) codex.get().entries().forEach(mob -> viewer.before.put(mob.id(), earned(player.getUUID(), mob)));
            viewer.isLoud = false;
        }
        lookAround(player);
    }

    /** A boss can be in several structures, for both scanners the best one counts. */
    private void takeOver(ServerPlayer player, CodexMob boss, Map<ResourceLocation, ScannerMod.Tiers> known) {
        int structure = 0, danger = 0;
        for (ResourceLocation id : homes.getOrDefault(boss.id(), Set.of())) {
            ScannerMod.Tiers tiers = known.getOrDefault(id, ScannerMod.Tiers.NONE);
            structure = Math.max(structure, tiers.structure());
            danger = Math.max(danger, tiers.danger());
        }
        if (structure > 0 || danger > 0) tracker.scanned(player.getUUID(), boss.id(), structure, danger, false);
    }

    private void lookAround(ServerPlayer player) {
        if (!byKills && !byScanner || Scanners.dangerTier(player) == 0) return;
        ServerLevel level = player.serverLevel();
        int reach = (server.getPlayerList().getViewDistance() + 1) * 16;
        Set<CodexMob> special = byKills ? codex.get().groups().stream().filter(group -> progress.known(player.getUUID(), group.id()) == 0).collect(Collectors.toSet()) : Set.of();
        int looks = 0;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(reach, level.getHeight(), reach))) {
            CodexMob entry = codex.get().get(mob.getType()).orElse(null);
            if (entry != null && entry.isBoss()) {
                if (byScanner) boss(player, mob, entry);
                continue;
            }
            boolean isNew = entry != null && byKills && progress.known(player.getUUID(), entry.id()) == 0;
            List<CodexMob> marked = List.of();
            if (!special.isEmpty() && (groups.containsKey(mob) || looks++ < MOST_LOOKS)) marked = groups.computeIfAbsent(mob, codex.get()::groupsOf).stream().filter(special::contains).toList();
            if (!isNew && marked.isEmpty() || Scanners.dangerTierAt(player, mob.blockPosition()) == 0) continue;
            if (isNew) tracker.scanned(player.getUUID(), entry.id());
            marked.forEach(group -> tracker.scanned(player.getUUID(), group.id()));
        }
    }

    /** In its own structure only the structure counts, and that has to be discovered first. */
    private void boss(ServerPlayer player, Mob mob, CodexMob entry) {
        if (earned(player.getUUID(), entry).equals(Sight.ALL)) return;
        int tier = Scanners.dangerTierAt(player, mob.blockPosition());
        if (tier > 0 && (tier > progress.dangerTier(player.getUUID(), entry.id()) || !earned(player.getUUID(), entry).has(Part.NAME)) && !isAtHome(mob, entry)) tracker.scanned(player.getUUID(), entry.id(), 0, tier, true);
    }

    private boolean isAtHome(Mob mob, CodexMob entry) {
        ServerLevel level = (ServerLevel) mob.level();
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return homes.getOrDefault(entry.id(), Set.of()).stream().map(registry::get).anyMatch(structure -> structure != null && level.structureManager().getStructureAt(mob.blockPosition(), structure).isValid());
    }

    // ------------------------------------------------------------ news

    /** @param news entries of which something has changed @return those that show more now than before */
    List<CodexMob> unlocked(ServerPlayer player, Collection<CodexMob> news) {
        Viewer viewer = viewer(player);
        List<CodexMob> more = new ArrayList<>();
        for (CodexMob mob : news) {
            Sight now = earned(player.getUUID(), mob), before = viewer.before.put(mob.id(), now);
            if (before != null && now.isMoreThan(before)) more.add(mob);
        }
        return seesAll(player) ? List.of() : more;
    }
}
