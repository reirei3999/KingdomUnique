package com.kingdomunique.unique;

import com.kingdomunique.building.BuildingType;
import com.kingdomunique.building.KingdomBuildingState;
import com.kingdomunique.component.ModDataComponents;
import com.kingdomunique.data.WorldUniqueData;
import com.kingdomunique.entity.CitizenVillager;
import com.kingdomunique.item.unique.UniqueWeaponManager;
import com.kingdomunique.item.unique.UniqueWeapons;
import com.kingdomunique.item.unique.awakening.BlacksmithAwakeningHandler;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import com.kingdomunique.item.unique.awakening.MythicAwakeningRegistry;
import com.kingdomunique.item.unique.awakening.WeaponAwakeningSpec;
import com.kingdomunique.soldier.SoldierEquipmentScreenHandler;
import com.kingdomunique.util.EnhancementUtil;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.UUID;

public final class MythicAwakeningGameTest {

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "mythic_awakening")
    public void blacksmithAwakeningRequiresFeatAndMaterialsAndProgressesToStage3(TestContext context) {
        var world = context.getWorld();
        var owner = createPlayer(context, "awaken_owner", new Vec3d(2.5D, 1.0D, 2.5D));
        var stranger = createPlayer(context, "awaken_stranger", new Vec3d(2.5D, 1.0D, 2.5D));
        BlockPos smithingPos = context.getAbsolutePos(new BlockPos(2, 1, 2));
        BlockBox box = new BlockBox(
                smithingPos.getX() - 2, smithingPos.getY() - 1, smithingPos.getZ() - 2,
                smithingPos.getX() + 2, smithingPos.getY() + 3, smithingPos.getZ() + 2);
        KingdomBuildingState.get(world).add(
                owner.getUuid(), BuildingType.BLACKSMITH, smithingPos, Direction.NORTH, box, smithingPos);

        ItemStack excalibur = UniqueWeaponManager.createStackForId("excalibur");
        context.assertFalse(EnhancementUtil.isEnhanceable(excalibur),
                "Mythic weapons must remain excluded from ordinary anvil enhancement");
        context.assertEquals(MythicAwakening.getStage(excalibur), 0, "Initial stage must be 0");

        // 他国の鍛冶工房では覚醒できない。
        context.assertEquals(
                BlacksmithAwakeningHandler.tryAwaken(stranger, excalibur, world, smithingPos),
                BlacksmithAwakeningHandler.Result.NOT_OWNER_BLACKSMITH,
                "Non-owner must not awaken at another player's blacksmith");

        // 偉業未達成では覚醒できない。
        context.assertEquals(
                BlacksmithAwakeningHandler.tryAwaken(owner, excalibur, world, smithingPos),
                BlacksmithAwakeningHandler.Result.FEAT_INCOMPLETE,
                "Awakening must require feat progress");

        WeaponAwakeningSpec spec = MythicAwakeningRegistry.getSpec("excalibur");

        // 偉業達成後でも素材不足なら覚醒できない。
        MythicAwakening.setProgress(excalibur, spec.targetForStage(1));
        context.assertEquals(
                BlacksmithAwakeningHandler.tryAwaken(owner, excalibur, world, smithingPos),
                BlacksmithAwakeningHandler.Result.INSUFFICIENT_MATERIALS,
                "Awakening must require materials");

        // 覚醒I: 素材を揃えると成功して素材消費・名前更新される。
        giveCosts(owner, spec.costsForStage(1));
        context.assertEquals(
                BlacksmithAwakeningHandler.tryAwaken(owner, excalibur, world, smithingPos),
                BlacksmithAwakeningHandler.Result.AWAKENED,
                "Stage 1 awakening must succeed");
        context.assertEquals(MythicAwakening.getStage(excalibur), 1, "Stage must become 1");
        context.assertEquals(owner.getInventory().count(Items.DIAMOND), 0, "Diamonds must be consumed");
        context.assertTrue(excalibur.getName().getString().contains("覚醒I"),
                "Display name must show stage I");

        // 覚醒II: エンチャント光沢が付与される。
        MythicAwakening.setProgress(excalibur, spec.targetForStage(2));
        giveCosts(owner, spec.costsForStage(2));
        context.assertEquals(
                BlacksmithAwakeningHandler.tryAwaken(owner, excalibur, world, smithingPos),
                BlacksmithAwakeningHandler.Result.AWAKENED,
                "Stage 2 awakening must succeed");
        context.assertEquals(MythicAwakening.getStage(excalibur), 2, "Stage must become 2");
        context.assertTrue(Boolean.TRUE.equals(excalibur.get(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE)),
                "Stage 2 must enable visual glint");

        // 覚醒III: 最大到達後は ALREADY_MAX になる。
        MythicAwakening.setProgress(excalibur, spec.targetForStage(3));
        giveCosts(owner, spec.costsForStage(3));
        context.assertEquals(
                BlacksmithAwakeningHandler.tryAwaken(owner, excalibur, world, smithingPos),
                BlacksmithAwakeningHandler.Result.AWAKENED,
                "Stage 3 awakening must succeed");
        context.assertEquals(MythicAwakening.getStage(excalibur), 3, "Stage must become 3");
        context.assertEquals(
                BlacksmithAwakeningHandler.tryAwaken(owner, excalibur, world, smithingPos),
                BlacksmithAwakeningHandler.Result.ALREADY_MAX,
                "Stage 3 must be the maximum");

        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "mythic_awakening")
    public void stage3KusanagiLaunchesAndSlowsTargetAndTracksProgress(TestContext context) {
        var player = createPlayer(context, "kusanagi_user", new Vec3d(3.5D, 1.0D, 2.5D));
        ItemStack stack = UniqueWeaponManager.createStackForId("kusanagi");
        MythicAwakening.setStage(stack, 3);
        player.setStackInHand(Hand.MAIN_HAND, stack);
        var target = context.spawnMob(EntityType.HUSK, 3, 1, 6);
        target.setAiDisabled(true);

        player.swingHand(Hand.MAIN_HAND);

        context.assertTrue(target.getHealth() < target.getMaxHealth(),
                "Stage 3 Kusanagi must damage forward enemy");
        context.assertTrue(target.getVelocity().y > 0.2D,
                "Stage 3 Kusanagi must launch the hit enemy upward");
        context.assertTrue(target.hasStatusEffect(StatusEffects.SLOWNESS),
                "Stage 3 Kusanagi must apply Slowness");
        context.assertTrue(MythicAwakening.getProgress(stack) >= 1,
                "Hitting an enemy must increment Kusanagi feat progress");
        target.discard();
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "mythic_awakening")
    public void pvpStealDowngradesMythicWeaponByOneStageWithoutDuplicates(TestContext context) {
        var world = context.getWorld();
        var winner = createPlayer(context, "pvp_winner", new Vec3d(1.5D, 1.0D, 1.5D));
        var victim = createPlayer(context, "pvp_loser", new Vec3d(2.5D, 1.0D, 1.5D));
        var data = WorldUniqueData.getOrCreate(world);
        String weaponId = "excalibur";
        // 他のテストで所有権が残っていた場合に備えてテスト用に初期化。
        UUID prevOwner = data.getOwner(weaponId);
        if (prevOwner != null) {
            data.releaseId(prevOwner, weaponId);
        }
        context.assertTrue(data.claimId(victim.getUuid(), weaponId), "Victim must own excalibur");

        ItemStack victimSword = UniqueWeaponManager.createStackForId(weaponId);
        MythicAwakening.setStage(victimSword, 2);
        MythicAwakening.setProgress(victimSword, 140);
        victim.getInventory().setStack(0, victimSword);

        try {
            ServerLivingEntityEvents.AFTER_DEATH.invoker()
                    .afterDeath(victim, world.getDamageSources().playerAttack(winner));

            context.assertEquals(data.getOwner(weaponId), winner.getUuid(),
                    "Ownership must transfer to winner");
            context.assertTrue(UniqueWeaponManager.findWeapon(victim, weaponId).isEmpty(),
                    "Victim must not keep a duplicate copy");
            ItemStack stolen = UniqueWeaponManager.findWeapon(winner, weaponId);
            context.assertFalse(stolen.isEmpty(), "Winner must receive the stolen weapon");
            context.assertEquals(MythicAwakening.getStage(stolen), 1,
                    "Stolen weapon must be downgraded by 1 stage (II -> I)");
            context.assertTrue(stolen.getName().getString().contains("覚醒I"),
                    "Stolen weapon name must reflect stage I");

            // 未覚醒(0)は0未満にならない。
            ItemStack unawakened = UniqueWeaponManager.createStackForId("muramasa");
            MythicAwakening.downgradeOnSteal(unawakened);
            context.assertEquals(MythicAwakening.getStage(unawakened), 0,
                    "Stage 0 must stay at 0 on steal");
            context.complete();
        } finally {
            UUID currentOwner = data.getOwner(weaponId);
            if (currentOwner != null) {
                data.releaseId(currentOwner, weaponId);
            }
        }
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "mythic_awakening")
    public void soldierCannotEquipMythicWeapons(TestContext context) {
        // 全神話武器が兵士装備スロットで拒否され、通常武器は許可される。
        for (String id : UniqueWeapons.ALL_IDS) {
            ItemStack mythic = UniqueWeaponManager.createStackForId(id);
            context.assertFalse(SoldierEquipmentScreenHandler.isWeaponOrTool(mythic),
                    "Soldier slot must reject mythic weapon: " + id);
        }
        context.assertTrue(SoldierEquipmentScreenHandler.isWeaponOrTool(new ItemStack(Items.DIAMOND_SWORD)),
                "Soldier slot must still accept ordinary weapons");

        // 兵士エンティティのロック武器・メインハンドからも神話武器を拒否/除去する。
        var villager = context.spawnMob(EntityType.VILLAGER, 2, 1, 2);
        var citizen = (CitizenVillager) villager;
        citizen.ku$setRole(CitizenVillager.ROLE_SOLDIER);
        ItemStack excalibur = UniqueWeaponManager.createStackForId("excalibur");
        citizen.ku$setLockedWeapon(excalibur);
        context.assertTrue(citizen.ku$getLockedWeapon().isEmpty(),
                "Locked weapon must reject mythic weapon");
        context.assertTrue(villager.getEquippedStack(EquipmentSlot.MAINHAND).isEmpty(),
                "Soldier mainhand must remain empty after mythic lock attempt");

        villager.equipStack(EquipmentSlot.MAINHAND, excalibur.copy());
        villager.tick();
        context.assertTrue(villager.getEquippedStack(EquipmentSlot.MAINHAND).isEmpty(),
                "Soldier tick must strip any mythic weapon from mainhand");
        villager.discard();
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "mythic_awakening")
    public void customWeaponSpecCanBeRegisteredForFutureWeapons(TestContext context) {
        String customId = "test_future_aegis";
        WeaponAwakeningSpec customSpec = new WeaponAwakeningSpec(
                customId,
                new int[]{10, 20, 30},
                "テスト偉業",
                "段階ごとに性能上昇",
                "テスト覚醒III",
                "テスト効果",
                MythicAwakeningRegistry.DEFAULT_STAGE_COSTS);
        MythicAwakeningRegistry.register(customSpec);
        context.assertTrue(MythicAwakeningRegistry.hasCustomSpec(customId),
                "Custom spec must be registered");
        context.assertEquals(MythicAwakeningRegistry.getSpec(customId).targetForStage(2), 20,
                "Registered spec target must be returned");

        // 既存の全14神話武器（新武器4種を含む）に専用覚醒仕様が登録されていること。
        for (String weaponId : UniqueWeapons.ALL_IDS) {
            context.assertTrue(MythicAwakeningRegistry.hasCustomSpec(weaponId),
                    "All mythic weapons must have a custom awakening spec: " + weaponId);
        }

        // 未登録の神話武器IDでもデフォルト仕様で動作する。
        WeaponAwakeningSpec fallback = MythicAwakeningRegistry.getSpec("unregistered_future_weapon");
        context.assertEquals(fallback.targetForStage(1), 30,
                "Fallback spec must provide default stage targets");
        context.complete();
    }

    private static void giveCosts(ServerPlayerEntity player, List<WeaponAwakeningSpec.MaterialCost> costs) {
        for (WeaponAwakeningSpec.MaterialCost cost : costs) {
            player.getInventory().insertStack(new ItemStack(cost.item(), cost.count()));
        }
    }

    private static ServerPlayerEntity createPlayer(TestContext context, String name, Vec3d localPos) {
        var world = context.getWorld();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var client = ConnectedClientData.createDefault(profile, false);
        var player = new ServerPlayerEntity(world.getServer(), world, profile, client.syncedOptions());
        new ServerPlayNetworkHandler(world.getServer(), new ClientConnection(NetworkSide.SERVERBOUND), player, client);
        Vec3d pos = context.getAbsolute(localPos);
        player.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        return player;
    }
}
