package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.network.MobDrops;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Twelve records that only come one at a time and are all called "Music Disc" are one line for a reader. Without client classes, so that the fixed tests can use it. */
public final class DropGroups {
    private DropGroups() {}

    /** @param which places in {@code lines} @return the same places, those that belong together in one list. The order stays */
    public static List<List<Integer>> of(List<MobDrops.Line> lines, List<Integer> which) {
        Map<Object, List<Integer>> groups = new LinkedHashMap<>();
        for (int i : which) {
            MobDrops.Line line = lines.get(i);
            groups.computeIfAbsent(line.pool() == 0 ? i : Map.entry(line.pool(), line.item().getHoverName().getString()), key -> new ArrayList<>()).add(i);
        }
        return List.copyOf(groups.values());
    }
}
