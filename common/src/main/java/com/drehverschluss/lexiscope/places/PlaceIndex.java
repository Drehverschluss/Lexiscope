package com.drehverschluss.lexiscope.places;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/** Where every mob can be found. Never changed, a new one is built when something new is known. */
public final class PlaceIndex {
    public static final PlaceIndex EMPTY = new PlaceIndex(Map.of());

    private final Map<ResourceLocation, Known> places;

    /** @param places empty if the mob never appears by itself */
    public record Known(PlaceOrigin origin, List<Place> places) {}

    private PlaceIndex(Map<ResourceLocation, Known> places) {
        this.places = places;
    }

    public Optional<Known> of(ResourceLocation mob) {
        return Optional.ofNullable(places.get(mob));
    }

    /**
     * @param templates mob to structures, from {@link TemplateSearch}, empty while it is still searching
     * @param learned bosses nobody else knows a place for
     */
    public static PlaceIndex build(MinecraftServer server, Map<ResourceLocation, Set<ResourceLocation>> templates, Map<ResourceLocation, Place> learned) {
        WorldPlaces world = new WorldPlaces(server);
        return of(server, List.of(files(PlaceOrigin.PACK, world), files(PlaceOrigin.BUILT_IN, world), new SpawnLists(world), templates(templates, world), more(world), source(PlaceOrigin.LEARNED, learned::forEach)));
    }

    /** The first origin that knows a mob counts, sources with the same origin add to each other. */
    public static PlaceIndex of(MinecraftServer server, List<PlaceSource> sources) {
        Map<ResourceLocation, Known> all = new HashMap<>();
        for (PlaceSource source : sources) {
            Map<ResourceLocation, List<Place>> own = new LinkedHashMap<>();
            try {
                source.collect(server, (mob, place) -> {
                    List<Place> list = own.computeIfAbsent(mob, key -> new ArrayList<>());
                    if (place != null && !list.contains(place)) list.add(place);
                });
            } catch (RuntimeException | LinkageError e) {
                Constants.LOG.error("Lexiscope: no places from {}", source.getClass().getName(), e);
            }
            own.forEach((mob, list) -> {
                Known known = all.get(mob);
                if (known == null) all.put(mob, new Known(source.origin(), List.copyOf(list)));
                else if (known.origin == source.origin()) {
                    List<Place> both = new ArrayList<>(known.places);
                    list.stream().filter(place -> !both.contains(place)).forEach(both::add);
                    all.put(mob, new Known(known.origin, List.copyOf(both)));
                }
            });
        }
        return new PlaceIndex(all);
    }

    private static PlaceSource source(PlaceOrigin origin, java.util.function.Consumer<BiConsumer<ResourceLocation, Place>> places) {
        return new PlaceSource() {
            @Override
            public PlaceOrigin origin() {
                return origin;
            }

            @Override
            public void collect(MinecraftServer server, BiConsumer<ResourceLocation, Place> out) {
                places.accept(out);
            }
        };
    }

    /** What a pack says is trusted. Files of Lexiscope name vanilla structures, another mod may have replaced them. */
    private static PlaceSource files(PlaceOrigin origin, WorldPlaces world) {
        return source(origin, out -> EntryFiles.all().stream().filter(merged -> merged.ownPlaces() == (origin == PlaceOrigin.BUILT_IN)).forEach(merged -> merged.entry().places().ifPresent(places -> {
            List<Place> real = origin == PlaceOrigin.PACK ? places : places.stream().filter(place -> isThere(place, world)).toList();
            if (places.isEmpty()) out.accept(merged.entry().entity(), null);
            real.forEach(place -> out.accept(merged.entry().entity(), place));
        })));
    }

    private static boolean isThere(Place place, WorldPlaces world) {
        return place.type() != Place.Kind.STRUCTURE || world.dimensionOf(place.id().orElseThrow()).isPresent();
    }

    /** Some structures are built by code, and so are their spawners: nobody finds the cave spiders of a mineshaft in a file of the game. */
    private static PlaceSource more(WorldPlaces world) {
        return source(PlaceOrigin.FOUND, out -> EntryFiles.all().forEach(merged -> merged.entry().morePlaces().stream().filter(place -> isThere(place, world)).forEach(place -> out.accept(merged.entry().entity(), place))));
    }

    private static PlaceSource templates(Map<ResourceLocation, Set<ResourceLocation>> templates, WorldPlaces world) {
        return source(PlaceOrigin.FOUND, out -> templates.forEach((mob, structures) -> structures.stream().sorted().forEach(structure -> world.dimensionOf(structure)
                .ifPresent(dimension -> out.accept(mob, new Place(Place.Kind.STRUCTURE, Optional.of(structure), Optional.of(dimension)))))));
    }
}
