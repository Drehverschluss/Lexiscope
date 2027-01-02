package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.client.ui.InventoryBookmark;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.widget.Bounds;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/** EMI, tested with 1.1.24: keeps its lists off the bookmark at the inventory. EMI finds this class by itself, without EMI nobody ever loads it. */
@EmiEntrypoint
public final class EmiAreas implements EmiPlugin {
    /** Less than half an item, so none is missed. */
    private static final int STEP = 8;

    static {
        InventoryBookmark.beside(EmiAreas::end);
    }

    @Override
    public void register(EmiRegistry registry) {
        add(registry, InventoryScreen.class);
        add(registry, CreativeModeInventoryScreen.class);
    }

    /** EMI does not say where its lists are, only what lies at a place. */
    private static int end(ScreenRectangle strip) {
        // While the mouse is on a slot of the inventory the answer is always the item there.
        if (isItem(-STEP, -STEP)) return 0;
        for (int x = strip.right() - 1; x >= 0; x -= STEP) {
            for (int y = strip.top(); y < strip.bottom(); y += STEP) {
                if (!isItem(x, y)) continue;
                while (isItem(x + 1, y)) x++;
                return x + 1;
            }
        }
        return 0;
    }

    private static boolean isItem(int x, int y) {
        return !EmiApi.getHoveredStack(x, y, false).isEmpty();
    }

    private static <T extends Screen> void add(EmiRegistry registry, Class<T> type) {
        registry.addExclusionArea(type, (screen, areas) -> InventoryBookmark.areas(screen).forEach(area -> areas.accept(new Bounds(area.getX(), area.getY(), area.getWidth(), area.getHeight()))));
    }
}
