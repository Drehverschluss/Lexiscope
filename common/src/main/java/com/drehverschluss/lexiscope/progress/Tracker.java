package com.drehverschluss.lexiscope.progress;

import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;

/**
 * Counts kills, deaths and fights while the server runs. A fight of a player with a boss starts with the first damage between the two (also by a companion) and
 * ends when one of them dies or is gone, or after {@link #BREAK} without damage.
 */
public final class Tracker {
    /** One minute. Long enough for bosses that fly away or can't be hurt for a while. */
    public static final int BREAK = 20 * 60;
    private static final int REMEMBERED_MOBS = 512;

    private final MinecraftServer server;
    private final Supplier<Codex> codex;
    private final Progress progress;
    private final BiConsumer<Mob, ServerPlayer> onMeeting;
    private final IntSupplier clock;
    private final Map<UUID, Fight> fights = new HashMap<>();
    /** Changes the players don't know yet. */
    private final Map<UUID, Set<ResourceLocation>> news = new HashMap<>();
    /** Normal mobs that were counted lately, for those that report their death twice. */
    private final Set<UUID> counted = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
            return size() > REMEMBERED_MOBS;
        }
    });

    private static final class Fight {
        private final ResourceLocation type;
        private Mob boss;
        private final Map<UUID, Part> players = new HashMap<>();

        private Fight(ResourceLocation type, Mob boss) {
            this.type = type;
            this.boss = boss;
        }
    }

    /** One player in a fight. */
    private static final class Part {
        private float best = 1;
        private int lastTick;
    }

    /**
     * @param onMeeting hears of every damage between a player and a mob of the codex
     * @param clock counts ticks
     */
    public Tracker(MinecraftServer server, Supplier<Codex> codex, Progress progress, BiConsumer<Mob, ServerPlayer> onMeeting, IntSupplier clock) {
        this.server = server;
        this.codex = codex;
        this.progress = progress;
        this.onMeeting = onMeeting;
        this.clock = clock;
    }

    // ------------------------------------------------------------ events

    public void joined(ServerPlayer player) {
        progress.joined(player.getUUID(), ids(), killed(player), killedBy(player));
    }

    /** After the health has changed. */
    public void damaged(LivingEntity victim, DamageSource source) {
        if (victim instanceof Mob mob) {
            Optional<CodexMob> entry = codex.get().get(mob.getType());
            if (entry.isEmpty()) return;
            UUID by = player(source.getEntity());
            if (by != null && server.getPlayerList().getPlayer(by) instanceof ServerPlayer player) onMeeting.accept(mob, player);
            if (!entry.get().isBoss()) return;
            if (by != null) {
                progress.hurt(mob.getUUID(), by);
                join(mob, by);
            }
            Fight fight = fights.get(mob.getUUID());
            if (fight == null || mob.getHealth() <= 0) return; // at 0 it is a victory, or the boss goes on with its next phase
            fight.boss = mob;
            float share = Math.clamp(mob.getHealth() / mob.getMaxHealth(), 0F, 1F);
            fight.players.values().forEach(part -> part.best = Math.min(part.best, share));
        } else if (victim instanceof ServerPlayer player && isReal(player) && source.getEntity() instanceof Mob mob) {
            Optional<CodexMob> entry = codex.get().get(mob.getType());
            if (entry.isEmpty()) return;
            onMeeting.accept(mob, player);
            if (entry.get().isBoss() && mob.isAlive()) join(mob, player.getUUID());
        }
    }

    /** When nobody has stopped the death. Called before the statistics of the game change. */
    public void died(LivingEntity victim) {
        if (victim instanceof ServerPlayer player) {
            if (isReal(player)) playerDied(player);
        } else if (victim instanceof Mob mob) codex.get().get(mob.getType()).ifPresent(entry -> {
            if (entry.isBoss()) bossDied(mob);
            else if (mob.getKillCredit() instanceof ServerPlayer player && isReal(player) && counted.add(mob.getUUID())) kill(player.getUUID(), mob);
        });
    }

    /** A mob leaves the world for any reason. */
    public void gone(Entity entity) {
        Entity.RemovalReason reason = entity.getRemovalReason();
        if (!(entity instanceof Mob mob) || reason == null || !reason.shouldDestroy() || reason == Entity.RemovalReason.CHANGED_DIMENSION) return;
        if (!codex.get().get(mob.getType()).map(CodexMob::isBoss).orElse(false)) return;
        // Some bosses only play their death and never report it. They still leave as killed.
        if (reason == Entity.RemovalReason.KILLED) bossDied(mob);
        Fight fight = fights.remove(mob.getUUID());
        if (fight != null) fight.players.forEach((player, part) -> givenUp(player, fight.type, part));
        progress.forget(mob.getUUID());
    }

    public void left(ServerPlayer player) {
        fights.values().forEach(fight -> {
            Part part = fight.players.remove(player.getUUID());
            if (part != null) givenUp(player.getUUID(), fight.type, part);
        });
        news.remove(player.getUUID());
    }

    /** Ends fights nobody goes on with. */
    public void endOldFights() {
        int now = clock.getAsInt();
        fights.values().removeIf(fight -> {
            fight.players.entrySet().removeIf(entry -> {
                if (now - entry.getValue().lastTick < BREAK) return false;
                givenUp(entry.getKey(), fight.type, entry.getValue());
                return true;
            });
            return fight.players.isEmpty();
        });
    }

    /** Before the world is saved for the last time. */
    public void stopping() {
        fights.values().forEach(fight -> fight.players.forEach((player, part) -> givenUp(player, fight.type, part)));
        fights.clear();
    }

    // ------------------------------------------------------------ counting

    private void join(Mob boss, UUID player) {
        ResourceLocation type = id(boss);
        Part part = fights.computeIfAbsent(boss.getUUID(), key -> new Fight(type, boss)).players.computeIfAbsent(player, key -> new Part());
        part.lastTick = clock.getAsInt();
        if (!progress.view(player, type).met()) change(player, type, one -> one.met = true);
    }

    private void bossDied(Mob boss) {
        fights.remove(boss.getUUID());
        Set<UUID> winners = new HashSet<>(progress.hurtBy(boss.getUUID()));
        if (boss.getKillCredit() instanceof ServerPlayer player && isReal(player)) winners.add(player.getUUID());
        progress.forget(boss.getUUID());
        if (!winners.isEmpty() && progress.count(boss.getUUID())) winners.forEach(player -> kill(player, boss));
    }

    /** Falling or burning in the middle of a fight counts as a death by the boss too. */
    private void playerDied(ServerPlayer player) {
        int now = clock.getAsInt();
        Set<ResourceLocation> killers = new HashSet<>();
        for (Fight fight : fights.values()) {
            Part part = fight.players.get(player.getUUID());
            if (part == null || now - part.lastTick >= BREAK || !fight.boss.isAlive()) continue;
            fight.players.remove(player.getUUID());
            givenUp(player.getUUID(), fight.type, part);
            killers.add(fight.type);
        }
        if (player.getKillCredit() instanceof Mob mob && codex.get().get(mob.getType()).isPresent()) {
            killers.add(id(mob));
            codex.get().groupsOf(mob).forEach(group -> killers.add(group.id()));
        }
        killers.forEach(type -> change(player.getUUID(), type, one -> one.deaths++));
    }

    private void givenUp(UUID player, ResourceLocation type, Part part) {
        if (part.best < progress.view(player, type).best()) change(player, type, one -> one.best = part.best);
    }

    /** Also for the special entries the mob belongs to, they have counters of their own. */
    private void kill(UUID player, Mob mob) {
        List<ResourceLocation> types = new ArrayList<>(List.of(id(mob)));
        codex.get().groupsOf(mob).forEach(group -> types.add(group.id()));
        types.forEach(type -> change(player, type, one -> {
            one.kills++;
            one.met = true;
        }));
    }

    /**
     * Shows a mob to a player as if it had been killed once, without a kill. Nothing happens if the player knows it already.
     *
     * @param mob the id of a mob or of a special entry
     */
    public void scanned(UUID player, ResourceLocation mob) {
        if (progress.scanned(player, mob)) news.computeIfAbsent(player, key -> new HashSet<>()).add(mob);
    }

    /** The same for a boss. @param structure and {@code danger}: the best scanners used on its structures, 0 without one. @param met a danger scanner has reached it somewhere else */
    public void scanned(UUID player, ResourceLocation boss, int structure, int danger, boolean met) {
        if (progress.raiseTiers(player, boss, structure, danger, met)) news.computeIfAbsent(player, key -> new HashSet<>()).add(boss);
    }

    /** Takes back everything that came from scanners. Kills stay. */
    public void forgetScanners(UUID player) {
        Set<ResourceLocation> changed = progress.forgetScanners(player);
        if (!changed.isEmpty()) news.computeIfAbsent(player, key -> new HashSet<>()).addAll(changed);
    }

    /** For operators who want to see what it looks like. */
    public void setKills(UUID player, ResourceLocation mob, int kills) {
        change(player, mob, one -> {
            one.killsBase += one.kills - kills;
            one.kills = kills;
            one.met |= kills > 0;
        });
    }

    private void change(UUID player, ResourceLocation type, java.util.function.Consumer<MobProgress> change) {
        progress.change(player, type, change);
        news.computeIfAbsent(player, key -> new HashSet<>()).add(type);
    }

    /** @param mob null for everything */
    public void reset(UUID player, @Nullable ResourceLocation mob) {
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        progress.reset(player, mob, online == null ? null : killed(online), online == null ? null : killedBy(online), ids());
        fights.values().stream().filter(fight -> mob == null || fight.type.equals(mob)).forEach(fight -> fight.players.remove(player));
        if (mob != null) news.computeIfAbsent(player, key -> new HashSet<>()).add(mob);
        else codex.get().entries().stream().map(CodexMob::id).forEach(one -> news.computeIfAbsent(player, key -> new HashSet<>()).add(one));
    }

    /** What has changed for a player since the last call. */
    public Set<ResourceLocation> takeNews(UUID player) {
        Set<ResourceLocation> changed = news.remove(player);
        return changed == null ? Set.of() : changed;
    }

    // ------------------------------------------------------------ who

    /** The player behind an attack: the attacker itself or the owner of the companion. */
    @Nullable
    private UUID player(@Nullable Entity attacker) {
        if (attacker instanceof ServerPlayer player) return isReal(player) ? player.getUUID() : null;
        // Pets, and whatever a spell or a relic has called.
        UUID owner = attacker instanceof OwnableEntity companion ? companion.getOwnerUUID() : attacker instanceof TraceableEntity summoned && summoned.getOwner() instanceof ServerPlayer caller && isReal(caller) ? caller.getUUID() : null;
        return owner != null && (server.getPlayerList().getPlayer(owner) != null || progress.knows(owner)) ? owner : null;
    }

    /** Machines of some mods attack with a player that is not really there. */
    private boolean isReal(ServerPlayer player) {
        return server.getPlayerList().getPlayer(player.getUUID()) != null;
    }

    private static ResourceLocation id(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
    }

    private List<ResourceLocation> ids() {
        List<ResourceLocation> all = new ArrayList<>();
        codex.get().mobs().forEach(mob -> all.add(mob.id()));
        return all;
    }

    private static java.util.function.ToIntFunction<ResourceLocation> killed(ServerPlayer player) {
        return mob -> player.getStats().getValue(Stats.ENTITY_KILLED.get(BuiltInRegistries.ENTITY_TYPE.get(mob)));
    }

    private static java.util.function.ToIntFunction<ResourceLocation> killedBy(ServerPlayer player) {
        return mob -> player.getStats().getValue(Stats.ENTITY_KILLED_BY.get(BuiltInRegistries.ENTITY_TYPE.get(mob)));
    }
}
