package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.MobEntry.ExtraDrop;
import com.drehverschluss.lexiscope.places.Here;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/**
 * Something that gives mobs more loot than their own table. Lexiscope only shows it and never rolls anything. Runs on the server thread. If a source throws an error
 * it is switched off, everything else goes on.
 */
public interface DropSource {
    /** A mark for {@link #entries}: how likely this one is among the others depends on the player, so only all of them together have a number. */
    String UNSURE = Constants.MOD_ID + ":unsure";

    /**
     * What this source adds whenever a table is rolled that is not part of another one: the one of a mob, of its death chest, or of a treasure pool. Called again after
     * {@code /reload}, and for everything that depends on the place whenever somebody asks.
     */
    void collect(MinecraftServer server, Asked asked, Out out);

    /** What a mob gives besides its tables, like something it has put on. Also called for entries that stand for several mobs, then the body is only the one that is shown. */
    default void mob(MinecraftServer server, CodexMob mob, Mob body, @Nullable Here here, Out out) {}

    /** Entries of loot tables that only this source can read, written as entries of the game. Empty if it does not know this one. */
    default List<JsonObject> entries(JsonObject entry) {
        return List.of();
    }

    /** The same for a condition. Empty if it does not know this one, or if {@link #decides} has an answer. */
    default Optional<JsonObject> condition(JsonObject condition) {
        return Optional.empty();
    }

    /** A condition that the game itself can decide for the mob in memory and the player who asks. Null if this source does not know it. */
    @Nullable
    default Decides decides(JsonObject condition) {
        return null;
    }

    /** Is this a loot function that changes neither which item it is nor how many. Otherwise Lexiscope shows no numbers behind it. */
    default boolean keepsItem(String function) {
        return false;
    }

    /** Does this loot function only choose between a few items, so that all of them can be listed. It must not change anything in the world. */
    default boolean canBeListed(String function) {
        return false;
    }

    /** Is this a kind of loot modifier that this source reads, or that never gives an item. */
    default boolean knowsModifier(String type) {
        return false;
    }

    /** Makes the stand-in for the player who kills the mob like the one who asks. */
    default void prepare(ServerPlayer killer, Here here) {}

    /** Which mobs can be one of those a special entry stands for, if this source knows it. What only counts for some of them has no number then. */
    default Collection<EntityType<?>> kinds(CodexMob group) {
        return List.of();
    }

    /** Names everything in the files of this source that leads nowhere. */
    default void check(MinecraftServer server, Report report) {}

    /**
     * @param table that is rolled
     * @param here null if nobody asks yet
     * @param isChest it is opened by a player and not dropped by a mob
     */
    record Asked(ResourceLocation table, @Nullable Here here, boolean isChest) {}

    /**
     * @param needsLevel without a level of the mob nobody can say
     * @param needsWorldTier without a World Tier of the player nobody can say
     * @param why if the answer is no
     */
    record Decides(boolean needsLevel, boolean needsWorldTier, Why why) {}

    interface Report {
        /**
         * @param what the table it is about. A {@link Finding.Kind#LOST_MODIFIER} only counts if there is no such table
         * @param where the file that says so
         */
        void add(Finding.Kind kind, ResourceLocation what, String where);
    }

    interface Out {
        /**
         * One more table that is rolled together with the one that was asked for. Nobody else adds something to it.
         *
         * @param conditions when it is rolled, as in a loot table, null for always
         * @param origin how it comes to this mob
         * @param from the file or the mod that says so
         */
        void table(ResourceLocation table, @Nullable JsonElement conditions, LootOrigin origin, String from);

        /** The same, but what else has to happen only the other mod knows. Shows without a number. */
        void maybeTable(ResourceLocation table, @Nullable JsonElement conditions, LootOrigin origin, String from);

        /** An item that is in no table. */
        void item(ExtraDrop drop, String from);

        /** An item that comes under conditions only the other mod knows. Shows without a number. */
        void maybeItem(ResourceLocation item, @Nullable JsonElement conditions, String from);

        /**
         * A whole line of "Chance per kill".
         *
         * @param row two with the same name become one
         * @param conditions when it is rolled, as in a loot table, null for always
         */
        void row(Roll row, @Nullable JsonElement conditions, LootOrigin origin, String from);

        /**
         * Some of the items of another table, with everything mods add to that one. Nobody can say which, so only the number shows.
         *
         * @param count so many of them, each another kind of item. Fewer if the table gives fewer
         * @param most if there are more in the end, the surplus is thrown away
         * @param without items that are never taken
         */
        void pool(ResourceLocation table, int count, int most, Predicate<ItemStack> without, String from);

        /** A whole line with everything a table gives. Only for what is not rolled together with the table of the mob. @param chance that the table is rolled */
        void tableRow(DropFiles.Look look, ResourceLocation table, double chance, String from);

        /** The same with a table that is in no file, written like one. */
        void tableRow(DropFiles.Look look, JsonObject table, double chance, String from);

        /**
         * Equipment that some of the mobs get when they appear, at most one piece each, and that always drops. What a mob of this kind always wears at the same place is put
         * on later: then the piece is gone, but its place still always drops.
         */
        void equips(DropFiles.Look look, List<Piece> pieces, String from);

        /** The source knows everything about what this mob wears, whatever others have put on it before is gone. */
        void dressesItself();

        /** A table that is rolled once more when the mob has died, like its own one: mods add their loot to it as well. It may be missing, they do it nevertheless. */
        void rolledAlone(ResourceLocation table, String from);

        /** What mods add to a table that already has a line of its own, for example {@link #tableRow}. @param chance that the table is rolled */
        void addedTo(ResourceLocation table, double chance, String from);

        /** What was said is different at another place or for another player. Otherwise it is only asked once. */
        void asksPlayer();
    }

    /** @param chance that a mob gets it */
    record Piece(ItemStack item, EquipmentSlot slot, double chance) {}

    /** @param chance that one of the items comes, the chances of the items are the ones for a whole kill */
    record Roll(DropFiles.Look look, Optional<Double> chance, List<Drops.Item> items) {}
}
