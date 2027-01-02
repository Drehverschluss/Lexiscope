package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.api.LexiscopeModButtons;
import com.drehverschluss.lexiscope.api.LexiscopeModButtons.ModButton;
import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.ClientDrops;
import com.drehverschluss.lexiscope.client.ClientQuests;
import com.drehverschluss.lexiscope.client.DimensionIcons;
import com.drehverschluss.lexiscope.client.EntryList;
import com.drehverschluss.lexiscope.client.EntryNames;
import com.drehverschluss.lexiscope.client.EntryList.Section;
import com.drehverschluss.lexiscope.client.GuiScaleOverride;
import com.drehverschluss.lexiscope.client.ItemNames;
import com.drehverschluss.lexiscope.client.Keys;
import com.drehverschluss.lexiscope.client.MapStops;
import com.drehverschluss.lexiscope.client.MapViewer;
import com.drehverschluss.lexiscope.client.Partner;
import com.drehverschluss.lexiscope.client.QuestViewer;
import com.drehverschluss.lexiscope.client.RecipeViewer;
import com.drehverschluss.lexiscope.client.ScreenMemory;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleArea;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.style.Styles;
import com.drehverschluss.lexiscope.client.ui.ButtonColumn;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.client.ui.Pictures;
import com.drehverschluss.lexiscope.client.ui.RowList;
import com.drehverschluss.lexiscope.client.ui.Scroller;
import com.drehverschluss.lexiscope.client.ui.SearchField;
import com.drehverschluss.lexiscope.client.ui.Segments;
import com.drehverschluss.lexiscope.client.ui.SlotPainter;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.MobEntry.Model;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.ListRequest;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.platform.ClientServices;
import com.drehverschluss.lexiscope.progress.MobProgress;
import com.drehverschluss.lexiscope.quests.QuestBook;
import com.drehverschluss.lexiscope.scan.ScannerMod.Find;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The codex: the lists of bosses and mobs, the model, and the page about the selected one. It has the size and the place of Gearscope, see {@link GuiScaleOverride}. */
public final class CodexScreen extends Screen implements DropsPage.Host, InfoPage.Host, QuestPage.Host {
    private static final Model PLAIN = new Model(1, List.of(0F, 0F), 0);
    private static final ResourceLocation STYLE_ICON = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/style_button.png");
    /** Milliseconds: details that are missing or not complete yet are asked for again, and until then nothing flickers. */
    private static final long ASK_AGAIN = 1000, PATIENCE = 400, ANSWER = 1200, REOPENING = 1500, LEAVING = 1000;
    /** From one button of another mod to the next, in pixels of the background picture. */
    private static final int MOD_BUTTON_GAP = 4;

    private enum Drag { NONE, MODEL, LIST, PAGE, PANEL }

    private enum Tab { INFO, DROPS, QUEST }

    /** Lives as long as the game. */
    @Nullable
    private static ScreenMemory memory;
    private static Tab tab = Tab.INFO;
    private static boolean showsTables;

    /** How far the page was scrolled when the screen was closed. */
    private record LastPage(ResourceLocation entry, Tab tab, int at) {}

    @Nullable
    private static LastPage lastPage;

    /** Where Esc leads to, null for the game. */
    @Nullable
    private final Screen parent;
    /** The entry to begin with, null for the last one. */
    @Nullable
    private final EntityType<?> wanted;
    private final MobModel model = new MobModel();
    private SearchField search;

    /** One of the lists, with everything it remembers while another one is open. */
    private static final class Shelf {
        private final Section section;
        private final RowList list = new RowList();
        private final ButtonColumn filter = new ButtonColumn();
        private List<Line> all = List.of(), shown = List.of();
        private List<EntryList.Choice> choices = List.of();
        private EntryList.Choice choice = new EntryList.All();
        private boolean onlyOpen;
        private String search = "";
        @Nullable
        private Line selected;
        /** Of the whole list. Counted again when a kill arrives. */
        private int done;

        private Shelf(Section section) {
            this.section = section;
        }
    }

    private List<CodexList.Line> received = List.of();
    private final Map<Section, Shelf> shelves = new EnumMap<>(Section.class);
    /** The one that is open, and the entry that is selected there. */
    private Shelf shelf;
    @Nullable
    private Line selected;
    private long asked, selectedAt;
    /** When the player has closed it and the window before it was asked to open again, 0 before that. */
    private long left;

    private int columns = 3;
    private final Scroller page = new Scroller();
    /** What is still to be scrolled as it was, as soon as there is enough on the page. */
    @Nullable
    private LastPage reopening;
    /** In place of the list, null for the list. */
    @Nullable
    private Panel panel;
    private SlotPainter slots;
    /** Which structure was shown on the map already. Stays while the map is open. */
    private final MapStops stops = new MapStops();
    /** A short answer next to the mouse, in place of the hover text. */
    private Component answer = Component.empty();
    private long answered;
    private Drag drag = Drag.NONE;
    private List<Canvas.Spot> spots = List.of();
    /** The item below the mouse, and the one a click would mean. */
    private ItemStack hovered = ItemStack.EMPTY, picked = ItemStack.EMPTY;
    private Canvas.Rect searchPlace = new Canvas.Rect(0, 0, 0, 0), modelPlace = searchPlace, listPlace = searchPlace, pagePlace = searchPlace, pageBody = searchPlace, stylePlace = searchPlace;
    /** Buttons of other mods, each one with its place. */
    private final Map<ModButton, Canvas.Rect> modButtons = new LinkedHashMap<>();

    /** Empty if there is no tab for them. New in every tick, so that what the team does shows right away. */
    private Optional<ClientQuests.View> quests = Optional.empty();
    /** The quest the page is about. It stays there when it is done, and another one would come first now. */
    @Nullable
    private String quest;
    /** Blocks of the quest the player has opened completely. */
    private final Set<String> openBlocks = new HashSet<>();

