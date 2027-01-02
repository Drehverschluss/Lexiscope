package com.drehverschluss.lexiscope.places;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.platform.Services;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Looks for mobs and spawners in the building parts of all structures. A large modpack has thousands of them, that takes half a minute, so it happens on a thread of
 * its own with the lowest priority and the result is kept in {@code <world>/lexiscope/places.json} until mods or data packs change.
 */
public final class TemplateSearch {
    private static final int FORMAT = 1;
    /** The files of data packs that change what Lexiscope finds. Mods are covered by their version. */
    private static final List<String> WATCHED = List.of("structure", "worldgen/structure", "worldgen/template_pool", "lexiscope", "tags/entity_type");

    private final Path file;
    private final ResourceManager resources;
    private final RegistryAccess registries;
    private volatile boolean cancelled;

    /**
     * @param fingerprint the same as long as no mod, version or data pack changes
     * @param structures mob to structures
     * @param fromFile nothing had to be searched
     */
    public record Result(String fingerprint, Map<ResourceLocation, Set<ResourceLocation>> structures, boolean fromFile) {}

    public TemplateSearch(MinecraftServer server) {
        this(server.getWorldPath(LevelResource.ROOT).resolve(Constants.MOD_ID).resolve("places.json"), server.getResourceManager(), server.registryAccess());
    }

    public TemplateSearch(Path file, ResourceManager resources, RegistryAccess registries) {
        this.file = file;
        this.resources = resources;
        this.registries = registries;
    }

