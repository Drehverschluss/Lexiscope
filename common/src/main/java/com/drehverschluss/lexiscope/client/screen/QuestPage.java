package com.drehverschluss.lexiscope.client.screen;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.ClientQuests;
import com.drehverschluss.lexiscope.client.QuestViewer.Page;
import com.drehverschluss.lexiscope.client.QuestViewer.Picture;
import com.drehverschluss.lexiscope.client.QuestViewer.RewardLine;
import com.drehverschluss.lexiscope.client.QuestViewer.State;
import com.drehverschluss.lexiscope.client.QuestViewer.TaskLine;
import com.drehverschluss.lexiscope.client.QuestViewer.Unit;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.ui.Canvas;
import com.drehverschluss.lexiscope.client.ui.Pictures;
import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.quests.QuestBook.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The tab "Quest": what the quest about this boss or mob wants and gives. Nothing can be taken here, the button opens the quest book. */
final class QuestPage {
    /** More tasks or rewards than this open with a click. Nobody needs "+1 more" where the one would fit as well. */
    private static final int MOST = 5;

    /** What the page needs from the screen around it. */
    interface Host {
        void openQuest(Entry quest);

        void showQuest(Entry quest);

        /** Is every line of this block shown. */
        boolean showsAll(String block);

        void showAll(String block);

        /** Draws something that is not an item, after everything else. */
        void picture(Canvas.Rect place, float size, Picture picture);
    }

    private final Canvas canvas;
    private final Canvas.Rect body;
    private final Locale locale;
    private final Host host;
    private final Line entry;
    private final ClientQuests.View quests;

    QuestPage(Canvas canvas, Canvas.Rect body, Minecraft minecraft, Host host, Line entry, ClientQuests.View quests) {
        this.canvas = canvas;
        this.body = body;
        this.host = host;
        this.entry = entry;
        this.quests = quests;
        locale = ScreenTexts.locale(minecraft.getLanguageManager().getSelected());
    }

    /** @return the place below the last line */
    int draw(int y) {
        if (entry.isHidden()) y = unscanned(y);
        else if (quests.page().isEmpty()) y = canvas.paragraph(ScreenTexts.text(entry, "quest.none"), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_BODY) + canvas.size(12);
        else y = quest(quests.page().get(), quests.shown().orElseThrow(), y);
        if (quests.tier().all() == 0) return y - canvas.size(12);
        return canvas.paragraph(ScreenTexts.text("quest.tier", entry.tier(), quests.tier().done(), quests.tier().all()), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_NOTE);
    }

    /** The quest would say which boss it is. */
    private int unscanned(int y) {
        String title = ScreenTexts.text("tab.quest");
        canvas.text(title, body.x(), y, canvas.heading, StyleColor.PAGE_TEXT);
        y += canvas.heading.capitals() + canvas.size(12);
        canvas.text(ScreenTexts.text("hidden.value"), body.x(), y, canvas.text, StyleColor.PAGE_FAINT);
        y += canvas.lineHeight(canvas.text) + canvas.size(4);
        return canvas.paragraph(ScreenTexts.appearsHint(entry, ClientCodex.scanner().orElse(BossSteps.USUAL)), body.x(), y, body.width(), canvas.text, StyleColor.PAGE_BODY) + canvas.size(12);
    }

    private int quest(Page page, Entry quest, int y) {
        // A long name takes as many lines as it needs, in smaller letters.
        Style.Letters letters = canvas.largest(page.name(), body.width());
        if (canvas.fits(page.name(), body.width(), letters)) {
            canvas.text(page.name(), body.x(), y + (canvas.heading.capitals() - letters.capitals()) / 2, letters, StyleColor.PAGE_TEXT);
            y += canvas.heading.capitals() + canvas.size(14);
        } else y = canvas.paragraph(page.name(), body.x(), y, body.width(), letters, StyleColor.PAGE_TEXT) + canvas.size(4);

        String state = ScreenTexts.text("quest.state." + page.state().name().toLowerCase(Locale.ROOT));
        canvas.textRight(state, right(), y, canvas.text, page.state() == State.DONE ? StyleColor.PAGE_DONE : page.state() == State.WAITING ? StyleColor.PAGE_WAITING : StyleColor.PAGE_NOTE);
        int room = right() - body.x() - canvas.width(state, canvas.text) - canvas.size(12);
        String chapter = canvas.fit(page.chapter(), room, canvas.text);
        canvas.text(chapter, body.x(), y, canvas.text, StyleColor.PAGE_NOTE);
        if (!chapter.equals(page.chapter())) hover(new Canvas.Rect(body.x(), y, room, canvas.text.capitals()), List.of(Component.literal(page.chapter())));
        y += canvas.lineHeight(canvas.text);
        for (String note : notes(page)) y = canvas.paragraph(note, body.x(), y + canvas.size(4), body.width(), canvas.text, StyleColor.PAGE_BODY);
        y += canvas.size(14);

        if (!page.tasks().isEmpty()) {
            y = head("quest.tasks", y);
            int most = most("tasks", page.tasks().size());
            for (TaskLine task : page.tasks().subList(0, most)) y = task(task, page.state() == State.DONE || page.state() == State.WAITING, y);
            y = more("tasks", page.tasks().size() - most, y) + canvas.size(14);
        }
        if (!page.rewards().isEmpty()) {
            y = head("quest.rewards", y);
            int most = most("rewards", page.rewards().size());
            for (RewardLine reward : page.rewards().subList(0, most)) y = reward(reward, y);
            y = more("rewards", page.rewards().size() - most, y) + canvas.size(14);
        }
        y = button(ScreenTexts.text(page.state() == State.WAITING ? "quest.claim" : "quest.open"), quest, y) + canvas.size(12);
        return quests.next().isPresent() ? others(quests.next().get(), y) + canvas.size(8) : y;
    }

