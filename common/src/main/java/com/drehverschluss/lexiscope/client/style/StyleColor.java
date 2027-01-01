package com.drehverschluss.lexiscope.client.style;

import java.util.Locale;

/** Every color of the screen. The key in a style file is the name in lower case, the values only stand in the files. */
public enum StyleColor {
    /** Buttons and rows of the list. */
    BUTTON_FILL, BUTTON_BORDER, BUTTON_TEXT, BUTTON_HOVER_FILL,
    /** The chosen button or row. */
    SELECTED_FILL, SELECTED_BORDER, SELECTED_TEXT,
    /** Text straight on the background: the bars left and right of the model, and the leather around the list. */
    PANEL_HEAD, PANEL_TEXT, PANEL_NOTE, LEATHER_HEAD, LEATHER_NOTE,
    SEARCH_FILL, SEARCH_BORDER, SEARCH_TEXT, SEARCH_HINT, SEARCH_MARKED,
    /** The box in front of a boss. */
    BOX_FILL, BOX_BORDER, BOX_CHECK, BOX_FILL_SELECTED, BOX_BORDER_SELECTED, BOX_CHECK_SELECTED,
    ROW_TIER, ROW_TIER_SELECTED, ROW_NEW, ROW_NEW_SELECTED,
    SCROLLBAR_TRACK, SCROLLBAR_THUMB,
    /** The scroll on the right. */
    PAGE_TEXT, PAGE_BODY, PAGE_NOTE, PAGE_TIER, PAGE_SCROLLBAR_TRACK, PAGE_SCROLLBAR_THUMB,
    TAB_FILL, TAB_BORDER, TAB_TEXT, TAB_SELECTED_FILL, TAB_SELECTED_TEXT,
    /** Instead of a model that can't be drawn. */
    NO_MODEL_FILL, NO_MODEL_BORDER, NO_MODEL_TEXT;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
