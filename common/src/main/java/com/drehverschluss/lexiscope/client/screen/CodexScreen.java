package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.BossList;
import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.DimensionIcons;
import com.drehverschluss.lexiscope.client.GuiScaleOverride;
import com.drehverschluss.lexiscope.client.Keys;
import com.drehverschluss.lexiscope.client.ScreenMemory;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleArea;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.style.Styles;
import com.drehverschluss.lexiscope.data.MobEntry.Model;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.progress.MobProgress;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The codex: the list of bosses, the model, and the page about the selected one. It has the size and the place of Gearscope, see {@link GuiScaleOverride}. */
public final class CodexScreen extends Screen {
    private static final int ROWS = 5;
    /** More filter buttons than this can be scrolled. */
    private static final int MOST_CHOICES = 9;
    private static final Model PLAIN = new Model(1, List.of(0F, 0F), 0);
    /** Milliseconds: details that are missing or not complete yet are asked for again, and until then nothing flickers. */
    private static final long ASK_AGAIN = 1000, PATIENCE = 400;

    private enum Drag { NONE, MODEL, LIST, PAGE }

    /** Lives as long as the game. */
    @Nullable
    private static ScreenMemory memory;

    private final MobModel model = new MobModel();
    private SearchField search;

    private List<CodexList.Line> received = List.of();
    private List<Line> bosses = List.of(), shown = List.of();
    private List<BossList.Choice> choices = List.of();
    private BossList.Choice choice = new BossList.All();
    private boolean onlyUndefeated;
    @Nullable
    private Line selected;
    private long asked, selectedAt;

    private int columns = 3, firstRow, firstChoice, pageScroll, pageMost;
    private Drag drag = Drag.NONE;
    private List<Canvas.Spot> spots = List.of();
    private Canvas.Rect searchPlace = new Canvas.Rect(0, 0, 0, 0), modelPlace = searchPlace, filterPlace = searchPlace, listPlace = searchPlace, pagePlace = searchPlace, listBar = searchPlace, pageBar = searchPlace;

    public CodexScreen() {
        super(Component.translatable("lexiscope.screen.title"));
    }

    /** Another resource pack can bring other models. */
    public static void resourcesChanged() {
        MobModel.forgetSizes();
    }

    private ScreenMemory memory() {
        if (memory == null) memory = new ScreenMemory(minecraft.gameDirectory.toPath().resolve(Constants.MOD_ID).resolve("client.json"));
        return memory;
    }

    // ------------------------------------------------------------ opening and closing

    @Override
    protected void init() {
        GuiScaleOverride.apply(minecraft, Canvas.WIDTH, Canvas.HEIGHT);
        width = minecraft.getWindow().getGuiScaledWidth();
        height = minecraft.getWindow().getGuiScaledHeight();
        if (search == null) {
            search = new SearchField(font, Component.translatable("lexiscope.screen.search"));
            search.setResponder(text -> filter());
        }
        addWidget(search);
        columns = Canvas.small(scale()) < scale() ? 3 : 2;
        receive();
        showSelected();
    }

    /** The game would put the cursor into the search field. */
    @Override
    protected void setInitialFocus() {}

    @Override
    public void removed() {
        model.close();
        memory().save();
        GuiScaleOverride.restore(minecraft);
    }

    /** The server has to answer while the screen is open. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int scale() {
        return (int) minecraft.getWindow().getGuiScale();
    }

    // ------------------------------------------------------------ what is shown

    @Override
    public void tick() {
        receive();
        if (onlyUndefeated) filter();
        if (selected == null || Util.getMillis() - asked < ASK_AGAIN) return;
        if (ClientCodex.details(selected.type()).map(details -> details.places().searching()).orElse(true)) ask();
    }

    /** A new list after joining and after {@code /reload}. The selected boss stays if it is still there. */
    private void receive() {
        if (ClientCodex.lines() == received) return;
        received = ClientCodex.lines();
        bosses = BossList.sorted(received, ScreenTexts::name);
        choices = BossList.choices(bosses);
        if (!choices.contains(choice)) choice = choices.getFirst();
        memory().seen(bosses.stream().map(boss -> EntityType.getKey(boss.type())).toList());
        Optional<Line> before = selected != null ? find(selected.type()) : memory().selected().flatMap(id -> bosses.stream().filter(boss -> EntityType.getKey(boss.type()).equals(id)).findFirst());
        filter();
        select(before.orElse(bosses.isEmpty() ? null : bosses.getFirst()));
        showSelected();
    }

