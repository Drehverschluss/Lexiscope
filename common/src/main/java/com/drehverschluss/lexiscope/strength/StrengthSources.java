package com.drehverschluss.lexiscope.strength;

import com.drehverschluss.lexiscope.Constants;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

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
