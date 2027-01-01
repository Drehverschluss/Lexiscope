package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.network.MobDrops;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Twelve records that only come one at a time and are all called "Music Disc" are one line for a reader, and so is all the armor a zombie may wear. Without client
 * classes, so that the fixed tests can use it.
 */
public final class DropGroups {
    private DropGroups() {}

    /** @param which places in {@code lines} @return the same places, those that belong together in one list. The order stays */
    public static List<List<Integer>> of(List<MobDrops.Line> lines, List<Integer> which) {
        Map<Object, List<Integer>> groups = new LinkedHashMap<>();
        for (int i : which) {
            MobDrops.Line line = lines.get(i);
            Object key = line.pool() != 0 ? Map.entry(line.pool(), line.item().getHoverName().getString()) : line.worn() == Drops.Worn.ARMOR || line.worn() == Drops.Worn.HELD ? List.of(line.worn(), line.chance(), line.why(), line.note(), line.variants()) : i;
            groups.computeIfAbsent(key, one -> new ArrayList<>()).add(i);
        }
        return List.copyOf(groups.values());
    }
}