    private Optional<Line> find(EntityType<?> type) {
        return bosses.stream().filter(boss -> boss.type() == type).findFirst();
    }

    private void filter() {
        shown = BossList.shown(bosses, choice, search.getValue(), onlyUndefeated, ClientCodex::kills, ScreenTexts::name);
        firstRow = Mth.clamp(firstRow, 0, mostRows());
    }

    private int rows() {
        return Mth.positiveCeilDiv(shown.size(), columns);
    }

    private int mostRows() {
        return Math.max(0, rows() - ROWS);
    }

    private void select(@Nullable Line boss) {
        boolean other = boss == null || selected == null || boss.type() != selected.type();
        selected = boss;
        if (other) pageScroll = 0;
        if (boss == null) return;
        if (other) selectedAt = Util.getMillis();
        memory().select(EntityType.getKey(boss.type()));
        ask();
    }

    private void ask() {
        asked = Util.getMillis();
        ClientCodex.ask(selected.type());
    }

    private void showSelected() {
        int at = selected == null ? -1 : shown.indexOf(selected);
        if (at >= 0) firstRow = Mth.clamp(firstRow, at / columns - ROWS + 1, at / columns);
        firstRow = Mth.clamp(firstRow, 0, mostRows());
    }

    // ------------------------------------------------------------ drawing

    /** The same darkness behind the window as in Gearscope, without blur. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
    }

    private Canvas canvas(GuiGraphics graphics, double mouseX, double mouseY) {
        return new Canvas(graphics, font, Styles.active(), scale(), (width - Canvas.WIDTH) / 2, (height - Canvas.HEIGHT) / 2, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        Canvas canvas = canvas(graphics, mouseX, mouseY);
        Style style = canvas.style;
        minecraft.getTextureManager().getTexture(style.background()).setFilter(style.linear(), false);
        graphics.blit(style.background(), canvas.left, canvas.top, Canvas.WIDTH, Canvas.HEIGHT, 0, 0, style.width(), style.height(), style.width(), style.height());
        graphics.drawManaged(() -> draw(canvas));
        spots = canvas.spots;
        if (!canvas.tip().isEmpty() && drag == Drag.NONE) {
            graphics.renderTooltip(font, canvas.tip().stream().flatMap(line -> font.split(line, 200).stream()).toList(), mouseX, mouseY);
        }
    }

    private void draw(Canvas canvas) {
        canvas.begin();
        modelPlace = canvas.area(StyleArea.MODEL);
        pagePlace = canvas.area(StyleArea.PAGE);
        if (ClientCodex.state() != ClientCodex.State.READY) message(canvas);
        else {
            filterButtons(canvas);
            header(canvas);
            list(canvas);
            if (selected != null) {
                numbers(canvas);
                page(canvas);
                model.draw(canvas, selected.type(), selected.model().orElse(PLAIN));
            }
        }
        canvas.end();
    }

    /** Instead of everything else. */
    private void message(Canvas canvas) {
        boolean missing = ClientCodex.state() == ClientCodex.State.NOT_ON_SERVER;
        Canvas.Rect list = canvas.area(StyleArea.LIST), page = pagePlace;
        if (!missing) {
            canvas.textIn(ScreenTexts.text("waiting"), list, canvas.small, StyleColor.LEATHER_NOTE);
            return;
        }
        canvas.textIn(ScreenTexts.text("no_server.list"), list, canvas.small, StyleColor.LEATHER_NOTE);
        String head = ScreenTexts.text("no_server");
        int y = canvas.paragraph(head, page.x(), page.y() + canvas.size(12), page.width(), canvas.largest(head, page.width(), canvas.large), StyleColor.PAGE_TEXT) + canvas.size(12);
        for (String part : ScreenTexts.text("no_server.text").split("\n\n")) y = canvas.paragraph(part, page.x(), y, page.width(), canvas.small, StyleColor.PAGE_BODY) + canvas.size(12);
    }

