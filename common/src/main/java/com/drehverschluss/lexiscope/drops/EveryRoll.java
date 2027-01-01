package com.drehverschluss.lexiscope.drops;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;

/**
 * Not random at all: goes through everything that can come out of something that only chooses between a few things. So the code of another mod itself says what it can
 * give and how likely each of it is. Whatever asks for a fraction or for endless numbers has no such list.
 */
final class EveryRoll implements RandomSource {
    /** More ways than this are not worth the time. */
    private static final int MOST = 4096;

    /** @param p how likely it is */
    record Way<T>(double p, T result) {}

    private static final class NoList extends RuntimeException {
        private NoList() {
            super("no list of numbers", null, false, false);
        }
    }

    /** What was chosen each time, and out of how many. */
    private final List<int[]> path = new ArrayList<>();
    private int asked;

    private EveryRoll() {}

    /** Empty if it can't be listed. */
    static <T> Optional<List<Way<T>>> of(Function<RandomSource, T> roll) {
        EveryRoll random = new EveryRoll();
        List<Way<T>> all = new ArrayList<>();
        try {
            do {
                random.asked = 0;
                T result = roll.apply(random);
                double p = 1;
                for (int[] one : random.path) p /= one[1];
                all.add(new Way<>(p, result));
                if (all.size() > MOST) return Optional.empty();
            } while (random.next());
        } catch (NoList e) {
            return Optional.empty();
        }
        return Optional.of(all);
    }

    private boolean next() {
        while (!path.isEmpty()) {
            int[] last = path.getLast();
            if (++last[0] < last[1]) return true;
            path.removeLast();
        }
        return false;
    }

    @Override
    public int nextInt(int bound) {
        if (asked == path.size()) path.add(new int[] {0, bound});
        return path.get(asked++)[0];
    }

    @Override
    public boolean nextBoolean() {
        return nextInt(2) == 1;
    }

    @Override
    public void setSeed(long seed) {}

    @Override
    public RandomSource fork() {
        throw new NoList();
    }

    @Override
    public PositionalRandomFactory forkPositional() {
        throw new NoList();
    }

    @Override
    public int nextInt() {
        throw new NoList();
    }

    @Override
    public long nextLong() {
        throw new NoList();
    }

    @Override
    public float nextFloat() {
        throw new NoList();
    }

    @Override
    public double nextDouble() {
        throw new NoList();
    }

    @Override
    public double nextGaussian() {
        throw new NoList();
    }
}
