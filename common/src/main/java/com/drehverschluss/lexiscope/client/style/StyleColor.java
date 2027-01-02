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
    /** In place of the list: many items, and lines with the id of something below its name. */
    GRID_FILL, GRID_BORDER, GRID_HOVER_FILL, GRID_TEXT, LEATHER_TEXT, LEATHER_ID, LEATHER_LINE, LEATHER_GOOD, LEATHER_BAD,
    PROBLEM_FILL, PROBLEM_BORDER, PROBLEM_TEXT, PROBLEM_ID,
    /** The scroll on the right. */
    PAGE_TEXT, PAGE_BODY, PAGE_NOTE, PAGE_FAINT, PAGE_FADE, PAGE_TIER, PAGE_LINE, PAGE_SELECTED_FILL, PAGE_HOVER_FILL, PAGE_ID, PAGE_ID_BAD, PAGE_DONE, PAGE_WAITING, PAGE_SCROLLBAR_TRACK, PAGE_SCROLLBAR_THUMB,
    TAB_FILL, TAB_BORDER, TAB_TEXT, TAB_SELECTED_FILL, TAB_SELECTED_TEXT, TAB_HOVER_FILL, TAB_DOT, TAB_DOT_BORDER,
    /** The small button for loot tables. */
    TABLES_FILL, TABLES_BORDER, TABLES_HOVER_FILL, TABLES_SELECTED_FILL,
    /** The button that opens the map, the same one when it can't, and the small pin in the list. */
    MAP_FILL, MAP_HOVER_FILL, MAP_BORDER, MAP_LINE, MAP_TEXT, MAP_PIN, MAP_OFF_FILL, MAP_OFF_BORDER, MAP_OFF_TEXT, ROW_PIN, ROW_PIN_SELECTED,
    /** The button that opens the quest book. */
    QUEST_FILL, QUEST_HOVER_FILL, QUEST_BORDER, QUEST_TEXT,
    /** Instead of a model that can't be drawn, and of one the player has not found yet. */
    NO_MODEL_FILL, NO_MODEL_BORDER, NO_MODEL_TEXT, UNKNOWN_MODEL;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
