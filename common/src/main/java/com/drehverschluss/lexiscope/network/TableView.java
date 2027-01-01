package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.drops.Problem;
import com.drehverschluss.lexiscope.drops.TableEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client, the answer to a {@link TableRequest}. Never sent to anybody who is neither an operator nor in creative mode.
 *
 * @param part long tables come in several packets
 */
public record TableView(int mob, String table, int part, int parts, List<TableEntry> entries, List<Problem> problems) implements CustomPacketPayload {
    public static final Type<TableView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "table"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableView> STREAM_CODEC = StreamCodec.ofMember(TableView::write, TableView::read);

    public static List<TableView> of(int mob, String table, List<TableEntry> entries, List<Problem> problems) {
        List<List<TableEntry>> parts = MobDrops.split(entries);
        List<TableView> all = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) all.add(new TableView(mob, table, i, parts.size(), parts.get(i), problems));
        return all;
    }

    private void write(RegistryFriendlyByteBuf to) {
        to.writeVarInt(mob);
        to.writeUtf(table);
        to.writeVarInt(part);
        to.writeVarInt(parts);
        to.writeCollection(problems, (out, problem) -> {
            out.writeByte(problem.kind().ordinal());
            out.writeUtf(problem.what());
            out.writeUtf(problem.better());
        });
        to.writeVarInt(entries.size());
        for (TableEntry entry : entries) {
            to.writeByte(entry.kind().ordinal());
            ItemStack.OPTIONAL_STREAM_CODEC.encode(to, entry.item());
            to.writeUtf(entry.id());
            to.writeVarInt(entry.weight());
            MobDrops.chance(to, entry.chance());
        }
    }

    private static TableView read(RegistryFriendlyByteBuf from) {
        int mob = from.readVarInt();
        String table = from.readUtf();
        int part = from.readVarInt(), parts = from.readVarInt();
        List<Problem> problems = from.readList(in -> new Problem(Problem.Kind.values()[Math.floorMod(in.readByte(), Problem.Kind.values().length)], in.readUtf(), in.readUtf()));
        List<TableEntry> entries = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) entries.add(new TableEntry(TableEntry.Kind.values()[Math.floorMod(from.readByte(), TableEntry.Kind.values().length)],
                ItemStack.OPTIONAL_STREAM_CODEC.decode(from), from.readUtf(), from.readVarInt(), MobDrops.chance(from)));
        return new TableView(mob, table, part, parts, List.copyOf(entries), problems);
    }

    @Override
    public Type<TableView> type() {
        return TYPE;
    }
}
