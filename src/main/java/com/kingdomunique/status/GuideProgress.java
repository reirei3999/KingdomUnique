package com.kingdomunique.status;

import com.kingdomunique.building.BuildingType;
import com.kingdomunique.building.KingdomBuildingState;
import com.kingdomunique.data.PendingSelectionState;
import com.kingdomunique.data.WorldUniqueData;
import com.kingdomunique.kingdom.KingdomManager;
import com.kingdomunique.kingdom.PolicyData;
import com.kingdomunique.network.GuideProgressPayload;
import com.kingdomunique.network.KingdomPopulationSyncPayload;
import com.kingdomunique.registry.ContentRegistry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

/** Builds a snapshot without recording triggers, granting rewards or changing progression. */
public final class GuideProgress {
    private GuideProgress() {}

    public static GuideProgressPayload snapshot(ServerPlayerEntity player, ServerWorld overworld,
                                               KingdomPopulationSyncPayload population) {
        var owner = player.getUuid();
        var info = KingdomManager.getOrCreate(player);
        var triggers = PendingSelectionState.get(overworld);
        var uniques = WorldUniqueData.getOrCreate(overworld);
        var policy = PolicyData.getOrCreate(overworld).get(owner);
        int houses = (int) KingdomBuildingState.get(overworld).entries().stream()
                .filter(b -> b.ownerUuid.equals(owner) && b.type == BuildingType.HOUSE && !b.starter).count();
        return new GuideProgressPayload(population.currentPopulation(), population.maxPopulation(),
                population.treasuryBread(), population.treasuryEmeralds(), houses, info.villageGenerated(),
                triggers.hasTriggered(owner, ContentRegistry.Kind.ABILITY),
                triggers.hasTriggered(owner, ContentRegistry.Kind.RELIC),
                triggers.hasTriggered(owner, ContentRegistry.Kind.CURSE), triggers.hasAncientCityTriggered(owner),
                uniques.getAvailableIds(ContentRegistry.ABILITY_IDS).size(),
                uniques.getAvailableIds(ContentRegistry.RELIC_IDS).size(),
                uniques.getAvailableIds(ContentRegistry.CURSE_IDS).size(), policy != null && policy.raidActive());
    }
}
