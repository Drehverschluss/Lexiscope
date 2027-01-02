package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.QuestViewer;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.quests.QuestBook;
import dev.ftb.mods.ftblibrary.icon.Icon;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObject;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.reward.ItemReward;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import dev.ftb.mods.ftbquests.quest.reward.RewardAutoClaim;
import dev.ftb.mods.ftbquests.quest.reward.XPLevelsReward;
import dev.ftb.mods.ftbquests.quest.reward.XPReward;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbquests.quest.task.KillTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

/** FTB Quests on the client, where the server has sent the whole book and the progress of the own team. Only reads, rewards are only taken in its own window. */
final class FtbQuestsViewer implements QuestViewer {
    /** The book of the world before. FTB Quests keeps it until another one comes, so on a server without FTB Quests it would still be there. */
    @Nullable
    private ClientQuestFile old;
    @Nullable
    private FtbQuestBook.Index index;
    /** What a reward shows as long as the book does not change. */
    private final Map<Long, Shown> rewards = new HashMap<>();

    /** @param icon null for a reward whose icon can't be read */
    private record Shown(String name, Unit unit, String amount, ItemStack item, @Nullable Icon icon, List<Component> hover) {}

    FtbQuestsViewer() throws NoSuchMethodException {
        FtbQuestBook.tryOut();
        ClientQuestFile.class.getMethod("openGui");
        QuestScreen.class.getMethod("open", QuestObject.class, boolean.class);
        QuestScreen.class.getMethod("tick");
        QuestObjectBase.class.getMethod("getIcon");
        Icon.class.getMethod("getIngredient");
        Reward.class.getMethod("addMouseOverText", TooltipList.class);
        ItemReward.class.getMethod("getButtonText");
    }

    @Override
    public void left() {
        old = ClientQuestFile.INSTANCE;
        index = null;
        rewards.clear();
    }

    /** While it is locked nobody can open it, and until the progress of the team is there it is locked as well. */
    @Override
    public Optional<QuestBook> book() {
        ClientQuestFile file = ClientQuestFile.INSTANCE;
        if (file == null || file == old || Minecraft.getInstance().player == null || file.selfTeamData.isLocked() || file.isDisableGui() && !file.canEdit()) return Optional.empty();
        if (index == null || !index.isFor(file)) {
            index = new FtbQuestBook.Index(file);
            rewards.clear();
        }
        return Optional.of(new FtbQuestBook(index, new FtbQuestBook.View(file.selfTeamData, Minecraft.getInstance().player.getUUID(), file.canEdit())));
    }

    private static Quest quest(QuestBook.Entry quest) {
        return ((FtbQuestBook.One) quest).quest();
    }

    /** The book does not even open such a quest. */
    private static boolean isSecret(QuestBook.Entry one) {
        FtbQuestBook.View view = ((FtbQuestBook.One) one).view();
        return !view.seesAll() && quest(one).hideDetailsUntilStartable() && !view.team().canStartTasks(quest(one));
    }

    @Override
    public boolean open(QuestBook.Entry one) {
        QuestScreen screen = ClientQuestFile.openGui();
        if (screen == null) return false;
        // Otherwise it goes back to the chapter of the last time a moment later.
        screen.tick();
        Quest quest = quest(one);
        if (isSecret(one)) {
            screen.open(quest.getChapter(), true);
            screen.questPanel.scrollTo(quest.getX() + 0.5, quest.getY() + 0.5);
        } else screen.open(quest, true);
        return true;
    }

    // ------------------------------------------------------------ what it says

    private static String name(QuestObjectBase object) {
        return ScreenTexts.oneLine(object.getTitle());
    }

    @Override
    public Page page(QuestBook.Entry one) {
        Quest quest = quest(one);
        FtbQuestBook.View view = ((FtbQuestBook.One) one).view();
        TeamData team = view.team();
        State state = one.isWaiting() ? State.WAITING : one.isDone() ? State.DONE : one.isLocked() ? State.LOCKED : State.OPEN;
        boolean isSecret = isSecret(one);
        List<TaskLine> tasks = new ArrayList<>();
        List<RewardLine> rewards = new ArrayList<>();
        if (!isSecret) {
            for (Task task : quest.getTasks()) {
                tasks.add(task(task, team));
                // One after the other: the book does not show the next ones yet.
                if (!view.seesAll() && quest.getRequireSequentialTasks() && !team.isCompleted(task)) break;
            }
            for (Reward reward : quest.getRewards()) {
                if (view.seesAll() || !team.isRewardBlocked(reward) && reward.getAutoClaimType() != RewardAutoClaim.INVISIBLE) rewards.add(reward(reward, team, view.player()));
            }
        }
        return new Page(name(quest), name(quest.getChapter()), state, state == State.LOCKED ? before(quest, view) : Before.NOTHING, isSecret,
                quest.canBeRepeated() ? Optional.of((team.getMilliSecondsUntilRepeatable(quest) + 999) / 1000) : Optional.empty(), tasks, rewards);
    }

