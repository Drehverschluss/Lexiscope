package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ItemNames;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.client.ui.Scroller;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** What lies below the model in place of the list of bosses, until somebody goes back. */
abstract class Panel {
    /** Which row of the page it belongs to, the same row is marked there. */
    final String key;
    Scroller scroller = new Scroller();

    Panel(String key) {
        this.key = key;
    }

    /**
     * @param head one line for the title, next to the button that leads back
     * @param foot one line below everything else
     */
    abstract void draw(Canvas canvas, Canvas.Rect head, Canvas.Rect body, Canvas.Rect foot);

    /** @return the place right of the title */
    static int title(Canvas canvas, Canvas.Rect head, String title, String note, int right) {
        int y = head.y() + (head.height() - canvas.text.capitals()) / 2, gap = canvas.size(12);
        // Hardly any room: the marked row on the page says the same.
        String fitting = right - head.x() < canvas.size(60) ? "" : canvas.fit(title, right - head.x(), canvas.text);
        canvas.text(fitting, head.x(), y, canvas.text, StyleColor.LEATHER_HEAD);
        int x = head.x() + canvas.width(fitting, canvas.text) + gap;
        if (!note.isEmpty() && canvas.fits(note, right - x, canvas.text)) canvas.text(note, x, y, canvas.text, StyleColor.LEATHER_NOTE);
        return x;
    }

    /** The name of an item, or what tells it apart from others with the same name. */
    static String name(ItemStack item) {
        return ItemNames.of(item, Item.TooltipContext.of(Minecraft.getInstance().level));
    }

    /** The left text stays whole, the right one gets what is left. */
    static void foot(Canvas canvas, Canvas.Rect foot, String left, StyleColor color, String right) {
        int y = foot.y() + (foot.height() - canvas.text.capitals()) / 2;
        String first = canvas.fit(left, foot.width(), canvas.text);
        canvas.text(first, foot.x(), y, canvas.text, color);
        int room = foot.width() - (first.isEmpty() ? 0 : canvas.width(first, canvas.text) + canvas.size(20));
        if (room <= canvas.size(60)) return;
        String second = canvas.fit(right, room, canvas.text);
        canvas.textRight(second, foot.right(), y, canvas.text, StyleColor.LEATHER_NOTE);
        if (!second.equals(right)) canvas.tip(new Canvas.Rect(foot.right() - room, foot.y(), room, foot.height()), List.of(Component.literal(right)));
    }
}