    private static List<String> notes(Page page) {
        List<String> notes = new ArrayList<>();
        if (page.state() == State.LOCKED) notes.add(!page.before().name().isEmpty() ? ScreenTexts.text("quest.before", page.before().name()) : ScreenTexts.text(page.before().count() > 1 ? "quest.before.some" : page.before().count() == 1 ? "quest.before.one" : "quest.before.excluded"));
        page.repeats().ifPresent(seconds -> notes.add(seconds == 0 ? ScreenTexts.text("quest.repeats") : ScreenTexts.text("quest.repeats.in", ScreenTexts.duration(seconds))));
        if (page.isSecret()) notes.add(ScreenTexts.text("quest.secret"));
        return notes;
    }

    // ------------------------------------------------------------ parts

    /** Where words at the right end stop. Right at the edge the last dot of a letter would be cut off. */
    private int right() {
        return body.right() - canvas.size(4);
    }

    private int head(String key, int y) {
        canvas.text(ScreenTexts.text(key), body.x(), y, canvas.heading, StyleColor.PAGE_TEXT);
        return y + canvas.heading.capitals() + canvas.size(6);
    }

    private int most(String block, int all) {
        return host.showsAll(block) || all <= MOST + 1 ? all : MOST;
    }

    private int more(String block, int left, int y) {
        return left == 0 ? y : small(ScreenTexts.text("drops.more", left), List.of(), () -> host.showAll(block), y);
    }

    /** Not for what is scrolled away. */
    private void hover(Canvas.Rect place, List<Component> lines) {
        if (canvas.isOver(body)) canvas.tip(place, lines);
    }

    private void spot(Canvas.Rect place, Runnable action) {
        int top = Math.max(place.y(), body.y()), bottom = Math.min(place.bottom(), body.bottom());
        if (bottom > top) canvas.spot(new Canvas.Rect(place.x(), top, place.width(), bottom - top), action);
    }

    private boolean isSeen(Canvas.Rect place) {
        return place.bottom() > body.y() && place.y() < body.bottom();
    }

