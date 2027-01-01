package com.drehverschluss.lexiscope.test;

import java.util.Objects;
import net.minecraft.gametest.framework.GameTestAssertException;

final class Check {
    private Check() {}

    static void that(boolean fine, String what) {
        if (!fine) throw new GameTestAssertException(what);
    }

    static void equal(Object is, Object should, String what) {
        if (!Objects.equals(is, should)) throw new GameTestAssertException(what + ": is " + is + ", should be " + should);
    }
}
