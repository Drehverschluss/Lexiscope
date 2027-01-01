package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.network.DropItems;
import com.drehverschluss.lexiscope.network.DropsRequest;
import com.drehverschluss.lexiscope.network.DropsRequest.What;
import com.drehverschluss.lexiscope.network.LootView;
import com.drehverschluss.lexiscope.network.MobDrops;
import com.drehverschluss.lexiscope.network.TableRequest;
import com.drehverschluss.lexiscope.network.TableView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.EntityType;

/** What the server has said about drops. Everything is asked for when it is looked at, and kept until the files of the server change. Only used on the client thread, without client classes. */
public final class ClientDrops {
    /** An answer that takes longer is lost or the server is not ready yet, then it is asked again. */
    private static final long PATIENCE = 1000;

    /** What a packet answers. */
    private record Question(int mob, int what, int index, String table) {}

    private static final Map<Question, Object> KNOWN = new HashMap<>();
    /** Packets that came in parts and are not complete yet. */
    private static final Map<Question, List<Object>> PARTS = new HashMap<>();
    private static final Map<Question, Long> ASKED = new HashMap<>();

    private ClientDrops() {}

    static void clear() {
        KNOWN.clear();
        PARTS.clear();
        ASKED.clear();
    }

    // ------------------------------------------------------------ asking

    /** Empty until the answer is there. Asking again costs nothing. */
    public static Optional<MobDrops> drops(EntityType<?> mob) {
        return ask(question(mob, What.DROPS, 0), DropsRequest.of(mob, What.DROPS, 0));
    }

    /** The items of a row, or what is made of a line. */
    public static Optional<DropItems> items(EntityType<?> mob, What what, int index) {
        return ask(question(mob, what, index), DropsRequest.of(mob, what, index));
    }

    public static Optional<LootView> tables(EntityType<?> mob) {
        return ask(question(mob, What.TABLES, 0), DropsRequest.of(mob, What.TABLES, 0));
    }

    public static Optional<TableView> table(EntityType<?> mob, String table) {
        int id = BuiltInRegistries.ENTITY_TYPE.getId(mob);
        return ask(new Question(id, -1, 0, table), new TableRequest(id, table));
    }

    private static Question question(EntityType<?> mob, What what, int index) {
        return new Question(BuiltInRegistries.ENTITY_TYPE.getId(mob), what.ordinal(), index, "");
    }

    @SuppressWarnings("unchecked")
    private static <T> Optional<T> ask(Question question, CustomPacketPayload request) {
        Object known = KNOWN.get(question);
        if (known != null) return Optional.of((T) known);
        long now = Util.getMillis();
        Long before = ASKED.get(question);
        if (before == null || now - before >= PATIENCE) {
            ASKED.put(question, now);
            ClientCodex.send(request);
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------ answers

    public static void receive(MobDrops drops) {
        if (!drops.ready()) return;
        receive(new Question(drops.mob(), What.DROPS.ordinal(), 0, ""), drops, MobDrops::part, MobDrops::parts, MobDrops::lines,
                (first, lines) -> new MobDrops(first.mob(), true, 0, 1, lines, first.rows()));
    }

    public static void receive(DropItems items) {
        receive(new Question(items.mob(), items.what(), items.index(), ""), items, DropItems::part, DropItems::parts, DropItems::items,
                (first, all) -> new DropItems(first.mob(), first.what(), first.index(), 0, 1, all, first.filters(), first.gives()));
    }

    public static void receive(LootView view) {
        KNOWN.put(new Question(view.mob(), What.TABLES.ordinal(), 0, ""), view);
    }

    public static void receive(TableView table) {
        receive(new Question(table.mob(), -1, 0, table.table()), table, TableView::part, TableView::parts, TableView::entries,
                (first, entries) -> new TableView(first.mob(), first.table(), 0, 1, entries, first.problems()));
    }

    /** The parts come one after the other, a first part starts over. */
    @SuppressWarnings("unchecked")
    private static <T, E> void receive(Question question, T packet, ToIntFunction<T> part, ToIntFunction<T> parts, Function<T, List<E>> content, BiFunction<T, List<E>, T> whole) {
        List<Object> all = PARTS.computeIfAbsent(question, key -> new ArrayList<>());
        if (part.applyAsInt(packet) == 0) all.clear();
        if (part.applyAsInt(packet) != all.size()) return;
        all.add(packet);
        if (all.size() < parts.applyAsInt(packet)) return;
        PARTS.remove(question);
        List<E> together = new ArrayList<>();
        all.forEach(one -> together.addAll(content.apply((T) one)));
        KNOWN.put(question, whole.apply((T) all.getFirst(), List.copyOf(together)));
    }
}
