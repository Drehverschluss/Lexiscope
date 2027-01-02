package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.client.ui.InventoryBookmark;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.gui.widgets.Slot;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import me.shedaniel.rei.forge.REIPluginClient;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/** REI, tested with 16.0.799: keeps its lists off the bookmark at the inventory. REI finds this class by itself, without REI nobody ever loads it. */
@REIPluginClient
public final class ReiAreas implements REIClientPlugin {
    static {
        InventoryBookmark.beside(ReiAreas::end);
    }

    @Override
    public void registerExclusionZones(ExclusionZones zones) {
        add(zones, InventoryScreen.class);
        add(zones, CreativeModeInventoryScreen.class);
    }

    /** All items of its lists that lie in this strip. */
    private static int end(ScreenRectangle strip) {
        REIRuntime rei = REIRuntime.getInstance();
        if (!rei.isOverlayVisible() || rei.getOverlay().isEmpty()) return 0;
        Rectangle place = new Rectangle(strip.left(), strip.top(), strip.width(), strip.height());
        int end = 0;
        for (Slot slot : Widgets.<Slot>walk(rei.getOverlay().get().children(), child -> child instanceof Slot one && !one.getCurrentEntry().isEmpty() && one.getBounds().intersects(place))) end = Math.max(end, Math.min(strip.right(), slot.getBounds().getMaxX()));
        return end;
    }

    private static <T extends Screen> void add(ExclusionZones zones, Class<T> type) {
        zones.register(type, screen -> InventoryBookmark.areas(screen).stream().map(area -> new Rectangle(area.getX(), area.getY(), area.getWidth(), area.getHeight())).toList());
    }
}
