package com.kingdomunique.item.unique.awakening;

import com.kingdomunique.building.BuildingType;
import com.kingdomunique.building.KingdomBuildingState;
import com.kingdomunique.item.unique.awakening.WeaponAwakeningSpec.MaterialCost;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** 完成済みの鍛冶工房（Blacksmith）にある鍛冶台を右クリックして神話武器を段階覚醒させる。 */
public final class BlacksmithAwakeningHandler {

    public enum Result {
        AWAKENED,
        ALREADY_MAX,
        FEAT_INCOMPLETE,
        INSUFFICIENT_MATERIALS,
        NOT_MYTHIC_WEAPON,
        NOT_OWNER_BLACKSMITH
    }

    private BlacksmithAwakeningHandler() {
    }

    public static void register() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClient() || hand != Hand.MAIN_HAND
                    || !(world instanceof ServerWorld serverWorld)
                    || !(player instanceof ServerPlayerEntity serverPlayer)) {
                return ActionResult.PASS;
            }
            BlockPos pos = hit.getBlockPos();
            if (!serverWorld.getBlockState(pos).isOf(Blocks.SMITHING_TABLE)) {
                return ActionResult.PASS;
            }
            ItemStack held = serverPlayer.getMainHandStack();
            if (!MythicAwakening.isMythicWeapon(held)) {
                return ActionResult.PASS;
            }
            KingdomBuildingState.CompletedBuilding blacksmith = findCompletedBlacksmith(serverWorld, pos);
            if (blacksmith == null) {
                return ActionResult.PASS;
            }
            if (!blacksmith.ownerUuid.equals(serverPlayer.getUuid())) {
                serverPlayer.sendMessage(Text.literal("§c[鍛冶工房] 自国の鍛冶工房でのみ神話武器を覚醒できます。"), false);
                return ActionResult.SUCCESS;
            }
            tryAwaken(serverPlayer, held, serverWorld, pos);
            return ActionResult.SUCCESS;
        });
    }

    public static KingdomBuildingState.CompletedBuilding findCompletedBlacksmith(ServerWorld world, BlockPos pos) {
        for (KingdomBuildingState.CompletedBuilding building : KingdomBuildingState.get(world).entries()) {
            if (building.type == BuildingType.BLACKSMITH && building.boundingBox.contains(pos)) {
                return building;
            }
        }
        return null;
    }

    /** 鍛冶工房での段階覚醒を実行する（偉業と素材の両方を検証し、満たしていれば素材を消費して1段階上げる）。 */
    public static Result tryAwaken(ServerPlayerEntity player, ItemStack weapon, ServerWorld world, BlockPos pos) {
        if (!MythicAwakening.isMythicWeapon(weapon)) {
            return Result.NOT_MYTHIC_WEAPON;
        }
        KingdomBuildingState.CompletedBuilding blacksmith = findCompletedBlacksmith(world, pos);
        if (blacksmith == null || !blacksmith.ownerUuid.equals(player.getUuid())) {
            player.sendMessage(Text.literal("§c[鍛冶工房] 自国の鍛冶工房でのみ神話武器を覚醒できます。"), false);
            return Result.NOT_OWNER_BLACKSMITH;
        }
        int stage = MythicAwakening.getStage(weapon);
        String name = MythicAwakening.baseName(weapon).getString();
        if (stage >= MythicAwakening.MAX_STAGE) {
            player.sendMessage(Text.literal("§6[段階覚醒] 《" + name + "》はすでに最終段階（覚醒III）に達しています。"), false);
            return Result.ALREADY_MAX;
        }

        int nextStage = stage + 1;
        String roman = MythicAwakening.roman(nextStage);
        WeaponAwakeningSpec spec = MythicAwakeningRegistry.getSpec(MythicAwakening.getUniqueId(weapon));
        int progress = MythicAwakening.getProgress(weapon);
        int target = spec.targetForStage(nextStage);
        List<MaterialCost> costs = spec.costsForStage(nextStage);

        if (progress < target) {
            player.sendMessage(Text.literal("§c[段階覚醒] 覚醒" + roman + "の偉業が未達成です（"
                    + spec.featSummaryJa() + "：" + progress + "/" + target + "）。"), false);
            player.sendMessage(Text.literal("§7  必要素材：" + formatCosts(costs)), false);
            return Result.FEAT_INCOMPLETE;
        }

        List<String> missing = new ArrayList<>();
        for (MaterialCost cost : costs) {
            int owned = countItem(player.getInventory(), cost.item());
            if (owned < cost.count()) {
                missing.add(cost.labelJa() + " " + owned + "/" + cost.count());
            }
        }
        if (!missing.isEmpty()) {
            player.sendMessage(Text.literal("§c[段階覚醒] 覚醒" + roman + "の素材が不足しています："
                    + String.join("、", missing)), false);
            return Result.INSUFFICIENT_MATERIALS;
        }

        for (MaterialCost cost : costs) {
            consumeItem(player.getInventory(), cost.item(), cost.count());
        }
        MythicAwakening.setStage(weapon, nextStage);

        world.playSound(null, pos, SoundEvents.BLOCK_ANVIL_USE, SoundCategory.PLAYERS, 1.0F, 1.1F);
        if (nextStage >= MythicAwakening.MAX_STAGE) {
            world.playSound(null, pos, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 0.9F, 1.0F);
        }
        world.spawnParticles(ParticleTypes.END_ROD,
                pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5,
                25, 0.4, 0.5, 0.4, 0.04);
        world.spawnParticles(ParticleTypes.FLAME,
                pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                15, 0.35, 0.3, 0.35, 0.02);

        player.sendMessage(Text.literal("§6§l[段階覚醒] §e《" + name + "》が 覚醒" + roman + " に到達した！"), false);
        if (nextStage >= MythicAwakening.MAX_STAGE) {
            player.sendMessage(Text.literal("§6  新能力解放：《" + spec.stage3AbilityNameJa() + "》"
                    + spec.stage3AbilityDescJa()), false);
            if (world.getServer() != null) {
                world.getServer().getPlayerManager().broadcast(
                        Text.literal("§6§l【神話覚醒】§r " + player.getName().getString()
                                + " の《" + name + "》が最終段階【覚醒III】に到達した！"), false);
            }
        }
        return Result.AWAKENED;
    }

    public static String formatCosts(List<MaterialCost> costs) {
        List<String> parts = new ArrayList<>();
        for (MaterialCost cost : costs) {
            parts.add(cost.labelJa() + "×" + cost.count());
        }
        return String.join(" / ", parts);
    }

    private static int countItem(PlayerInventory inv, Item item) {
        int total = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void consumeItem(PlayerInventory inv, Item item, int amount) {
        int remaining = amount;
        for (int i = 0; i < inv.size() && remaining > 0; i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(item)) {
                int take = Math.min(remaining, stack.getCount());
                stack.decrement(take);
                remaining -= take;
            }
        }
    }
}
