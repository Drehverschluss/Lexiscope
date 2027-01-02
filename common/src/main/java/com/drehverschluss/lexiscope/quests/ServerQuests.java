package com.drehverschluss.lexiscope.quests;

import com.drehverschluss.lexiscope.Constants;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** The quest book on the server: for {@code /lexiscope check}, and to count the quests of bosses a player has not found yet. Everything else happens on the client. */
public final class ServerQuests {
    public interface Source {
        /** @param player null for the book itself, then nothing is done and everything is visible. Empty if the server has no book */
        Optional<QuestBook> book(MinecraftServer server, @Nullable ServerPlayer player);
    }

    @Nullable
    private static Source source;

    private ServerQuests() {}

    /** @param quests null for none */
    public static void set(@Nullable Source quests) {
        source = quests;
    }

    /** Empty without quests. After an error of the other mod it stays so until the next start. */
    public static Optional<QuestBook> book(MinecraftServer server, @Nullable ServerPlayer player) {
        if (source == null) return Optional.empty();
        try {
            return source.book(server, player).filter(book -> !book.isEmpty());
        } catch (RuntimeException | LinkageError e) {
            source = null;
            Constants.LOG.error("Lexiscope: no more quests on the server, the mod with the quests throws an error", e);
            return Optional.empty();
        }
    }
}
