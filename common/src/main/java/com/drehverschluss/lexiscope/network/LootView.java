package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.LootOrigin;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client, the answer to {@link DropsRequest.What#TABLES}: the loot tables behind the drops of a mob. Never sent to anybody who is neither an operator nor in
 * creative mode.
 *
 * @param uses what gives something to this mob, its own table first
 * @param lines for every line of {@link MobDrops} the place in {@code uses}
 * @param rows for every row of {@link MobDrops} its table
 */
public record LootView(int mob, List<Use> uses, List<Integer> lines, List<Row> rows) implements CustomPacketPayload {
    public static final Type<LootView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "loot_view"));
    public static final StreamCodec<FriendlyByteBuf, LootView> STREAM_CODEC = StreamCodec.ofMember(LootView::write, LootView::read);

    /**
     * @param table empty for items that are in no table
     * @param from the file or mod that gives it to this mob
     */
    public record Use(String table, LootOrigin origin, String from, int problems) {}

    /** @param use where the table of the row hangs, a place in {@code uses} */
    public record Row(String table, String file, int use, int problems) {}

    /** @param problems how much is wrong with a table */
    public static LootView of(int mob, Drops drops, ToIntFunction<ResourceLocation> problems) {
        return new LootView(mob, drops.uses().stream().map(use -> new Use(use.table().map(ResourceLocation::toString).orElse(""), use.origin(), use.from(), use.table().map(problems::applyAsInt).orElse(0))).toList(),
                drops.lines().stream().map(Drops.Line::use).toList(),
                drops.rows().stream().limit(MobDrops.MOST_ROWS).map(row -> new Row(row.table().map(ResourceLocation::toString).orElse(""), row.id().toString(), row.use(), row.table().map(problems::applyAsInt).orElse(0))).toList());
    }

    private void write(FriendlyByteBuf to) {
        to.writeVarInt(mob);
        to.writeCollection(uses, (out, use) -> {
            out.writeUtf(use.table);
            out.writeByte(use.origin.ordinal());
            out.writeUtf(use.from);
            out.writeVarInt(use.problems);
        });
        to.writeCollection(lines, FriendlyByteBuf::writeVarInt);
        to.writeCollection(rows, (out, row) -> {
            out.writeUtf(row.table);
            out.writeUtf(row.file);
            out.writeVarInt(row.use);
            out.writeVarInt(row.problems);
        });
    }

    private static LootView read(FriendlyByteBuf from) {
        int mob = from.readVarInt();
        List<Use> uses = from.readList(in -> new Use(in.readUtf(), LootOrigin.values()[Math.floorMod(in.readByte(), LootOrigin.values().length)], in.readUtf(), in.readVarInt()));
        List<Integer> lines = from.readCollection(ArrayList::new, FriendlyByteBuf::readVarInt);
        return new LootView(mob, uses, lines, from.readList(in -> new Row(in.readUtf(), in.readUtf(), in.readVarInt(), in.readVarInt())));
    }

    @Override
    public Type<LootView> type() {
        return TYPE;
    }
}