    private void button(Canvas canvas, Canvas.Rect place, boolean isSelected, Runnable action) {
        canvas.box(place, isSelected ? StyleColor.SELECTED_FILL : canvas.isOver(place) ? StyleColor.BUTTON_HOVER_FILL : StyleColor.BUTTON_FILL, isSelected ? StyleColor.SELECTED_BORDER : StyleColor.BUTTON_BORDER);
        canvas.spot(place, action);
    }

    private void filterButtons(Canvas canvas) {
        Canvas.Rect area = filterPlace = canvas.area(StyleArea.FILTER);
        boolean tiers = BossList.hasTiers(bosses);
        int middle = area.x() + area.width() / 2;
        String head = canvas.fit(ScreenTexts.text(tiers ? "filter.tier" : "filter.dimension"), area.width(), canvas.small);
        // The letters are larger in comparison at GUI scale 2, then the buttons start a little lower.
        int from = area.y() + Math.max(canvas.size(23), Canvas.capitals(canvas.small) + canvas.size(6));
        canvas.textMiddle(head, middle, from - Canvas.capitals(canvas.small) - canvas.size(5), canvas.small, StyleColor.PANEL_HEAD);

        int gap = canvas.size(4), count = Math.min(choices.size(), MOST_CHOICES), width = canvas.size(78);
        firstChoice = Mth.clamp(firstChoice, 0, choices.size() - count);
        // As in the design with seven buttons. Pictures of dimensions may be taller, more buttons get smaller.
        int height = Math.min((area.bottom() - from + gap) / count - gap, canvas.size(tiers ? 43 : 54));
        for (int i = 0; i < count; i++) {
            BossList.Choice one = choices.get(firstChoice + i);
            Canvas.Rect place = new Canvas.Rect(middle - width / 2, from + i * (height + gap), width, height);
            boolean isSelected = one.equals(choice);
            button(canvas, place, isSelected, () -> {
                choice = one;
                firstRow = 0;
                filter();
                showSelected();
            });
            StyleColor color = isSelected ? StyleColor.SELECTED_TEXT : StyleColor.BUTTON_TEXT;
            switch (one) {
                case BossList.All all -> canvas.textIn(canvas.fit(ScreenTexts.text("filter.all"), width, canvas.small), place, canvas.small, color);
                case BossList.Tier(int tier) -> {
                    canvas.textIn(tier > 0 ? String.valueOf(tier) : "–", place, canvas.small, color);
                    canvas.tip(place, List.of(tier > 0 ? Component.translatable("lexiscope.screen.tier", tier) : Component.translatable("lexiscope.screen.filter.no_tier")));
                }
                case BossList.Dimension(var id) -> {
                    String name = id.map(ScreenTexts::dimension).orElseGet(() -> ScreenTexts.text("filter.no_dimension"));
                    ItemStack icon = id.map(DimensionIcons::of).orElse(ItemStack.EMPTY);
                    if (icon.isEmpty()) canvas.textIn(id.isEmpty() ? "?" : canvas.fit(name, width - 4 * canvas.small, canvas.small), place, canvas.small, color);
                    else item(canvas, icon, place, Math.min(canvas.scale, (place.height() - 2 * canvas.small) / 16));
                    canvas.tip(place, List.of(Component.literal(name)));
                }
            }
        }
    }

