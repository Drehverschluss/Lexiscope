package com.drehverschluss.lexiscope.quests;

import com.drehverschluss.lexiscope.quests.QuestBook.Entry;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.entity.EntityType;

/** Which quests belong to a mob, and which one comes first. The same for the screen, the server and the check. */
public final class Quests {
    /** How many quests of a tier are done. */
    public record Count(int done, int all) {
        public static final Count NONE = new Count(0, 0);

        public Count plus(Count other) {
            return new Count(done + other.done, all + other.all);
        }
    }

    private Quests() {}

    /**
     * Everything in the book about a mob, also what the player can't see yet.
     *
     * @param named the ids from the file of the mob. If the book has one of them, only they count
     */
    public static List<Entry> of(QuestBook book, EntityType<?> mob, List<String> named) {
        List<Entry> byFile = distinct(named.stream().flatMap(id -> book.byId(id).stream()).toList());
        return byFile.isEmpty() ? distinct(book.toKill(mob)) : byFile;
    }

    private static List<Entry> distinct(List<Entry> quests) {
        Set<String> ids = new HashSet<>();
        return quests.stream().filter(quest -> ids.add(quest.id())).toList();
    }

    public static List<Entry> visible(List<Entry> quests) {
        return quests.stream().filter(Entry::isVisible).toList();
    }

    /** What the player can work on right now, then what comes later, then simply the first one of the book. A bounty never pushes itself to the front. */
    public static Optional<Entry> first(List<Entry> visible) {
        return visible.stream().filter(quest -> isOpen(quest) && !quest.isLocked()).findFirst().or(() -> visible.stream().filter(Quests::isOpen).findFirst()).or(() -> visible.stream().findFirst());
    }

    private static boolean isOpen(Entry quest) {
        return !quest.isDone() && !quest.isRepeatable();
    }

    /** Every quest once, without bounties, which are never really done, and without what is still hidden: also a number could give it away. */
    public static Count count(Collection<Entry> quests) {
        Set<String> ids = new HashSet<>();
        int done = 0;
        for (Entry quest : quests) if (!quest.isRepeatable() && quest.isVisible() && ids.add(quest.id()) && quest.isDone()) done++;
        // Only what was visible got an id.
        return new Count(done, ids.size());
    }
}