    /** What the book still hides has no name here either. */
    private static Before before(Quest quest, FtbQuestBook.View view) {
        List<QuestObject> missing = quest.streamDependencies().filter(other -> other.isValid() && !view.team().isCompleted(other)).toList();
        boolean isKnown = missing.size() == 1 && (view.seesAll() || missing.getFirst().isSearchable(view.team()));
        return new Before(isKnown ? name(missing.getFirst()) : "", missing.size());
    }

    private TaskLine task(Task task, TeamData team) {
        boolean isNamed = !task.getRawTitle().isEmpty(), isKill = task instanceof KillTask;
        ItemStack item = task instanceof ItemTask items ? items.getItemStack() : ItemStack.EMPTY;
        // With a name or a filter FTB Quests says which ones of this mob it means.
        Optional<EntityType<?>> kill = isNamed ? Optional.empty() : index.plain(task);
        // The number is in the progress, so it does not have to stand in the name as well.
        String name = !isNamed && !item.isEmpty() ? ScreenTexts.oneLine(item.getHoverName()) : name(task);
        boolean hasNumbers = isKill || !task.hideProgressNumbers();
        return new TaskLine(name, kill, item, task.isOptionalForProgression(team), team.isCompleted(task), hasNumbers ? task.formatProgress(team, team.getProgress(task)) : "", hasNumbers ? task.formatMaxProgress() : "");
    }

    private static CompoundTag written(QuestObjectBase object) {
        CompoundTag written = new CompoundTag();
        object.writeData(written, object.holderLookup());
        return written;
    }

    private RewardLine reward(Reward reward, TeamData team, UUID player) {
        Shown shown = rewards.computeIfAbsent(reward.getId(), id -> shown(reward));
        boolean isItem = reward instanceof ItemReward;
        // Some icons change all the time, so the item is asked for every time.
        ItemStack item = isItem ? shown.item : shown.icon != null && shown.icon.getIngredient() instanceof ItemStack stack ? stack : ItemStack.EMPTY;
        Picture picture = !item.isEmpty() || shown.icon == null || shown.icon.isEmpty() ? null : graphics -> shown.icon.draw(graphics, 0, 0, 16, 16);
        return new RewardLine(shown.name, shown.unit, shown.amount, item, isItem, picture, team.isRewardClaimed(player, reward), shown.hover);
    }

    private static Shown shown(Reward reward) {
        boolean isNamed = !reward.getRawTitle().isEmpty();
        Icon icon = null;
        List<Component> hover = List.of();
        try {
            icon = reward.getIcon();
            TooltipList lines = new TooltipList();
            if (!(reward instanceof ItemReward)) reward.addMouseOverText(lines);
            hover = List.copyOf(lines.getLines());
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("Lexiscope: no picture or no hover text for the reward {} of FTB Quests: {}", reward, e.toString());
        }
        if (reward instanceof ItemReward item) {
            String amount = item.getButtonText();
            return new Shown(isNamed ? name(reward) : ScreenTexts.oneLine(item.getItem().getHoverName()), Unit.NONE, amount.equals("1") ? "" : amount, item.getItem().copyWithCount(1), icon, hover);
        }
        if (!isNamed && reward instanceof XPReward) return new Shown("", Unit.XP, String.valueOf(written(reward).getInt("xp")), ItemStack.EMPTY, icon, hover);
        if (!isNamed && reward instanceof XPLevelsReward) return new Shown("", Unit.LEVELS, String.valueOf(written(reward).getInt("xp_levels")), ItemStack.EMPTY, icon, hover);
        return new Shown(name(reward), Unit.NONE, "", ItemStack.EMPTY, icon, hover);
    }
}
