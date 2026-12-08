package com.kingdomunique.item.unique.awakening;

import com.kingdomunique.component.ModDataComponents;
import com.kingdomunique.item.unique.UniqueWeapon;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** 神話武器の段階覚醒（0 → I → II → III）の状態管理・進捗加算・略奪時の段階低下を扱う中核クラス。 */
public final class MythicAwakening {

    public static final int MAX_STAGE = 3;

    private MythicAwakening() {
    }

    /** 段階覚醒の対象となる神話武器か判定する（遺物・呪物の固有武器は除外）。 */
    public static boolean isMythicWeapon(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof UniqueWeapon;
    }

    public static String getUniqueId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        if (stack.getItem() instanceof UniqueWeapon weapon) {
            return weapon.getUniqueId();
        }
        return stack.get(ModDataComponents.UNIQUE_WEAPON_ID);
    }

    /** 現在の覚醒段階（0 = 未覚醒、1〜3 = 覚醒I〜III）。 */
    public static int getStage(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        int stage = stack.getOrDefault(ModDataComponents.AWAKENING_STAGE, 0);
        return Math.max(0, Math.min(MAX_STAGE, stage));
    }

    /** 現在の偉業進捗。 */
    public static int getProgress(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        return Math.max(0, stack.getOrDefault(ModDataComponents.AWAKENING_PROGRESS, 0));
    }

    /** 覚醒段階を設定し、アイテム表示名も段階に合わせて更新する。 */
    public static void setStage(ItemStack stack, int stage) {
        if (!isMythicWeapon(stack)) {
            return;
        }
        int clamped = Math.max(0, Math.min(MAX_STAGE, stage));
        stack.set(ModDataComponents.AWAKENING_STAGE, clamped);
        if (clamped >= 2) {
            stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        } else {
            stack.remove(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE);
        }
        updateDisplayName(stack, clamped);
    }

    /** 偉業進捗を直接設定する（テスト・略奪時調整用）。 */
    public static void setProgress(ItemStack stack, int progress) {
        if (!isMythicWeapon(stack)) {
            return;
        }
        stack.set(ModDataComponents.AWAKENING_PROGRESS, Math.max(0, progress));
    }

    /** 偉業進捗を加算し、次段階の偉業目標に初めて到達したときプレイヤーへ通知する。 */
    public static void addProgress(ServerPlayerEntity player, ItemStack stack, int delta) {
        if (!isMythicWeapon(stack) || delta <= 0) {
            return;
        }
        int stage = getStage(stack);
        int before = getProgress(stack);
        int after = Math.min(1_000_000, before + delta);
        stack.set(ModDataComponents.AWAKENING_PROGRESS, after);

        if (player != null && stage < MAX_STAGE) {
            WeaponAwakeningSpec spec = MythicAwakeningRegistry.getSpec(getUniqueId(stack));
            int nextTarget = spec.targetForStage(stage + 1);
            if (before < nextTarget && after >= nextTarget) {
                player.sendMessage(Text.literal("§6[段階覚醒] §e《"
                        + baseName(stack).getString() + "》の覚醒" + roman(stage + 1)
                        + "の偉業を達成！鍛冶工房の鍛冶台で素材を捧げて覚醒できます。"), false);
            }
        }
    }

    /**
     * 対人戦で神話武器が奪われたときの処理：覚醒段階を1つ下げ（下限0）、
     * 進捗も新段階の基準値に揃える。
     *
     * @return 低下前の段階
     */
    public static int downgradeOnSteal(ItemStack stack) {
        if (!isMythicWeapon(stack)) {
            return 0;
        }
        int oldStage = getStage(stack);
        int newStage = Math.max(0, oldStage - 1);
        setStage(stack, newStage);
        WeaponAwakeningSpec spec = MythicAwakeningRegistry.getSpec(getUniqueId(stack));
        setProgress(stack, newStage == 0 ? 0 : spec.targetForStage(newStage));
        return oldStage;
    }

    /** 段階に応じた表示名を更新する（金＋太字＋非斜体）。 */
    public static void updateDisplayName(ItemStack stack, int stage) {
        MutableText name = baseName(stack).copy()
                .styled(style -> style.withColor(Formatting.GOLD).withBold(true).withItalic(false));
        if (stage >= 1) {
            Formatting badgeColor = stage >= MAX_STAGE ? Formatting.YELLOW : Formatting.GOLD;
            name.append(Text.literal("【覚醒" + roman(stage) + "】")
                    .styled(style -> style.withColor(badgeColor).withBold(true).withItalic(false)));
        }
        stack.set(DataComponentTypes.CUSTOM_NAME, name);
    }

    public static Text baseName(ItemStack stack) {
        String id = getUniqueId(stack);
        if (id != null && !id.isEmpty()) {
            return Text.translatable("item.kingdomunique." + id);
        }
        return stack.getItem().getName();
    }

    public static String roman(int stage) {
        return switch (stage) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> "0";
        };
    }

    /** 基準値に段階ごとの割合増加を掛ける（例: perStageRatio=0.20 なら 1.0 / 1.2 / 1.4 / 1.6）。 */
    public static float scale(float base, float perStageRatio, int stage) {
        return base * (1.0F + perStageRatio * Math.max(0, Math.min(MAX_STAGE, stage)));
    }

    public static double scale(double base, double perStageRatio, int stage) {
        return base * (1.0D + perStageRatio * Math.max(0, Math.min(MAX_STAGE, stage)));
    }
}
