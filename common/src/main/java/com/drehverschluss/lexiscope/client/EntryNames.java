package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Names;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import net.minecraft.locale.Language;

/** Some mods have several mobs with the same name, like the raiders of MineColonies and the ones in its camps. Their ids tell them apart: "Amazon" and "Amazon (Camp)". Without client classes. */
public final class EntryNames {
    /** In a language file: another word for what is in an id, {@code lexiscope.variant.camp}. */
    private static final String WORD = "lexiscope.variant.";

    private static List<Line> of = List.of();
    private static Map<Integer, String> known = Map.of();

    private EntryNames() {}

    /** The language can be another one now. */
    public static void forget() {
        of = List.of();
        known = Map.of();
    }

    /** What has to stand behind the name of this entry, empty for nearly all of them. @param names the name without anything behind it */
    static String behind(Line entry, Function<Line, String> names) {
        if (of != ClientCodex.lines()) {
            known = find(ClientCodex.lines(), names);
            of = ClientCodex.lines();
        }
        return known.getOrDefault(entry.key(), "");
    }

    /** Only mobs of the same mod. Two mods that both have a "Mummy" are told apart by the name of the mod. */
    static Map<Integer, String> find(List<Line> lines, Function<Line, String> names) {
        Map<List<String>, List<Line>> same = new LinkedHashMap<>();
        for (Line line : lines) if (!line.isHidden() && line.special().isEmpty()) same.computeIfAbsent(List.of(line.modName(), names.apply(line)), key -> new ArrayList<>()).add(line);
        Map<Integer, String> all = new HashMap<>();
        same.values().stream().filter(group -> group.size() > 1).forEach(group -> {
            List<String> words = words(group.stream().map(line -> line.id().getPath()).toList());
            for (int i = 0; i < group.size(); i++) if (!words.get(i).isEmpty()) all.put(group.get(i).key(), " (" + words.get(i) + ")");
        });
        return all;
    }

    /** For each id what it has and the others don't. One of them may have nothing, all others are different. */
    public static List<String> words(List<String> ids) {
        String shortest = ids.stream().min(Comparator.comparingInt(String::length)).orElse("");
        Set<String> common = new HashSet<>(List.of(shortest.split("_")));
        ids.forEach(id -> common.retainAll(Arrays.asList(id.split("_"))));
        boolean isInside = ids.stream().allMatch(id -> id.contains(shortest));
        List<String> words = ids.stream().map(id -> word(isInside ? id.replaceFirst(Pattern.quote(shortest), "_")
                : String.join("_", Arrays.stream(id.split("_")).filter(part -> !common.contains(part)).toList()))).toList();
        return new HashSet<>(words).size() == words.size() ? words : ids.stream().map(EntryNames::word).toList();
    }

    private static String word(String id) {
        String plain = id.replaceAll("_+", "_").replaceAll("^_|_$", "");
        return plain.isEmpty() ? "" : Language.getInstance().getOrDefault(WORD + plain, Names.readable(plain));
    }
}
