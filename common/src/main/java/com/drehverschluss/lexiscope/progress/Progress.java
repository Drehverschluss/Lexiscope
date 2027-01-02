package com.drehverschluss.lexiscope.progress;

import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.codex.Sight;
import com.drehverschluss.lexiscope.server.WorldFile;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/** The progress of all players, kept in the world ({@code data/lexiscope_progress.dat}). Mobs of a mod that is gone stay in it. */
public final class Progress extends WorldFile {
    private static final String NAME = "lexiscope_progress";
    /** Bosses that were already counted. Some report their death twice, and after a crash a dead one can be back. */
    private static final int REMEMBERED = 256;

    private final Map<UUID, Player> players = new HashMap<>();
    /** Living bosses and everybody who has hurt them. In the same file, so a restart in the middle of a fight takes nobody's victory. */
    private final Map<UUID, Set<UUID>> hurtBy = new HashMap<>();
    private final Set<UUID> counted = new LinkedHashSet<>();

    private static final class Player {
        private final Map<ResourceLocation, MobProgress> mobs = new HashMap<>();
        /** Everything was reset while the player was away: the statistics at the next join are the new zero. */
        private boolean startAgain;
    }

    public static Progress of(MinecraftServer server) {
        return open(server, NAME, Progress::new, Progress::load);
    }

    public static Progress load(CompoundTag tag) {
        Progress progress = new Progress();
        progress.load(tag, NAME);
        return progress;
    }

    // ------------------------------------------------------------ players

    /** Has this player ever been on this server. */
    boolean knows(UUID player) {
        return players.containsKey(player);
    }

    public MobProgress.View view(UUID player, ResourceLocation mob) {
        Player own = players.get(player);
        MobProgress progress = own == null ? null : own.mobs.get(mob);
        return progress == null ? MobProgress.View.NONE : progress.view();
    }

    /** How many kills count for what a player may know. */
    public int known(UUID player, ResourceLocation mob) {
        Player own = players.get(player);
        MobProgress progress = own == null ? null : own.mobs.get(mob);
        return progress == null ? 0 : progress.scanned ? Math.max(1, progress.kills) : progress.kills;
    }

    /** @return false if it was known already */
    boolean scanned(UUID player, ResourceLocation mob) {
        if (known(player, mob) > 0) return false;
        change(player, mob, one -> one.scanned = true);
        return true;
    }

    /** What a player may see of a boss. A victory shows everything, whatever was scanned. */
    public Sight ofBoss(UUID player, ResourceLocation boss, BossSteps steps) {
        Player own = players.get(player);
        MobProgress progress = own == null ? null : own.mobs.get(boss);
        if (progress == null) return Sight.NOTHING;
        return progress.kills > 0 ? Sight.ALL : steps.sight(progress.structureTier, progress.dangerTier, progress.metWithScanner);
    }

    /** The best danger scanner that has reached this boss or its structure. */
    public int dangerTier(UUID player, ResourceLocation boss) {
        Player own = players.get(player);
        MobProgress progress = own == null ? null : own.mobs.get(boss);
        return progress == null ? 0 : progress.dangerTier;
    }

    /** @return false if nothing is new */
    boolean raiseTiers(UUID player, ResourceLocation boss, int structure, int danger, boolean met) {
        Player own = players.computeIfAbsent(player, key -> new Player());
        if (!own.mobs.computeIfAbsent(boss, key -> new MobProgress()).raiseTiers(structure, danger, met)) return false;
        setDirty();
        return true;
    }

    /** @return all entries that had something from a scanner */
    Set<ResourceLocation> forgetScanners(UUID player) {
        Set<ResourceLocation> changed = new HashSet<>();
        Player own = players.get(player);
        if (own != null) own.mobs.forEach((mob, progress) -> {
            if (progress.forgetScanners()) changed.add(mob);
        });
        if (!changed.isEmpty()) setDirty();
        return changed;
    }

    void change(UUID player, ResourceLocation mob, Consumer<MobProgress> change) {
        change.accept(players.computeIfAbsent(player, key -> new Player()).mobs.computeIfAbsent(mob, key -> new MobProgress()));
        setDirty();
    }

    /** Takes over what the game has counted itself: before Lexiscope was there, or what got lost in a crash. */
    void joined(UUID player, Iterable<ResourceLocation> mobs, ToIntFunction<ResourceLocation> killed, ToIntFunction<ResourceLocation> killedBy) {
        Player own = players.computeIfAbsent(player, key -> new Player());
        for (ResourceLocation mob : mobs) {
            int kills = killed.applyAsInt(mob), deaths = killedBy.applyAsInt(mob);
            MobProgress progress = own.mobs.get(mob);
            if (progress == null) {
                if (kills == 0 && deaths == 0) continue;
                own.mobs.put(mob, progress = new MobProgress());
            }
            if (own.startAgain || progress.killsBase < 0) {
                progress.killsBase = kills;
                progress.deathsBase = deaths;
            }
            progress.raise(kills, deaths);
        }
        own.startAgain = false;
        setDirty();
    }