    private record PagePicture(Canvas.Rect place, float size, QuestViewer.Picture picture) {}

    private final List<PagePicture> pictures = new ArrayList<>();
    private static boolean picturesFail;

    public CodexScreen() {
        this(null, null);
    }

    /** @param parent Esc leads back to it. If it is the window of a container, that has to stay open below this one */
    public CodexScreen(@Nullable Screen parent) {
        this(parent, null);
    }

    private CodexScreen(@Nullable Screen parent, @Nullable EntityType<?> wanted) {
        super(Component.translatable("lexiscope.screen.title"));
        this.parent = parent;
        this.wanted = wanted;
        for (Section section : Section.values()) shelves.put(section, new Shelf(section));
    }

    /** Another resource pack can bring other models. */
    public static void resourcesChanged() {
        MobModel.forgetSizes();
        Canvas.forgetTexts();
        ItemNames.forget();
        EntryNames.forget();
    }

    /** In place of the open inventory. */
    public static void openFromInventory() {
        closeInventory();
        Minecraft.getInstance().setScreen(new CodexScreen());
    }

    /** From whatever is open right now. There has to be a page about this mob. */
    public static void openPage(EntityType<?> mob) {
        Screen now = Minecraft.getInstance().screen;
        boolean isInventory = now instanceof AbstractContainerScreen;
        if (isInventory) closeInventory();
        Minecraft.getInstance().setScreen(new CodexScreen(isInventory ? null : now, mob));
    }

    /** Like the game does, also for the server: what is in the crafting grid or at the mouse goes back. Without closing the screen, then the mouse would jump to the middle. */
    private static void closeInventory() {
        LocalPlayer player = Minecraft.getInstance().player;
        player.connection.send(new ServerboundContainerClosePacket(player.containerMenu.containerId));
        player.containerMenu = player.inventoryMenu;
    }

    private ScreenMemory memory() {
        if (memory == null) memory = new ScreenMemory(minecraft.gameDirectory.toPath().resolve(Constants.MOD_ID).resolve("client.json"));
        return memory;
    }

    // ------------------------------------------------------------ opening and closing

    @Override
    protected void init() {
        GuiScaleOverride.apply(minecraft, Canvas.WIDTH, Canvas.HEIGHT);
        Canvas.forgetTexts();
        width = minecraft.getWindow().getGuiScaledWidth();
        height = minecraft.getWindow().getGuiScaledHeight();
        boolean isFirst = search == null;
        if (isFirst) {
            if (wanted != null) ClientCodex.lines().stream().filter(line -> line.type() == wanted && line.special().isEmpty()).findFirst().ifPresent(line -> {
                Section section = line.boss() ? Section.BOSSES : Section.MOBS;
                memory().open(section);
                memory().select(section, line.id());
            });
            shelf = shelves.get(memory().section());
            search = new SearchField(font, Component.translatable("lexiscope.screen.search"));
            search.setResponder(text -> {
                shelf.search = text;
                filter();
            });
        }
        addWidget(search);
        slots = new SlotPainter(minecraft, minecraft.player);
        // Only at GUI scale 1 a letter needs so much of the screen that three columns would cut nearly every name.
        Canvas canvas = canvas(null, 0, 0);
        int before = columns;
        columns = canvas.area(StyleArea.LIST).width() >= 3 * 14 * canvas.text.capitals() ? 3 : 2;
        // The server forgets it when the player leaves, this screen does not.
        if (isFirst && showsTables()) ClientCodex.send(new ListRequest(true));
        receive();
        filter();
        lookForQuests();
        // On the map the player may have marked something as done.
        if (!isFirst && selected != null) ask();
        // Back from the choice of a style, or after another size of the window, the list is where it was.
        if (isFirst || columns != before) showSelected();
        if (isFirst && lastPage != null && selected != null && lastPage.tab == tab && lastPage.entry.equals(selected.id())) reopening = lastPage;
    }

    /** The game would put the cursor into the search field. */
    @Override
    protected void setInitialFocus() {}

    @Override
    public void removed() {
        lastPage = selected == null || selected.isHidden() ? null : new LastPage(selected.id(), tab, page.at());
        model.close();
        memory().save();
        GuiScaleOverride.restore(minecraft);
    }

    @Override
    public void onClose() {
        // The server can have closed the container below it in the meantime.
        boolean isGone = parent instanceof AbstractContainerScreen<?> container && (minecraft.player == null || minecraft.player.containerMenu != container.getMenu());
        // Until its new window is there this one stays, so nothing flickers. Whoever does not want to wait closes it once more.
        if (isGone && left == 0 && minecraft.player != null && Partner.openAgain(parent)) left = Util.getMillis();
        else minecraft.setScreen(isGone ? null : parent);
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
        if (left != 0 && Util.getMillis() - left > LEAVING) {
            minecraft.setScreen(null);
            return;
        }
        receive();
        lookForQuests();
        int done = count(shelf);
        if (done != shelf.done) {
            shelf.done = done;
            if (shelf.onlyOpen) filter();
        }
        if (selected == null || selected.isHidden() || Util.getMillis() - asked < ASK_AGAIN) return;
        if (ClientCodex.isOld(selected.key()) || ClientCodex.details(selected.key()).map(details -> details.places().searching()).orElse(true)) ask();
    }

    private static boolean isDone(Line entry) {
        return EntryList.isDone(entry, ClientCodex.kills(entry.key()));
    }

    private static int count(Shelf shelf) {
        return (int) shelf.all.stream().filter(CodexScreen::isDone).count();
    }

