package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.scan.ScannerMod.Find;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** Which of several discovered structures "Show on map" opens next. Remembers what it has shown for the entry that is open. Without client classes, so that the fixed tests can use it. */
public final class MapStops {
    public enum Kind {
        /** There is no button: without a map, or for a mob without a structure. */
        NONE,
        NOT_FOUND,
        /** Only discovered in another dimension. */
        ELSEWHERE,
        SHOW
    }

    /**
     * @param dimension only for {@link Kind#ELSEWHERE}
     * @param next only for {@link Kind#SHOW}, as well as {@code number} of {@code count}
     */
    public record State(Kind kind, Optional<ResourceLocation> dimension, Optional<Find> next, int number, int count) {
        private static State of(Kind kind) {
            return new State(kind, Optional.empty(), Optional.empty(), 0, 0);
        }
    }

    /** The places that were shown already. A check mark the player sets on the map in between changes the order, but nothing comes twice or not at all. */
    private final Set<BlockPos> shown = new HashSet<>();
    private int entry = -1;

    /**
     * @param entry its number in the list, for another one everything begins again
     * @param finds empty if there is nothing to show on a map
     */
    public State state(int entry, Optional<List<Find>> finds, ResourceLocation dimension, BlockPos player) {
        if (this.entry != entry) {
            this.entry = entry;
            shown.clear();
        }
        if (finds.isEmpty()) return State.of(Kind.NONE);
        if (finds.get().isEmpty()) return State.of(Kind.NOT_FOUND);
        // First the next one that is not done yet.
        List<Find> here = finds.get().stream().filter(find -> find.dimension().equals(dimension)).sorted(Comparator.comparing(Find::done).thenComparingDouble(find -> distance(find.pos(), player))).toList();
        if (here.isEmpty()) return new State(Kind.ELSEWHERE, Optional.of(finds.get().getFirst().dimension()), Optional.empty(), 0, 0);
        List<Find> left = here.stream().filter(find -> !shown.contains(find.pos())).toList();
        if (left.isEmpty()) {
            shown.clear();
            left = here;
        }
        return new State(Kind.SHOW, Optional.empty(), Optional.of(left.getFirst()), here.size() - left.size() + 1, here.size());
    }

    /** On a map the height does not matter. */
    private static double distance(BlockPos one, BlockPos other) {
        return Math.hypot(one.getX() - other.getX(), one.getZ() - other.getZ());
    }

    public void show(Find find) {
        shown.add(find.pos());
    }
}
