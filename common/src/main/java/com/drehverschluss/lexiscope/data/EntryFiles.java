package com.drehverschluss.lexiscope.data;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Reads {@code data/<namespace>/lexiscope/entries/*.json} at the start and after {@code /reload}. Several files can talk about the same mob, then every
 * file only replaces the fields it has: first the files of Lexiscope itself, then the others in the order of their data packs.
 */
public final class EntryFiles extends SimplePreparableReloadListener<Map<ResourceLocation, EntryFiles.Merged>> {
    private static final FileToIdConverter FILES = FileToIdConverter.json(Constants.MOD_ID + "/entries");
    private static volatile Map<ResourceLocation, Merged> current = Map.of();

    /**
     * What all files together say about one mob, and which files that were.
     *
     * @param ownPlaces the places are from the files of Lexiscope, no data pack has replaced them
     */
    public record Merged(MobEntry entry, List<ResourceLocation> files, boolean ownPlaces) {}

    /** One file that could be read as text. */
    public record Source(ResourceLocation file, String pack, String json) {}

    public static Optional<Merged> of(ResourceLocation entity) {
        return Optional.ofNullable(current.get(entity));
    }

    /** As in {@code data/<namespace>/...}. */
    public static ResourceLocation path(ResourceLocation file) {
        return FILES.idToFile(file);
    }

    public static Collection<Merged> all() {
        return current.values();
    }

    @Override
    protected Map<ResourceLocation, Merged> prepare(ResourceManager manager, ProfilerFiller profiler) {
        return merge(sources(FILES, manager, EntryFiles::broken));
    }

    interface OnBroken {
        void accept(ResourceLocation file, String pack, String reason);
    }

    /** All files of a folder, also those with the same name in several packs: first the ones of Lexiscope, then in the order of their data packs. */
    static List<Source> sources(FileToIdConverter files, ResourceManager manager, OnBroken broken) {
        List<String> packs = manager.listPacks().map(PackResources::packId).toList();
        List<Source> sources = new ArrayList<>();
        files.listMatchingResourceStacks(manager).forEach((path, stack) -> {
            for (Resource resource : stack) {
                ResourceLocation file = files.fileToId(path);
                try (Reader reader = resource.openAsReader()) {
                    sources.add(new Source(file, resource.sourcePackId(), readAll(reader)));
                } catch (IOException | RuntimeException e) {
                    broken.accept(file, resource.sourcePackId(), e.toString());
                }
            }
        });
        sources.sort(Comparator.comparingInt((Source source) -> isOwn(source.pack) ? -1 : packs.indexOf(source.pack))
                .thenComparing(Source::file));
        return sources;
    }

    /** Is the mod of this mob there. Then a mob that is missing is a typo, without it a file for it is normal. */
    static boolean isInstalled(ResourceLocation mob) {
        return BuiltInRegistries.ENTITY_TYPE.keySet().stream().anyMatch(id -> id.getNamespace().equals(mob.getNamespace()));
    }

    @Override
    protected void apply(Map<ResourceLocation, Merged> merged, ResourceManager manager, ProfilerFiller profiler) {
        current = merged;
        Constants.LOG.info("Lexiscope: read the files of {} mobs", merged.size());
    }

    /** Later sources win. A broken file only loses itself. */
    public static Map<ResourceLocation, Merged> merge(List<Source> sources) {
        Map<ResourceLocation, Merged> merged = new LinkedHashMap<>();
        for (Source source : sources) {
            read(source).ifPresent(entry -> merged.merge(entry.entity(), new Merged(entry, List.of(source.file), isOwn(source.pack)), (before, now) -> {
                List<ResourceLocation> files = new ArrayList<>(before.files);
                files.remove(source.file);
                files.add(source.file);
                return new Merged(before.entry.with(now.entry), List.copyOf(files), now.entry.places().isPresent() ? now.ownPlaces : before.ownPlaces);
            }));
        }
        return merged;
    }

    /** NeoForge calls the pack of a mod "mod/<id>", Fabric just "<id>". */
    private static boolean isOwn(String pack) {
        return pack.equals("mod/" + Constants.MOD_ID) || pack.equals(Constants.MOD_ID);
    }

    private static Optional<MobEntry> read(Source source) {
        JsonElement json;
        try {
            json = parse(source.json);
        } catch (JsonParseException e) {
            return broken(source.file, source.pack, e.getMessage());
        }
        var result = MobEntry.CODEC.parse(JsonOps.INSTANCE, json);
        if (result.error().isPresent()) return broken(source.file, source.pack, field(json) + firstLine(result.error().get().message()));
        MobEntry entry = result.getOrThrow();
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(entry.entity())) {
            // Files of Lexiscope may know more mobs than an older version of their mod has.
            return isInstalled(entry.entity()) && !isOwn(source.pack) ? broken(source.file, source.pack, "there is no mob " + entry.entity()) : Optional.empty();
        }
        String unknown = json.getAsJsonObject().keySet().stream().filter(field -> !MobEntry.FIELDS.contains(field)).collect(Collectors.joining(", "));
        if (!unknown.isEmpty()) Constants.LOG.warn("Lexiscope: {} (pack {}) has fields I don't know, they are ignored: {}", source.file, source.pack, unknown);
        return Optional.of(entry);
    }

    /** Names the field with the mistake, the message of the game only tells what is wrong with it. */
    private static String field(JsonElement json) {
        if (!json.isJsonObject()) return "";
        for (String field : json.getAsJsonObject().keySet()) {
            JsonObject alone = new JsonObject();
            alone.addProperty("entity", "minecraft:pig");
            alone.add(field, json.getAsJsonObject().get(field));
            if (MobEntry.CODEC.parse(JsonOps.INSTANCE, alone).isError()) return "\"" + field + "\": ";
        }
        return "";
    }

    private static Optional<MobEntry> broken(ResourceLocation file, String pack, String reason) {
        Constants.LOG.error("Lexiscope: ignoring the file {} (pack {}): {}", FILES.idToFile(file), pack, reason);
        return Optional.empty();
    }

    /** The message of the error is one that can be shown. */
    static JsonElement parse(String text) {
        if (text.isBlank()) throw new JsonParseException("the file is empty");
        try {
            return JsonParser.parseString(text);
        } catch (JsonParseException e) {
            throw new JsonParseException("not valid JSON, " + firstLine(e.getCause() == null ? e.getMessage() : e.getCause().getMessage()), e);
        }
    }

    static String firstLine(String text) {
        return text == null ? "unknown reason" : text.lines().findFirst().orElse("unknown reason");
    }

    static String readAll(Reader reader) throws IOException {
        StringBuilder text = new StringBuilder();
        char[] part = new char[2048];
        for (int count; (count = reader.read(part)) > 0; ) text.append(part, 0, count);
        return text.toString();
    }
}
