package com.drehverschluss.lexiscope.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * A bookmark at the left edge of the inventory that opens the window of a mod. Below the mouse it slides out to the left and shows the name.
 *
 * <p>All my mods have a copy of this class, and none of them knows another one. They get along by this rule, which every mod can follow:
 * <ul>
 * <li>A bookmark is a widget of the screen ({@code screen.children()}), and its class is called {@code InventoryBookmark}, in whatever package.
 * <li>They are sorted by the full name of their class. Each one looks for its own place: it starts at the height from its settings and goes down until it is below all visible
 * ones that come before it in this order. It does not care about the ones behind it, they care about it.
 * <li>The right edge of a bookmark is always the left edge of the inventory window, so only the height matters.
 * <li>Lists of other mods only keep away from the closed bookmark, see {@link #areas}. It slides out as far as there is room beside them, see {@link #beside}.
 * </ul>
 * Small buttons of other mods beside the window are left alone in the same way. Only knows vanilla and nothing about the mod it belongs to.
 */
public final class InventoryBookmark extends AbstractWidget {
    public static final int WIDTH = 30, HEIGHT = 28;
    /** The usual height below the upper edge of the window, and the largest one that still lies beside the survival inventory. */
    public static final int TOP = 7, LOWEST = 138;
    /** Between two bookmarks, left of the icon, behind the name, and between an open one and a list. */
    private static final int GAP = 4, PAD = 3, BEHIND = 5, APART = 2;
    private static final int ICON = 24;
    /** There is a picture of the icon in each of these sizes. The first one that fits without a rest is used, so every dot is a whole number of pixels: 48 at GUI scale 2, 4 and 6, 72 at 3, 120 at 5, 24 at 1. */
    private static final int USUAL = 48;
    private static final int[] SIZES = {USUAL, 72, 120, 24};
    /** Milliseconds to slide out. */
    private static final float SLIDE = 110;
    /** Buttons of other mods may reach so far into the window and still count as beside it. */
    private static final int EDGE = 4;
    private static final String NAME = InventoryBookmark.class.getSimpleName();
    private static final List<ToIntFunction<ScreenRectangle>> LISTS = new CopyOnWriteArrayList<>();

    /**
     * @param name what stands on it
     * @param icon a texture of 48 x 48 ({@code bookmark.png}), and beside it the same picture in the other sizes ({@code bookmark_24.png}, {@code _72} and {@code _120}): without a background,
     *             only what the icon of the mod is about
     * @param color the own color of the mod, without alpha. Light text has to be readable on it
     */
    public record Look(Component name, ResourceLocation icon, int color) {}

    private final Screen screen;
    private final Look look;
    private final BooleanSupplier wanted;
    private final IntSupplier height;
    private final Runnable open;
    /** The left edge of the inventory window. */
    private int edge;
    /** 0 for closed, 1 for open. */
    private float slide;
    private long drawn;
    /** The mouse button that was pressed here and does nothing, -1 for none. */
    private int swallowed = -1;

    /**
     * @param wanted asked for every picture, for example if the player has turned it off
     * @param height how far below the upper edge of the window
     */
    public InventoryBookmark(Screen screen, Look look, BooleanSupplier wanted, IntSupplier height, Runnable open) {
        super(0, 0, WIDTH, HEIGHT, look.name);
        this.screen = screen;
        this.look = look;
        this.wanted = wanted;
        this.height = height;
        this.open = open;
        visible = false;
    }

    // ------------------------------------------------------------ the place

    /** When the screen is built and before every picture: the window can move, and others come and go. @param window the inventory without anything beside it */
    public void update(ScreenRectangle window) {
        edge = window.left();
        int y = wanted.getAsBoolean() && !isCovered(window) ? free(window.top() + Mth.clamp(height.getAsInt(), 0, Math.max(0, window.height() - HEIGHT))) : -1;
        visible = y >= 0;
        if (!visible) {
            slide = 0;
            setFocused(false);
        }
        setY(Math.max(0, y));
        place();
    }

    /** The recipe book lies where the bookmark would be. Every other window there also pushes the inventory to the right. */
    private boolean isCovered(ScreenRectangle window) {
        return screen instanceof RecipeUpdateListener book && book.getRecipeBookComponent().isVisible() || window.left() > (screen.width - window.width() + 1) / 2;
    }

    /** @return the first place from there on where nothing is, -1 if there is none on the whole screen */
    private int free(int from) {
        List<AbstractWidget> taken = screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast).filter(this::isInFront).toList();
        int y = below(from, taken);
        if (y < 0) y = below(0, taken);
        return y;
    }

    private int below(int y, List<AbstractWidget> taken) {
        for (boolean moved = true; moved; ) {
            moved = false;
            for (AbstractWidget one : taken) {
                if (one.getY() >= y + HEIGHT + GAP || y >= one.getBottom() + GAP) continue;
                y = one.getBottom() + GAP;
                moved = true;
            }
        }
        return y + HEIGHT <= screen.height ? y : -1;
    }

    private boolean isInFront(AbstractWidget other) {
        if (other == this || !other.visible) return false;
        if (other.getClass().getSimpleName().equals(NAME)) return other.getClass().getName().compareTo(getClass().getName()) < 0;
        return other.getRight() <= edge + EDGE && other.getRight() > edge - WIDTH;
    }

    /** How far the name may slide out: to the edge of the screen, or to a list that lies there. What does not fit is cut off. */
    private int room() {
        ScreenRectangle left = new ScreenRectangle(0, getY(), Math.max(0, edge - WIDTH), HEIGHT);
        int room = left.width();
        for (ToIntFunction<ScreenRectangle> list : LISTS) {
            try {
                int end = list.applyAsInt(left);
                if (end > 0) room = Math.min(room, left.right() - end - APART);
            } catch (RuntimeException | LinkageError e) {
                LISTS.remove(list);
                LogUtils.getLogger().error("A bookmark at the inventory can't ask where the list of another mod is, and will not do it again", e);
            }
        }
        return Math.max(0, room);
    }

    private void place() {
        setWidth(slide == 0 ? WIDTH : WIDTH + Math.round(Math.min(room(), Minecraft.getInstance().font.width(look.name) + BEHIND) * slide));
        setX(edge - getWidth());
    }

    /**
     * For a list of another mod that can lie left of the inventory. Only asked while a bookmark is open.
     *
     * @param list gets the strip left of the bookmark, and says where the last thing it shows there ends. 0 for nothing
     */
    public static void beside(ToIntFunction<ScreenRectangle> list) {
        LISTS.add(list);
    }

    /** For mods that put lists beside the inventory. Always as large as the closed bookmark, so that nothing moves when it slides out. Empty if there is none. */
    public static List<Rect2i> areas(Screen screen) {
        return screen.children().stream().filter(child -> child instanceof InventoryBookmark own && own.visible).map(child -> {
            InventoryBookmark own = (InventoryBookmark) child;
            return new Rect2i(own.edge - WIDTH, own.getY(), WIDTH, HEIGHT);
        }).toList();
    }

    // ------------------------------------------------------------ drawing

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        // After a click it still has the focus, that only counts for the keyboard.
        boolean isOut = isHovered() || isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
        slide = Mth.clamp(slide + (isOut ? 1 : -1) * Math.min(now - drawn, 50) / SLIDE, 0, 1);
        drawn = now;
        place();
        draw(graphics, Minecraft.getInstance().font, look, getX(), getY(), getWidth(), isOut);
    }

    /** Also for a preview in the settings. It has no right border, there it goes on below the window. */
    public static void draw(GuiGraphics graphics, Font font, Look look, int x, int y, int width, boolean isLight) {
        int right = x + width, bottom = y + HEIGHT, color = isLight ? mix(look.color, 0xFFFFFF, 0.06F) : look.color, light = mix(color, 0xFFFFFF, 0.3F), dark = mix(color, 0, 0.35F);
        graphics.fill(x + 1, y, right, bottom, 0xFF000000);
        graphics.fill(x, y + 1, x + 1, bottom - 1, 0xFF000000);
        graphics.fill(x + 1, y + 1, right, bottom - 1, 0xFF000000 | color);
        graphics.fill(x + 1, y + 1, right, y + 2, 0xFF000000 | light);
        graphics.fill(x + 1, y + 2, x + 2, bottom - 2, 0xFF000000 | light);
        graphics.fill(x + 1, bottom - 2, right, bottom - 1, 0xFF000000 | dark);
        // The window throws a shadow on it.
        graphics.fill(right - 1, y + 1, right, bottom - 1, 0x60000000);
        graphics.fill(right - 2, y + 1, right - 1, bottom - 1, 0x28000000);
        ResourceLocation icon = icon(look, (int) Math.round(ICON * Minecraft.getInstance().getWindow().getGuiScale() * graphics.pose().last().pose().m00()));
        Minecraft.getInstance().getTextureManager().getTexture(icon).setFilter(false, false);
        // Some of the pictures have soft edges.
        RenderSystem.enableBlend();
        graphics.blit(icon, x + PAD, y + (HEIGHT - ICON) / 2, ICON, ICON, 0, 0, 1, 1, 1, 1);
        RenderSystem.disableBlend();
        if (width <= WIDTH) return;
        graphics.enableScissor(x + WIDTH, y, right - 1, bottom);
        graphics.drawString(font, look.name, x + WIDTH, y + (HEIGHT - font.lineHeight) / 2 + 1, 0xFFFFFFFF);
        graphics.disableScissor();
    }

    /** @param pixels of the window, for each side */
    private static ResourceLocation icon(Look look, int pixels) {
        for (int size : SIZES) if (pixels % size == 0) return size == USUAL ? look.icon : look.icon.withPath(path -> path.replace(".png", "_" + size + ".png"));
        return look.icon;
    }

    private static int mix(int from, int to, float share) {
        int mixed = 0;
        for (int shift = 0; shift <= 16; shift += 8) mixed |= Math.round(Mth.lerp(share, from >> shift & 255, to >> shift & 255)) << shift;
        return mixed;
    }

    // ------------------------------------------------------------ mouse and keys

    @Override
    public void onClick(double mouseX, double mouseY) {
        open.run();
    }

    /** The other mouse buttons do nothing here. Without this they would reach the inventory and drop what is at the mouse. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (!isMouseOver(mouseX, mouseY)) return false;
        swallowed = button;
        return true;
    }

    /** Before the screen hears that a mouse button was let go. @return true if it must not hear it, because the button was pressed here */
    public boolean swallows(int button) {
        if (swallowed != button) return false;
        swallowed = -1;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible || !isFocused() || !CommonInputs.selected(keyCode)) return false;
        playDownSound(Minecraft.getInstance().getSoundManager());
        open.run();
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }

    /** The bookmark of this mod on a screen. */
    @Nullable
    public static InventoryBookmark on(Screen screen) {
        for (var child : screen.children()) if (child instanceof InventoryBookmark own) return own;
        return null;
    }
}
