package com.drehverschluss.lexiscope.platform;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.platform.services.INetworkHelper;
import com.drehverschluss.lexiscope.platform.services.IPlatformHelper;
import java.util.ServiceLoader;

/**
 * The loader specific parts of Lexiscope, behind small interfaces (MultiLoader template pattern). Every loader module
 * ships one implementation per interface and lists it in {@code META-INF/services/<interface>}; Java's
 * {@link ServiceLoader} finds it. Common code only talks to these fields, never to NeoForge or Fabric classes.
 */
public final class Services {
    public static final IPlatformHelper PLATFORM = load(IPlatformHelper.class);
    public static final INetworkHelper NETWORK = load(INetworkHelper.class);

    private Services() {}

    /** Loads the one implementation of a service the current loader module provides. */
    public static <T> T load(Class<T> clazz) {
        T service = ServiceLoader.load(clazz)
                .findFirst()
                .orElseThrow(() -> new NullPointerException("Failed to load service for " + clazz.getName()));
        Constants.LOG.debug("Loaded {} for service {}", service, clazz);
        return service;
    }
}
