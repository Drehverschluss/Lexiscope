package com.drehverschluss.lexiscope;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Readable names for things without a text in a language file. */
public final class Names {
    private Names() {}

    /** What some mods write behind their name: "1.21.1", "v2.3.0-beta" or "(NeoForge)". A single number can belong to the name. */
    private static final Pattern VERSION = Pattern.compile("[\\s_-]+[\\[(]?(?:(?:mc|v)?\\d+(?:\\.\\d+)+\\S*|(?:neo)?forge)[\\])]?$", Pattern.CASE_INSENSITIVE);

    /** The name of a mod without a version at its end. */
    public static String withoutVersion(String name) {
        String shorter = name.strip();
        for (String before = ""; !before.equals(shorter); ) {
            before = shorter;
            shorter = VERSION.matcher(shorter).replaceFirst("");
        }
        return shorter.isEmpty() ? name : shorter;
    }

    /** "ender_dragon" becomes "Ender Dragon". */
    public static String readable(String id) {
        return Arrays.stream(id.split("[_/]")).filter(word -> !word.isEmpty()).map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1)).collect(Collectors.joining(" "));
    }
}
