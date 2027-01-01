package com.drehverschluss.lexiscope.platform.services;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Facts about the loader and the installed mods. */
public interface IPlatformHelper {
    /** "NeoForge" or "Fabric". */
    String getPlatformName();

    /** Is a mod with this id installed (valid once mod loading has started). */
    boolean isModLoaded(String modId);

    /**
     * The name of the mod a mob comes from. The namespace is not always the id of the mod, then the class of the mob tells which mod it is.
     */
    String modName(String namespace, Class<?> mob);

    /** A player that is not in the world, for questions about somebody who kills a mob. Always the same one. */
    ServerPlayer nobody(ServerLevel level);

    /** What mods have written on a mob. Changes of it do nothing good. */
    CompoundTag persistentData(Entity entity);

    /** The setting of the server: players unlock normal mobs by kills. Otherwise everything is open right away. */
    boolean mobsByKills();

    /** Changes the setting and its file. */
    void setMobsByKills(boolean on);

    /** All installed mods as "id=version". */
    List<String> modVersions();

    /** Running in a development environment (Gradle run). */
    boolean isDevelopmentEnvironment();

    /** "development" or "production". */
    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }
}
