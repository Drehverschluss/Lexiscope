package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.drops.Drops;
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
 * @param part long lists come in several packets, the rows are in the first one
 * @param parts how many there are
 */
public record MobDrops(int mob, boolean ready, int part, int parts, List<Line> lines, List<Row> rows) implements CustomPacketPayload {
    public static final Type<MobDrops> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "drops"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MobDrops> STREAM_CODEC = StreamCodec.ofMember(MobDrops::write, MobDrops::read);
    /** Items in one packet. */
    static final int MOST = 200;
    /** More rows are not shown. */
    public static final int MOST_ROWS = 7;

    /**
     * @param chance in a kill, empty if it depends on something
     * @param only no other place is known to get it from
     * @param makes how many items can be made of it
     * @param trims it is a template that decorates armor
     * @param note a translation key or plain text
     */
    public record Line(ItemStack item, Optional<Double> chance, int min, int max, boolean only, int makes, boolean trims, String note) {}

    /** @param kinds how many different items can come */
    public record Row(String name, ItemStack icon, String note, Optional<Double> chance, int min, int max, int kinds) {}

    public static MobDrops notReady(int mob) {
        return new MobDrops(mob, false, 0, 1, List.of(), List.of());
    }

    public static List<MobDrops> of(int mob, Drops drops) {
        List<Line> lines = drops.lines().stream().map(line -> new Line(line.item(), line.chance(), (int) line.amount().min(), (int) line.amount().max(), line.only(), line.made().items().size(), line.made().trims(), line.note())).toList();
        List<Row> rows = new ArrayList<>();
        // A row whose table is missing has nothing to say to players. The numbers of the rows stay the ones on the server.
        for (Drops.Row row : drops.rows()) if (rows.size() < MOST_ROWS) rows.add(new Row(row.file().name(), icon(row), row.file().note().orElse(""), row.chance(), (int) row.amount().min(), (int) row.amount().max(), row.items().size()));
        List<List<Line>> parts = split(lines);
        List<MobDrops> all = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) all.add(new MobDrops(mob, true, i, parts.size(), parts.get(i), i == 0 ? rows : List.of()));
        return all;
    }

    private static ItemStack icon(Drops.Row row) {
        return row.file().icon().flatMap(BuiltInRegistries.ITEM::getOptional).map(ItemStack::new).orElseGet(() -> row.items().isEmpty() ? ItemStack.EMPTY : row.items().getFirst().item());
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
        to.writeVarInt(part);
        to.writeVarInt(parts);
        to.writeVarInt(lines.size());
        for (Line line : lines) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(to, line.item);
            chance(to, line.chance);
            to.writeVarInt(line.min);
            to.writeVarInt(line.max);
            to.writeByte((line.only ? 1 : 0) | (line.trims ? 2 : 0));
            to.writeVarInt(line.makes);
            to.writeUtf(line.note);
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
        }
    }

    private static MobDrops read(RegistryFriendlyByteBuf from) {
        int mob = from.readVarInt();
        boolean ready = from.readBoolean();
        int part = from.readVarInt(), parts = from.readVarInt();
        List<Line> lines = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) {
            ItemStack item = ItemStack.OPTIONAL_STREAM_CODEC.decode(from);
            Optional<Double> chance = chance(from);
            int min = from.readVarInt(), max = from.readVarInt(), flags = from.readByte();
            lines.add(new Line(item, chance, min, max, (flags & 1) != 0, from.readVarInt(), (flags & 2) != 0, from.readUtf()));
        }
        List<Row> rows = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) rows.add(new Row(from.readUtf(), ItemStack.OPTIONAL_STREAM_CODEC.decode(from), from.readUtf(), chance(from), from.readVarInt(), from.readVarInt(), from.readVarInt()));
        return new MobDrops(mob, ready, part, parts, List.copyOf(lines), List.copyOf(rows));
    }

    @Override
    public Type<MobDrops> type() {
        return TYPE;
    }
}
