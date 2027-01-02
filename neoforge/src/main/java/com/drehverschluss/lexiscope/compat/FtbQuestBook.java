package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.quests.QuestBook;
import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.KillTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** The book of FTB Quests, tested with 2101.1.42. The same on both sides, so without any of its client classes. */
final class FtbQuestBook implements QuestBook {
    /** Which quest is about which mob. Made once, and again when the book has changed. */
    static final class Index {
        private static boolean isReported;

        final BaseQuestFile file;
        /** FTB Quests keeps this object until anything in the book changes or is loaded again, then it makes a new one. */
        private final Component mark;
        private final Map<EntityType<?>, List<Quest>> kills = new HashMap<>();
        /** The tasks that only need this mob, whatever its name or data is. */
        private final Map<Long, EntityType<?>> plain = new HashMap<>();
        private int quests;

        Index(BaseQuestFile file) {
            this.file = file;
            mark = file.getTitle();
            file.forAllQuests(quest -> {
                quests++;
                for (Task task : quest.getTasks()) if (task instanceof KillTask kill) mob(kill).ifPresent(mob -> {
                    List<Quest> all = kills.computeIfAbsent(mob, key -> new ArrayList<>());
                    if (!all.contains(quest)) all.add(quest);
                });
            });
        }

        boolean isFor(BaseQuestFile now) {
            return file == now && now.getTitle() == mark;
        }

        /** The mob whose name says everything about this task. */
        Optional<EntityType<?>> plain(Task task) {
            return Optional.ofNullable(plain.get(task.getId()));
        }

        /** Empty for a mob of a mod that is not installed. There is no method that says it, but what a task writes into the files of the book is the same in every version. With a tag the mob is only a placeholder. */
        private Optional<EntityType<?>> mob(KillTask task) {
            CompoundTag written = new CompoundTag();
            task.writeData(written, file.holderLookup());
            if (!written.contains("entity") && !isReported) {
                isReported = true;
                Constants.LOG.warn("Lexiscope: this version of FTB Quests writes its kill tasks in another way, so only quests named in files are found");
            }
            if (!written.getString("entityTypeTag").isEmpty()) return Optional.empty();
            Optional<EntityType<?>> mob = Optional.ofNullable(ResourceLocation.tryParse(written.getString("entity"))).flatMap(BuiltInRegistries.ENTITY_TYPE::getOptional);
            if (written.getString("custom_name").isEmpty() && written.getString("nbt_filter").isEmpty()) mob.ifPresent(one -> plain.put(task.getId(), one));
            return mob;
        }
    }

    /** Touches everything that is needed later, so that another version is noticed when the game starts. */
    static void tryOut() {
        try {
            KillTask.class.getMethod("writeData", CompoundTag.class, HolderLookup.Provider.class);
            Quest.class.getMethod("isSearchable", TeamData.class);
            Quest.class.getMethod("canBeRepeated");
            QuestObjectBase.class.getMethod("getTitle");
            TeamData.class.getMethod("hasUnclaimedRewards", UUID.class, dev.ftb.mods.ftbquests.quest.QuestObject.class);
            TeamData.class.getMethod("canStartTasks", Quest.class);
            BaseQuestFile.class.getMethod("forAllQuests", java.util.function.Consumer.class);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @param team null without a player, then everything is visible and nothing is done @param seesAll the player edits the book */
    record View(@Nullable TeamData team, UUID player, boolean seesAll) {}

    final Index index;
    final View view;

    FtbQuestBook(Index index, View view) {
        this.index = index;
        this.view = view;
    }

    @Override
    public boolean isEmpty() {
        return index.quests == 0;
    }

    @Override
    public Optional<QuestBook.Entry> byId(String id) {
        return Optional.ofNullable(index.file.getQuest(QuestObjectBase.parseCodeString(id.strip()))).map(quest -> new One(quest, view));
    }

    @Override
    public List<QuestBook.Entry> toKill(EntityType<?> mob) {
        return index.kills.getOrDefault(mob, List.of()).stream().<QuestBook.Entry>map(quest -> new One(quest, view)).toList();
    }

    record One(Quest quest, View view) implements QuestBook.Entry {
        @Override
        public String id() {
            return quest.getCodeString();
        }

        /** Also not if its whole chapter is never shown. */
        @Override
        public boolean isVisible() {
            return view.team == null || view.seesAll || quest.isSearchable(view.team);
        }

        /** While it has to wait until it can be done again it is not locked. */
        @Override
        public boolean isLocked() {
            return view.team != null && !view.team.isCompleted(quest) && (!view.team.areDependenciesComplete(quest) || view.team.isExcludedByOtherQuestline(quest));
        }

        @Override
        public boolean isDone() {
            return view.team != null && view.team.isCompleted(quest);
        }

        @Override
        public boolean isWaiting() {
            return view.team != null && view.team.hasUnclaimedRewards(view.player, quest);
        }

        @Override
        public boolean isRepeatable() {
            return quest.canBeRepeated();
        }
    }
}
