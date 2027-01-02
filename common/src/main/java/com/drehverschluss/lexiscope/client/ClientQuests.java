package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.QuestViewer.Page;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.quests.QuestBook;
import com.drehverschluss.lexiscope.quests.QuestBook.Entry;
import com.drehverschluss.lexiscope.quests.Quests;
import com.drehverschluss.lexiscope.quests.Quests.Count;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import javax.annotation.Nullable;

/** What the tab "Quest" shows. Without a mod with quests, and after an error of it, there is none. Without client classes, so that the fixed tests can use it. */
public final class ClientQuests {
    /**
     * @param quests everything about this entry the book shows to the player
     * @param shown the one the page is about, empty without any
     * @param waiting one of them has a reward for the player
     * @param tier of the quests of all bosses with the same tier, {@link Count#NONE} without a tier
     */
    public record View(List<Entry> quests, Optional<Entry> shown, Optional<Page> page, boolean waiting, Count tier) {
        /** A reward waits in one of those that are not on the page. */
        public boolean othersWait() {
            return quests.stream().anyMatch(quest -> quest.isWaiting() && !shown.map(Entry::id).equals(Optional.of(quest.id())));
        }

        /** The place of the one on the page, in the order of the book and from 1 on. */
        public int number() {
            return quests.stream().map(Entry::id).toList().indexOf(shown.orElseThrow().id()) + 1;
        }

        /** After the one on the page, and after the last one the first. */
        public Optional<Entry> next() {
            if (quests.size() < 2) return Optional.empty();
            List<String> ids = quests.stream().map(Entry::id).toList();
            return Optional.of(quests.get((ids.indexOf(shown.orElseThrow().id()) + 1) % ids.size()));
        }
    }

    @Nullable
    private static QuestViewer viewer;

    private ClientQuests() {}

    /** @param quests null for none */
    public static void set(@Nullable QuestViewer quests) {
        viewer = quests;
    }

    private static <T> Optional<T> ask(Function<QuestViewer, Optional<T>> question) {
        if (viewer == null) return Optional.empty();
        try {
            return question.apply(viewer);
        } catch (RuntimeException | LinkageError e) {
            viewer = null;
            Constants.LOG.error("Lexiscope: no more quests until the next start, the mod with the quests throws an error", e);
            return Optional.empty();
        }
    }

    static void left() {
        ask(one -> {
            one.left();
            return Optional.empty();
        });
    }

    /**
     * Empty if there is no tab. Looks at every boss of the tier, so once in a tick is enough.
     *
     * @param all every entry the player knows of
     * @param chosen the id of the quest the page was about, it stays there as long as it is possible
     */
    public static Optional<View> view(Line entry, List<Line> all, @Nullable String chosen) {
        return ask(one -> one.book().filter(book -> !book.isEmpty()).map(book -> {
            List<Entry> quests = entry.isHidden() || entry.special().isPresent() ? List.of() : Quests.visible(Quests.of(book, entry.type(), entry.quests()));
            Optional<Entry> shown = quests.stream().filter(quest -> quest.id().equals(chosen)).findFirst().or(() -> Quests.first(quests));
            return new View(quests, shown, shown.map(one::page), quests.stream().anyMatch(Entry::isWaiting), entry.boss() && entry.tier() > 0 ? tier(book, all, entry.tier()) : Count.NONE);
        }));
    }

    /** The server counts for the bosses the player has not found yet, without saying more about them. */
    private static Count tier(QuestBook book, List<Line> all, int tier) {
        Stream<Line> known = all.stream().filter(line -> line.boss() && line.tier() == tier && !line.isHidden());
        return Quests.count(known.flatMap(line -> Quests.of(book, line.type(), line.quests()).stream()).toList()).plus(ClientCodex.hiddenQuests(tier));
    }

    /** @return false if the book can't be opened now */
    public static boolean open(Entry quest) {
        return ask(one -> Optional.of(one.open(quest))).orElse(false);
    }
}
