package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;
import static com.drehverschluss.lexiscope.test.TestList.id;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import com.drehverschluss.lexiscope.places.PlaceOrigin;
import com.drehverschluss.lexiscope.places.PlaceSource;
import com.drehverschluss.lexiscope.places.SpawnLists;
import com.drehverschluss.lexiscope.places.TemplateSearch;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Where mobs can be found. */
final class PlaceTests {
    private PlaceTests() {}

    static void register() {
        TestList.add("places_order_of_the_sources", PlaceTests::order);
        TestList.add("places_almost_everywhere", helper -> summary());
        TestList.add("places_vanilla", PlaceTests::vanilla);
        TestList.add("places_kept_result", PlaceTests::keptResult);
    }

    private static Place place(Place.Kind kind, String id) {
        return new Place(kind, Optional.ofNullable(id).map(TestList::id), Optional.of(id("minecraft:overworld")));
    }

    private static PlaceSource source(PlaceOrigin origin, Map<String, List<Place>> places) {
        return new PlaceSource() {
            @Override
            public PlaceOrigin origin() {
                return origin;
            }

            @Override
            public void collect(MinecraftServer server, BiConsumer<ResourceLocation, Place> out) {
                places.forEach((mob, list) -> {
                    if (list.isEmpty()) out.accept(id(mob), null);
                    list.forEach(one -> out.accept(id(mob), one));
                });
            }
        };
    }

    private static void order(GameTestHelper helper) {
        Place a = place(Place.Kind.STRUCTURE, "a"), b = place(Place.Kind.STRUCTURE, "b"), c = place(Place.Kind.BIOME, "c"), d = place(Place.Kind.SUMMONED, null);
        PlaceSource broken = source(PlaceOrigin.FOUND, Map.of());
        PlaceIndex index = PlaceIndex.of(helper.getLevel().getServer(), List.of(
                source(PlaceOrigin.PACK, Map.of("one", List.of(a))),
                source(PlaceOrigin.BUILT_IN, Map.of("one", List.of(b), "two", List.of(b), "never", List.of())),
                source(PlaceOrigin.FOUND, Map.of("two", List.of(c), "three", List.of(c), "never", List.of(c))),
                new PlaceSource() {
                    @Override
                    public PlaceOrigin origin() {
                        return PlaceOrigin.FOUND;
                    }

                    @Override
                    public void collect(MinecraftServer server, BiConsumer<ResourceLocation, Place> out) {
                        throw new IllegalStateException("thrown on purpose by the test");
                    }
                }, broken,
                source(PlaceOrigin.FOUND, Map.of("three", List.of(a, c))),
                source(PlaceOrigin.LEARNED, Map.of("three", List.of(d), "four", List.of(d)))));
        equal(index.of(id("one")).orElseThrow(), new PlaceIndex.Known(PlaceOrigin.PACK, List.of(a)), "the file of the pack wins");
        equal(index.of(id("two")).orElseThrow(), new PlaceIndex.Known(PlaceOrigin.BUILT_IN, List.of(b)), "own file before searching");
        equal(index.of(id("never")).orElseThrow(), new PlaceIndex.Known(PlaceOrigin.BUILT_IN, List.of()), "nowhere is an answer too");
        equal(index.of(id("three")).orElseThrow(), new PlaceIndex.Known(PlaceOrigin.FOUND, List.of(c, a)), "spawn lists and building parts together, before learning");
        equal(index.of(id("four")).orElseThrow(), new PlaceIndex.Known(PlaceOrigin.LEARNED, List.of(d)), "learned if nobody else knows");
        that(index.of(id("five")).isEmpty(), "nobody knows");
    }

    private static void summary() {
        Set<ResourceLocation> land = Set.of(id("a"), id("b"), id("c"), id("d")), nether = Set.of(id("x"), id("y"), id("z"));
        Map<ResourceLocation, Set<ResourceLocation>> world = new java.util.LinkedHashMap<>();
        world.put(id("land"), land);
        world.put(id("nether"), nether);
        List<Place> places = new java.util.ArrayList<>();
        SpawnLists.summarize(Set.of(id("a"), id("b"), id("d"), id("y"), id("not_generated")), world, places::add);
        equal(places, List.of(new Place(Place.Kind.NATURAL, Optional.empty(), Optional.of(id("land"))), new Place(Place.Kind.BIOME, Optional.of(id("y")), Optional.of(id("nether")))), "3 of 4 and 1 of 3");
    }

    private static TemplateSearch search(MinecraftServer server, Path file) {
        return new TemplateSearch(file, server.getResourceManager(), server.registryAccess());
    }