    /** A line of text that can be clicked. */
    private int small(String text, List<Component> hover, Runnable action, int y) {
        Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), canvas.size(30));
        if (canvas.isOver(body) && canvas.isOver(place)) canvas.fill(place.x(), place.y(), place.width(), place.height(), StyleColor.PAGE_HOVER_FILL);
        canvas.text(text, body.x() + canvas.size(4), y + (place.height() - canvas.text.capitals()) / 2, canvas.text, StyleColor.PAGE_ID);
        hover(place, hover);
        spot(place, action);
        return place.bottom();
    }

    /** One line of a block: the name, and something at the right end. @return the place for the name, as long as the name may be */
    private Canvas.Rect line(int y, int height, int left, String name, String end, StyleColor endColor, List<Component> hover) {
        Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), height);
        if (!isSeen(place)) return place;
        int middle = y + (place.height() - canvas.line - canvas.text.capitals()) / 2, right = right() - (end.isEmpty() ? 0 : canvas.width(end, canvas.text) + canvas.size(12));
        canvas.fill(place.x(), place.bottom() - canvas.line, place.width(), canvas.line, StyleColor.PAGE_LINE);
        canvas.textRight(end, right(), middle, canvas.text, endColor);
        String fitting = canvas.fit(name, right - body.x() - left, canvas.text);
        canvas.text(fitting, body.x() + left, middle, canvas.text, StyleColor.PAGE_TEXT);
        List<Component> lines = new ArrayList<>(hover);
        if (!fitting.equals(name)) lines.addFirst(Component.literal(name));
        hover(place, lines);
        return place;
    }

    /** @param isOver what nobody has to do any more is not open either */
    private int task(TaskLine task, boolean isOver, int y) {
        String name = task.kill().map(mob -> ScreenTexts.text("quest.kill", ScreenTexts.name(mob))).orElse(task.name());
        boolean hasStarted = !task.most().isEmpty() && !task.progress().equals("0");
        String progress = task.most().isEmpty() ? ScreenTexts.text("quest.todo") : ScreenTexts.text("quest.progress", task.progress(), task.most()), optional = ScreenTexts.text("quest.optional");
        String end = task.isDone() ? ScreenTexts.text("quest.done") : !task.isOptional() ? progress : hasStarted && !isOver ? optional + ", " + progress : optional;
        // Where somebody can see how many it takes, the word alone is enough.
        List<Component> hover = task.isOptional() && !task.isDone() && !task.most().isEmpty() && !hasStarted ? List.of(Component.literal(progress)) : List.of();
        Canvas.Rect place = line(y, canvas.size(34), 0, name, end, task.isDone() ? StyleColor.PAGE_DONE : StyleColor.PAGE_NOTE, task.item().isEmpty() ? hover : List.of());
        item(place, task.item());
        return place.bottom();
    }

    private void item(Canvas.Rect place, ItemStack item) {
        if (item.isEmpty() || !canvas.isOver(body) || !isSeen(place)) return;
        canvas.tip(place, item);
        canvas.pick(place, item);
    }

    private int reward(RewardLine reward, int y) {
        int dot = canvas.itemDot(), left = 16 * dot + canvas.size(12);
        String name = switch (reward.unit()) {
            case NONE -> reward.name();
            case XP -> ScreenTexts.text("quest.xp", ScreenTexts.number(Double.parseDouble(reward.amount()), locale));
            case LEVELS -> ScreenTexts.text(reward.amount().equals("1") ? "quest.level" : "quest.levels", ScreenTexts.number(Double.parseDouble(reward.amount()), locale));
        };
        String end = reward.isClaimed() ? ScreenTexts.text("quest.claimed") : reward.unit() == Unit.NONE && !reward.amount().isEmpty() ? "×" + reward.amount().replace('-', '–') : "";
        List<Component> hover = new ArrayList<>(reward.hover());
        if (reward.isClaimed() && reward.isItem() && !reward.amount().isEmpty()) name = name + " ×" + reward.amount().replace('-', '–');
        Canvas.Rect place = line(y, Math.max(canvas.size(34), 16 * dot + canvas.line), left, name, end, reward.isClaimed() ? StyleColor.PAGE_DONE : StyleColor.PAGE_NOTE, reward.isItem() ? List.of() : hover);
        if (!isSeen(place)) return place.bottom();
        Canvas.Rect icon = new Canvas.Rect(body.x() + canvas.size(4), y, 16 * dot, place.height() - canvas.line);
        if (!reward.item().isEmpty()) canvas.icon(reward.item(), icon, dot);
        else if (reward.picture() != null) host.picture(icon, dot, reward.picture());
        if (reward.isItem()) item(place, reward.item());
        return place.bottom();
    }

    private int button(String text, Entry quest, int y) {
        Canvas.Rect place = new Canvas.Rect(body.x(), y, body.width(), canvas.size(52));
        canvas.box(place, canvas.isOver(body) && canvas.isOver(place) ? StyleColor.QUEST_HOVER_FILL : StyleColor.QUEST_FILL, StyleColor.QUEST_BORDER);
        String fitting = canvas.fit(text, place.width() - canvas.size(16), canvas.text);
        canvas.textIn(fitting, place, StyleColor.QUEST_TEXT);
        if (!fitting.equals(text)) hover(place, List.of(Component.literal(text)));
        spot(place, () -> host.openQuest(quest));
        return place.bottom();
    }

    /** Which one of several quests about the same boss this is. A click shows the next one. */
    private int others(Entry next, int y) {
        String text = ScreenTexts.text("quest.number", quests.number(), quests.quests().size());
        int bottom = small(text, List.of(Component.translatable("lexiscope.screen.quest.next.hover")), () -> host.showQuest(next), y), dot = Math.max(1, canvas.size(2));
        Pictures.NEXT.draw(canvas, body.x() + canvas.size(4) + canvas.width(text, canvas.text) + canvas.size(8), (y + bottom - Pictures.NEXT.height(dot)) / 2, dot, StyleColor.PAGE_ID);
        return quests.othersWait() ? canvas.paragraph(ScreenTexts.text("quest.next.waiting"), body.x() + canvas.size(4), bottom + canvas.size(2), body.width() - canvas.size(4), canvas.text, StyleColor.PAGE_WAITING) : bottom;
    }
}
