package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.data.Range;
import java.util.Arrays;

/** How likely every number is: {@code of[3]} is the chance for exactly 3. All methods return a new array. */
final class Chances {
    /** Larger numbers count as this one, no mob drops that much. */
    private static final int MOST = 1024;
    static final double[] NOTHING = {1}, ONE = {0, 1};

    private Chances() {}

    static double[] exactly(int number) {
        double[] of = new double[Math.clamp(number, 0, MOST) + 1];
        of[of.length - 1] = 1;
        return of;
    }

    /** Every whole number from one to the other, all equally likely. */
    static double[] between(int min, int max) {
        if (min >= max) return exactly(min);
        double[] of = new double[Math.clamp(max, 0, MOST) + 1];
        for (int i = min; i <= max; i++) of[Math.clamp(i, 0, of.length - 1)] += 1.0 / (max - min + 1);
        return of;
    }

    /** Both happen and are added up. */
    static double[] sum(double[] a, double[] b) {
        double[] of = new double[Math.min(MOST + 1, a.length + b.length - 1)];
        for (int i = 0; i < a.length; i++) if (a[i] > 0) for (int j = 0; j < b.length; j++) of[Math.min(of.length - 1, i + j)] += a[i] * b[j];
        return of;
    }

    /** {@code a} with the chance, otherwise {@code b}. */
    static double[] either(double chance, double[] a, double[] b) {
        if (chance >= 1) return a;
        if (chance <= 0) return b;
        double[] of = new double[Math.max(a.length, b.length)];
        for (int i = 0; i < a.length; i++) of[i] += a[i] * chance;
        for (int i = 0; i < b.length; i++) of[i] += b[i] * (1 - chance);
        return of;
    }

    /** The same thing again and again, as often as the first numbers say. */
    static double[] times(double[] often, double[] one) {
        double[] of = {0}, power = NOTHING;
        for (int n = 0; n < often.length; n++) {
            if (often[n] > 0) {
                if (power.length > of.length) of = Arrays.copyOf(of, power.length);
                for (int i = 0; i < power.length; i++) of[i] += often[n] * power[i];
            }
            if (n + 1 < often.length) power = sum(power, one);
        }
        return of;
    }

    /** Numbers outside of the limits become the limit. */
    static double[] clamp(double[] of, int low, int high) {
        double[] limited = new double[Math.clamp(of.length - 1, Math.min(low, high), high) + 1];
        for (int i = 0; i < of.length; i++) limited[Math.clamp(i, Math.min(low, high), high)] += of[i];
        return limited;
    }

    static double average(double[] of) {
        double sum = 0;
        for (int i = 1; i < of.length; i++) sum += i * of[i];
        return sum;
    }

    static double atLeastOne(double[] of) {
        return Math.clamp(1 - of[0], 0, 1);
    }

    /** The smallest and the largest number that can come if anything comes. */
    static Range amount(double[] of) {
        int min = 0, max = 0;
        for (int i = 1; i < of.length; i++) {
            if (of[i] < 1e-12) continue;
            if (min == 0) min = i;
            max = i;
        }
        return new Range(min, max);
    }
}
