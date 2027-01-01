package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** A file of Lexiscope in the data folder of the world, with a number for its format. A file of a newer version is never changed, so going back a version loses nothing. */
public abstract class WorldFile extends SavedData {
    private static final int FORMAT = 1;
    @Nullable
    private CompoundTag newer;

    /**
     * The file of this world. One that can't be read is put aside first: the game would start with an empty one and write over it.
     *
     * @param fresh for a world without the file
     */
    protected static <T extends WorldFile> T open(MinecraftServer server, String name, Supplier<T> fresh, Function<CompoundTag, T> load) {
        putAside(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(name + ".dat"));
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(fresh, (tag, registries) -> load.apply(tag), DataFixTypes.SAVED_DATA_COMMAND_STORAGE), name);
    }

    /** Does nothing if the file is fine or if there is none. */
    public static void putAside(Path file) {
        if (!Files.exists(file)) return;
        String reason;
        try {
            // Every version writes its format, so without one it is something else.
            if (NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("data").getInt("format") > 0) return;
            reason = "it is not a file of Lexiscope";
        } catch (IOException | RuntimeException e) {
            reason = e.toString();
        }
        int number = 1;
        while (Files.exists(aside(file, number))) number++;
        try {
            Files.move(file, aside(file, number));
            Constants.LOG.error("Lexiscope: can't read {}, starting with an empty one. The broken file is kept as {}: {}", file, aside(file, number).getFileName(), reason);
        } catch (IOException e) {
            Constants.LOG.error("Lexiscope: can't read {} and can't put it aside: {}", file, reason, e);
        }
    }

    private static Path aside(Path file, int number) {
        return file.resolveSibling(file.getFileName() + ".broken-" + number);
    }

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
