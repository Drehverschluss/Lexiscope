package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.journeyscope.api.JourneyscopeServerApi;
import com.drehverschluss.journeyscope.api.ScanListener;
import com.drehverschluss.journeyscope.api.ScanTiers;
import com.drehverschluss.lexiscope.scan.ScannerMod;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Journeyscope: discovered structures, and the tiers of the scanners used on them. */
final class JourneyscopeScanners implements ScannerMod {
    /** @param listener there is no way to take it back, so it has to fit for every world */
    JourneyscopeScanners(Listener listener) {
        JourneyscopeServerApi.addListener(new ScanListener() {
            @Override
            public void onTiersRaised(ServerPlayer player, ResourceLocation structure, ScanTiers tiers) {
                listener.raised(player);
            }

            @Override
            public void onReset(ServerPlayer player) {
                listener.reset(player);
            }
        });
    }

    @Override
    public boolean isActive() {
        return JourneyscopeServerApi.scannersActive();
    }

    @Override
    public Map<ResourceLocation, Tiers> tiers(ServerPlayer player) {
        Map<ResourceLocation, Tiers> all = new HashMap<>();
        JourneyscopeServerApi.tiers(player).forEach((structure, tiers) -> {
            if (tiers.structure() > 0) all.put(structure, new Tiers(tiers.structure(), tiers.danger()));
        });
        return all;
    }

    @Override
    public int dangerTierAt(ServerPlayer player, BlockPos pos) {
        return JourneyscopeServerApi.dangerTierAt(player, pos);
    }

    @Override
    public int dangerTier(ServerPlayer player) {
        return JourneyscopeServerApi.dangerTier(player);
    }

    @Override
    public int undergroundDangerTier() {
        return JourneyscopeServerApi.undergroundDangerTier();
    }

    @Override
    public boolean isHidden(ResourceLocation structure) {
        return JourneyscopeServerApi.isHidden(structure);
    }

    @Override
    public List<Find> finds(ServerPlayer player, ResourceLocation structure) {
        return JourneyscopeServerApi.finds(player, structure).stream().map(find -> new Find(find.structure(), find.dimension().location(), find.pos(), find.done())).toList();
    }
}
