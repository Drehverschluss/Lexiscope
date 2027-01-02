package com.drehverschluss.lexiscope.client.ui;

import com.drehverschluss.lexiscope.client.style.StyleColor;
import java.util.List;

/** Small pictures made of dots, in the colors of the style. */
public enum Pictures {
    /** A place on a map. */
    PIN(List.of(" ##### ", "#######", "### ###", "### ###", "#######", " ##### ", "  ###  ", "  ###  ", "   #   ")),
    /** To the next one. */
    NEXT(List.of("#   ", "##  ", "### ", "####", "### ", "##  ", "#   ")),
    /** Somebody nobody knows yet. */
    QUESTION(List.of("  #####  ", " ####### ", "#########", "#### ####", "###   ###", "     ####", "    #### ", "   ####  ", "   ###   ", "    #    ", "         ", "         ", "   ###   ", "   ###   ", "   ###   "));

    private final List<String> dots;

    Pictures(List<String> dots) {
        this.dots = dots;
    }

    /** @param dot pixels for each dot */
    public int width(int dot) {
        return dots.getFirst().length() * dot;
    }

    public int height(int dot) {
        return dots.size() * dot;
    }

    public void draw(Canvas canvas, int x, int y, int dot, StyleColor color) {
        for (int row = 0; row < dots.size(); row++) {
            String line = dots.get(row);
            for (int from = line.indexOf('#'); from >= 0; ) {
                int to = from;
                while (to < line.length() && line.charAt(to) == '#') to++;
                canvas.fill(x + from * dot, y + row * dot, (to - from) * dot, dot, color);
                from = line.indexOf('#', to);
            }
        }
    }
}
