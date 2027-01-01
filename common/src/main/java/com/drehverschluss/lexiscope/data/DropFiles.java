package com.drehverschluss.lexiscope.data;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.platform.Services;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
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

        /** For a row that comes from no file: its name as an id. */
        public ResourceLocation id() {
            return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_"));
        }

        Look named(String name) {
            return new Look(name, icon, order, note, filters, rare);
        }

        public Look noted(Optional<String> note) {
            return note.isEmpty() ? this : new Look(name, icon, order, note, filters, rare);
        }
    }

    /**
     * One line of "Chance per kill". It shows for every boss or mob that rolls it, the chance comes from there.
     *
     * @param table the loot table behind it, or {@code items}
     * @param items for a pool inside of other tables that only gives such items, as mods add them while loading
     */
    public record Row(Look look, Optional<ResourceLocation> table, List<TagOrElementLocation> items, Optional<String> needsMod) implements ForMod {
        static final Codec<Row> CODEC = RecordCodecBuilder.<Row>create(instance -> instance.group(
                Look.codec(null).forGetter(Row::look),
                ResourceLocation.CODEC.optionalFieldOf("table").forGetter(Row::table),
                SEVERAL.optionalFieldOf("items", List.of()).forGetter(Row::items),
                NEEDS_MOD.forGetter(Row::needsMod)).apply(instance, Row::new))
                .validate(row -> row.table.isPresent() == row.items.isEmpty() ? DataResult.success(row) : DataResult.error(() -> "needs either a \"table\" or \"items\""));
    }

    /** A file that only counts together with a mod. Without the mod it is skipped, and that is no mistake. */
    interface ForMod {
        Optional<String> needsMod();
    }

    static final MapCodec<Optional<String>> NEEDS_MOD = Codec.STRING.optionalFieldOf("needs_mod");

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
    public record Source(List<TagOrElementLocation> entities, ResourceLocation table, Optional<ResourceLocation> minibossTable, Optional<String> needsMod) implements ForMod {
        static final Codec<Source> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SEVERAL.fieldOf("entities").forGetter(Source::entities),
                ResourceLocation.CODEC.fieldOf("table").forGetter(Source::table),
                ResourceLocation.CODEC.optionalFieldOf("miniboss_table").forGetter(Source::minibossTable),
                NEEDS_MOD.forGetter(Source::needsMod)).apply(instance, Source::new));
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
                JsonElement json = EntryFiles.parse(text);
                var result = codec.parse(JsonOps.INSTANCE, json);
                if (result.error().isPresent()) broken.add(new Broken(file, EntryFiles.firstLine(result.error().get().message())));
                else if (!(result.getOrThrow() instanceof ForMod one) || one.needsMod().map(Services.PLATFORM::isModLoaded).orElse(true)) all.add(new Named<>(file, result.getOrThrow()));
            } catch (JsonParseException e) {
                broken.add(new Broken(file, e.getMessage()));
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