    /** A new list after joining and after {@code /reload}. The selected entries stay if they are still there. */
    private void receive() {
        if (ClientCodex.lines() == received) return;
        received = ClientCodex.lines();
        panel = null; // what it showed may have changed
        for (Shelf one : shelves.values()) {
            one.all = one.section.of(received, ScreenTexts::name);
            one.choices = one.section.choices(one.all);
            if (!one.choices.contains(one.choice)) one.choice = one.choices.getFirst();
            Optional<ResourceLocation> before = one.selected != null ? Optional.of(one.selected.id()) : memory().selected(one.section);
            one.selected = before.flatMap(id -> one.all.stream().filter(entry -> entry.id().equals(id)).findFirst()).orElse(one.all.isEmpty() ? null : one.all.getFirst());
            one.done = count(one);
            filter(one);
        }
        // Only bosses can be new. There are so many mobs that nobody could ever look at all of them.
        memory().seen(shelves.get(Section.BOSSES).all.stream().filter(boss -> !boss.isHidden()).map(Line::id).toList());
        select(shelf.selected);
        showSelected();
    }

    private void filter() {
        filter(shelf);
    }

    private void filter(Shelf shelf) {
        shelf.shown = EntryList.shown(shelf.all, shelf.choice, shelf.search, shelf.onlyOpen, CodexScreen::isDone, ScreenTexts::name);
        shelf.list.fit(columns, shelf.shown.size());
    }

    /** The other one keeps its filter, its place and its selected entry. */
    private void open(Section section) {
        shelf = shelves.get(section);
        memory().open(section);
        panel = null;
        setFocused(null);
        search.setValue(shelf.search);
        filter();
        select(shelf.selected);
    }

    private void select(@Nullable Line entry) {
        boolean other = entry == null || selected == null || entry.key() != selected.key();
        reopening = null;
        selected = shelf.selected = entry;
        if (other) {
            page.to(0);
            panel = null;
            quest = null;
            openBlocks.clear();
        }
        lookForQuests();
        if (entry == null) return;
        if (other) selectedAt = Util.getMillis();
        // Nobody knows more about it, and next time another one can have this place.
        if (entry.isHidden()) return;
        memory().select(shelf.section, entry.id());
        // A mob can be another one at another place, and what a player may know can have changed.
        if (!entry.boss()) ClientDrops.old(entry.key());
        ask();
    }

    private void lookForQuests() {
        quests = selected == null ? Optional.empty() : ClientQuests.view(selected, received, quest);
        quests.flatMap(ClientQuests.View::shown).ifPresent(shown -> quest = shown.id());
    }

    private void ask() {
        if (selected.isHidden()) return;
        asked = Util.getMillis();
        ClientCodex.ask(selected.key(), showsTables());
    }

    private void showSelected() {
        if (selected != null) shelf.list.show(shelf.shown.indexOf(selected));
    }

    // ------------------------------------------------------------ drawing

    /** The same darkness behind the window as in Gearscope, without blur. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
    }

    private Canvas canvas(@Nullable GuiGraphics graphics, double mouseX, double mouseY) {
        return new Canvas(graphics, font, Styles.active(), scale(), (width - Canvas.WIDTH) / 2, (height - Canvas.HEIGHT) / 2, mouseX, mouseY, slots);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        Canvas canvas = canvas(graphics, mouseX, mouseY);
        Style style = canvas.style;
        minecraft.getTextureManager().getTexture(style.background()).setFilter(style.linear(), false);
        graphics.blit(style.background(), canvas.left, canvas.top, Canvas.WIDTH, Canvas.HEIGHT, 0, 0, style.width(), style.height(), style.width(), style.height());
        graphics.drawManaged(() -> draw(canvas));
        styleIcon(canvas);
        modIcons(canvas);
        pagePictures(canvas);
        spots = canvas.spots;
        hovered = canvas.tipItem();
        picked = canvas.picked();
        if (drag != Drag.NONE) return;
        List<Component> tip = Util.getMillis() - answered < ANSWER ? List.of(answer) : canvas.tip();
        if (!tip.isEmpty()) graphics.renderTooltip(font, tip.stream().flatMap(line -> font.split(line, 200).stream()).toList(), mouseX, mouseY);
        else if (!canvas.tipItem().isEmpty()) graphics.renderTooltip(font, canvas.tipItem(), mouseX, mouseY);
    }

    private void draw(Canvas canvas) {
        pictures.clear();
        canvas.begin();
        modelPlace = canvas.area(StyleArea.MODEL);
        pagePlace = canvas.area(StyleArea.PAGE);
        styleButton(canvas);
        modButtons(canvas);
        if (ClientCodex.state() != ClientCodex.State.READY) message(canvas);
        else {
            filterButtons(canvas);
            if (panel != null) panel(canvas);
            else {
                header(canvas);
                list(canvas);
            }
            if (selected != null) {
                numbers(canvas);
                page(canvas);
                if (selected.isHidden()) unknown(canvas);
                else model.draw(canvas, selected.type(), selected.boss(), selected.model().orElse(PLAIN));
            }
        }
        canvas.end();
    }

    /** In place of the model, where its middle would be. */
    private void unknown(Canvas canvas) {
        int dot = canvas.size(10), x = canvas.size(canvas.style.pedestalX()) - Pictures.QUESTION.width(dot) / 2, y = canvas.size(canvas.style.pedestalY() - 60) - Pictures.QUESTION.height(dot);
        Pictures.QUESTION.draw(canvas, x, y, dot, StyleColor.UNKNOWN_MODEL);
    }

    private void styleButton(Canvas canvas) {
        stylePlace = ClientServices.CLIENT.styleButton() && Styles.canChoose() ? canvas.area(StyleArea.STYLE_BUTTON) : new Canvas.Rect(0, 0, 0, 0);
        if (stylePlace.width() == 0) return;
        canvas.buttonBox(stylePlace, false);
        canvas.spot(stylePlace, () -> minecraft.setScreen(ClientServices.CLIENT.settings(this)));
        canvas.tip(stylePlace, List.of(Component.translatable("lexiscope.screen.style", canvas.style.name()), Component.translatable("lexiscope.screen.style.click").withStyle(ChatFormatting.GRAY), Component.translatable("lexiscope.screen.style.right_click").withStyle(ChatFormatting.GRAY)));
    }

