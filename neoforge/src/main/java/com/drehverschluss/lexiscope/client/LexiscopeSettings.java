package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.LexiscopeClientConfig;
import com.drehverschluss.lexiscope.LexiscopeNeoForgeClient;
import com.drehverschluss.lexiscope.LexiscopeServerConfig;
import com.drehverschluss.lexiscope.LexiscopeServerConfig.BossUnlocking;
import com.drehverschluss.lexiscope.client.config.CardRow;
import com.drehverschluss.lexiscope.client.config.ChoiceRow;
import com.drehverschluss.lexiscope.client.config.NoteRow;
import com.drehverschluss.lexiscope.client.config.PictureRow;
import com.drehverschluss.lexiscope.client.config.Row;
import com.drehverschluss.lexiscope.client.config.Section;
import com.drehverschluss.lexiscope.client.config.Setting;
import com.drehverschluss.lexiscope.client.config.SettingsScreen;
import com.drehverschluss.lexiscope.client.config.SliderRow;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StylePreview;
import com.drehverschluss.lexiscope.client.style.Styles;
import com.drehverschluss.lexiscope.client.ui.InventoryBookmark;
import com.drehverschluss.lexiscope.scan.Scanners;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.EnumValue;

/**
 * All settings of Lexiscope, in the mod list and behind the button for the style: both config files with every value. The ones of the server can only be changed in an own world
 * that is not open to others. With Gearscope its style counts for both, then the choices here wait until it is gone.
 */
public final class LexiscopeSettings extends SettingsScreen {
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/icon.png"), INVENTORY = ResourceLocation.withDefaultNamespace("textures/gui/container/inventory.png");
    private static final int INVENTORY_WIDTH = 176, INVENTORY_HEIGHT = 166, PREVIEW_HEIGHT = 122, PREVIEW_GAP = 3;
    private static final Runnable SAVE_CLIENT = LexiscopeClientConfig.SPEC::save, SAVE_SERVER = LexiscopeServerConfig.SPEC::save;

    @Nullable
    private final Screen parent;
    private final List<Style> styles = Styles.all();

    public LexiscopeSettings(@Nullable Screen parent) {
        super(text("title"), ICON, text("defaults"), List.of(style(), screen(), bookmark(), unlocking()));
        this.parent = parent;
    }

    /** From Lexiscope back to the same page. */
    @Override
    protected void returnToParent() {
        minecraft.setScreen(parent);
    }

    /** Behind the codex the game goes on. */
    @Override
    public boolean isPauseScreen() {
        return parent == null || parent.isPauseScreen();
    }

    /** Resource packs were reloaded, the cards are others now. Everything that was changed is saved already. */
    @Override
    public void tick() {
        if (!Styles.all().equals(styles)) minecraft.setScreen(new LexiscopeSettings(parent));
        else super.tick();
    }

    // ------------------------------------------------------------ sections

    private static Section style() {
        List<CardRow.Card<String>> cards = Styles.all().stream().map(style -> new CardRow.Card<>(style.id().toString(), style.name(), style.description(),
                (graphics, x, y, width, height) -> StylePreview.draw(graphics, style, x, y, width, height))).toList();
        return new Section(text("style"), new NoteRow(() -> withGearscope("style")),
                // A style of a resource pack can be gone, and Gearscope can have another one.
                new CardRow<>(own("style.active", LexiscopeClientConfig.STYLE, "style"), cards, chosen -> Styles.active().id().toString()),
                ChoiceRow.onOff(own("style.button", LexiscopeClientConfig.SHOW_STYLE_BUTTON, "style")));
    }

    private static Section screen() {
        return new Section(text("screen"),
                ChoiceRow.onOff(own("screen.auto_scale", LexiscopeClientConfig.AUTO_SCALE, "auto_scale")),
                ChoiceRow.onOff(own("screen.messages", LexiscopeClientConfig.UNLOCK_MESSAGES, null)));
    }

    private static Section bookmark() {
        BooleanValue show = LexiscopeClientConfig.SHOW_BOOKMARK;
        Setting<Double> height = setting("bookmark.height", LexiscopeClientConfig.BOOKMARK_HEIGHT, SAVE_CLIENT, Integer::doubleValue, number -> (int) Math.round(number))
                .deniedWhile(() -> withGearscope("bookmark")).lockedWhile(() -> show.get() ? null : text("locked.bookmark_off"));
        return new Section(text("bookmark"), new NoteRow(() -> withGearscope("bookmark")),
                ChoiceRow.onOff(own("bookmark.show", show, "bookmark")),
                new SliderRow(height, 0, InventoryBookmark.LOWEST, 1, number -> Component.literal(String.valueOf(Math.round(number)))),
                new PictureRow(() -> Mth.ceil(INVENTORY_HEIGHT * previewScale()) + 2 * PREVIEW_GAP, LexiscopeSettings::inventory));
    }

