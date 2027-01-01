package com.drehverschluss.lexiscope.data;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A value that is always the same or rolled between two ends. In files {@code 8} or {@code {"min": 3, "max": 8}}. */
public record Range(double min, double max) {
    private static final Codec<Range> ENDS = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.fieldOf("min").forGetter(Range::min),
            Codec.DOUBLE.fieldOf("max").forGetter(Range::max)).apply(instance, Range::new));

    /** Any two numbers, also below 0 and the larger one first. */
    static final Codec<Range> ANY_CODEC = Codec.either(Codec.DOUBLE, ENDS).xmap(either -> either.map(Range::of, range -> range), range -> range.isFixed() ? Either.left(range.min) : Either.right(range));
    public static final Codec<Range> CODEC = ANY_CODEC.validate(Range::check);

    public static final StreamCodec<ByteBuf, Range> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Range::min, ByteBufCodecs.DOUBLE, Range::max, Range::new);

    public static Range of(double value) {
        return new Range(value, value);
    }

    private static DataResult<Range> check(Range range) {
        if (!Double.isFinite(range.min) || !Double.isFinite(range.max) || range.min < 0) return DataResult.error(() -> "not a number from 0 upwards: " + range.min + " to " + range.max);
        if (range.min > range.max) return DataResult.error(() -> "min " + range.min + " is larger than max " + range.max);
        return DataResult.success(range);
    }

    public boolean isFixed() {
        return min == max;
    }

    /** The smallest range that contains both. */
    public Range with(Range other) {
        return new Range(Math.min(min, other.min), Math.max(max, other.max));
    }

    public Range map(DoubleUnaryOperator change) {
        return new Range(change.applyAsDouble(min), change.applyAsDouble(max));
    }

    /** "8" or "3 - 8.5". */
    @Override
    public String toString() {
        return isFixed() ? text(min) : text(min) + " - " + text(max);
    }

    private static String text(double value) {
        double rounded = Math.round(value * 100) / 100.0;
        return rounded == Math.rint(rounded) ? String.format(Locale.ROOT, "%.0f", rounded) : String.valueOf(rounded);
    }
}
