package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.data.Range;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;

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

    /** The levels this kind of mob can have at a place. The first source that knows them counts. */
    public static Optional<Range> levels(EntityType<?> type, ServerLevel level, BlockPos place) {
        Optional<Range> levels = Optional.empty();
        for (StrengthSource source : SOURCES) {
            Optional<Range> own = ask(source, one -> one.levels(type, level, place));
            if (levels.isEmpty()) levels = own;
        }
        return levels;
    }

    /** Empty if no source knows one. */
    public static Optional<Integer> worldTier(ServerPlayer player) {
        for (StrengthSource source : SOURCES) {
            Optional<Integer> own = ask(source, one -> one.worldTier(player).stream().boxed().findFirst());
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
            Constants.LOG.error("Lexiscope: the values of {} are off until the next start, it throws an error", source.getClass().getName(), e);
            return Optional.empty();
        }
    }
}
