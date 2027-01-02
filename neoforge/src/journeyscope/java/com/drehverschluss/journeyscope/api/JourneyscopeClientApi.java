package com.drehverschluss.journeyscope.api;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

/** Only the outside of the class with this name in Journeyscope, to compile against. */
public final class JourneyscopeClientApi {
    public static List<StructureFind> finds(ResourceLocation structure) {
        throw new UnsupportedOperationException();
    }

    public static boolean showOnMap(StructureFind find) {
        throw new UnsupportedOperationException();
    }
}
