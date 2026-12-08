package com.kingdomunique.unique;

import com.kingdomunique.building.BuildingType;
import com.kingdomunique.building.KingdomBuildingState;
import com.kingdomunique.data.WorldUniqueData;
import com.kingdomunique.entity.CitizenVillager;
import com.kingdomunique.item.unique.FragarachBoltEntity;
import com.kingdomunique.item.unique.GleipnirItem;
import com.kingdomunique.item.unique.UniqueWeaponTriggers;
import com.kingdomunique.item.unique.UniqueWeapons;
import com.kingdomunique.kingdom.KingdomData;
import com.kingdomunique.kingdom.PolicyData;
import com.kingdomunique.soldier.SoldierCombatHandler;
import com.kingdomunique.war.RaidSystem;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.ItemCooldownManager;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.BuriedTreasureGenerator;
import net.minecraft.structure.StructurePiecesList;
import net.minecraft.structure.StructureStart;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.gen.structure.StructureKeys;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;

public final class KingdomMythicWeaponsGameTest {
    private static final String BATCH = "kingdom_mythic_weapons";

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void rejectedGleipnirBindDoesNotUseCooldown(TestContext context) {
        var holder = new TestKing(context, 3.5, 2.5);
        var target = context.spawnMob(EntityType.HUSK, 3, 1, 7);
        target.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(GleipnirItem.BOUND, 100));
        target.setVelocity(0.3, 0, 0);
        holder.setStackInHand(Hand.MAIN_HAND, new ItemStack(UniqueWeapons.GLEIPNIR));
        UniqueWeapons.GLEIPNIR.use(context.getWorld(), holder, Hand.MAIN_HAND);
        context.assertFalse(holder.getItemCooldownManager().isCoolingDown(UniqueWeapons.GLEIPNIR),
                "A rejected bind must not consume the cooldown");
        context.assertEquals(target.getVelocity(), new Vec3d(0.3, 0, 0),
                "A rejected bind must not change velocity");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void kingdomBuffsExcludeOutsidersAndOriflammeExcludesCivilians(TestContext context) {
        var holder = new TestKing(context, 3.5, 3.5);
        var civilian = context.spawnMob(EntityType.VILLAGER, 3, 1, 4);
        var soldier = context.spawnMob(EntityType.VILLAGER, 4, 1, 4);
        var outsider = context.spawnMob(EntityType.VILLAGER, 5, 1, 4);
        var unregistered = context.spawnMob(EntityType.VILLAGER, 2, 1, 4);
        enroll(civilian, holder.getUuid(), CitizenVillager.ROLE_FARMER);
        enroll(soldier, holder.getUuid(), CitizenVillager.ROLE_SOLDIER);
        enroll(outsider, UUID.randomUUID(), CitizenVillager.ROLE_SOLDIER);
        ((CitizenVillager) unregistered).ku$setRole(CitizenVillager.ROLE_SOLDIER);

        UniqueWeapons.AEGIS.onBlock(holder);
        for (var citizen : List.of(civilian, soldier)) {
            var resistance = citizen.getStatusEffect(StatusEffects.RESISTANCE);
            context.assertTrue(resistance != null && resistance.getDuration() == 60 && resistance.getAmplifier() == 0,
                    "Aegis must give registered citizens Resistance I for 3 seconds");
        }
        civilian.removeStatusEffect(StatusEffects.RESISTANCE);
        UniqueWeapons.AEGIS.onBlock(holder);
        context.assertFalse(civilian.hasStatusEffect(StatusEffects.RESISTANCE), "Aegis must enforce its rally cooldown");
        context.assertFalse(holder.getItemCooldownManager().isCoolingDown(UniqueWeapons.AEGIS),
                "The rally cooldown must not prevent ordinary shield use");
        holder.setStackInHand(Hand.MAIN_HAND, new ItemStack(UniqueWeapons.ORIFLAMME));
        UniqueWeapons.ORIFLAMME.use(context.getWorld(), holder, Hand.MAIN_HAND);
        for (var type : List.of(StatusEffects.SPEED, StatusEffects.STRENGTH)) {
            var effect = soldier.getStatusEffect(type);
            context.assertTrue(effect != null && effect.getDuration() == 200 && effect.getAmplifier() == 0,
                    "Oriflamme must give soldiers both level I effects for 10 seconds");
            context.assertFalse(civilian.hasStatusEffect(type), "Oriflamme must not buff non-soldiers");
            context.assertFalse(outsider.hasStatusEffect(type) || unregistered.hasStatusEffect(type),
                    "Oriflamme must not buff outside or unregistered soldiers");
        }
        context.assertFalse(outsider.hasStatusEffect(StatusEffects.RESISTANCE)
                        || unregistered.hasStatusEffect(StatusEffects.RESISTANCE),
                "Aegis must not buff outsiders or unregistered villagers");
        context.assertTrue(holder.getItemCooldownManager().isCoolingDown(UniqueWeapons.ORIFLAMME),
                "Oriflamme must enter cooldown");
        context.assertEquals(SoldierCombatHandler.calculateMeleeDamage(soldier, ItemStack.EMPTY), 5.0F,
                "Strength I must add 3 damage to a soldier's custom melee attack");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void gleipnirStopsAnEnemyFromMovingOrJumping(TestContext context) {
        var holder = new TestKing(context, 3.5, 2.5);
        var target = context.spawnMob(EntityType.HUSK, 3, 1, 7);
        target.setAiDisabled(true);
        holder.setStackInHand(Hand.MAIN_HAND, new ItemStack(UniqueWeapons.GLEIPNIR));
        UniqueWeapons.GLEIPNIR.use(context.getWorld(), holder, Hand.MAIN_HAND);
        var bound = target.getStatusEffect(GleipnirItem.BOUND);
        context.assertTrue(bound != null && bound.getDuration() == 60, "Gleipnir must bind an aimed mob for 3 seconds");
        var start = target.getPos();
        target.jump();
        context.assertTrue(target.getVelocity().y <= 0, "A bound target must not jump");
        target.move(MovementType.SELF, new Vec3d(1, 0, 1));
        context.assertEquals(target.getPos(), start, "A bound target must not move");
        context.assertTrue(holder.getItemCooldownManager().isCoolingDown(UniqueWeapons.GLEIPNIR),
                "Binding must start Gleipnir's cooldown");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void onlyFullyChargedMeleeFiresOneHomingBolt(TestContext context) {
        var holder = new TestKing(context, 2.5, 2.5);
        var melee = context.spawnMob(EntityType.HUSK, 2, 1, 4);
        var distant = context.spawnMob(EntityType.HUSK, 6, 1, 6);
        melee.setAiDisabled(true);
        distant.setAiDisabled(true);
        distant.getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(0);
        holder.setStackInHand(Hand.MAIN_HAND, new ItemStack(UniqueWeapons.FRAGARACH));
        var world = context.getWorld();
        var area = holder.getBoundingBox().expand(12);
        holder.charge = 0.9F;
        holder.attack(melee);
        context.assertTrue(world.getEntitiesByClass(FragarachBoltEntity.class, area, bolt -> true).isEmpty(),
                "A partially charged attack must not fire");
        holder.charge = 1;
        holder.attack(melee);
        var bolts = world.getEntitiesByClass(FragarachBoltEntity.class, area, bolt -> bolt.getOwner() == holder);
        context.assertEquals(bolts.size(), 1, "A fully charged attack must fire exactly one bolt");
        var bolt = bolts.getFirst();
        for (int i = 0; i < 15 && !bolt.isRemoved(); i++) {
            bolt.tick();
        }
        context.assertEquals(distant.getMaxHealth() - distant.getHealth(), 2.0F,
                "The bolt must track the second, off-axis enemy and deal 2 damage");
        holder.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        holder.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).setBaseValue(7);
        float healthAfterBolt = distant.getHealth();
        holder.attack(distant);
        context.assertEquals(healthAfterBolt - distant.getHealth(), 7.0F,
                "A melee attack immediately after the bolt must deal full damage");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void fragarachHomesPastUnhittableDragon(TestContext context) {
        var holder = new TestKing(context, 3.5, 2.5);
        var melee = context.spawnMob(EntityType.HUSK, 3, 1, 4);
        var distant = context.spawnMob(EntityType.HUSK, 6, 1, 6);
        distant.getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(0);
        var dragon = EntityType.ENDER_DRAGON.create(context.getWorld());
        dragon.setPosition(context.getAbsolute(new Vec3d(1.5, 1, 2.5)));
        try {
            context.assertTrue(context.getWorld().spawnEntity(dragon) && holder.canSee(dragon)
                            && holder.squaredDistanceTo(dragon) < holder.squaredDistanceTo(distant),
                    "The dragon must be visible and closer than the alternative target");
            holder.setStackInHand(Hand.MAIN_HAND, new ItemStack(UniqueWeapons.FRAGARACH));
            holder.attack(melee);
            var bolts = context.getWorld().getEntitiesByClass(FragarachBoltEntity.class,
                    holder.getBoundingBox().expand(12), bolt -> bolt.getOwner() == holder);
            context.assertEquals(bolts.size(), 1, "The charged hit must launch a bolt");
            var bolt = bolts.getFirst();
            for (int i = 0; i < 15 && !bolt.isRemoved(); i++) {
                bolt.tick();
            }
            context.assertEquals(distant.getMaxHealth() - distant.getHealth(), 2.0F,
                    "The bolt must home in on the hittable enemy instead of the dragon");
        } finally {
            dragon.discard();
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void gleipnirTargetsMonstersOutsideHostileEntityHierarchy(TestContext context) {
        var world = context.getWorld();
        for (var type : List.of(EntityType.GHAST, EntityType.SLIME, EntityType.PHANTOM)) {
            var holder = new TestKing(context, 2.5, 1.5);
            holder.setStackInHand(Hand.MAIN_HAND, new ItemStack(UniqueWeapons.GLEIPNIR));
            var target = type.create(world);
            if (target instanceof net.minecraft.entity.mob.SlimeEntity slime) {
                slime.setSize(4, true);
            }
            var eye = holder.getEyePos();
            var aim = eye.add(holder.getRotationVector().multiply(4));
            target.setPosition(aim.subtract(0, target.getHeight() / 2, 0));
            context.assertTrue(world.spawnEntity(target) && world.getEntity(target.getUuid()) == target,
                    type.getUntranslatedName() + " must be loaded");
            context.assertTrue(target.getBoundingBox().contains(aim) && holder.canSee(target),
                    type.getUntranslatedName() + " must be in the line of sight");
            try {
                UniqueWeapons.GLEIPNIR.use(world, holder, Hand.MAIN_HAND);
                context.assertTrue(target.hasStatusEffect(GleipnirItem.BOUND),
                        type.getUntranslatedName() + " must be a target for Gleipnir");
            } finally {
                target.discard();
            }
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void oriflammeRequiresBothPalaceAndThirtyCitizens(TestContext context) {
        var king = new TestKing(context, 2.5, 2.5);
        var world = context.getWorld();
        var unique = WorldUniqueData.getOrCreate(world);
        var kingdoms = KingdomData.getOrCreate(world);
        var buildings = KingdomBuildingState.get(world);
        var anchor = context.getAbsolutePos(new BlockPos(1, 1, 1));
        try {
            writePopulation(king, kingdoms, 30);
            UniqueWeaponTriggers.checkOriflamme(king);
            context.assertTrue(unique.getOwner("oriflamme") == null, "Population alone must not suffice");
            buildings.add(king.getUuid(), BuildingType.ROYAL_PALACE, anchor, Direction.NORTH,
                    BlockBox.create(anchor, anchor), null);
            writePopulation(king, kingdoms, 29);
            UniqueWeaponTriggers.checkOriflamme(king);
            context.assertTrue(unique.getOwner("oriflamme") == null, "A palace with 29 citizens must not suffice");
            writePopulation(king, kingdoms, 30);
            UniqueWeaponTriggers.checkOriflamme(king);
            context.assertEquals(unique.getOwner("oriflamme"), king.getUuid(), "Both milestones must grant Oriflamme");
        } finally {
            unique.releaseId(king.getUuid(), "oriflamme");
            kingdoms.remove(king.getUuid());
            buildings.entries().removeIf(building -> king.getUuid().equals(building.ownerUuid));
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void fragarachBoltDamagesTheOnlyEnemyAfterMelee(TestContext context) {
        var holder = new TestKing(context, 2.5, 2.5);
        holder.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).setBaseValue(7);
        var target = context.spawnMob(EntityType.HUSK, 2, 1, 4);
        target.setAiDisabled(true);
        target.getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(0);
        holder.setStackInHand(Hand.MAIN_HAND, new ItemStack(UniqueWeapons.FRAGARACH));
        holder.attack(target);
        float healthAfterMelee = target.getHealth();
        context.assertTrue(healthAfterMelee < target.getMaxHealth() && target.timeUntilRegen > 10,
                "The melee attack must leave the only target in its hit cooldown");
        var bolts = context.getWorld().getEntitiesByClass(FragarachBoltEntity.class, holder.getBoundingBox().expand(12),
                bolt -> bolt.getOwner() == holder);
        context.assertEquals(bolts.size(), 1, "The charged hit must launch a bolt");
        var bolt = bolts.getFirst();
        for (int i = 0; i < 15 && !bolt.isRemoved(); i++) {
            bolt.tick();
        }
        context.assertTrue(bolt.isRemoved(), "The bolt must reach the target");
        context.assertEquals(healthAfterMelee - target.getHealth(), 2.0F,
                "The bolt must deal damage during the melee hit cooldown");
        context.assertFalse(target.damage(holder.getDamageSources().playerAttack(holder), 3.0F),
                "The bolt must preserve the previous melee hit's protection against a weaker hit");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void wardenKillRequiresAncientCityMetadata(TestContext context) {
        var king = new TestKing(context, 2.5, 2.5);
        var world = context.getWorld();
        var unique = WorldUniqueData.getOrCreate(world);
        var ancientCity = world.getRegistryManager().get(RegistryKeys.STRUCTURE).get(StructureKeys.ANCIENT_CITY);
        var chunk = world.getChunk(context.getAbsolutePos(new BlockPos(1, 1, 1)));
        var origin = chunk.getPos().getBlockPos(2, context.getAbsolutePos(new BlockPos(1, 1, 1)).getY(), 2);
        var starts = new HashMap<>(chunk.getStructureStarts());
        var references = new HashMap<>(chunk.getStructureReferences());
        var warden = EntityType.WARDEN.create(world);
        warden.setPosition(Vec3d.ofCenter(origin));
        try {
            UniqueWeaponTriggers.onKill(king, warden);
            context.assertTrue(unique.getOwner("gleipnir") == null, "A Warden outside an Ancient City must not qualify");
            chunk.setStructureStart(ancientCity, new StructureStart(ancientCity, chunk.getPos(), 0,
                    new StructurePiecesList(List.of(new BuriedTreasureGenerator.Piece(origin)))));
            var fixtureReferences = new HashMap<>(references);
            fixtureReferences.remove(ancientCity);
            chunk.setStructureReferences(fixtureReferences);
            chunk.addStructureReference(ancientCity, chunk.getPos().toLong());
            UniqueWeaponTriggers.onKill(king, warden);
            context.assertEquals(unique.getOwner("gleipnir"), king.getUuid(), "A Warden in an Ancient City must qualify");
        } finally {
            unique.releaseId(king.getUuid(), "gleipnir");
            chunk.setStructureStarts(starts);
            chunk.setStructureReferences(references);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void onlyFirstReflectedGhastFireballKillGrantsFragarach(TestContext context) {
        var king = new TestKing(context, 2.5, 2.5);
        var rival = new TestKing(context, 4.5, 2.5);
        var world = context.getWorld();
        var unique = WorldUniqueData.getOrCreate(world);
        try {
            var ghast = context.spawnMob(EntityType.GHAST, 3, 1, 3);
            UniqueWeaponTriggers.onReflectedFireballKill(king, ghast, ghast.getDamageSources().playerAttack(king));
            context.assertTrue(unique.getOwner("fragarach") == null, "An ordinary Ghast kill must not qualify");
            var fireball = new FireballEntity(EntityType.FIREBALL, world);
            fireball.setOwner(king);
            ghast.damage(ghast.getDamageSources().fireball(fireball, king), 6);
            context.assertEquals(unique.getOwner("fragarach"), king.getUuid(), "The reflected fireball kill must qualify");
            var rivalGhast = context.spawnMob(EntityType.GHAST, 5, 1, 3);
            fireball.setOwner(rival);
            rivalGhast.damage(rivalGhast.getDamageSources().fireball(fireball, rival), 6);
            context.assertEquals(unique.getOwner("fragarach"), king.getUuid(), "Later qualifying kills must not duplicate it");
        } finally {
            unique.releaseId(king.getUuid(), "fragarach");
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = BATCH)
    public void onlyFirstCasualtyFreeGreatRaidGrantsAegis(TestContext context) throws ReflectiveOperationException {
        var king = new TestKing(context, 2.5, 2.5);
        var winner = new TestKing(context, 4.5, 2.5);
        var world = context.getWorld();
        var unique = WorldUniqueData.getOrCreate(world);
        var policies = PolicyData.getOrCreate(world);
        var citizen = context.spawnMob(EntityType.VILLAGER, 3, 1, 3);
        enroll(citizen, king.getUuid(), CitizenVillager.ROLE_SOLDIER);
        for (var owner : List.of(king, winner)) {
            policies.put(owner.getUuid(), policies.getOrCreate(owner.getUuid()).withRaid(true, 7));
        }
        var reward = RaidSystem.class.getDeclaredMethod("grantReward", ServerWorld.class, ServerPlayerEntity.class,
                PolicyData.class, PolicyData.PolicyState.class);
        reward.setAccessible(true);
        try {
            citizen.kill();
            var restored = new PolicyData(policies.writeNbt(new NbtCompound(), world.getRegistryManager()));
            context.assertFalse(restored.get(king.getUuid()).casualtyFreeRaid(), "A citizen death must survive a save");
            context.assertTrue(restored.get(winner.getUuid()).casualtyFreeRaid(), "Another kingdom's loss must not count");
            reward.invoke(null, world, king, policies, policies.get(king.getUuid()));
            context.assertTrue(unique.getOwner("aegis") == null, "A victory with a casualty must not grant Aegis");
            reward.invoke(null, world, winner, policies, policies.get(winner.getUuid()));
            context.assertEquals(unique.getOwner("aegis"), winner.getUuid(), "The first clean victory must grant Aegis");
            reward.invoke(null, world, king, policies, policies.get(king.getUuid()).withRaid(true, 14));
            context.assertEquals(unique.getOwner("aegis"), winner.getUuid(), "A later clean victory must not duplicate it");
        } finally {
            unique.releaseId(winner.getUuid(), "aegis");
        }
        context.complete();
    }

    private static void enroll(VillagerEntity entity, UUID owner, String role) {
        CitizenVillager citizen = (CitizenVillager) entity;
        citizen.ku$setOwnerUuid(owner.toString());
        citizen.ku$setRole(role);
    }

    private static void writePopulation(ServerPlayerEntity player, KingdomData data, int population) {
        data.put(player.getUuid(), new KingdomData.KingdomInfo(0, 0, population, 40, 0, false, 0,
                false, 100, false, ""));
    }

    private static final class TestKing extends ServerPlayerEntity {
        private float charge = 1;

        private TestKing(TestContext context, double x, double z) {
            super(context.getWorld().getServer(), context.getWorld(), new GameProfile(UUID.randomUUID(), "mythic_test"),
                    SyncedClientOptions.createDefault());
            Vec3d pos = context.getAbsolute(new Vec3d(x, 1, z));
            refreshPositionAndAngles(pos.x, pos.y, pos.z, 0, 0);
        }

        @Override
        protected ItemCooldownManager createCooldownManager() {
            return new ItemCooldownManager();
        }

        @Override
        public boolean giveItemStack(ItemStack stack) {
            return true;
        }

        @Override
        public float getAttackCooldownProgress(float baseTime) {
            return charge;
        }
    }
}