    /** In the middle. @param size pixels for each of its 16 dots */
    private static void item(Canvas canvas, ItemStack item, Canvas.Rect place, int size) {
        canvas.graphics.pose().pushPose();
        canvas.graphics.pose().translate(place.x() + (place.width() - 16 * size) / 2F, place.y() + (place.height() - 16 * size) / 2F, 0);
        canvas.graphics.pose().scale(size, size, 1);
        canvas.graphics.renderFakeItem(item, 0, 0);
        canvas.graphics.pose().popPose();
    }

    private void header(Canvas canvas) {
        Canvas.Rect area = canvas.area(StyleArea.HEADER);
        int dot = canvas.small, gap = canvas.size(16);
        String done = ScreenTexts.text("done", bosses.stream().filter(boss -> ClientCodex.kills(boss.type()) > 0).count(), bosses.size());
        canvas.text(done, area.x(), area.y() + (area.height() - Canvas.capitals(dot)) / 2, dot, StyleColor.LEATHER_HEAD);

        String only = ScreenTexts.text("only_undefeated");
        int width = canvas.width(only, dot) + canvas.size(24);
        Canvas.Rect place = new Canvas.Rect(area.right() - width, area.y(), width, area.height());
        button(canvas, place, onlyUndefeated, () -> {
            onlyUndefeated = !onlyUndefeated;
            filter();
            showSelected();
        });
        canvas.textIn(only, place, dot, onlyUndefeated ? StyleColor.SELECTED_TEXT : StyleColor.BUTTON_TEXT);

        int room = place.x() - gap - area.x() - canvas.width(done, dot) - gap, wanted = Math.min(room, Math.max(canvas.size(200), canvas.width(ScreenTexts.text("search"), dot) + 8 * dot));
        searchPlace = new Canvas.Rect(place.x() - gap - wanted, area.y(), wanted, area.height());
        String hint = ScreenTexts.text("search");
        search.draw(canvas, searchPlace, canvas.width(hint, dot) <= wanted - 8 * dot ? hint : ScreenTexts.text("search.short"));
    }

    private void list(Canvas canvas) {
        Canvas.Rect area = listPlace = canvas.area(StyleArea.LIST);
        if (shown.isEmpty()) {
            canvas.textIn(ScreenTexts.text(bosses.isEmpty() ? "list.empty" : "list.nothing"), area, canvas.small, StyleColor.LEATHER_NOTE);
            return;
        }
        int bar = canvas.size(8), gapX = canvas.size(8), gapY = canvas.size(4);
        int width = (area.width() - bar - canvas.size(10) - gapX * (columns - 1)) / columns, height = (area.height() + gapY) / ROWS - gapY;
        listBar = new Canvas.Rect(area.right() - bar, area.y(), bar, ROWS * (height + gapY) - gapY - canvas.size(22)); // ends above the metal corner
        canvas.scrollbar(listBar, firstRow, ROWS, rows(), StyleColor.SCROLLBAR_TRACK, StyleColor.SCROLLBAR_THUMB);
        for (int i = firstRow * columns; i < Math.min(shown.size(), (firstRow + ROWS) * columns); i++) {
            int column = i % columns, row = i / columns - firstRow;
            row(canvas, shown.get(i), new Canvas.Rect(area.x() + column * (width + gapX), area.y() + row * (height + gapY), width, height));
        }
    }

