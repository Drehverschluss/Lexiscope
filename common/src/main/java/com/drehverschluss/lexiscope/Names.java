package com.drehverschluss.lexiscope;

import java.util.Arrays;
import java.util.stream.Collectors;

/** Readable names for things without a text in a language file. */
public final class Names {
    private Names() {}

    /** "ender_dragon" becomes "Ender Dragon". */
    public static String readable(String id) {
        return Arrays.stream(id.split("[_/]")).filter(word -> !word.isEmpty()).map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1)).collect(Collectors.joining(" "));
    }
}
