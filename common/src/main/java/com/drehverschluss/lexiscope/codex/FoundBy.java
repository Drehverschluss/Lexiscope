package com.drehverschluss.lexiscope.codex;

/** Why a mob is a boss, or why it is not. */
public enum FoundBy {
    TIER_TAG(true), BOSS_TAG(true), MINIBOSS_TAG(true), COMMON_TAG(true), FILE(true), BOSS_BAR(true), FIGHT(true), NOT_BOSS_TAG(false), NOTHING(false);

    public final boolean boss;

    FoundBy(boolean boss) {
        this.boss = boss;
    }
}
