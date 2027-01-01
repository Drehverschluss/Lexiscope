package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.places.Spot;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/** The installed {@link StrengthSource}s. They work in the order they are added. */
public final class StrengthSources {
    private static final List<StrengthSource> SOURCES = new CopyOnWriteArrayList<>();

    private StrengthSources() {}

    public static void add(StrengthSource source) {
        SOURCES.add(source);
    }

    public static void remove(StrengthSource source) {
        SOURCES.remove(source);
    }

    static List<StrengthSource> all() {
        return SOURCES;
    }

    /** What the sources say about a mob at a place, for everything besides its strength. */
    public record About(Optional<Range> levels, Optional<Component> zone, int lootLevel) {
        static final About NOTHING = new About(Optional.empty(), Optional.empty(), 0);
    }

    public static About about(EntityType<?> type, Spot spot, @Nullable ServerPlayer player) {
        if (SOURCES.isEmpty()) return About.NOTHING;
        Mob mob = Codex.create(type, spot.level());
        if (mob == null) return About.NOTHING;
        try {
            mob.moveTo(spot.place(), 0, 0);
            return new About(levels(mob, spot, player), first(source -> source.zone(mob, spot)), first(source -> source.lootLevel(mob, spot).stream().boxed().findFirst()).orElse(0));
        } finally {
            Codex.discard(mob);
        }
    }

    /** The levels this mob can have at a place. The first source that knows them counts. */
    static Optional<Range> levels(Mob mob, Spot spot, @Nullable ServerPlayer player) {
        return first(source -> source.levels(mob, spot, player));
    }

    /** Gives a mob in memory this level, for loot that depends on it. */
    public static void setLevel(Mob mob, int level) {
        for (StrengthSource source : SOURCES) ask(source, one -> {
            one.setLevel(mob, level);
            return Optional.empty();
        });
    }

    /** Empty if no source knows one. */
    public static Optional<Integer> worldTier(ServerPlayer player) {
        return first(source -> source.worldTier(player).stream().boxed().findFirst());
    }

    public static Optional<Component> worldTierName(int tier) {
        return first(source -> source.worldTierName(tier));
    }

    public static List<StrengthSource.Extra> extras(String marker, ServerPlayer player) {
        return first(source -> Optional.of(source.extras(marker, player)).filter(extras -> !extras.isEmpty())).orElse(List.of());
    }

    /** Has one of the sources put this on a mob. */
    public static boolean isKnown(ResourceLocation modifier) {
        return first(source -> source.modifiers().filter(own -> own.test(modifier))).isPresent();
    }

    /** Changes as soon as the same mob could get other values than before. */
    public static String state() {
        StringBuilder state = new StringBuilder();
        for (StrengthSource source : SOURCES) ask(source, one -> Optional.of(one.state())).ifPresent(own -> state.append(source.name()).append('=').append(own).append(';'));
        return state.toString();
    }

    /** One place of each kind that gives different values. Hundreds of biomes usually come down to one or two. */
    public static List<Spot> different(Mob mob, List<Spot> spots) {
        List<Spot> result = new ArrayList<>();
        List<List<Object>> seen = new ArrayList<>();
        for (Spot spot : spots) {
            List<Object> all = new ArrayList<>(List.of(spot.level().dimension()));
            for (StrengthSource source : SOURCES) ask(source, one -> Optional.of(one.sameAs(mob, spot))).ifPresent(all::add);
            if (seen.contains(all)) continue;
            seen.add(all);
            result.add(spot);
        }
        return List.copyOf(result);
    }

    private static <T> Optional<T> first(Function<StrengthSource, Optional<T>> question) {
        for (StrengthSource source : SOURCES) {
            Optional<T> own = ask(source, question);
            if (own.isPresent()) return own;
        }
        return Optional.empty();
    }

    /** Asks a source. The first error switches it off until the next start. */
    static <T> Optional<T> ask(StrengthSource source, Function<StrengthSource, Optional<T>> question) {
        try {
            return question.apply(source);
        } catch (RuntimeException | LinkageError e) {
            SOURCES.remove(source);
            Constants.LOG.error("Lexiscope: values without {} until the next start, it throws an error: {}", source.name(), e.toString());
            Constants.LOG.debug("Lexiscope: details", e);
            return Optional.empty();
        }
    }
}
