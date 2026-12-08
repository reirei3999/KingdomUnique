package com.kingdomunique.item.unique.awakening;

import net.minecraft.item.Item;

import java.util.List;

/** 神話武器ごとの段階覚醒（I〜III）仕様定義。新しい神話武器も同様に登録できる。 */
public final class WeaponAwakeningSpec {

    public record MaterialCost(Item item, int count, String labelJa) {
    }

    private final String uniqueId;
    private final int[] featTargets;
    private final String featSummaryJa;
    private final String stageBonusSummaryJa;
    private final String stage3AbilityNameJa;
    private final String stage3AbilityDescJa;
    private final List<List<MaterialCost>> stageCosts;

    public WeaponAwakeningSpec(String uniqueId,
                               int[] featTargets,
                               String featSummaryJa,
                               String stageBonusSummaryJa,
                               String stage3AbilityNameJa,
                               String stage3AbilityDescJa,
                               List<List<MaterialCost>> stageCosts) {
        if (featTargets == null || featTargets.length != MythicAwakening.MAX_STAGE) {
            throw new IllegalArgumentException("featTargets must have length " + MythicAwakening.MAX_STAGE);
        }
        if (stageCosts == null || stageCosts.size() != MythicAwakening.MAX_STAGE) {
            throw new IllegalArgumentException("stageCosts must have size " + MythicAwakening.MAX_STAGE);
        }
        this.uniqueId = uniqueId;
        this.featTargets = featTargets.clone();
        this.featSummaryJa = featSummaryJa;
        this.stageBonusSummaryJa = stageBonusSummaryJa;
        this.stage3AbilityNameJa = stage3AbilityNameJa;
        this.stage3AbilityDescJa = stage3AbilityDescJa;
        this.stageCosts = stageCosts;
    }

    public String uniqueId() {
        return uniqueId;
    }

    /** 指定段階（1〜3）に必要な累計偉業数。0以下は0。 */
    public int targetForStage(int stage) {
        if (stage <= 0) {
            return 0;
        }
        int idx = Math.min(stage, MythicAwakening.MAX_STAGE) - 1;
        return featTargets[idx];
    }

    /** 指定段階（1〜3）への覚醒に必要な鍛冶工房の素材リスト。 */
    public List<MaterialCost> costsForStage(int stage) {
        int idx = Math.max(0, Math.min(stage, MythicAwakening.MAX_STAGE) - 1);
        return stageCosts.get(idx);
    }

    public String featSummaryJa() {
        return featSummaryJa;
    }

    public String stageBonusSummaryJa() {
        return stageBonusSummaryJa;
    }

    public String stage3AbilityNameJa() {
        return stage3AbilityNameJa;
    }

    public String stage3AbilityDescJa() {
        return stage3AbilityDescJa;
    }
}
