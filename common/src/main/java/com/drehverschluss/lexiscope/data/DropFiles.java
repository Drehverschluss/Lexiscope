package com.drehverschluss.lexiscope.data;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Reads {@code data/<namespace>/lexiscope/drop_rows/*.json} and {@code drop_sources/*.json} at the start and after {@code /reload}. Lexiscope itself has none of them:
 * which rows there are is up to the pack. A file of a later data pack with the same name replaces the whole file.
 */
public final class DropFiles extends SimplePreparableReloadListener<DropFiles.Loaded> {
    private static final FileToIdConverter ROWS = FileToIdConverter.json(Constants.MOD_ID + "/drop_rows"), SOURCES = FileToIdConverter.json(Constants.MOD_ID + "/drop_sources");
    private static volatile Loaded current = new Loaded(List.of(), List.of(), List.of());

    /** One or several ids and tags. */
    static final Codec<List<TagOrElementLocation>> SEVERAL = Codec.either(ExtraCodecs.TAG_OR_ELEMENT_ID, ExtraCodecs.TAG_OR_ELEMENT_ID.listOf())
            .xmap(either -> either.map(List::of, list -> list), list -> list.size() == 1 ? Either.left(list.getFirst()) : Either.right(list));

    /**
     * How one line of "Chance per kill" looks.
     *
     * @param name a translation key or plain text
     * @param icon without one the first item
     * @param note a few words behind the name, a translation key or plain text
     * @param rare shows later than the others if players unlock mobs by kills
     */
    public record Look(String name, Optional<ResourceLocation> icon, int order, Optional<String> note, List<Filter> filters, boolean rare) {
        /** @param otherwise the name if the file has none, null if it needs one */
        static MapCodec<Look> codec(@Nullable String otherwise) {
            return RecordCodecBuilder.mapCodec(instance -> instance.group(
                    (otherwise == null ? Codec.STRING.fieldOf("name") : Codec.STRING.optionalFieldOf("name", otherwise)).forGetter(Look::name),
                    ResourceLocation.CODEC.optionalFieldOf("icon").forGetter(Look::icon),
                    Codec.INT.optionalFieldOf("order", 0).forGetter(Look::order),
                    Codec.STRING.optionalFieldOf("note").forGetter(Look::note),
                    Filter.CODEC.listOf().optionalFieldOf("filters", List.of()).forGetter(Look::filters),
                    Codec.BOOL.optionalFieldOf("rare", false).forGetter(Look::rare)).apply(instance, Look::new));
        }

        Look named(String name) {
            return new Look(name, icon, order, note, filters, rare);
        }

        public Look noted(Optional<String> note) {
            return note.isEmpty() ? this : new Look(name, icon, order, note, filters, rare);
        }
    }

    /** One line of "Chance per kill". It shows for every boss or mob that rolls the table, the chance comes from there. */
    public record Row(Look look, ResourceLocation table) {
        static final Codec<Row> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Look.codec(null).forGetter(Row::look),
                ResourceLocation.CODEC.fieldOf("table").forGetter(Row::table)).apply(instance, Row::new));
    }

    /** A button that shows only some of the items. */
    public record Filter(String name, List<TagOrElementLocation> items) {
        static final Codec<Filter> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("name").forGetter(Filter::name),
                SEVERAL.fieldOf("items").forGetter(Filter::items)).apply(instance, Filter::new));
    }

    /**
     * Gives a table to several bosses at once, for example to all of a tier.
     *
     * @param minibossTable instead of {@code table} for minibosses
     */
    public record Source(List<TagOrElementLocation> entities, ResourceLocation table, Optional<ResourceLocation> minibossTable) {
        static final Codec<Source> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SEVERAL.fieldOf("entities").forGetter(Source::entities),
                ResourceLocation.CODEC.fieldOf("table").forGetter(Source::table),
                ResourceLocation.CODEC.optionalFieldOf("miniboss_table").forGetter(Source::minibossTable)).apply(instance, Source::new));
    }

    /** @param file as in {@code data/<namespace>/...} */
    public record Named<T>(ResourceLocation file, T content) {}

    /** A file that could not be used, and why. */
    public record Broken(ResourceLocation file, String reason) {}

    /** @param rows in the order in which they show */
    public record Loaded(List<Named<Row>> rows, List<Named<Source>> sources, List<Broken> broken) {}

    public static Loaded current() {
        return current;
    }

    @Override
    protected Loaded prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, String> rows = new TreeMap<>(), sources = new TreeMap<>();
        List<Broken> broken = new ArrayList<>();
        text(ROWS, manager, rows::put, broken);
        text(SOURCES, manager, sources::put, broken);
        return read(rows, sources, broken);
    }

    static void text(FileToIdConverter files, ResourceManager manager, BiConsumer<ResourceLocation, String> out, List<Broken> broken) {
        for (Map.Entry<ResourceLocation, Resource> one : files.listMatchingResources(manager).entrySet()) {
            try (Reader reader = one.getValue().openAsReader()) {
                out.accept(one.getKey(), EntryFiles.readAll(reader));
            } catch (IOException | RuntimeException e) {
                broken.add(new Broken(one.getKey(), e.toString()));
            }
        }
    }

    /** From the texts of the files. A broken file only loses itself. */
    public static Loaded read(Map<ResourceLocation, String> rows, Map<ResourceLocation, String> sources, List<Broken> broken) {
        broken = new ArrayList<>(broken);
        List<Named<Row>> allRows = new ArrayList<>(read(rows, Row.CODEC, broken));
        allRows.sort(Comparator.comparingInt((Named<Row> row) -> row.content.look.order).thenComparing(Named::file));
        return new Loaded(List.copyOf(allRows), read(sources, Source.CODEC, broken), List.copyOf(broken));
    }

    static <T> List<Named<T>> read(Map<ResourceLocation, String> texts, Codec<T> codec, List<Broken> broken) {
        List<Named<T>> all = new ArrayList<>();
        new TreeMap<>(texts).forEach((file, text) -> {
            try {
                JsonElement json = JsonParser.parseString(text);
                var result = codec.parse(JsonOps.INSTANCE, json);
                if (result.error().isPresent()) broken.add(new Broken(file, EntryFiles.firstLine(result.error().get().message())));
                else all.add(new Named<>(file, result.getOrThrow()));
            } catch (JsonParseException e) {
                broken.add(new Broken(file, "not valid JSON, " + EntryFiles.firstLine(e.getCause() == null ? e.getMessage() : e.getCause().getMessage())));
            }
        });
        return all;
    }

    @Override
    protected void apply(Loaded loaded, ResourceManager manager, ProfilerFiller profiler) {
        current = loaded;
        report(loaded.broken);
    }

    static void report(List<Broken> broken) {
        broken.forEach(one -> Constants.LOG.error("Lexiscope: ignoring the file {}: {}", one.file, one.reason));
    }
}