    /** A picture would lie below all boxes if it was drawn together with them. */
    private void styleIcon(Canvas canvas) {
        if (stylePlace.width() == 0) return;
        float pad = 2F * canvas.line, size = (stylePlace.width() - 2 * pad) / 32;
        minecraft.getTextureManager().getTexture(STYLE_ICON).setFilter(true, false);
        RenderSystem.enableBlend();
        canvas.begin();
        canvas.graphics.pose().translate(stylePlace.x() + pad, stylePlace.y() + pad, 0);
        canvas.graphics.pose().scale(size, size, 1);
        canvas.graphics.blit(STYLE_ICON, 0, 0, 0, 0, 32, 32, 32, 32);
        canvas.end();
        RenderSystem.disableBlend();
    }

    /** Below the button for the style, and in its place if that is not there. If they don't fit beside the model, they go on in another column. */
    private void modButtons(Canvas canvas) {
        modButtons.clear();
        List<ModButton> visible = LexiscopeModButtons.visible();
        if (visible.isEmpty()) return;
        Style.Box first = canvas.style.area(StyleArea.STYLE_BUTTON), model = canvas.style.area(StyleArea.MODEL);
        int step = first.height() + MOD_BUTTON_GAP, rows = Math.max(1, (model.y() + model.height() - first.y()) / step), at = stylePlace.width() == 0 ? 0 : 1;
        for (ModButton button : visible) {
            int x = canvas.size(first.x() - at / rows * (first.width() + MOD_BUTTON_GAP)), y = canvas.size(first.y() + at % rows * step);
            Canvas.Rect place = new Canvas.Rect(x, y, canvas.size(first.width()), canvas.size(first.height()));
            List<Component> tip = new ArrayList<>();
            if (!LexiscopeModButtons.safely(button, () -> tip.addAll(button.tooltipLines()))) continue;
            canvas.buttonBox(place, false);
            canvas.spot(place, () -> LexiscopeModButtons.safely(button, () -> {
                button.onClick(this);
                return true;
            }));
            canvas.tip(place, tip);
            modButtons.put(button, place);
            at++;
        }
    }

    /** As if every button was 16 GUI pixels large, whatever it really is. */
    private void modIcons(Canvas canvas) {
        modButtons.forEach((button, place) -> {
            float pad = 2F * canvas.line, size = (place.width() - 2 * pad) / 16;
            canvas.graphics.pose().pushPose();
            canvas.begin();
            canvas.graphics.pose().translate(place.x() + pad, place.y() + pad, 0);
            canvas.graphics.pose().scale(size, size, 1);
            RenderSystem.enableBlend();
            LexiscopeModButtons.safely(button, () -> {
                button.renderIcon(canvas.graphics, 0, 0, 16);
                return true;
            });
            RenderSystem.disableBlend();
            canvas.end();
            canvas.graphics.pose().popPose();
        });
    }

    /** Instead of everything else. */
    private void message(Canvas canvas) {
        boolean missing = ClientCodex.state() == ClientCodex.State.NOT_ON_SERVER;
        Canvas.Rect list = canvas.area(StyleArea.LIST), page = pagePlace;
        if (!missing) {
            canvas.textIn(ScreenTexts.text("waiting"), list, StyleColor.LEATHER_NOTE);
            return;
        }
        canvas.textIn(ScreenTexts.text("no_server.list"), list, StyleColor.LEATHER_NOTE);
        String head = ScreenTexts.text("no_server");
        int y = canvas.paragraph(head, page.x(), page.y() + canvas.size(12), page.width(), canvas.largest(head, page.width()), StyleColor.PAGE_TEXT) + canvas.size(12);
        for (String part : ScreenTexts.text("no_server.text").split("\n\n")) y = canvas.paragraph(part, page.x(), y, page.width(), canvas.text, StyleColor.PAGE_BODY) + canvas.size(12);
    }

    private void filterButtons(Canvas canvas) {
        boolean tiers = EntryList.hasTiers(shelf.all), pictures = shelf.section == Section.BOSSES && !tiers;
        List<ButtonColumn.Button> buttons = shelf.choices.stream().map(one -> new ButtonColumn.Button(one.equals(shelf.choice), () -> {
            shelf.choice = one;
            shelf.list.scroller.to(0);
            panel = null;
            filter();
            showSelected();
        }, (place, color) -> choice(canvas, one, place, color))).toList();
        // As in the design with seven buttons. Pictures of dimensions may be taller.
        shelf.filter.draw(canvas, canvas.area(StyleArea.FILTER), ScreenTexts.text(shelf.section == Section.MOBS ? "filter.kind" : tiers ? "filter.tier" : "filter.dimension"), buttons, canvas.size(shelf.section == Section.MOBS ? 82 : 78), canvas.size(pictures ? 54 : 43));
    }

