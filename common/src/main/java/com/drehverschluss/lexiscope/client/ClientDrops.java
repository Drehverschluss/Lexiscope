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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.Util;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the server has said about drops. Everything is asked for when it is looked at, and kept until the files of the server change. Only used on the client thread, without client classes. */
public final class ClientDrops {
    /** An answer that takes longer is lost or the server is not ready yet, then it is asked again. */
    private static final long PATIENCE = 1000;

    /** What a packet answers. */
    private record Question(int mob, int what, int index, String table) {}

    /** Answers that were true once, for another place or with fewer kills. They stay until the new one is there. */
    private static final Set<Question> OLD = new HashSet<>();
    /** The place of a question in {@link Question#index} for drops with everything a player has not unlocked. */
    private static final int ALL = 1;

    private static final Map<Question, Object> KNOWN = new HashMap<>();
    /** Packets that came in parts and are not complete yet. */
    private static final Map<Question, List<Object>> PARTS = new HashMap<>();
    private static final Map<Question, Long> ASKED = new HashMap<>();

    private ClientDrops() {}

    static void clear() {
        KNOWN.clear();
        PARTS.clear();
        ASKED.clear();
        OLD.clear();
    }

    /** The drops of this mob can be others now. */
    public static void old(int mob) {
        KNOWN.keySet().stream().filter(question -> question.mob == mob && question.what == What.DROPS.ordinal()).forEach(OLD::add);
    }

    // ------------------------------------------------------------ asking

    /**
     * Empty until the answer is there. Asking again costs nothing.
     *
     * @param all also what the player has not unlocked, for operators
     */
    public static Optional<MobDrops> drops(int mob, boolean all) {
        return ask(question(mob, What.DROPS, all ? ALL : 0), new DropsRequest(mob, What.DROPS.ordinal(), 0, all));
    }

    /** The items of a row, or what is made of a line. */
    public static Optional<DropItems> items(int mob, What what, int index, boolean all) {
        return ask(question(mob, what, index), new DropsRequest(mob, what.ordinal(), index, all));
    }

    public static Optional<LootView> tables(int mob) {
        return ask(question(mob, What.TABLES, 0), new DropsRequest(mob, What.TABLES.ordinal(), 0, true));
    }

    public static Optional<TableView> table(int mob, String table) {
        return ask(new Question(mob, -1, 0, table), new TableRequest(mob, table));
    }

    private static Question question(int mob, What what, int index) {
        return new Question(mob, what.ordinal(), index, "");
    }

    @SuppressWarnings("unchecked")
    private static <T> Optional<T> ask(Question question, CustomPacketPayload request) {
        Object known = KNOWN.get(question);
        if (known != null && !OLD.contains(question)) return Optional.of((T) known);
        long now = Util.getMillis();
        Long before = ASKED.get(question);
        if (before == null || now - before >= PATIENCE) {
            ASKED.put(question, now);
            ClientCodex.send(request);
        }
        return Optional.ofNullable((T) known);
    }

    // ------------------------------------------------------------ answers

    public static void receive(MobDrops drops) {
        if (!drops.ready()) return;
        Question question = question(drops.mob(), What.DROPS, drops.all() ? ALL : 0);
        // Its lines can be in another order now, so whatever belongs to one of them is asked for again.
        KNOWN.keySet().removeIf(one -> one.mob == drops.mob() && !one.equals(question) && (one.what == What.ROW.ordinal() || one.what == What.MADE.ordinal() || one.what == What.TABLES.ordinal()));
        receive(question, drops, MobDrops::part, MobDrops::parts, MobDrops::lines,
                (first, lines) -> new MobDrops(first.mob(), true, first.all(), 0, 1, lines, first.rows(), first.sight(), first.here(), first.power()));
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
        OLD.remove(question);
        List<E> together = new ArrayList<>();
        all.forEach(one -> together.addAll(content.apply((T) one)));
        KNOWN.put(question, whole.apply((T) all.getFirst(), List.copyOf(together)));
    }
}