    private void row(Canvas canvas, Line boss, Canvas.Rect place) {
        boolean isSelected = selected != null && boss.type() == selected.type();
        button(canvas, place, isSelected, () -> select(boss));
        int dot = canvas.small, pad = canvas.size(8), x = place.x() + pad, right = place.right() - pad, y = place.y() + (place.height() - Canvas.capitals(dot)) / 2;
        box(canvas, x, place.y() + (place.height() - 8 * dot) / 2, dot, isSelected, ClientCodex.kills(boss.type()) > 0);
        x += 11 * dot;
        if (boss.tier() > 0) {
            String tier = ScreenTexts.text("row.tier", boss.tier());
            canvas.textRight(tier, right, y, dot, isSelected ? StyleColor.ROW_TIER_SELECTED : StyleColor.ROW_TIER);
            right -= canvas.width(tier, dot) + 3 * dot;
        }
        if (memory().isNew(EntityType.getKey(boss.type()))) {
            String fresh = ScreenTexts.text("row.new");
            canvas.textRight(fresh, right, y, dot, isSelected ? StyleColor.ROW_NEW_SELECTED : StyleColor.ROW_NEW);
            right -= canvas.width(fresh, dot) + 2 * dot;
        }
        String name = ScreenTexts.name(boss.type()), fitting = canvas.fit(name, right - x, dot);
        canvas.text(fitting, x, y, dot, isSelected ? StyleColor.SELECTED_TEXT : StyleColor.BUTTON_TEXT);
        if (!fitting.equals(name)) canvas.tip(place, List.of(Component.literal(name), Component.literal(boss.modName()).withStyle(ChatFormatting.GRAY)));
    }

    /** Eight dots wide, with a check mark for defeated bosses. It stays light on the selected row: a dark box looks like a mark there. */
    private static void box(Canvas canvas, int x, int y, int dot, boolean isSelected, boolean isChecked) {
        canvas.fill(x, y, 8 * dot, 8 * dot, isSelected ? StyleColor.BOX_BORDER_SELECTED : StyleColor.BOX_BORDER);
        canvas.fill(x + dot, y + dot, 6 * dot, 6 * dot, isSelected ? StyleColor.BOX_FILL_SELECTED : StyleColor.BOX_FILL);
        if (!isChecked) return;
        int[] tops = {3, 4, 5, 4, 3, 2};
        for (int i = 0; i < tops.length; i++) canvas.fill(x + (1 + i) * dot, y + tops[i] * dot, dot, 2 * dot, isSelected ? StyleColor.BOX_CHECK_SELECTED : StyleColor.BOX_CHECK);
    }

    private Optional<MobDetails> details() {
        return ClientCodex.details(selected.type());
    }

    private void numbers(Canvas canvas) {
        Canvas.Rect area = canvas.area(StyleArea.NUMBERS);
        MobProgress.View progress = details().map(MobDetails::progress).orElse(MobProgress.View.NONE);
        boolean known = details().isPresent();
        var locale = ScreenTexts.locale(minecraft.getLanguageManager().getSelected());
        boolean tried = progress.best() < 1;
        int room = area.width() + canvas.small; // the last column of a letter is empty
        List<Number> numbers = List.of(
                new Number("kills", Items.IRON_SWORD, ScreenTexts.number(Math.max(ClientCodex.kills(selected.type()), progress.kills()), locale), "", List.of()),
                new Number("deaths", Items.SKELETON_SKULL, known ? ScreenTexts.number(progress.deaths(), locale) : "", "", List.of()),
                new Number("best", Items.GOLDEN_APPLE, !known ? "" : tried ? Math.max(1, Math.round(progress.best() * 100)) + "%" : "–", tried ? ScreenTexts.text("best.left") : "", List.of(Component.translatable("lexiscope.screen.best.long"), Component.translatable("lexiscope.screen.best.hover").withStyle(ChatFormatting.GRAY))));
        // At GUI scale 2 the words are too wide for the bar, then pictures say the same.
        boolean words = numbers.stream().allMatch(one -> canvas.width(ScreenTexts.text(one.key), canvas.small) <= room);
        int step = area.height() / 3, middle = area.x() + area.width() / 2, head = words ? Canvas.capitals(canvas.small) : 16 * canvas.small, gap = 4 * canvas.small;
        for (int i = 0; i < 3; i++) {
            Number one = numbers.get(i);
            int dot = canvas.largest(one.value, area.width(), canvas.medium), y = area.y() + i * step + (step - head - 2 * gap - Canvas.capitals(canvas.medium) - Canvas.capitals(canvas.small)) / 2 + gap;
            Canvas.Rect place = new Canvas.Rect(area.x(), area.y() + i * step, area.width(), step);
            if (words) canvas.textMiddle(ScreenTexts.text(one.key), middle, y, canvas.small, StyleColor.PANEL_HEAD);
            else item(canvas, new ItemStack(one.icon), new Canvas.Rect(area.x(), y, area.width(), head), canvas.small);
            canvas.textMiddle(one.value, middle, y + head + gap, dot, StyleColor.PANEL_TEXT);
            if (canvas.width(one.note, canvas.small) <= room) canvas.textMiddle(one.note, middle, y + head + 2 * gap + Canvas.capitals(canvas.medium), canvas.small, StyleColor.PANEL_NOTE);
            List<Component> hover = new ArrayList<>(one.hover);
            if (!words && hover.isEmpty()) hover.add(Component.translatable("lexiscope.screen." + one.key));
            canvas.tip(place, hover);
        }
    }

