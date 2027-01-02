package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.journeyscope.api.JourneyscopeClientApi;
import com.drehverschluss.journeyscope.api.StructureFind;
import com.drehverschluss.lexiscope.client.MapViewer;
import com.drehverschluss.lexiscope.scan.ScannerMod.Find;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/** The large map of JourneyMap, opened by Journeyscope. Only on the client. */
final class JourneyscopeMap implements MapViewer {
    JourneyscopeMap() {
        // Touches the class of the other mod, so that a version without it is noticed now.
        JourneyscopeClientApi.finds(ResourceLocation.withDefaultNamespace("none"));
    }

    @Override
    public boolean show(Find find) {
        return JourneyscopeClientApi.showOnMap(new StructureFind(find.structure(), ResourceKey.create(Registries.DIMENSION, find.dimension()), find.pos(), find.done()));
    }
}