    private static void choice(Canvas canvas, EntryList.Choice choice, Canvas.Rect place, StyleColor color) {
        int room = place.width() - canvas.size(6);
        switch (choice) {
            case EntryList.All all -> canvas.textIn(canvas.fit(ScreenTexts.text("filter.all"), room, canvas.text), place, color);
            case EntryList.Tier(int tier) -> {
                canvas.textIn(tier > 0 ? String.valueOf(tier) : "–", place, color);
                canvas.tip(place, List.of(tier > 0 ? Component.translatable("lexiscope.screen.tier", tier) : Component.translatable("lexiscope.screen.filter.no_tier")));
            }
            case EntryList.Kind(MobKind kind) -> {
                // All of them have the same size.
                Style.Letters letters = Stream.of(MobKind.values()).allMatch(one -> canvas.fits(ScreenTexts.text("filter." + one.getSerializedName()), room, canvas.text)) ? canvas.text : canvas.small;
                canvas.textIn(canvas.fit(ScreenTexts.text("filter." + kind.getSerializedName()), room, letters), place, letters, color);
                canvas.tip(place, List.of(Component.translatable("lexiscope.screen.kind." + kind.getSerializedName() + ".hover")));
            }
            case EntryList.Dimension(var id) -> {
                String name = id.map(ScreenTexts::dimension).orElseGet(() -> ScreenTexts.text("filter.no_dimension"));
                ItemStack icon = id.map(DimensionIcons::of).orElse(ItemStack.EMPTY);
                if (icon.isEmpty()) canvas.textIn(id.isEmpty() ? "?" : canvas.fit(name, place.width() - canvas.size(8), canvas.text), place, color);
                else canvas.icon(icon, place, Math.min(canvas.scale, (place.height() - 2 * canvas.line) / 16));
                canvas.tip(place, List.of(Component.literal(name)));
            }
        }
    }

    /** Is anything hidden in this list until somebody has killed enough of them. */
    private boolean byKills() {
        return shelf.all.stream().anyMatch(entry -> !entry.steps().isEmpty());
    }

    private void header(Canvas canvas) {
        Canvas.Rect area = canvas.area(StyleArea.HEADER);
        int gap = canvas.size(16), y = area.y() + (area.height() - canvas.text.capitals()) / 2;
        List<String> names = Stream.of(Section.values()).map(section -> ScreenTexts.text("section." + section.key())).toList();
        Segments.draw(canvas, area.x(), area.y(), area.height(), names, shelf.section.ordinal(), i -> open(Section.values()[i]));
        int x = area.x() + Segments.width(canvas, names) + gap;

        boolean byKills = byKills();
        String only = ScreenTexts.text(byKills ? "only_unmastered" : "only_undefeated");
        int width = canvas.width(only, canvas.text) + canvas.size(24);
        Canvas.Rect place = new Canvas.Rect(area.right() - width, area.y(), width, area.height());
        canvas.button(place, only, shelf.onlyOpen);
        canvas.spot(place, () -> {
            shelf.onlyOpen = !shelf.onlyOpen;
            filter();
            showSelected();
        });

        String done = ScreenTexts.text(shelf.section == Section.BOSSES ? "done" : byKills ? "mastered" : "killed", shelf.done, shelf.all.size()), count = done;
        String hint = ScreenTexts.text("search"), brief = ScreenTexts.text("search.short");
        int pad = 2 * canvas.size(9), least = canvas.width(brief, canvas.text) + pad;
        // Where it gets narrow, the numbers alone say it as well.
        if (place.x() - gap - x - canvas.width(done, canvas.text) - gap < least) count = ScreenTexts.text("done.short", shelf.done, shelf.all.size());
        canvas.text(count, x, y, canvas.text, StyleColor.LEATHER_HEAD);
        if (!count.equals(done)) canvas.tip(new Canvas.Rect(x, area.y(), canvas.width(count, canvas.text), area.height()), List.of(Component.literal(done)));
        int room = place.x() - 2 * gap - x - canvas.width(count, canvas.text), wanted = Math.min(room, Math.max(canvas.size(200), canvas.width(hint, canvas.text) + pad));
        searchPlace = new Canvas.Rect(place.x() - gap - wanted, area.y(), wanted, area.height());
        search.draw(canvas, searchPlace, canvas.fits(hint, wanted - pad, canvas.text) ? hint : brief);
    }

    private void list(Canvas canvas) {
        listPlace = canvas.area(StyleArea.LIST);
        if (shelf.shown.isEmpty()) canvas.textIn(ScreenTexts.text((shelf.all.isEmpty() ? "list.empty" : "list.nothing") + (shelf.section == Section.MOBS ? ".mob" : "")), listPlace, StyleColor.LEATHER_NOTE);
        else shelf.list.draw(canvas, listPlace, (i, place) -> row(canvas, shelf.shown.get(i), place));
    }

    /** What stands at the right end of a row: the tier, how far somebody is, or that it stands for several mobs. */
    private static String end(Line entry, int kills) {
        // With tiers there is no room for the level, then it is in the hover text. The list is sorted by both.
        if (entry.boss()) return entry.tier() > 0 ? ScreenTexts.text("row.tier", entry.tier()) : entry.level() > 0 ? ScreenTexts.text("row.level", entry.level()) : "";
        int last = Steps.last(entry.steps());
        return last > 0 ? kills < last ? kills + "/" + last : "" : entry.special().isPresent() ? ScreenTexts.text("kind.special") : "";
    }