    private static Section unlocking() {
        return new Section(text("unlocking"), new NoteRow(LexiscopeSettings::whyNotServer),
                choice("unlocking.mobs", server("unlocking.mobs", LexiscopeServerConfig.MOBS), LexiscopeServerConfig.Unlocking.values()),
                choice("unlocking.bosses", server("unlocking.bosses", LexiscopeServerConfig.BOSSES).lockedWhile(LexiscopeSettings::whyNoScanners), BossUnlocking.values()));
    }

    // ------------------------------------------------------------ rows

    private static Component text(String key, Object... values) {
        return Component.translatable("lexiscope.config." + key, values);
    }

    private static <T, S> Setting<S> setting(String key, ConfigValue<T> value, Runnable saver, Function<T, S> shown, Function<S, T> stored) {
        return new Setting<>(text(key), text(key + ".summary"), text(key + ".details"), () -> shown.apply(value.get()), one -> value.set(stored.apply(one)), saver, shown.apply(value.getDefault()));
    }

    /** @param withGearscope why it waits while Gearscope is there, null if it does not */
    private static <T> Setting<T> own(String key, ConfigValue<T> value, @Nullable String withGearscope) {
        Setting<T> setting = setting(key, value, SAVE_CLIENT, one -> one, one -> one);
        // Denied, so that "Defaults" leaves alone what the player has chosen for the time without Gearscope.
        return withGearscope == null ? setting : setting.deniedWhile(() -> withGearscope(withGearscope));
    }

    private static <E extends Enum<E>> Setting<E> server(String key, EnumValue<E> value) {
        return new Setting<>(text(key), text(key + ".summary"), text(key + ".details"), () -> LexiscopeServerConfig.SPEC.isLoaded() ? value.get() : value.getDefault(), value::set, SAVE_SERVER, value.getDefault())
                .deniedWhile(LexiscopeSettings::whyNotServer);
    }

    private static <E extends Enum<E>> Row choice(String key, Setting<E> setting, E[] values) {
        return new ChoiceRow<>(setting, List.of(values), value -> knowsServer() ? text(key + "." + value.name().toLowerCase(Locale.ROOT)) : Component.literal("-"));
    }

    /** So that one pixel of the picture is a whole number of pixels of the window. */
    private static float previewScale() {
        int pixels = (int) Minecraft.getInstance().getWindow().getGuiScale();
        return Math.max(1, Mth.floor(PREVIEW_HEIGHT / (float) INVENTORY_HEIGHT * pixels)) / (float) pixels;
    }

    /** The inventory with the bookmark. */
    private static void inventory(GuiGraphics graphics, int x, int y, int width, int height) {
        float scale = previewScale();
        graphics.pose().pushPose();
        graphics.pose().translate(x + Math.round((width - INVENTORY_WIDTH * scale) / 2), y + PREVIEW_GAP, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.blit(INVENTORY, 0, 0, 0, 0, INVENTORY_WIDTH, INVENTORY_HEIGHT);
        if (LexiscopeClientConfig.SHOW_BOOKMARK.get() && !Partner.isThere()) InventoryBookmark.draw(graphics, Minecraft.getInstance().font, LexiscopeNeoForgeClient.BOOKMARK, -InventoryBookmark.WIDTH, LexiscopeClientConfig.BOOKMARK_HEIGHT.get(), InventoryBookmark.WIDTH, false);
        graphics.pose().popPose();
    }

    // ------------------------------------------------------------ what can be changed

    @Nullable
    private static Component withGearscope(String what) {
        return Partner.isThere() ? text("gearscope." + what) : null;
    }

    private static boolean isInWorld() {
        return Minecraft.getInstance().level != null;
    }

    /** On the server of somebody else, or in the world of somebody else in the same network. */
    private static boolean isOnServer() {
        return isInWorld() && !Minecraft.getInstance().hasSingleplayerServer();
    }

    /** Without a world nobody knows the values, and a server without Lexiscope has none. */
    private static boolean knowsServer() {
        return isInWorld() && LexiscopeServerConfig.SPEC.isLoaded() && ClientCodex.state() != ClientCodex.State.NOT_ON_SERVER;
    }

    /** Null if this player can change the settings of the server right now. */
    @Nullable
    private static Component whyNotServer() {
        if (!isInWorld()) return text("locked.no_world");
        if (isOnServer()) return text(knowsServer() ? "locked.server" : "locked.not_on_server");
        return Minecraft.getInstance().getSingleplayerServer().isPublished() ? text("locked.lan") : null;
    }

    /** In the own world the scanners of the server are the ones of this game. */
    @Nullable
    private static Component whyNoScanners() {
        return !isInWorld() || isOnServer() || Scanners.wereActive() ? null : text(Scanners.isThere() ? "locked.scanners_off" : "locked.no_journeyscope");
    }
}