    /** @param icon instead of the name if that is too wide */
    private record Number(String key, Item icon, String value, String note, List<Component> hover) {}

    // ------------------------------------------------------------ the scroll on the right

    private void page(Canvas canvas) {
        Canvas.Rect area = pagePlace;
        String name = ScreenTexts.name(selected.type());
        int dot = canvas.largest(name, area.width(), canvas.large), y = area.y() + canvas.size(6);
        String fitting = canvas.fit(name, area.width(), dot);
        canvas.text(fitting, area.x(), y + (Canvas.capitals(canvas.large) - Canvas.capitals(dot)) / 2, dot, StyleColor.PAGE_TEXT);
        if (!fitting.equals(name)) canvas.tip(new Canvas.Rect(area.x(), y, area.width(), Canvas.capitals(canvas.large)), List.of(Component.literal(name)));
        y += Canvas.capitals(canvas.large) + canvas.size(14);

        String tier = selected.miniboss() ? selected.tier() > 0 ? ScreenTexts.text("miniboss.tier", selected.tier()) : ScreenTexts.text("miniboss") : selected.tier() > 0 ? ScreenTexts.text("tier", selected.tier()) : "";
        canvas.textRight(tier, area.right(), y, canvas.small, StyleColor.PAGE_TIER);
        int room = area.width() - (tier.isEmpty() ? 0 : canvas.width(tier, canvas.small) + 4 * canvas.small);
        String mod = canvas.fit(selected.modName(), room, canvas.small);
        canvas.text(mod, area.x(), y, canvas.small, StyleColor.PAGE_NOTE);
        if (!mod.equals(selected.modName())) canvas.tip(new Canvas.Rect(area.x(), y, room, 8 * canvas.small), List.of(Component.literal(selected.modName())));
        y += Canvas.capitals(canvas.small) + canvas.size(16);

        // The other tabs follow with what they show.
        Canvas.Rect tab = new Canvas.Rect(area.x(), y, (area.width() - 2 * canvas.size(6)) / 3, canvas.size(44));
        canvas.box(tab, StyleColor.TAB_SELECTED_FILL, StyleColor.TAB_BORDER);
        canvas.textIn(ScreenTexts.text("tab.info"), tab, canvas.small, StyleColor.TAB_SELECTED_TEXT);
        y = tab.bottom() + canvas.size(14);

        Canvas.Rect body = new Canvas.Rect(area.x(), y, area.width(), area.bottom() - y);
        pageScroll = Mth.clamp(pageScroll, 0, pageMost);
        canvas.clip(body);
        int end = new InfoPage(canvas, body, minecraft).draw(selected, details(), body.y() - pageScroll, Util.getMillis() - selectedAt > PATIENCE);
        canvas.unclip();
        int height = end + pageScroll - body.y();
        pageMost = Math.max(0, height - body.height());
        pageBar = new Canvas.Rect(area.right() + canvas.size(8), body.y(), canvas.size(6), body.height());
        canvas.scrollbar(pageBar, Math.min(pageScroll, pageMost), body.height(), height, StyleColor.PAGE_SCROLLBAR_TRACK, StyleColor.PAGE_SCROLLBAR_THUMB);
    }

