package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** A file of Lexiscope in the data folder of the world, with a number for its format. A file of a newer version is never changed, so going back a version loses nothing. */
public abstract class WorldFile extends SavedData {
    private static final int FORMAT = 1;
    @Nullable
    private CompoundTag newer;

    protected final void load(CompoundTag tag, String name) {
        int format = tag.getInt("format");
        if (format > FORMAT) {
            newer = tag;
            Constants.LOG.error("Lexiscope: {} was written by a newer version (format {}), it stays as it is and nothing new is saved", name, format);
        } else read(tag);
    }

    @Override
    public final CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (newer != null) return newer.copy();
        tag.putInt("format", FORMAT);
        write(tag);
        return tag;
    }

    /** A single broken entry must only lose itself. */
    protected abstract void read(CompoundTag tag);

    protected abstract void write(CompoundTag tag);
}
