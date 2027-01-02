package com.drehverschluss.lexiscope.codex;

import com.drehverschluss.lexiscope.codex.Sight.Part;
import com.mojang.serialization.Codec;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** Which tier of a scanner shows what about a boss. {@link Step#APPEARS} is about structure scanners, everything else about danger scanners. */
public record BossSteps(Map<Step, Integer> tiers) {
    public static final int HIGHEST = 4;

    public enum Step implements StringRepresentable {
        /** Name, picture, mod and place. */
        APPEARS(1),
        STRENGTH(1), MORE_PLAYERS(2), FIGHT(2), DROPS(3), CHANCES(4),
        /** Shows nothing itself: the lowest tier of a danger scanner that measures below ground and in the Nether. Only said to players. */
        BELOW_GROUND(3);

        public static final Codec<Step> CODEC = StringRepresentable.fromEnum(Step::values);
        private final int usual;

        Step(int usual) {
            this.usual = usual;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final Codec<Map<Step, Integer>> CODEC = Codec.unboundedMap(Step.CODEC, Codec.intRange(0, HIGHEST));
    /** As in the file of Lexiscope. */
    public static final BossSteps USUAL = new BossSteps(Map.of());
    public static final StreamCodec<FriendlyByteBuf, BossSteps> STREAM_CODEC = StreamCodec.of((to, steps) -> {
        for (Step step : Step.values()) to.writeByte(steps.of(step));
    }, from -> {
        Map<Step, Integer> tiers = new EnumMap<>(Step.class);
        for (Step step : Step.values()) tiers.put(step, (int) from.readByte());
        return new BossSteps(tiers);
    });

    public BossSteps {
        Map<Step, Integer> all = new EnumMap<>(Step.class);
        for (Step step : Step.values()) all.put(step, tiers.getOrDefault(step, step.usual));
        tiers = Map.copyOf(all);
    }

    public int of(Step step) {
        return tiers.get(step);
    }

    /**
     * @param structure highest tier of a structure scanner used on one of its structures, 0 without one
     * @param danger the same for danger scanners
     * @param met it was in range of a danger scanner somewhere else than in its structure
     */
    public Sight sight(int structure, int danger, boolean met) {
        if (!met && structure < Math.max(1, of(Step.APPEARS))) return Sight.NOTHING;
        Sight sight = Sight.of(Part.NAME);
        if (danger >= of(Step.STRENGTH)) sight = sight.with(Sight.of(Part.STRENGTH));
        if (danger >= Math.max(of(Step.STRENGTH), of(Step.MORE_PLAYERS))) sight = sight.with(Sight.of(Part.MORE_PLAYERS));
        if (danger >= of(Step.FIGHT)) sight = sight.with(Sight.of(Part.FIGHT));
        if (danger >= of(Step.DROPS)) sight = sight.with(Sight.of(Part.OWN_DROPS, Part.COMMON_ROWS, Part.RARE_ROWS));
        return danger >= Math.max(of(Step.DROPS), of(Step.CHANCES)) ? sight.with(Sight.of(Part.CHANCES)) : sight;
    }

    /** The tier a player needs for something about a boss, if weaker scanners don't even work where it lives. @param least 1 where all of them work */
    public int needed(List<Step> steps, int least) {
        return Math.max(least, steps.stream().mapToInt(this::of).max().orElse(0));
    }
}