    /**
     * Back to zero.
     *
     * @param mob null for everything
     * @param killed the statistics right now, null if the player is not here
     */
    void reset(UUID player, @Nullable ResourceLocation mob, @Nullable ToIntFunction<ResourceLocation> killed, @Nullable ToIntFunction<ResourceLocation> killedBy, Iterable<ResourceLocation> all) {
        Player own = players.computeIfAbsent(player, key -> new Player());
        if (mob == null) {
            own.mobs.clear();
            own.startAgain = killed == null;
            if (killed != null) all.forEach(one -> own.mobs.put(one, zero(killed.applyAsInt(one), killedBy.applyAsInt(one))));
            own.mobs.values().removeIf(one -> one.killsBase == 0 && one.deathsBase == 0);
        } else if (!own.startAgain) own.mobs.put(mob, killed == null ? zero(-1, -1) : zero(killed.applyAsInt(mob), killedBy.applyAsInt(mob)));
        else own.mobs.remove(mob);
        hurtBy.values().forEach(players -> players.remove(player));
        setDirty();
    }

    private static MobProgress zero(int killsBase, int deathsBase) {
        MobProgress progress = new MobProgress();
        progress.killsBase = killsBase;
        progress.deathsBase = deathsBase;
        return progress;
    }

    // ------------------------------------------------------------ bosses

    void hurt(UUID boss, UUID player) {
        if (!counted.contains(boss) && hurtBy.computeIfAbsent(boss, key -> new HashSet<>()).add(player)) setDirty();
    }

    Set<UUID> hurtBy(UUID boss) {
        return hurtBy.getOrDefault(boss, Set.of());
    }

    void forget(UUID boss) {
        if (hurtBy.remove(boss) != null) setDirty();
    }

    /** True only the first time. */
    boolean count(UUID boss) {
        if (!counted.add(boss)) return false;
        if (counted.size() > REMEMBERED) counted.remove(counted.iterator().next());
        setDirty();
        return true;
    }

    // ------------------------------------------------------------ file

    @Override
    protected void read(CompoundTag tag) {
        CompoundTag all = tag.getCompound("players");
        for (String key : all.getAllKeys()) {
            UUID id = uuid(key);
            if (id == null) continue;
            Player player = new Player();
            player.startAgain = all.getCompound(key).getBoolean("start_again");
            CompoundTag mobs = all.getCompound(key).getCompound("mobs");
            for (String mob : mobs.getAllKeys()) {
                ResourceLocation type = ResourceLocation.tryParse(mob);
                if (type != null) player.mobs.put(type, MobProgress.read(mobs.getCompound(mob)));
            }
            players.put(id, player);
        }
        CompoundTag bosses = tag.getCompound("bosses");
        for (String key : bosses.getAllKeys()) {
            UUID id = uuid(key);
            if (id != null) hurtBy.put(id, uuids(bosses.getList(key, Tag.TAG_INT_ARRAY)));
        }
        counted.addAll(uuids(tag.getList("counted", Tag.TAG_INT_ARRAY)));
    }

    @Override
    protected void write(CompoundTag tag) {
        CompoundTag all = new CompoundTag(), bosses = new CompoundTag();
        players.forEach((id, player) -> {
            CompoundTag own = new CompoundTag(), mobs = new CompoundTag();
            player.mobs.forEach((mob, progress) -> mobs.put(mob.toString(), progress.write()));
            own.put("mobs", mobs);
            if (player.startAgain) own.putBoolean("start_again", true);
            all.put(id.toString(), own);
        });
        hurtBy.forEach((boss, players) -> bosses.put(boss.toString(), list(players)));
        tag.put("players", all);
        tag.put("bosses", bosses);
        tag.put("counted", list(counted));
    }

    @Nullable
    private static UUID uuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Set<UUID> uuids(ListTag list) {
        Set<UUID> all = new LinkedHashSet<>();
        for (Tag one : list) {
            try {
                all.add(NbtUtils.loadUUID(one));
            } catch (IllegalArgumentException e) {
                // only this one is lost
            }
        }
        return all;
    }

    private static ListTag list(Set<UUID> all) {
        ListTag list = new ListTag();
        all.forEach(one -> list.add(NbtUtils.createUUID(one)));
        return list;
    }
}