    private static TemplateSearch.Result run(MinecraftServer server, Path file) {
        try {
            return search(server, file).run();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("lexiscope_test").resolve("places.json");
    }

    private static void vanilla(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Path file = file(server);
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Map<ResourceLocation, Set<ResourceLocation>> found = run(server, file).structures();
        for (String outpost : List.of("allay", "iron_golem")) that(found.get(id("minecraft:" + outpost)).contains(id("minecraft:pillager_outpost")), outpost + " in the outpost");
        that(found.get(id("minecraft:allay")).contains(id("unwritable")), "a structure that can't be written down is read from its file, and the search goes on");
        for (String trial : List.of("breeze", "cave_spider", "bogged")) equal(found.get(id("minecraft:" + trial)), Set.of(id("minecraft:trial_chambers")), trial + " in a spawner");
        equal(found.get(id("minecraft:camel")), Set.of(id("minecraft:village_desert")), "camel");
        equal(found.get(id("minecraft:piglin_brute")), Set.of(id("minecraft:bastion_remnant")), "brute");
        // Every place in the files of Lexiscope exists
        var structures = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
        int files = 0;
        for (EntryFiles.Merged merged : EntryFiles.all()) {
            if (!merged.ownPlaces() || merged.entry().places().isEmpty()) continue;
            files++;
            for (Place place : merged.entry().places().get()) {
                if (place.type() == Place.Kind.STRUCTURE) that(structures.containsKey(place.id().orElseThrow()), "structure " + place.id());
                if (place.type() == Place.Kind.BIOME) that(biomes.containsKey(place.id().orElseThrow()), "biome " + place.id());
                that(place.type() == Place.Kind.SUMMONED || place.dimension().isPresent(), merged.entry().entity() + " has a dimension");
            }
        }
        equal(files, 23, "vanilla mobs nobody can find a place for");
        Map<String, List<String>> more = new java.util.TreeMap<>();
        for (EntryFiles.Merged merged : EntryFiles.all()) if (merged.entry().entity().getNamespace().equals("minecraft")) for (Place place : merged.entry().morePlaces()) {
            if (place.type() == Place.Kind.STRUCTURE) that(structures.containsKey(place.id().orElseThrow()), "structure " + place.id());
            that(merged.entry().places().isEmpty() && place.dimension().isPresent(), merged.entry().entity() + " only adds to what is found");
            more.computeIfAbsent(merged.entry().entity().getPath(), key -> new java.util.ArrayList<>()).add(place.id().map(ResourceLocation::getPath).orElse(place.type().getSerializedName()));
        }
        equal(more, Map.of("allay", List.of("mansion"), "cave_spider", List.of("mineshaft", "mineshaft_mesa"), "drowned", List.of("ocean_ruin_cold", "ocean_ruin_warm"), "pillager", List.of("natural"), "silverfish", List.of("stronghold")), "places the game only builds by code");
        // Together with spawn lists (of all biomes, this world has only one) nobody is left over
        Set<ResourceLocation> listed = new java.util.HashSet<>(found.keySet());
        biomes.forEach(biome -> { for (var category : net.minecraft.world.entity.MobCategory.values()) biome.getMobSettings().getMobs(category).unwrap().forEach(spawn -> listed.add(net.minecraft.world.entity.EntityType.getKey(spawn.type))); });
        structures.forEach(structure -> structure.spawnOverrides().values().forEach(list -> list.spawns().unwrap().forEach(spawn -> listed.add(net.minecraft.world.entity.EntityType.getKey(spawn.type)))));
        for (CodexMob mob : TestList.codex(helper).mobs()) if (mob.id().getNamespace().equals("minecraft"))
            that(listed.contains(mob.id()) || mob.files().flatMap(merged -> merged.entry().places()).isPresent(), mob.id() + " has a place");
    }

    private static void keptResult(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Path file = file(server);
        try {
            Files.deleteIfExists(file);
            TemplateSearch.Result first = run(server, file), second = run(server, file);
            that(!first.fromFile() && second.fromFile(), "searched once, then read");
            equal(second.structures(), first.structures(), "the same result");
            equal(second.fingerprint(), first.fingerprint(), "the same fingerprint");
            String good = Files.readString(file);
            for (String bad : List.of("", "{", "[]", "{\"format\": 1}", good.substring(0, good.length() / 2), good.replace("\"format\":1", "\"format\":2"), good.replace(first.fingerprint(), "abc"))) {
                Files.writeString(file, bad);
                TemplateSearch.Result again = run(server, file);
                that(!again.fromFile(), "searches again");
                equal(again.structures(), first.structures(), "the same result again");
                equal(Files.readString(file), good, "the file is repaired");
            }
            Files.delete(file);
            TemplateSearch cancelled = search(server, file);
            cancelled.cancel();
            that(cancelled.run() == null && !Files.exists(file), "nothing after cancelling");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
