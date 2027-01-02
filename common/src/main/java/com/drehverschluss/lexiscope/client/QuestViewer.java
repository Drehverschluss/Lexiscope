package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.quests.QuestBook;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

/** A mod with quests whose book can be opened. Asked through {@link ClientQuests}, on the client thread only. */
public interface QuestViewer {
    /** As the own team sees it. Empty if this server has none, if it is still on its way, and if the player may not open it. */
    Optional<QuestBook> book();

    Page page(QuestBook.Entry quest);

    /** Opens the book at this quest. Closing it has to lead back to the screen that was open. @return false if it can't be opened now */
    boolean open(QuestBook.Entry quest);

    /** Nothing of the world that was open may ever come back. */
    void left();

    enum State { LOCKED, OPEN, DONE, WAITING }

    /** Something that is not an item, drawn with a size of 16 in the corner at 0, 0. */
    interface Picture {
        void draw(GuiGraphics graphics);
    }

    /**
     * Everything about one quest at this moment. All names can have any length, but no colors.
     *
     * @param before what is missing if it is locked, for example the name of the quest before it. Can be empty
     * @param isSecret the book does not show the tasks and rewards yet
     * @param repeats seconds until it can be done again, 0 if it can be right now. Empty for a usual one
     */
    record Page(String name, String chapter, State state, Before before, boolean isSecret, Optional<Long> repeats, List<TaskLine> tasks, List<RewardLine> rewards) {}

    /** @param count so many other things have to be done first, at least. 0 if nobody knows */
    record Before(String name, int count) {
        public static final Before NOTHING = new Before("", 0);
    }

    /**
     * @param kill the name comes from this mob
     * @param item for its hover text, can be empty
     * @param progress how much of {@code most} is done. Both are empty if there is only done or not done
     */
    record TaskLine(String name, Optional<EntityType<?>> kill, ItemStack item, boolean isOptional, boolean isDone, String progress, String most) {}

    /**
     * @param amount before the word of {@code unit}, or "3" or "1-3" for an item. Can be empty
     * @param item what it is or what its icon shows, can be empty
     * @param isItem it is this item, so the hover text is the one of the item
     * @param picture if the icon is no item
     */
    record RewardLine(String name, Unit unit, String amount, ItemStack item, boolean isItem, @Nullable Picture picture, boolean isClaimed, List<Component> hover) {}

    enum Unit { NONE, XP, LEVELS }
}
