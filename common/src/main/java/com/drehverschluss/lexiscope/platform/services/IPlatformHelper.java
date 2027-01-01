package com.drehverschluss.lexiscope.platform.services;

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

    /** Running in a development environment (Gradle run). */
    boolean isDevelopmentEnvironment();

    /** "development" or "production". */
    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }
}
