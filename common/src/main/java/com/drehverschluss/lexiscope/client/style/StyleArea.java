package com.drehverschluss.lexiscope.client.style;

import java.util.Locale;

/** The parts of the screen, in a style file {@code [left, top, width, height]} in pixels of the background picture. */
public enum StyleArea {
    /** Buttons for tiers or dimensions. */
    FILTER,
    /** The model never leaves it. */
    MODEL,
    /** Kills, deaths, best try. */
    NUMBERS,
    /** Count, search and switch above the list. */
    HEADER,
    LIST,
    /** The scroll on the right. */
    PAGE,
    /** The small button for choosing a style. */
    STYLE_BUTTON;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
