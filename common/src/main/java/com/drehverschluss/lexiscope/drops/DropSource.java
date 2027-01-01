package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.MobEntry.ExtraDrop;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * Something that gives mobs more loot than their own table. Lexiscope only shows it and never rolls anything. Runs on the server thread. If a source throws an error
 * it is switched off, everything else goes on.
 */
public interface DropSource {
    /** What this source knows about one mob. Called again after {@code /reload}, and for mobs whose drops depend on the place whenever somebody asks. */
    void collect(MinecraftServer server, CodexMob mob, Out out);

    /** Entries of loot tables that only this source can read, written as entries of the game. Empty if it does not know this one. */
    default List<JsonObject> entries(JsonObject entry) {
        return List.of();
    }

    /** Is this a loot function that changes neither which item it is nor how many. Otherwise Lexiscope shows no numbers behind it. */
    default boolean keepsItem(String function) {
        return false;
    }

    /** Names everything in the files of this source that leads nowhere. */
    default void check(MinecraftServer server, Report report) {}

    interface Report {
        /**
         * @param what the table it is about. A {@link Finding.Kind#LOST_MODIFIER} only counts if there is no such table
         * @param where the file that says so
         */
        void add(Finding.Kind kind, ResourceLocation what, String where);
    }

    interface Out {
        /**
         * One more table that is rolled when the mob dies.
         *
         * @param conditions when it is rolled, as in a loot table, null for always
         * @param origin how it comes to this mob
         * @param from the file or the mod that says so
         */
        void table(ResourceLocation table, @Nullable JsonElement conditions, LootOrigin origin, String from);

        /** An item that is in no table. */
        void item(ExtraDrop drop, String from);
    }
}