    private void row(Canvas canvas, Line entry, Canvas.Rect place) {
        boolean isSelected = selected != null && entry.key() == selected.key();
        int kills = ClientCodex.kills(entry.key());
        canvas.buttonBox(place, isSelected);
        canvas.spot(place, () -> select(entry));
        int pad = canvas.size(9), box = canvas.size(16), x = place.x() + pad, right = place.right() - pad, y = place.y() + (place.height() - canvas.text.capitals()) / 2;
        box(canvas, new Canvas.Rect(x, place.y() + (place.height() - box) / 2, box, box), isSelected, EntryList.isDone(entry, kills));
        x += box + canvas.size(7);
        String end = end(entry, kills);
        if (!end.isEmpty()) {
            canvas.textRight(end, right, y, canvas.text, isSelected ? StyleColor.ROW_TIER_SELECTED : StyleColor.ROW_TIER);
            right -= canvas.width(end, canvas.text) + canvas.size(6);
        }
        if (entry.found()) {
            int dot = Math.max(1, canvas.size(2));
            right -= Pictures.PIN.width(dot);
            Pictures.PIN.draw(canvas, right, place.y() + (place.height() - Pictures.PIN.height(dot)) / 2, dot, isSelected ? StyleColor.ROW_PIN_SELECTED : StyleColor.ROW_PIN);
            right -= canvas.size(7);
        }
        // Whoever has beaten it knows it, also if the list was never open.
        boolean isNew = entry.boss() && memory().isNew(entry.id()) && kills == 0;
        if (isNew) {
            int dot = canvas.size(9);
            canvas.fill(right - dot, place.y() + (place.height() - dot) / 2, dot, dot, isSelected ? StyleColor.ROW_NEW_SELECTED : StyleColor.ROW_NEW);
            right -= dot + canvas.size(7);
        }
        String name = ScreenTexts.name(entry), fitting = canvas.fit(name, right - x, canvas.text);
        canvas.text(fitting, x, y, canvas.text, isSelected ? StyleColor.SELECTED_TEXT : StyleColor.BUTTON_TEXT);
        List<Component> hover = new ArrayList<>();
        if (!fitting.equals(name)) hover.addAll(List.of(Component.literal(name), Component.literal(entry.modName()).withStyle(ChatFormatting.GRAY)));
        if (entry.boss() && entry.level() > 0) hover.add(Component.translatable("lexiscope.screen.row.level.hover", entry.level()));
        if (entry.found()) hover.add(Component.translatable("lexiscope.screen.map.row.hover"));
        if (isNew) hover.add(Component.translatable("lexiscope.screen.row.new.hover"));
        canvas.tip(place, hover);
    }

    /** With a check mark for what is done. It stays light on the selected row: a dark box looks like a mark there. */
    private static void box(Canvas canvas, Canvas.Rect place, boolean isSelected, boolean isChecked) {
        canvas.box(place, isSelected ? StyleColor.BOX_FILL_SELECTED : StyleColor.BOX_FILL, isSelected ? StyleColor.BOX_BORDER_SELECTED : StyleColor.BOX_BORDER);
        if (!isChecked) return;
        // Down for a third of the way, then up
        int pad = canvas.line + 1, length = place.width() - 2 * pad, turn = length / 3, thick = Math.max(2, place.width() / 5);
        int lowest = place.y() + (place.height() + length - turn - thick) / 2;
        for (int i = 0; i < length; i++) canvas.fill(place.x() + pad + i, lowest - Math.abs(i - turn), 1, thick, isSelected ? StyleColor.BOX_CHECK_SELECTED : StyleColor.BOX_CHECK);
    }

    private Optional<MobDetails> details() {
        return ClientCodex.details(selected.key());
    }

