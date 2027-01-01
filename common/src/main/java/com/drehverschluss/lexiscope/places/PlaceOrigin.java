package com.drehverschluss.lexiscope.places;

/** Who knows where a mob can be found. The first one that says something counts. */
public enum PlaceOrigin {
    /** A file of a data pack. */
    PACK,
    /** A file of Lexiscope itself. */
    BUILT_IN,
    /** The spawn lists of biomes and structures, and the building parts of structures. */
    FOUND,
    /** The structure a boss stood in when somebody met it for the first time. */
    LEARNED
}
