package com.drehverschluss.lexiscope.quests;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.EntityType;

/** The quests of another mod, as FTB Quests has them, the way one player sees them. Nothing in here ever changes anything there. */
public interface QuestBook {
    /** One quest. Asked again every time, so its answers are always the ones of this moment. */
    interface Entry {
        /** As in the field {@code quests} of a file. Two with the same id are the same quest. */
        String id();

        /** Does the book show it to the player yet. */
        boolean isVisible();

        /** Something else has to be done first. */
        boolean isLocked();

        boolean isDone();

        /** It is done, and the player has not taken all rewards yet. */
        boolean isWaiting();

        /** It can be done again and again, like a bounty. */
        boolean isRepeatable();
    }

    /** A book without quests is as good as none. */
    boolean isEmpty();

    Optional<Entry> byId(String id);

    /** Every quest with the task to kill exactly this mob, also hidden ones, in the order of the book. A task for a whole tag does not count. */
    List<Entry> toKill(EntityType<?> mob);
}
