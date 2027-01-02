package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Sight;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.Why;
import com.drehverschluss.lexiscope.places.Here;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client, the answer to {@link DropsRequest.What#DROPS}.
 *
 * @param ready false while the server still reads its loot tables, then ask again
 * @param all as in the request
 * @param part long lists come in several packets, the rows are in the first one
 * @param parts how many there are
 * @param sight what the player has unlocked. Without the own drops there are no lines, and rows that are still hidden have no content
 * @param here the place it is for, empty if it is the same everywhere
 * @param power the level equipment from this mob gets, empty if nobody says anything about it
 */
public record MobDrops(int mob, boolean ready, boolean all, int part, int parts, List<Line> lines, List<Row> rows, Sight sight, Optional<Here.View> here, Optional<Range> power) implements CustomPacketPayload {
    public static final Type<MobDrops> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "drops"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MobDrops> STREAM_CODEC = StreamCodec.ofMember(MobDrops::write, MobDrops::read);
    /** Items in one packet. */
    static final int MOST = 200;
    /** More rows do not show on the page, the others open below the model. */
    public static final int MOST_ROWS = 7;
    /** More are not sent. */
    private static final int ALL_ROWS = 64;

    /**
     * @param chance in a kill, empty if it depends on something
     * @param only no other place is known to get it from
     * @param makes how many items can be made of it
     * @param trims it is a template that decorates armor
     * @param note a translation key or plain text
     * @param why it does not come in a usual kill here
     * @param variants only these sizes or colors have it, translation keys
     * @param pool the same number for everything a kill gives at most one of, all equally likely. 0 for everything else
     * @param worn it is equipment of the mob
     */
    public record Line(ItemStack item, Optional<Double> chance, int min, int max, boolean only, int makes, boolean trims, String note, Optional<Why> why, List<String> variants, int pool, Drops.Worn worn) {}

    /**
     * @param kinds how many different items can come
     * @param why it does not come here
     * @param part which part of {@link Steps} shows it
     * @param pieces as in {@link Drops.Row#pieces}
     * @param isAlsoInPool as in {@link Drops.Row#isAlsoInPool}
     */
    public record Row(String name, ItemStack icon, String note, Optional<Double> chance, int min, int max, int kinds, Optional<Why> why, int part, Optional<Drops.Pieces> pieces, boolean isAlsoInPool) {
        private static Row hidden(int part) {
            return new Row("", ItemStack.EMPTY, "", Optional.empty(), 0, 0, 0, Optional.empty(), part, Optional.empty(), false);
        }

        public static int part(Drops.Row row) {
            return row.look().rare() ? Steps.RARE_ROWS : Steps.COMMON_ROWS;
        }
    }

    public static MobDrops notReady(int mob) {
        return new MobDrops(mob, false, false, 0, 1, List.of(), List.of(), Sight.NOTHING, Optional.empty(), Optional.empty());
    }

    /** @param sight whatever the player may not know yet is not in the packet. Without {@link Sight.Part#CHANCES} the drops have to come from {@link Drops#withoutNumbers} */
    public static List<MobDrops> of(int mob, boolean all, Drops drops, Sight sight, Optional<Here.View> here, Optional<Range> power) {
        List<Line> lines = !sight.has(Sight.Part.OWN_DROPS) ? List.of() : drops.lines().stream().map(line -> new Line(line.item(), line.chance(), (int) line.amount().min(), (int) line.amount().max(), line.only(), line.made().items().size(), line.made().trims(), line.note(), line.why(), line.variants(), line.pool(), line.worn())).toList();
        List<Row> rows = new ArrayList<>();
        // A row whose table is missing has nothing to say to players. The numbers of the rows stay the ones on the server.
        for (Drops.Row row : drops.rows()) if (rows.size() < ALL_ROWS) rows.add(!sight.hasRow(Row.part(row)) ? Row.hidden(Row.part(row))
                : new Row(row.look().name(), icon(row), row.look().note().orElse(""), row.chance(), (int) row.amount().min(), (int) row.amount().max(), row.items().size(), row.why(), Row.part(row), row.pieces(), row.isAlsoInPool()));
        List<List<Line>> parts = split(lines);
        List<MobDrops> packets = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) packets.add(new MobDrops(mob, true, all, i, parts.size(), parts.get(i), i == 0 ? rows : List.of(), sight, here, !sight.has(Sight.Part.COMMON_ROWS) ? Optional.empty() : power));
        return packets;
    }

    private static ItemStack icon(Drops.Row row) {
        return row.look().icon().flatMap(BuiltInRegistries.ITEM::getOptional).map(ItemStack::new).orElseGet(() -> row.items().isEmpty() ? ItemStack.EMPTY : row.items().getFirst().item());
    }

    /** At least one part, also of nothing. */
    static <T> List<List<T>> split(List<T> all) {
        List<List<T>> parts = new ArrayList<>();
        for (int from = 0; from < all.size() || from == 0; from += MOST) parts.add(all.subList(from, Math.min(all.size(), from + MOST)));
        return parts;
    }

    static void chance(FriendlyByteBuf to, Optional<Double> chance) {
        to.writeFloat(chance.map(Double::floatValue).orElse(-1F));
    }

    static Optional<Double> chance(FriendlyByteBuf from) {
        float chance = from.readFloat();
        return chance < 0 ? Optional.empty() : Optional.of((double) chance);
    }

    private void write(RegistryFriendlyByteBuf to) {
        to.writeVarInt(mob);
        to.writeBoolean(ready);
        to.writeBoolean(all);
        to.writeVarInt(part);
        to.writeVarInt(parts);
        to.writeVarInt(lines.size());
        for (Line line : lines) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(to, line.item);
            chance(to, line.chance);
            to.writeVarInt(line.min);
            to.writeVarInt(line.max);
            to.writeByte((line.only ? 1 : 0) | (line.trims ? 2 : 0) | line.worn.ordinal() << 2);
            to.writeVarInt(line.makes);
            to.writeUtf(line.note);
            to.writeOptional(line.why, Why.STREAM_CODEC);
            to.writeCollection(line.variants, FriendlyByteBuf::writeUtf);
            to.writeVarInt(line.pool);
        }
        to.writeVarInt(rows.size());
        for (Row row : rows) {
            to.writeUtf(row.name);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(to, row.icon);
            to.writeUtf(row.note);
            chance(to, row.chance);
            to.writeVarInt(row.min);
            to.writeVarInt(row.max);
            to.writeVarInt(row.kinds);
            to.writeOptional(row.why, Why.STREAM_CODEC);
            to.writeByte(row.part | (row.isAlsoInPool ? 16 : 0) | (row.pieces.isPresent() ? 32 : 0));
            row.pieces.ifPresent(pieces -> {
                to.writeVarInt(pieces.count());
                to.writeVarInt(pieces.most());
            });
        }
        Sight.STREAM_CODEC.encode(to, sight);
        to.writeOptional(here, (out, one) -> Here.View.STREAM_CODEC.encode(to, one));
        to.writeOptional(power, Range.STREAM_CODEC);
    }

    private static MobDrops read(RegistryFriendlyByteBuf from) {
        int mob = from.readVarInt();
        boolean ready = from.readBoolean(), all = from.readBoolean();
        int part = from.readVarInt(), parts = from.readVarInt();
        List<Line> lines = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) {
            ItemStack item = ItemStack.OPTIONAL_STREAM_CODEC.decode(from);
            Optional<Double> chance = chance(from);
            int min = from.readVarInt(), max = from.readVarInt(), flags = from.readByte();
            lines.add(new Line(item, chance, min, max, (flags & 1) != 0, from.readVarInt(), (flags & 2) != 0, from.readUtf(), from.readOptional(Why.STREAM_CODEC), List.copyOf(from.readList(FriendlyByteBuf::readUtf)), from.readVarInt(), Drops.Worn.values()[flags >> 2 & 3]));
        }
        List<Row> rows = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) {
            String name = from.readUtf();
            ItemStack icon = ItemStack.OPTIONAL_STREAM_CODEC.decode(from);
            String note = from.readUtf();
            Optional<Double> chance = chance(from);
            int min = from.readVarInt(), max = from.readVarInt(), kinds = from.readVarInt();
            Optional<Why> why = from.readOptional(Why.STREAM_CODEC);
            int flags = from.readByte();
            rows.add(new Row(name, icon, note, chance, min, max, kinds, why, flags & 15, (flags & 32) == 0 ? Optional.empty() : Optional.of(new Drops.Pieces(from.readVarInt(), from.readVarInt())), (flags & 16) != 0));
        }
        return new MobDrops(mob, ready, all, part, parts, List.copyOf(lines), List.copyOf(rows), Sight.STREAM_CODEC.decode(from), from.readOptional(in -> Here.View.STREAM_CODEC.decode(from)), from.readOptional(Range.STREAM_CODEC));
    }

    @Override
    public Type<MobDrops> type() {
        return TYPE;
    }
}