    // ------------------------------------------------------------ mouse

    private int pixelX(double mouseX) {
        return Canvas.pixel(mouseX, (width - Canvas.WIDTH) / 2, scale());
    }

    private int pixelY(double mouseY) {
        return Canvas.pixel(mouseY, (height - Canvas.HEIGHT) / 2, scale());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = pixelX(mouseX), y = pixelY(mouseY);
        if (ClientCodex.state() == ClientCodex.State.READY && searchPlace.has(x, y)) {
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) search.setValue("");
            setFocused(search);
            search.click(searchPlace, x, Canvas.small(scale()));
            return true;
        }
        setFocused(null);
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        for (Canvas.Spot spot : spots) {
            if (!spot.place().has(x, y)) continue;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
            spot.action().run();
            return true;
        }
        drag = selected == null ? Drag.NONE : mostRows() > 0 && listBar.has(x, y) ? Drag.LIST : pageMost > 0 && pageBar.has(x, y) ? Drag.PAGE : modelPlace.has(x, y) ? Drag.MODEL : Drag.NONE;
        dragBar(y);
        return drag != Drag.NONE;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (drag == Drag.NONE) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        if (drag == Drag.MODEL) model.turn(dragX * 1.5);
        dragBar(pixelY(mouseY));
        return true;
    }

    /** The thumb follows the mouse with its middle. */
    private void dragBar(int y) {
        if (drag == Drag.LIST) firstRow = Mth.clamp(Math.round((y - listBar.y()) * rows() / (float) listBar.height() - ROWS / 2F), 0, mostRows());
        if (drag == Drag.PAGE) {
            int all = pageBar.height() + pageMost;
            pageScroll = Mth.clamp((y - pageBar.y()) * all / pageBar.height() - pageBar.height() / 2, 0, pageMost);
        }
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean dragged = drag != Drag.NONE;
        drag = Drag.NONE;
        return super.mouseReleased(mouseX, mouseY, button) || dragged;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int x = pixelX(mouseX), y = pixelY(mouseY), by = (int) -Math.signum(scrollY);
        if (listPlace.has(x, y)) firstRow = Mth.clamp(firstRow + by, 0, mostRows());
        else if (filterPlace.has(x, y)) firstChoice = Mth.clamp(firstChoice + by, 0, Math.max(0, choices.size() - MOST_CHOICES));
        else if (pagePlace.has(x, y)) pageScroll = Mth.clamp(pageScroll + by * 20 * Canvas.small(scale()), 0, pageMost);
        else return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        return true;
    }

    // ------------------------------------------------------------ keys

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean typing = getFocused() == search;
        switch (keyCode) {
            case InputConstants.KEY_UP -> {
                return step(-columns);
            }
            case InputConstants.KEY_DOWN -> {
                return step(columns);
            }
            case InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT -> {
                if (!typing) return step(keyCode == InputConstants.KEY_LEFT ? -1 : 1);
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (typing) {
                    setFocused(null);
                    return true;
                }
            }
            default -> {
                if (!typing && (minecraft.options.keyInventory.matches(keyCode, scanCode) || Keys.OPEN.matches(keyCode, scanCode))) {
                    onClose();
                    return true;
                }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** To another row of the list. Stops at both ends. */
    private boolean step(int by) {
        if (shown.isEmpty()) return true;
        int at = selected == null ? -1 : shown.stream().map(Line::type).toList().indexOf(selected.type());
        int next = at < 0 ? 0 : at + by;
        // From a column that the last row does not have any more to its end
        if (next >= shown.size() && by > 1 && at / columns < (shown.size() - 1) / columns) next = shown.size() - 1;
        if (next < 0 || next >= shown.size()) return true;
        select(shown.get(next));
        showSelected();
        return true;
    }

    /** A click beside the field takes the focus away, the game would keep it. */
    @Override
    public void setFocused(@Nullable GuiEventListener listener) {
        super.setFocused(listener);
        if (listener == null && search != null) search.setFocused(false);
    }
}