    private void numbers(Canvas canvas) {
        Canvas.Rect area = canvas.area(StyleArea.NUMBERS);
        MobProgress.View progress = details().map(MobDetails::progress).orElse(MobProgress.View.NONE);
        boolean known = details().isPresent();
        var locale = ScreenTexts.locale(minecraft.getLanguageManager().getSelected());
        boolean tried = progress.best() < 1;
        int kills = Math.max(ClientCodex.kills(selected.key()), progress.kills()), next = Steps.next(selected.steps(), kills);
        List<Number> numbers = new ArrayList<>(List.of(
                new Number("kills", Items.IRON_SWORD, ScreenTexts.number(kills, locale), next > 0 ? ScreenTexts.text("next_at", next) : "", next > 0 ? List.of(Component.translatable(next > 1 ? "lexiscope.screen.next_at.hover" : ClientCodex.scans() ? "lexiscope.screen.next_at.hover.scan" : "lexiscope.screen.next_at.hover.one", next)) : List.of()),
                new Number("deaths", Items.SKELETON_SKULL, selected.isHidden() ? ScreenTexts.text("hidden.value") : known ? ScreenTexts.number(progress.deaths(), locale) : "", "", List.of())));
        if (selected.boss()) numbers.add(new Number("best", Items.GOLDEN_APPLE, selected.isHidden() ? ScreenTexts.text("hidden.value") : !known ? "" : tried ? Math.max(1, Math.round(progress.best() * 100)) + "%" : "–", tried ? ScreenTexts.text("best.left") : "", List.of(Component.translatable("lexiscope.screen.best.long"), Component.translatable("lexiscope.screen.best.hover").withStyle(ChatFormatting.GRAY))));
        // At GUI scale 1 and in some languages the words are too wide for the bar, then pictures say the same.
        boolean words = numbers.stream().allMatch(one -> canvas.fits(ScreenTexts.text(one.key), area.width(), canvas.text));
        int step = area.height() / numbers.size(), middle = area.x() + area.width() / 2, head = words ? canvas.text.capitals() : 16 * canvas.line, gap = canvas.size(9);
        for (int i = 0; i < numbers.size(); i++) {
            Number one = numbers.get(i);
            Canvas.Rect place = new Canvas.Rect(area.x(), area.y() + i * step, area.width(), step);
            int y = place.y() + (step - head - 2 * gap - canvas.heading.capitals() - canvas.text.capitals()) / 2 + gap / 2;
            if (words) canvas.textMiddle(ScreenTexts.text(one.key), middle, y, canvas.text, StyleColor.PANEL_HEAD);
            else canvas.icon(new ItemStack(one.icon), new Canvas.Rect(area.x(), y, area.width(), head), canvas.line);
            canvas.textMiddle(one.value, middle, y + head + gap, canvas.largest(one.value, area.width()), StyleColor.PANEL_TEXT);
            if (selected.boss() ? canvas.fits(one.note, area.width(), canvas.text) : !one.note.isEmpty()) canvas.noteIn(one.note, area.x(), y + head + 2 * gap + canvas.heading.capitals(), area.width(), StyleColor.PANEL_NOTE);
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
        String name = ScreenTexts.name(selected);
        Style.Letters letters = canvas.largest(name, area.width());
        int y = area.y() + canvas.size(9), capitals = canvas.heading.capitals();
        String fitting = canvas.fit(name, area.width(), letters);
        canvas.text(fitting, area.x(), y + (capitals - letters.capitals()) / 2, letters, StyleColor.PAGE_TEXT);
        if (!fitting.equals(name)) canvas.tip(new Canvas.Rect(area.x(), y, area.width(), capitals), List.of(Component.literal(name)));
        y += capitals + canvas.size(15);

        String tier = !selected.boss() ? ScreenTexts.text("kind." + selected.kind().getSerializedName()) : selected.miniboss() ? selected.tier() > 0 ? ScreenTexts.text("miniboss.tier", selected.tier()) : ScreenTexts.text("miniboss") : selected.tier() > 0 ? ScreenTexts.text("tier", selected.tier()) : "";
        if (selected.boss() && selected.level() > 0) tier = tier.isEmpty() ? ScreenTexts.text("row.level.hover", selected.level()) : tier + ", " + ScreenTexts.text("row.level", selected.level());
        canvas.textRight(tier, area.right(), y, canvas.text, StyleColor.PAGE_TIER);
        int room = area.width() - (tier.isEmpty() ? 0 : canvas.width(tier, canvas.text) + canvas.size(8));
        String modName = selected.isHidden() ? ScreenTexts.text("hidden.value") : selected.modName(), mod = canvas.fit(modName, room, canvas.text);
        canvas.text(mod, area.x(), y, canvas.text, StyleColor.PAGE_NOTE);
        if (!mod.equals(modName)) canvas.tip(new Canvas.Rect(area.x(), y, room, canvas.text.capitals()), List.of(Component.literal(modName)));
        y += canvas.text.capitals() + canvas.size(15);

        int gap = canvas.size(6), width = (area.width() - 2 * gap) / 3, height = canvas.size(41);
        // Without quests the first one is open until they are there again.
        Tab open = tab == Tab.QUEST && quests.isEmpty() ? Tab.INFO : tab;
        for (Tab one : Tab.values()) {
            if (one == Tab.QUEST && quests.isEmpty()) continue;
            Canvas.Rect place = new Canvas.Rect(area.x() + one.ordinal() * (width + gap), y, width, height);
            boolean isOpen = one == open;
            canvas.box(place, isOpen ? StyleColor.TAB_SELECTED_FILL : canvas.isOver(place) ? StyleColor.TAB_HOVER_FILL : StyleColor.TAB_FILL, StyleColor.TAB_BORDER);
            canvas.textIn(ScreenTexts.text("tab." + one.name().toLowerCase(Locale.ROOT)), place, isOpen ? StyleColor.TAB_SELECTED_TEXT : StyleColor.TAB_TEXT);
            if (one == Tab.QUEST && quests.get().waiting()) {
                // On the corner of the tab, where nothing is written.
                int dot = Math.max(canvas.size(17), 5 * canvas.line), out = canvas.size(6);
                canvas.box(new Canvas.Rect(place.right() - dot + out, place.y() - out, dot, dot), StyleColor.TAB_DOT, StyleColor.TAB_DOT_BORDER);
                canvas.tip(place, List.of(Component.translatable("lexiscope.screen.tab.quest.waiting")));
            }
            if (!isOpen) canvas.spot(place, () -> {
                tab = one;
                reopening = null;
                page.to(0);
                panel = null;
                selectedAt = Util.getMillis();
            });
        }
        y += height + canvas.size(21);

        Canvas.Rect body = new Canvas.Rect(area.x(), y, area.width(), area.bottom() - y);
        boolean isLate = Util.getMillis() - selectedAt > PATIENCE;
        if (reopening != null && (page.most() >= reopening.at || Util.getMillis() - selectedAt > REOPENING)) {
            page.to(reopening.at);
            reopening = null;
        }
        int top = body.y() - page.at();
        canvas.clip(body);
        pageBody = body;
        int end = switch (open) {
            case INFO -> new InfoPage(canvas, body, minecraft, this).draw(selected, details(), top, isLate);
            case DROPS -> new DropsPage(canvas, body, minecraft, this, selected).draw(top, isLate);
            case QUEST -> new QuestPage(canvas, body, minecraft, this, selected, quests.get()).draw(top);
        };
        canvas.unclip();
        page.fit(body.height(), end - top);
        page.draw(canvas, new Canvas.Rect(area.right() + canvas.size(8), body.y(), canvas.size(6), body.height()), StyleColor.PAGE_SCROLLBAR_TRACK, StyleColor.PAGE_SCROLLBAR_THUMB);
    }

    // ------------------------------------------------------------ quests

    /** The book opens on top, closing it leads back to this screen. */
    @Override
    public void openQuest(QuestBook.Entry quest) {
        if (!ClientQuests.open(quest)) answer("quest.failed");
    }

    @Override
    public void showQuest(QuestBook.Entry next) {
        quest = next.id();
        openBlocks.clear();
        page.to(0);
        lookForQuests();
    }

    @Override
    public boolean showsAll(String block) {
        return openBlocks.contains(block);
    }

    @Override
    public void showAll(String block) {
        openBlocks.add(block);
    }

    @Override
    public void picture(Canvas.Rect place, float size, QuestViewer.Picture picture) {
        pictures.add(new PagePicture(place, size, picture));
    }

    /** Like the icon for the style, they would lie below all boxes otherwise. Another mod draws them, so they can fail. */
    private void pagePictures(Canvas canvas) {
        if (pictures.isEmpty() || picturesFail) return;
        canvas.begin();
        canvas.clip(pageBody);
        for (PagePicture one : pictures) {
            canvas.graphics.pose().pushPose();
            canvas.graphics.pose().translate(one.place.x() + (one.place.width() - 16 * one.size) / 2, one.place.y() + (one.place.height() - 16 * one.size) / 2, 0);
            canvas.graphics.pose().scale(one.size, one.size, 1);
            RenderSystem.enableBlend();
            try {
                one.picture.draw(canvas.graphics);
            } catch (RuntimeException | LinkageError e) {
                picturesFail = true;
                Constants.LOG.error("Lexiscope: an icon of a quest can't be drawn, so none of these show until the next start", e);
            }
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            canvas.graphics.pose().popPose();
        }
        canvas.unclip();
        canvas.end();
    }

    // ------------------------------------------------------------ in place of the list

    private void panel(Canvas canvas) {
        Canvas.Rect head = canvas.area(StyleArea.HEADER), list = listPlace = canvas.area(StyleArea.LIST);
        searchPlace = new Canvas.Rect(0, 0, 0, 0);
        String back = ScreenTexts.text(selected, "back");
        int width = canvas.width(back, canvas.text) + canvas.size(26), foot = canvas.size(26);
        Canvas.Rect place = new Canvas.Rect(head.right() - width, head.y(), width, head.height());
        canvas.button(place, back, false);
        canvas.spot(place, () -> panel = null);
        panel.draw(canvas, new Canvas.Rect(head.x(), head.y(), head.width() - width - canvas.size(8), head.height()), new Canvas.Rect(list.x(), list.y(), list.width(), list.height() - foot),
                new Canvas.Rect(list.x(), list.bottom() - foot, head.width(), foot));
    }

    @Override
    public void toggle(Panel next) {
        panel = open().equals(next.key) ? null : next;
    }

    @Override
    public void open(Panel next) {
        panel = next;
    }

    @Override
    public String open() {
        return panel == null ? "" : panel.key;
    }

    @Override
    public void copy(String id) {
        minecraft.keyboardHandler.setClipboard(id);
        answer("tables.copied");
    }

    private void answer(String key) {
        answer = Component.translatable("lexiscope.screen." + key);
        answered = Util.getMillis();
    }

    @Override
    public MapStops.State map(Optional<List<Find>> finds) {
        return stops.state(selected.key(), MapViewer.get().isPresent() ? finds : Optional.empty(), minecraft.level.dimension().location(), minecraft.player.blockPosition());
    }

    /** The map opens on top, closing it leads back to this screen. */
    @Override
    public void showOnMap(Find find) {
        if (MapViewer.get().filter(map -> map.show(find)).isPresent()) stops.show(find);
        else answer("map.failed");
    }

    /** The server checks it again and sends nothing to others. */
    @Override
    public boolean mayShowTables() {
        return minecraft.player.hasPermissions(2) || minecraft.player.isCreative();
    }

    @Override
    public boolean showsTables() {
        return showsTables && mayShowTables();
    }

    @Override
    public void switchTables() {
        showsTables = !showsTables;
        panel = null;
        ClientCodex.send(new ListRequest(showsTables()));
        if (selected != null) ask();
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
            search.click(canvas(null, mouseX, mouseY), searchPlace, x);
            return true;
        }
        setFocused(null);
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && stylePlace.has(x, y)) {
            click();
            Styles.chooseNext();
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && showRecipes(picked, false)) return true;
        if (recipeKey(InputConstants.Type.MOUSE.getOrCreate(button))) return true;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        for (Canvas.Spot spot : spots) {
            if (!spot.place().has(x, y)) continue;
            click();
            spot.action().run();
            return true;
        }
        drag = selected == null ? Drag.NONE : panel != null && panel.scroller.has(x, y) ? Drag.PANEL : panel == null && shelf.list.scroller.has(x, y) ? Drag.LIST : page.has(x, y) ? Drag.PAGE : modelPlace.has(x, y) ? Drag.MODEL : Drag.NONE;
        dragBar(y);
        return drag != Drag.NONE;
    }

    /** Nothing happens without a mod that shows recipes. Its window leads back to this screen, where everything is still as it was. */
    private boolean showRecipes(ItemStack item, boolean uses) {
        if (item.isEmpty() || RecipeViewer.get().isEmpty()) return false;
        click();
        RecipeViewer.get().get().show(item, uses);
        return true;
    }

    private boolean recipeKey(InputConstants.Key key) {
        for (boolean uses : new boolean[] {false, true}) if (RecipeViewer.get().filter(viewer -> viewer.isFor(key, uses)).isPresent()) return showRecipes(hovered, uses);
        return false;
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (drag == Drag.NONE) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        if (drag == Drag.MODEL) model.turn(dragX * 1.5);
        dragBar(pixelY(mouseY));
        return true;
    }

    private void dragBar(int y) {
        switch (drag) {
            case LIST -> shelf.list.scroller.dragTo(y);
            case PAGE -> page.dragTo(y);
            case PANEL -> {
                if (panel != null) panel.scroller.dragTo(y);
            }
            default -> {}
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
        if (listPlace.has(x, y)) (panel == null ? shelf.list.scroller : panel.scroller).by(by);
        else if (shelf.filter.has(x, y)) shelf.filter.by(by);
        else if (pagePlace.has(x, y)) scrollPage(by * 2 * canvas(null, mouseX, mouseY).lineHeight(Styles.active().fonts(scale()).text()));
        else return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        return true;
    }

    private void scrollPage(int by) {
        reopening = null;
        page.by(by);
    }

    // ------------------------------------------------------------ keys

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean typing = getFocused() == search;
        if (!typing && recipeKey(InputConstants.getKey(keyCode, scanCode))) return true;
        switch (keyCode) {
            // The first one leads back to the list, only the next one closes the screen.
            case InputConstants.KEY_ESCAPE -> {
                if (panel != null) {
                    panel = null;
                    return true;
                }
            }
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
        List<Line> shown = shelf.shown;
        if (shown.isEmpty()) return true;
        int at = selected == null ? -1 : shown.indexOf(selected);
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
