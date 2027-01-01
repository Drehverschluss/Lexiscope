package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** The installed {@link DropSource}s. */
public final class DropSources {
    private static final List<DropSource> SOURCES = new CopyOnWriteArrayList<>();

    private DropSources() {}

    public static void add(DropSource source) {
        SOURCES.add(source);
    }

    public static void remove(DropSource source) {
        SOURCES.remove(source);
    }

    static List<DropSource> all() {
        return SOURCES;
    }

    static List<JsonObject> entries(JsonObject entry) {
        for (DropSource source : SOURCES) {
            List<JsonObject> known = ask(source, one -> one.entries(entry), List.of());
            if (!known.isEmpty()) return known;
        }
        return List.of();
    }

    static boolean keepsItem(String function) {
        for (DropSource source : SOURCES) if (ask(source, one -> one.keepsItem(function), false)) return true;
        return false;
    }

    /** The first error switches a source off until the next start. */
    static <T> T ask(DropSource source, Function<DropSource, T> question, T otherwise) {
        try {
            return question.apply(source);
        } catch (RuntimeException | LinkageError e) {
            SOURCES.remove(source);
            Constants.LOG.error("Lexiscope: the drops of {} are off until the next start, it throws an error", source.getClass().getName(), e);
            return otherwise;
        }
    }
}
