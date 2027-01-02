package com.drehverschluss.lexiscope.progress;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What one player has done with one kind of mob. */
public final class MobProgress {
    /** For bosses a kill is a victory: everybody who hurt the boss has it. */
    int kills, deaths;
    /** The statistics of the game at the last reset. Everything above them counts, so old worlds don't start at zero. */
    int killsBase, deathsBase;
    /** Has hit it or was hit by it. */
    boolean met;
    /** Something else than a kill has shown this mob, that is worth as much as the first kill. */
    boolean scanned;
    /** Only for bosses: the best scanners used on one of its structures, and whether a danger scanner has reached it somewhere else. Kept here, so it stays if a file of a pack changes. */
    int structureTier, dangerTier;
    boolean metWithScanner;
    /** The smallest share of health a boss had left in a fight that was lost or given up, 1 without one. */
    float best = 1;

    /** A copy for showing. */
    public record View(int kills, int deaths, boolean met, float best) {
        public static final View NONE = new View(0, 0, false, 1);
        public static final StreamCodec<ByteBuf, View> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, View::kills, ByteBufCodecs.VAR_INT, View::deaths,
                ByteBufCodecs.BOOL, View::met, ByteBufCodecs.FLOAT, View::best, View::new);
    }

    View view() {
        return new View(kills, deaths, met || kills > 0 || deaths > 0, best);
    }

    /** The larger number counts. After a crash one of the two files can be older, and nothing is counted twice like this. */
    boolean raise(int killed, int killedBy) {
        int newKills = Math.max(kills, killed - killsBase), newDeaths = Math.max(deaths, killedBy - deathsBase);
        boolean changed = newKills != kills || newDeaths != deaths;
        kills = newKills;
        deaths = newDeaths;
        return changed;
    }

    /** @return false if nothing is new */
    boolean raiseTiers(int structure, int danger, boolean met) {
        if (structure <= structureTier && danger <= dangerTier && (metWithScanner || !met)) return false;
        structureTier = Math.max(structureTier, structure);
        dangerTier = Math.max(dangerTier, danger);
        metWithScanner |= met;
        return true;
    }

    /** Back to what the player has done without scanners. @return false if nothing has come from one */
    boolean forgetScanners() {
        boolean any = scanned || structureTier > 0 || dangerTier > 0 || metWithScanner;
        structureTier = dangerTier = 0;
        scanned = metWithScanner = false;
        return any;
    }

    static MobProgress read(CompoundTag tag) {
        MobProgress progress = new MobProgress();
        progress.kills = Math.max(0, tag.getInt("kills"));
        progress.deaths = Math.max(0, tag.getInt("deaths"));
        progress.killsBase = tag.getInt("kills_base");
        progress.deathsBase = tag.getInt("deaths_base");
        progress.met = tag.getBoolean("met");
        progress.scanned = tag.getBoolean("scanned");
        progress.structureTier = Math.max(0, tag.getInt("structure_tier"));
        progress.dangerTier = Math.max(0, tag.getInt("danger_tier"));
        progress.metWithScanner = tag.getBoolean("met_with_scanner");
        progress.best = tag.contains("best") ? Math.clamp(tag.getFloat("best"), 0F, 1F) : 1;
        return progress;
    }

    CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        if (kills > 0) tag.putInt("kills", kills);
        if (deaths > 0) tag.putInt("deaths", deaths);
        if (killsBase != 0) tag.putInt("kills_base", killsBase);
        if (deathsBase != 0) tag.putInt("deaths_base", deathsBase);
        if (met) tag.putBoolean("met", true);
        if (scanned) tag.putBoolean("scanned", true);
        if (structureTier > 0) tag.putInt("structure_tier", structureTier);
        if (dangerTier > 0) tag.putInt("danger_tier", dangerTier);
        if (metWithScanner) tag.putBoolean("met_with_scanner", true);
        if (best < 1) tag.putFloat("best", best);
        return tag;
    }
}
