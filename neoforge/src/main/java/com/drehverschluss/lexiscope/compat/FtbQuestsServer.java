package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.quests.QuestBook;
import com.drehverschluss.lexiscope.quests.ServerQuests;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** FTB Quests on the server, where every quest and every team is known. */
final class FtbQuestsServer implements ServerQuests.Source {
    @Nullable
    private FtbQuestBook.Index index;

    FtbQuestsServer() {
        FtbQuestBook.tryOut();
        ServerQuestFile.getInstance();
    }

    @Override
    public Optional<QuestBook> book(MinecraftServer server, @Nullable ServerPlayer player) {
        ServerQuestFile file = ServerQuestFile.getInstance().filter(one -> one.server == server && !one.isLoading()).orElse(null);
        if (file == null) return Optional.empty();
        if (index == null || !index.isFor(file)) index = new FtbQuestBook.Index(file);
        if (player == null) return Optional.of(new FtbQuestBook(index, new FtbQuestBook.View(null, Util.NIL_UUID, true)));
        Optional<TeamData> team = file.getTeamData(player);
        return team.map(data -> new FtbQuestBook(index, new FtbQuestBook.View(data, player.getUUID(), data.isPlayerInEditMode(player))));
    }
}
