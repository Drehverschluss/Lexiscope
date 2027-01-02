package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.scan.ScannerMod.Find;
import java.util.Optional;

/** A mod with a map that can show discovered structures. Without one there is no button for it. */
public interface MapViewer {
    /** The installed one, if there is any. */
    static Optional<MapViewer> get() {
        return Optional.ofNullable(Current.viewer);
    }

    static void set(MapViewer viewer) {
        Current.viewer = viewer;
    }

    /** Opens the map on top. Closing it has to lead back to the screen that was open. @return false if it can't be shown, for example because it is in another dimension */
    boolean show(Find find);

    /** Interfaces can't keep something for themselves. */
    final class Current {
        private static MapViewer viewer;

        private Current() {}
    }
}
