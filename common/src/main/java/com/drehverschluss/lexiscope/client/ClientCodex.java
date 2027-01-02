package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.KillCounts;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.network.Unlocked;
import com.drehverschluss.lexiscope.quests.Quests;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the client knows from the server it is on. Empty again after leaving. Only used on the client thread, and without client classes so that the network code can name it. */
public final class ClientCodex {
    /** An answer that takes longer is lost (the server drops requests that come too fast), then the next one may ask again. */
    private static final long PATIENCE = 1000;

    public enum State {
        /** In no world. */
        OFFLINE,
        /** The server does not have Lexiscope, there will never be a list. */
        NOT_ON_SERVER,
        /** The server has Lexiscope, the list is on its way. */
        WAITING,
        READY
    }

    private static State state = State.OFFLINE;
    private static List<CodexList.Line> lines = List.of();
    private static Optional<BossSteps> scanner = Optional.empty();
    private static boolean scans;
    private static Map<Integer, Quests.Count> hiddenQuests = Map.of();
    /** Shows a message, that is only possible with client classes. */
    private static Consumer<Unlocked> onUnlocked = unlocked -> {};
    /** The keys are the numbers of the entries, see {@link CodexList.Line#key}. */
    private static final Map<Integer, MobDetails> DETAILS = new HashMap<>();
    private static final Map<Integer, Integer> KILLS = new HashMap<>();
    private static final Map<Integer, Long> ASKED = new HashMap<>();
    /** Details that were true once, something has happened since then. */
    private static final Set<Integer> OLD = new HashSet<>();
    @Nullable
    private static Consumer<CustomPacketPayload> server;

    private ClientCodex() {}

    /** @param toServer sends a packet, null if the server does not have Lexiscope */
    public static void joined(@Nullable Consumer<CustomPacketPayload> toServer) {
        left();
        server = toServer;
        state = toServer == null ? State.NOT_ON_SERVER : State.WAITING;
    }

    public static void left() {
        state = State.OFFLINE;
        server = null;
        lines = List.of();
        scanner = Optional.empty();
        scans = false;
        hiddenQuests = Map.of();
        ClientQuests.left();
        KILLS.clear();
        DETAILS.clear();
        ASKED.clear();
        OLD.clear();
        ClientDrops.clear();
    }

    /** A new list also means that files have changed, so the old details are gone. The kills follow right behind it. */
    public static void receive(CodexList list) {
        lines = list.lines();
        scanner = list.scanner();
        scans = list.scans();
        hiddenQuests = list.hiddenQuests();
        KILLS.clear();
        DETAILS.clear();
        ASKED.clear();
        OLD.clear();
        ClientDrops.clear();
        state = State.READY;
    }

    public static void receive(MobDetails details) {
        DETAILS.put(details.mob(), details);
        ASKED.remove(details.mob());
        OLD.remove(details.mob());
    }

    public static void receive(KillCounts counts) {
        KILLS.putAll(counts.kills());
        // A kill can show more about a mob. What is known stays until the answer is there.
        counts.kills().keySet().forEach(mob -> {
            if (DETAILS.containsKey(mob)) OLD.add(mob);
            ClientDrops.old(mob);
        });
    }

    public static void onUnlocked(Consumer<Unlocked> show) {
        onUnlocked = show;
    }

    public static void receive(Unlocked unlocked) {
        onUnlocked.accept(unlocked);
    }

    /** Which tier of a scanner shows what about a boss. Empty if nothing about bosses is hidden from this player. */
    public static Optional<BossSteps> scanner() {
        return scanner;
    }

    /** Does a danger scanner count like the first kill of a normal mob. */
    public static boolean scans() {
        return scans;
    }

    /** The quests of the bosses of this tier the player has not found yet. */
    public static Quests.Count hiddenQuests(int tier) {
        return hiddenQuests.getOrDefault(tier, Quests.Count.NONE);
    }

    /** How often the own player has defeated this mob. For a boss that is a victory, also if somebody else had the last hit. */
    public static int kills(int mob) {
        return KILLS.getOrDefault(mob, 0);
    }

    public static State state() {
        return state;
    }

    /** Bosses first (by tier), then the other mobs. */
    public static List<CodexList.Line> lines() {
        return lines;
    }

    /** What the last answer said. For normal mobs that is true for the place the player was at, so {@link #ask} again whenever one is selected. */
    public static Optional<MobDetails> details(int mob) {
        return Optional.ofNullable(DETAILS.get(mob));
    }

    /** Nothing is known, or something has changed since then. */
    public static boolean isOld(int mob) {
        return OLD.contains(mob) || !DETAILS.containsKey(mob);
    }

    /**
     * Asks the server, unless an answer is already on its way.
     *
     * @param all also what the player has not unlocked, for operators
     */
    public static void ask(int mob, boolean all) {
        long now = Util.getMillis();
        Long before = ASKED.get(mob);
        if (server == null || before != null && now - before < PATIENCE) return;
        ASKED.put(mob, now);
        server.accept(new MobRequest(mob, all));
    }

    /** Nothing happens on a server without Lexiscope. */
    public static void send(CustomPacketPayload packet) {
        if (server != null) server.accept(packet);
    }
}