    /** @param done called on the server thread, never after {@link #cancel} */
    public void start(MinecraftServer server, Consumer<Result> done) {
        Thread thread = new Thread(() -> {
            try {
                Result result = run();
                if (result != null && !cancelled) server.execute(() -> {
                    if (!cancelled) done.accept(result);
                });
            } catch (Throwable e) {
                // After /reload the old files are closed while somebody may still read them.
                if (!cancelled) Constants.LOG.error("Lexiscope: the search for structures with mobs has failed", e);
            }
        }, "Lexiscope structure search");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** Stops at the next file. Nothing is saved or reported then. */
    public void cancel() {
        cancelled = true;
    }

    /** Null if it was cancelled. */
    @Nullable
    public Result run() throws IOException {
        String fingerprint = fingerprint();
        Map<ResourceLocation, Set<ResourceLocation>> saved = load(fingerprint);
        if (saved != null) return new Result(fingerprint, saved, true);
        long start = System.nanoTime();
        Map<ResourceLocation, Set<ResourceLocation>> found = search();
        if (found == null) return null;
        Constants.LOG.info("Lexiscope: found {} mobs in structures in {} ms", found.size(), (System.nanoTime() - start) / 1_000_000);
        save(fingerprint, found);
        return new Result(fingerprint, found, false);
    }

    // ------------------------------------------------------------ the kept result

    private String fingerprint() {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        Services.PLATFORM.modVersions().stream().sorted().forEach(mod -> digest.update((mod + "\n").getBytes(StandardCharsets.UTF_8)));
        resources.listPacks().forEach(pack -> digest.update((pack.packId() + "\n").getBytes(StandardCharsets.UTF_8)));
        for (String folder : WATCHED) {
            for (var entry : new TreeMap<>(resources.listResourceStacks(folder, path -> true)).entrySet()) for (Resource resource : entry.getValue()) {
                if (cancelled) return "";
                String pack = resource.sourcePackId();
                if (pack.startsWith("mod/") || pack.equals("vanilla")) continue;
                digest.update((entry.getKey() + " " + pack + "\n").getBytes(StandardCharsets.UTF_8));
                try (InputStream in = resource.open()) {
                    digest.update(in.readAllBytes());
                } catch (IOException e) {
                    // Some mods write their data pack anew at every start, and delete the old files while this is running. They load everything again after that.
                    digest.update("unreadable\n".getBytes(StandardCharsets.UTF_8));
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    @Nullable
    private Map<ResourceLocation, Set<ResourceLocation>> load(String fingerprint) {
        if (!Files.exists(file)) return null;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (json.get("format").getAsInt() != FORMAT || !json.has("fingerprint") || !json.get("fingerprint").getAsString().equals(fingerprint)) return null;
            Map<ResourceLocation, Set<ResourceLocation>> places = new HashMap<>();
            for (var mob : json.getAsJsonObject("structures").entrySet()) {
                Set<ResourceLocation> structures = new TreeSet<>();
                mob.getValue().getAsJsonArray().forEach(one -> structures.add(ResourceLocation.parse(one.getAsString())));
                places.put(ResourceLocation.parse(mob.getKey()), structures);
            }
            return places;
        } catch (IOException | RuntimeException e) {
            Constants.LOG.warn("Lexiscope: can't read {}, searching again: {}", file, e.toString());
            return null;
        }
    }

    private void save(String fingerprint, Map<ResourceLocation, Set<ResourceLocation>> found) {
        JsonObject json = new JsonObject(), structures = new JsonObject();
        new TreeMap<>(found).forEach((mob, list) -> {
            JsonArray array = new JsonArray();
            list.forEach(one -> array.add(one.toString()));
            structures.add(mob.toString(), array);
        });
        json.addProperty("format", FORMAT);
        json.addProperty("fingerprint", fingerprint);
        json.add("structures", structures);
        try {
            Files.createDirectories(file.getParent());
            Path next = file.resolveSibling(file.getFileName() + ".new");
            Files.writeString(next, json.toString());
            Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Constants.LOG.warn("Lexiscope: can't write {}, the next start searches again: {}", file, e.toString());
        }
    }

    // ------------------------------------------------------------ the search

    /** One building part: who stands in it, and which pools continue at its jigsaw blocks. */
    private record Part(Set<ResourceLocation> mobs, Set<String> pools) {}

    @Nullable
    private Map<ResourceLocation, Set<ResourceLocation>> search() {
        Map<String, Part> parts = new HashMap<>();
        int unreadable = 0;
        for (var entry : resources.listResources("structure", path -> path.getPath().endsWith(".nbt")).entrySet()) {
            if (cancelled) return null;
            String path = entry.getKey().getPath();
            // Read directly. The template manager of the game would keep every single one in memory.
            try (InputStream in = entry.getValue().open()) {
                parts.put(entry.getKey().getNamespace() + ":" + path.substring("structure/".length(), path.length() - ".nbt".length()), part(NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap())));
            } catch (IOException | RuntimeException e) {
                unreadable++;
            }
        }
        if (unreadable > 0) Constants.LOG.debug("Lexiscope: {} building parts can't be read", unreadable);

        RegistryOps<JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
        Map<String, Set<String>> contents = new HashMap<>();
        for (var pool : registries.registryOrThrow(Registries.TEMPLATE_POOL).entrySet()) {
            if (cancelled) return null;
            Set<String> names = new HashSet<>();
            json(StructureTemplatePool.DIRECT_CODEC, ops, pool.getValue(), pool.getKey()).ifPresent(json -> {
                values(json, "location", names);
                values(json, "fallback", names);
            });
            contents.put(pool.getKey().location().toString(), names);
        }
        Map<ResourceLocation, Set<ResourceLocation>> found = new HashMap<>();
        for (var structure : registries.registryOrThrow(Registries.STRUCTURE).entrySet()) {
            if (cancelled) return null;
            JsonElement json = json(Structure.DIRECT_CODEC, ops, structure.getValue(), structure.getKey()).orElse(null);
            if (json == null || !json.isJsonObject() || !json.getAsJsonObject().has("start_pool")) continue; // built by code, its parts can't be told
            Set<String> starts = new HashSet<>();
            strings(json, starts); // the start pool and its aliases
            Deque<String> open = new ArrayDeque<>(starts.stream().filter(contents::containsKey).toList());
            Set<String> seen = new HashSet<>(open);
            while (!open.isEmpty()) {
                for (String name : contents.getOrDefault(open.poll(), Set.of())) {
                    if (contents.containsKey(name) && seen.add(name)) open.add(name);
                    Part part = parts.get(name.contains(":") ? name : "minecraft:" + name);
                    if (part == null) continue;
                    part.pools.stream().filter(seen::add).forEach(open::add);
                    part.mobs.forEach(mob -> found.computeIfAbsent(mob, key -> new TreeSet<>()).add(structure.getKey().location()));
                }
            }
        }
        return found;
    }

    /** As the game has loaded it. The structures of some mods can't be written down again, then their file has to do. */
    private <T> Optional<JsonElement> json(Codec<T> codec, RegistryOps<JsonElement> ops, T value, ResourceKey<? super T> key) {
        try {
            Optional<JsonElement> json = codec.encodeStart(ops, value).result();
            if (json.isPresent()) return json;
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.debug("Lexiscope: {} can't be written down: {}", key, e.toString());
        }
        Optional<Resource> file = resources.getResource(key.location().withPath(path -> key.registry().getPath() + "/" + path + ".json"));
        if (file.isEmpty()) return Optional.empty();
        try (Reader reader = file.get().openAsReader()) {
            return Optional.of(JsonParser.parseReader(reader));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Part part(CompoundTag tag) {
        Part part = new Part(new HashSet<>(), new HashSet<>());
        for (Tag entity : tag.getList("entities", Tag.TAG_COMPOUND)) addMob(((CompoundTag) entity).getCompound("nbt").getString("id"), part.mobs);
        for (Tag block : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag data = ((CompoundTag) block).getCompound("nbt");
            if (data.isEmpty()) continue;
            spawners(data, part.mobs);
            if (data.contains("pool")) part.pools.add(data.getString("pool"));
        }
        return part;
    }

    private static void spawners(CompoundTag data, Set<ResourceLocation> mobs) {
        for (String key : data.getAllKeys()) {
            Tag value = data.get(key);
            if (value instanceof CompoundTag inner) {
                if (key.equals("entity")) addMob(inner.getString("id"), mobs);
                spawners(inner, mobs);
            } else if (value instanceof ListTag list) {
                for (Tag one : list) if (one instanceof CompoundTag inner) spawners(inner, mobs);
            }
        }
    }

    private static void addMob(String id, Set<ResourceLocation> mobs) {
        ResourceLocation mob = ResourceLocation.tryParse(id);
        if (mob != null && BuiltInRegistries.ENTITY_TYPE.getOptional(mob).filter(DefaultAttributes::hasSupplier).isPresent()) mobs.add(mob);
    }

    /** All texts behind this key, however deep. Works for the pool elements of every mod. */
    private static void values(JsonElement json, String key, Set<String> out) {
        if (json instanceof JsonArray array) array.forEach(one -> values(one, key, out));
        else if (json instanceof JsonObject object) object.entrySet().forEach(one -> {
            if (one.getKey().equals(key) && one.getValue().isJsonPrimitive()) out.add(one.getValue().getAsString());
            else values(one.getValue(), key, out);
        });
    }

    private static void strings(JsonElement json, Set<String> out) {
        if (json instanceof JsonArray array) array.forEach(one -> strings(one, out));
        else if (json instanceof JsonObject object) object.entrySet().forEach(one -> strings(one.getValue(), out));
        else if (json.isJsonPrimitive()) out.add(json.getAsString());
    }
}
