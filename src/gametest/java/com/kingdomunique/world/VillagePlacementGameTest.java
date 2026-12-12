package com.kingdomunique.world;

import com.kingdomunique.building.BuildingType;
import com.kingdomunique.building.KingdomBuildingState;
import com.kingdomunique.building.StructureRotationUtil;
import com.kingdomunique.data.WorldUniqueData;
import com.kingdomunique.gametest.IsolatedArea;
import com.kingdomunique.kingdom.KingdomData;
import com.kingdomunique.kingdom.KingdomManager;
import com.mojang.authlib.GameProfile;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.structure.NetherFortressGenerator;
import net.minecraft.structure.StructurePiecesList;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureStart;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockBox;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.gen.structure.StructureKeys;

import java.util.List;
import java.util.UUID;

public final class VillagePlacementGameTest {
    private static void assertStarterSearchDoesNotBlockOnUnloadedCenter(TestContext context, BlockPos center) {
        ServerWorld world = context.getWorld();
        var chunks = world.getChunkManager();
        ChunkPos chunk = new ChunkPos(center);
        var search = new StarterVillageSearch(world, List.of(center).iterator());
        try {
            context.assertTrue(chunks.getWorldChunk(chunk.x, chunk.z) == null,
                    "The candidate should start without a full chunk");
            context.assertTrue(search.advance() == StarterVillageSearch.Status.SEARCHING,
                    "Search must yield to the server after requesting a cold candidate");
            context.assertTrue(search.advance() == StarterVillageSearch.Status.SEARCHING
                            && chunks.getWorldChunk(chunk.x, chunk.z) == null,
                    "Polling in the same tick must not synchronously generate the chunk");
        } finally {
            search.releaseChunks();
        }
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "citizen_death_reload")
    public void dyingCitizenReloadDoesNotLosePopulationTwice(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos pos = context.getAbsolutePos(new BlockPos(1, 3, 1));
        UUID owner = UUID.randomUUID();
        KingdomData data = KingdomData.getOrCreate(world.getServer().getOverworld());
        data.put(owner, new KingdomData.KingdomInfo(pos.getX(), pos.getZ(), 2, 10, 0,
                false, 0, true, 100, true, ""));
        var victim = populationCitizen(world, pos, owner);
        try {
            context.assertTrue(!((com.kingdomunique.entity.CitizenVillager) victim)
                    .ku$isPopulationLossCounted(), "New citizens must not have a counted loss");
            victim.setHealth(0);
            victim.onDeath(world.getDamageSources().generic());
            victim.tick();
            context.assertTrue(data.get(owner).population() == 1, "Death must free one slot");
            NbtCompound saved = new NbtCompound();
            context.assertTrue(victim.saveNbt(saved), "Dying citizens can be saved before removal");
            context.assertTrue(saved.getFloat("Health") == 0 && saved.getShort("DeathTime") > 0,
                    "Save must preserve the death animation");
            victim.remove(net.minecraft.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            data.put(owner, new KingdomData(data.writeNbt(new NbtCompound(), world.getRegistryManager())).get(owner));
            var reloaded = EntityType.VILLAGER.create(world);
            reloaded.readNbt(saved);
            world.spawnEntity(reloaded);
            try {
                context.assertTrue(reloaded != victim && reloaded.isDead(), "Reload must create a dying instance");
                for (int tick = 0; tick < 25 && !reloaded.isRemoved(); tick++) {
                    reloaded.tick();
                }
                context.assertTrue(reloaded.isRemoved(), "Reloaded corpse must finish its death animation");
                context.assertTrue(data.get(owner).population() == 1,
                        "Removal of a reloaded corpse must not decrement population again");
            } finally {
                reloaded.discard();
            }
        } finally {
            data.remove(owner);
            victim.discard();
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "citizen_conversion")
    public void citizenConversionAndRemovalCountEachLossOnce(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos pos = context.getAbsolutePos(new BlockPos(1, 3, 1));
        UUID owner = UUID.randomUUID();
        ServerPlayerEntity player = new ServerPlayerEntity(world.getServer(), world,
                new GameProfile(owner, "conversion_test"), SyncedClientOptions.createDefault());
        KingdomData data = KingdomData.getOrCreate(world.getServer().getOverworld());
        data.put(owner, new KingdomData.KingdomInfo(pos.getX(), pos.getZ(), 3, 3, 0,
                false, 0, true, 100, true, ""));
        var difficulty = world.getDifficulty();
        try {
            world.getServer().setDifficulty(net.minecraft.world.Difficulty.HARD, true);
            context.assertTrue(world.getServer().getPlayerManager().getPlayer(owner) == null,
                    "The citizen owner must be offline");
            var lightningVictim = populationCitizen(world, pos, owner);
            var lightning = EntityType.LIGHTNING_BOLT.create(world);
            lightningVictim.onStruckByLightning(world, lightning);
            context.assertTrue(lightningVictim.isRemoved(), "Lightning must remove the original villager");
            context.assertTrue(world.getEntitiesByClass(net.minecraft.entity.mob.WitchEntity.class,
                    new Box(pos).expand(8), witch -> true).size() == 1, "Lightning must create a witch");
            context.assertTrue(data.get(owner).population() == 2,
                    "Witch conversion must free one population slot for an offline owner");
            var hud = com.kingdomunique.status.StatusManager.populationPayload(player, world);
            context.assertTrue(hud.currentPopulation() == 2 && hud.maxPopulation() == 3,
                    "HUD must show the freed slot");

            var zombieVictim = populationCitizen(world, pos, owner);
            var zombie = EntityType.ZOMBIE.create(world);
            zombieVictim.setHealth(0);
            zombieVictim.onDeath(world.getDamageSources().mobAttack(zombie));
            context.assertTrue(zombieVictim.isRemoved(), "Zombie kill must convert the villager");
            context.assertTrue(world.getEntitiesByClass(net.minecraft.entity.mob.ZombieVillagerEntity.class,
                    new Box(pos).expand(8), converted -> true).size() == 1,
                    "Hard-difficulty zombie kill must create a zombie villager");
            context.assertTrue(data.get(owner).population() == 1,
                    "Zombie conversion followed by AFTER_DEATH must count only once");

            var unloaded = populationCitizen(world, pos, owner);
            unloaded.remove(net.minecraft.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            context.assertTrue(data.get(owner).population() == 1, "Chunk unloading must not lose a citizen");
            var discarded = populationCitizen(world, pos, owner);
            discarded.discard();
            context.assertTrue(data.get(owner).population() == 0, "Permanent discard must lose one citizen");
            populationCitizen(world, pos, UUID.randomUUID()).discard();
            context.assertTrue(data.get(owner).population() == 0, "Unknown owners must not affect this kingdom");
        } finally {
            data.remove(owner);
            world.getServer().setDifficulty(difficulty, true);
            for (var entity : world.getEntitiesByClass(net.minecraft.entity.LivingEntity.class,
                    new Box(pos).expand(8), entity -> true)) {
                entity.discard();
            }
        }
        context.complete();
    }

    private static net.minecraft.entity.passive.VillagerEntity populationCitizen(
            ServerWorld world, BlockPos pos, UUID owner) {
        var citizen = EntityType.VILLAGER.create(world);
        citizen.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        citizen.setAiDisabled(true);
        ((com.kingdomunique.entity.CitizenVillager) citizen).ku$setOwnerUuid(owner.toString());
        world.spawnEntity(citizen);
        return citizen;
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "starter_population")
    public void starterPopulationSurvivesReloadAndMatchesRecruitment(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "starter_population", 159);
        assertStarterSearchDoesNotBlockOnUnloadedCenter(context, center.east(256));
        for (int x = -48; x <= 48; x++) {
            for (int z = -48; z <= 48; z++) {
                world.setBlockState(center.add(x, 0, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        UUID owner = UUID.randomUUID();
        ServerPlayerEntity player = new ServerPlayerEntity(world.getServer(), world,
                new GameProfile(owner, "population_test"), SyncedClientOptions.createDefault()) {
            @Override
            public void sendMessage(Text message, boolean overlay) {
            }
        };
        new ServerPlayNetworkHandler(world.getServer(), new ClientConnection(NetworkSide.SERVERBOUND), player,
                ConnectedClientData.createDefault(player.getGameProfile(), false));
        player.refreshPositionAndAngles(center.getX(), center.getY() + 1, center.getZ(), 0, 0);
        KingdomData data = KingdomData.getOrCreate(world.getServer().getOverworld());
        var forcedBefore = new LongOpenHashSet(world.getForcedChunks());
        data.put(owner, new KingdomData.KingdomInfo(center.getX(), center.getZ(), 4, 10, 0,
                false, 0, true, 100, false, ""));
        try {
            StarterSpawn.placeVillage(player, world, data, data.get(owner), center.up());
            int actual = com.kingdomunique.kingdom.PopulationManager.countLivingCitizens(world, owner, center);
            context.assertTrue(actual == 6, "Starter village must have six citizens, got " + actual);
            context.assertTrue(data.get(owner).population() == actual,
                    "Village registration must not overwrite the citizen population with stale data");
            KingdomManager.addHouse(player);
            KingdomManager.addCapBonus(player, 2);
            KingdomData loaded = new KingdomData(data.writeNbt(new NbtCompound(), world.getRegistryManager()));
            data.put(owner, loaded.get(owner));
            var hud = com.kingdomunique.status.StatusManager.populationPayload(player, world);
            context.assertTrue(hud.currentPopulation() == actual && hud.maxPopulation() == 17,
                    "Reloaded HUD must use saved population and all cap bonuses");
            context.assertTrue(com.kingdomunique.kingdom.PopulationManager.calculateMaxPopulation(world, owner)
                    == hud.maxPopulation(), "Growth and HUD caps must agree");
            var recruit = EntityType.VILLAGER.create(world);
            context.assertTrue(recruit != null, "Recruit must be created");
            recruit.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), 0, 0);
            world.spawnEntity(recruit);
            player.getInventory().insertStack(new ItemStack(Items.EMERALD, 2));
            KingdomManager.enlistVillager(player, recruit, null);
            context.assertTrue(owner.toString().equals(
                    ((com.kingdomunique.entity.CitizenVillager) recruit).ku$getOwnerUuid()),
                    "Recruitment below the HUD cap must succeed after reload");
            context.assertTrue(data.get(owner).population() == actual + 1, "Recruit must increment saved count");
            recruit.refreshPositionAndAngles(center.getX() + 200, center.getY() + 1, center.getZ(), 0, 0);
            recruit.damage(world.getDamageSources().genericKill(), 1000.0F);
            context.assertTrue(data.get(owner).population() == actual,
                    "Citizen death must decrement saved population even while the owner is offline");
            KingdomManager.setPopulation(player, 17);
            var rejected = EntityType.VILLAGER.create(world);
            world.spawnEntity(rejected);
            KingdomManager.enlistVillager(player, rejected, null);
            context.assertTrue(((com.kingdomunique.entity.CitizenVillager) rejected).ku$getOwnerUuid().isEmpty(),
                    "Recruitment at the saved/HUD cap must be refused");
            rejected.discard();
            KingdomManager.setPopulation(player, 0);
            data.put(owner, new KingdomData(data.writeNbt(new NbtCompound(), world.getRegistryManager())).get(owner));
            context.assertTrue(com.kingdomunique.status.StatusManager.populationPayload(player, world)
                    .currentPopulation() == 0, "Empty population must survive reload");
        } finally {
            for (var villager : world.getEntitiesByClass(net.minecraft.entity.passive.VillagerEntity.class,
                    new Box(center).expand(128), v -> owner.toString().equals(
                            ((com.kingdomunique.entity.CitizenVillager) v).ku$getOwnerUuid()))) {
                villager.discard();
            }
            data.remove(owner);
            var added = new LongOpenHashSet(world.getForcedChunks());
            added.removeAll(forcedBefore);
            for (long pos : added) {
                world.setChunkForced(ChunkPos.getPackedX(pos), ChunkPos.getPackedZ(pos), false);
            }
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
    public void starterSpawnUsesInitializationStateNotRecordExistence(TestContext context) {
        ServerWorld world = context.getWorld().getServer().getOverworld();
        UUID owner = UUID.randomUUID();
        ServerPlayerEntity player = new ServerPlayerEntity(world.getServer(), world,
                new GameProfile(owner, "starter_state_test"), SyncedClientOptions.createDefault()) {
            @Override
            public void sendMessage(Text message, boolean overlay) {
            }
        };
        KingdomData data = KingdomData.getOrCreate(world);
        try {
            context.assertTrue(StarterSpawn.needsRandomSpawn(data.get(owner), null),
                    "A new player needs a random starter spawn");
            var earlyRecord = KingdomManager.getOrCreate(player);
            context.assertTrue(StarterSpawn.needsRandomSpawn(earlyRecord, null),
                    "An early getOrCreate must not bypass the random starter spawn");
            var established = new KingdomData.KingdomInfo(100, 200, 6, 10, 0,
                    false, 0, true, 100, false, "existing");
            context.assertFalse(StarterSpawn.needsRandomSpawn(established, null),
                    "An established center with a missing village must use recovery");
            var generated = new KingdomData.KingdomInfo(100, 200, 6, 10, 0,
                    false, 0, false, 100, true, "existing");
            context.assertFalse(StarterSpawn.needsRandomSpawn(generated, null),
                    "An existing village must never be randomized even without a center flag");
            context.assertFalse(StarterSpawn.needsRandomSpawn(earlyRecord, new BlockPos(100, 64, 200)),
                    "A saved starter spawn must preserve its location during recovery");
            context.assertFalse(StarterSpawn.needsRandomSpawn(null, new BlockPos(100, 64, 200)),
                    "A saved starter spawn must survive a missing kingdom record");

            BlockPos spawn = world.getSpawnPos();
            BlockPos recruitPos = spawn.east();
            player.refreshPositionAndAngles(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0);
            var recruit = EntityType.VILLAGER.create(world);
            context.assertTrue(recruit != null, "Recruit must be created");
            recruit.refreshPositionAndAngles(recruitPos.getX() + 0.5, recruitPos.getY(),
                    recruitPos.getZ() + 0.5, 0, 0);
            player.getInventory().insertStack(new ItemStack(Items.EMERALD));
            KingdomManager.enlistVillager(player, recruit, null);

            var recruited = data.get(owner);
            context.assertTrue(recruited.centerSet() && recruited.centerX() == recruitPos.getX()
                            && recruited.centerZ() == recruitPos.getZ() && recruited.population() == 1,
                    "A first recruit at world spawn must establish the kingdom center and population");
            context.assertFalse(StarterSpawn.needsRandomSpawn(recruited, null),
                    "A random starter search must no longer be eligible after recruitment");
        } finally {
            data.remove(owner);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "village_entrances")
    public void generatedEntrancesKeepBothDoorHalvesAndDecor(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "village_entrances", 95);
        for (int x = -32; x <= 32; x++) {
            for (int z = -40; z <= 32; z++) {
                world.setBlockState(center.add(x, 0, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        var buildings = VillageBuilder.generateVillage(world, center.getX(), center.getZ(), null).buildings();
        context.assertTrue(buildings.stream().filter(b -> b.type() == BuildingType.HOUSE).count() == 3,
                "The stone terrace must have room for all three houses");
        context.assertTrue(buildings.stream().anyMatch(b -> b.type() == BuildingType.BLACKSMITH),
                "The stone terrace must have room for the blacksmith");

        context.waitAndRun(30, () -> {
            for (var building : buildings) {
                if (building.type() != BuildingType.HOUSE && building.type() != BuildingType.BLACKSMITH) {
                    continue;
                }
                int doorX = building.type() == BuildingType.HOUSE ? 4 : 3;
                BlockPos door = localPos(building, doorX, 0, 5);
                var lower = world.getBlockState(door);
                var upper = world.getBlockState(door.up());
                context.assertTrue(lower.isOf(Blocks.SPRUCE_DOOR) && upper.isOf(Blocks.SPRUCE_DOOR)
                                && lower.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                                && upper.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                                && lower.get(DoorBlock.FACING) == building.facing().getOpposite()
                                && lower.with(DoorBlock.HALF, DoubleBlockHalf.UPPER) == upper,
                        building.type() + " must keep both matching door halves at " + door);
                if (building.type() == BuildingType.HOUSE) {
                    BlockPos azalea = localPos(building, 1, 0, 6);
                    BlockPos pot = localPos(building, 7, 0, 6);
                    var shrub = world.getBlockState(azalea);
                    var planter = world.getBlockState(pot);
                    context.assertTrue(shrub.isOf(Blocks.FLOWERING_AZALEA) && shrub.canPlaceAt(world, azalea),
                            "The flowering azalea must have valid soil even on a stone plot");
                    context.assertTrue(planter.isOf(Blocks.POTTED_RED_TULIP) && planter.canPlaceAt(world, pot),
                            "The potted tulip must have solid support");
                }
            }
            context.assertTrue(world.getEntitiesByClass(ItemEntity.class, new Box(center).expand(32, 12, 32),
                            item -> item.getStack().isOf(Items.SPRUCE_DOOR)
                                    || item.getStack().isOf(Items.FLOWERING_AZALEA)
                                    || item.getStack().isOf(Items.FLOWER_POT)
                                    || item.getStack().isOf(Items.RED_TULIP)).isEmpty(),
                    "Village generation must not drop doors, shrubs, pots, or tulips");
            context.complete();
        });
    }

    private static BlockPos localPos(VillageBuilder.StarterBuilding building, int x, int y, int z) {
        int[] dims = StructureRotationUtil.getBuildingDimensions(building.type());
        return StructureRotationUtil.transformPos(building.origin(), x, y, z, dims[0], dims[2], building.facing());
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "village_irrigation")
    public void villageFarmDoesNotFloodLowerTerrain(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos farm = context.getAbsolutePos(new BlockPos(4, 4, 4));
        for (int x = -4; x <= 4; x++) {
            for (int z = -1; z <= 5; z++) {
                world.setBlockState(farm.add(x, -1, z), Blocks.STONE.getDefaultState(),
                        Block.NOTIFY_LISTENERS);
            }
        }
        VillageBuilder.buildFarm(world, farm.getX(), farm.getY(), farm.getZ());

        context.waitAndRun(30, () -> {
            for (int x = -3; x <= 3; x++) {
                context.assertTrue(world.getFluidState(farm.add(x, 0, -1)).isEmpty(),
                        "Farm irrigation must not spill onto the lower ground");
                context.assertTrue(world.getBlockState(farm.add(x, 0, 0)).isOf(Blocks.FARMLAND),
                        "The farm edge facing lower ground must not contain water sources");
            }
            BlockPos irrigation = farm.south(2);
            context.assertTrue(world.getBlockState(irrigation).isOf(Blocks.WATER)
                            && world.getFluidState(irrigation).isStill()
                            && world.getBlockState(irrigation.down()).isOf(Blocks.COBBLESTONE),
                    "The farm must retain a supported interior irrigation source");
            context.complete();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "water_village_relocation")
    public void worldVillageRelocatesFromBrokenIceToLand(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos planned = IsolatedArea.center(context, "water_village_relocation", 180);
        for (int x = -112; x <= 144; x++) {
            for (int z = -112; z <= 112; z++) {
                world.setBlockState(planned.add(x, 0, z),
                        (x % 8 == 0 ? Blocks.WATER : Blocks.ICE).getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        for (int x = 72; x <= 128; x++) {
            for (int z = -32; z <= 32; z++) {
                world.setBlockState(planned.add(x, 0, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        VillageGenState state = VillageGenState.get(world);
        WorldUniqueData unique = WorldUniqueData.getOrCreate(world);
        var beforeSites = List.copyOf(unique.getVillageSites());
        var entry = new VillageGenState.VillageEntry(planned.getX(), planned.getZ(), false);
        state.pendingVillages.add(entry);
        unique.setVillageSites(List.of(new WorldUniqueData.VillageSite(planned.getX(), planned.getZ())));
        try {
            context.assertTrue(WorldInitializer.tryBuildVillage(world, entry, 128) == 0
                            && entry.searchCursor == 1 && entry.retryAfter == 0,
                    "One search step must inspect only the planned center, without exhausting the search");
            int placed = 0;
            for (int step = 1; step < 81 && !entry.built; step++) {
                placed = WorldInitializer.tryBuildVillage(world, entry, 128);
            }
            context.assertTrue(placed > 0 && entry.built, "Relocated village must have actual buildings");
            context.assertTrue(entry.x >= planned.getX() + 72 && entry.x <= planned.getX() + 128
                            && Math.abs(entry.z - planned.getZ()) <= 32,
                    "Village center must move from broken ice onto the dry land patch");
            context.assertTrue(unique.getVillageSites().contains(new WorldUniqueData.VillageSite(entry.x, entry.z))
                            && !unique.getVillageSites().contains(
                                    new WorldUniqueData.VillageSite(planned.getX(), planned.getZ())),
                    "Protection sites must follow the relocated center");
            var saved = state.writeNbt(new NbtCompound(), world.getRegistryManager())
                    .getList("villages", NbtElement.COMPOUND_TYPE);
            var savedEntry = saved.getCompound(saved.size() - 1);
            context.assertTrue(savedEntry.getInt("x") == entry.x && savedEntry.getInt("z") == entry.z
                            && savedEntry.getBoolean("built"), "Relocated position and completion must persist");
            context.assertTrue(WorldInitializer.tryBuildVillage(world, entry, 128) == 0,
                    "Completed entries must not generate a second village");
        } finally {
            state.pendingVillages.remove(entry);
            state.markDirty();
            unique.setVillageSites(beforeSites);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "water_village_empty")
    public void waterVillageWithoutLandStaysPending(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "water_village_empty", 180);
        for (int x = -272; x <= 272; x++) {
            for (int z = -272; z <= 272; z++) {
                world.setBlockState(center.add(x, 0, z), Blocks.WATER.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        var entry = new VillageGenState.VillageEntry(center.getX(), center.getZ(), false);
        for (int step = 0; step < 289; step++) {
            context.assertTrue(WorldInitializer.tryBuildVillage(world, entry, 256) == 0 && !entry.built,
                    "A world village with no suitable land must remain unbuilt");
            if (step < 288) {
                context.assertTrue(entry.searchCursor == step + 1 && entry.retryAfter == 0,
                        "Each tick must advance exactly one candidate and defer cooldown until exhaustion");
            }
        }
        context.assertTrue(entry.x == center.getX() && entry.z == center.getZ()
                        && entry.retryAfter > world.getTime(), "Failed searches must retain their site and back off");
        long retryAfter = entry.retryAfter;
        context.assertTrue(WorldInitializer.tryBuildVillage(world, entry, 256) == 0
                        && entry.retryAfter == retryAfter, "The cooldown must prevent immediate repeated searches");
        var result = VillageBuilder.generateVillage(world, center.getX(), center.getZ(), null);
        context.assertTrue(result.placedBuildings() == 0 && result.buildings().isEmpty(),
                "All-water generation must report zero buildings, including fallback placements");
        UUID owner = UUID.randomUUID();
        ServerPlayerEntity player = new ServerPlayerEntity(world.getServer(), world,
                new GameProfile(owner, "water_starter_test"), SyncedClientOptions.createDefault());
        KingdomData data = KingdomData.getOrCreate(world);
        var info = new KingdomData.KingdomInfo(center.getX(), center.getZ(), 0, 10, 0,
                false, 0, true, 100, false, "");
        data.put(owner, info);
        try {
            StarterSpawn.placeVillage(player, world, data, info, center.up());
            context.assertFalse(data.get(owner).villageGenerated(),
                    "An unsuccessful starter village must not be flagged generated");
            context.assertTrue(PlayerSpawnData.getOrCreate(world).get(owner) == null,
                    "A failed starter village must not save a misleading spawn");
        } finally {
            data.remove(owner);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "water_village_biomes")
    public void aquaticBiomesAreRejectedEvenOnSolidIce(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "water_village_biomes", 180);
        for (int x = -40; x <= 40; x++) {
            for (int z = -48; z <= 40; z++) {
                world.setBlockState(center.add(x, 0, z), Blocks.ICE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        context.assertTrue(VillageSiteFinder.suitableCenter(world, center.getX(), center.getZ()) != null,
                "Flat solid ice in a non-aquatic biome must still pass the terrain checks");
        for (var biome : List.of(BiomeKeys.OCEAN, BiomeKeys.FROZEN_OCEAN, BiomeKeys.DEEP_FROZEN_OCEAN,
                BiomeKeys.RIVER, BiomeKeys.FROZEN_RIVER)) {
            BlockPos min = center.add(-4, -4, -4);
            BlockPos max = center.add(4, 4, 4);
            world.getServer().getCommandManager().executeWithPrefix(
                    world.getServer().getCommandSource().withWorld(world).withSilent(),
                    "fillbiome " + min.getX() + " " + min.getY() + " " + min.getZ() + " "
                            + max.getX() + " " + max.getY() + " " + max.getZ() + " " + biome.getValue());
            context.assertTrue(world.getBiome(center.up()).matchesKey(biome),
                    "The biome fixture must actually be applied: " + biome.getValue());
            context.assertTrue(world.getBiome(center.up()).isIn(BiomeTags.IS_OCEAN)
                            || world.getBiome(center.up()).isIn(BiomeTags.IS_RIVER),
                    "The aquatic fixture must have the expected biome tags");
            context.assertTrue(VillageSiteFinder.suitableCenter(world, center.getX(), center.getZ()) == null,
                    "Aquatic biome must be rejected even with a solid ice surface: " + biome.getValue());
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "starter_village")
    public void registeringKingdomVillageForceLoadsItsChunks(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos spawn = IsolatedArea.center(context, "starter_village", 0);
        ChunkPos farCorner = new ChunkPos(spawn.add(104, 0, 104));
        context.assertTrue(world.getChunkManager().getWorldChunk(farCorner.x, farCorner.z) == null,
                "The village's far corner must start unloaded");
        UUID owner = UUID.randomUUID();
        KingdomData data = new KingdomData();
        var before = new LongOpenHashSet(world.getForcedChunks());
        var expected = new LongOpenHashSet(before);
        for (int x = (spawn.getX() - 104) >> 4; x <= (spawn.getX() + 104) >> 4; x++) {
            for (int z = (spawn.getZ() - 104) >> 4; z <= (spawn.getZ() + 104) >> 4; z++) {
                expected.add(ChunkPos.toLong(x, z));
            }
        }
        try {
            StarterSpawn.registerVillage(world, data, owner, new KingdomData.KingdomInfo(
                    spawn.getX(), spawn.getZ(), 0, 10, 0, false, 0, true, 100, true, ""));

            context.assertTrue(data.get(owner).villageGenerated(), "The kingdom village must be recorded");
            context.assertTrue(world.getForcedChunks().equals(expected),
                    "All chunks out to the starter village's outer generation bounds must be forced");
            context.assertTrue(world.getChunkManager().getWorldChunk(farCorner.x, farCorner.z) == null,
                    "Registering forced chunks must not load them synchronously");
        } finally {
            var added = new LongOpenHashSet(world.getForcedChunks());
            added.removeAll(before);
            for (long pos : added) {
                world.setChunkForced(ChunkPos.getPackedX(pos), ChunkPos.getPackedZ(pos), false);
            }
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "starter_hall_terrace")
    public void starterHallUsesTerraceInsteadOfBuriedCenterHeight(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "starter_hall_terrace", 70);
        for (int x = -18; x <= 18; x++) {
            for (int z = -35; z <= 18; z++) {
                int elevation = z <= -8 ? 12 : z <= -1 ? -z : 0;
                BlockPos ground = center.add(x, elevation, z);
                world.setBlockState(ground, Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }

        BlockPos expected = TownHallBuilder.findVillageOrigin(world, center.getX(), center.getZ());
        context.assertTrue(expected != null, "A natural town hall plot must exist on the terrace");
        context.assertTrue(expected.getY() == center.getY() + 13, "The hall must use the terrace elevation");
        BlockPos slope = center.add(0, 7, -7);
        VillageBuilder.generateStarterVillage(world, center.getX(), center.getZ());

        BlockPos door = expected.add(5, 0, 12);
        context.assertTrue(world.getBlockState(expected.add(5, -1, 5)).isOf(Blocks.SPRUCE_PLANKS),
                "The starter village must build its town hall on the terrace");
        context.assertTrue(world.getBlockState(door).isAir() && world.getBlockState(door.up()).isAir()
                        && world.getBlockState(door.south(2)).isAir()
                        && world.getBlockState(door.south(2).up()).isAir(),
                "The entrance and its approach must not be buried");
        context.assertTrue(world.getBlockState(slope).isOf(Blocks.STONE)
                        && world.getBlockState(expected.down(2)).isAir(),
                "Generation must retain the slope and not build a raised foundation under the hall");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "starter_hall_site")
    public void starterHallClearsCanopyAndLevelsFoundation(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "starter_hall_site", 85);
        for (int x = -32; x <= 32; x++) {
            for (int z = -40; z <= 32; z++) {
                int elevation = x < 0 ? 0 : 1;
                world.setBlockState(center.add(x, elevation, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }

        BlockPos origin = TownHallBuilder.findVillageOrigin(world, center.getX(), center.getZ());
        context.assertTrue(origin != null, "A starter hall plot must exist on the one-block slope");
        BlockPos foundation = origin.add(2, -1, -1);
        BlockPos interior = origin.add(2, 3, 5);
        BlockPos outside = origin.add(-1, 3, 5);
        var leaves = Blocks.OAK_LEAVES.getDefaultState().with(Properties.PERSISTENT, true);
        world.setBlockState(interior, leaves, Block.NOTIFY_LISTENERS);
        world.setBlockState(outside, leaves, Block.NOTIFY_LISTENERS);
        context.assertTrue(world.getBlockState(foundation).isAir()
                        && world.getBlockState(foundation.down()).isOf(Blocks.STONE),
                "The low side of the chosen plot must be one block below the hall's foundation level");

        List<VillageBuilder.StarterBuilding> buildings =
                VillageBuilder.generateStarterVillage(world, center.getX(), center.getZ());
        context.assertTrue(buildings.stream().anyMatch(b -> b.type() == BuildingType.TOWN_HALL
                        && b.origin().equals(origin.north())),
                "The starter village must place the hall on the same plot despite the overhanging leaves");
        context.assertTrue(world.getBlockState(interior.down(4)).isOf(Blocks.SPRUCE_PLANKS),
                "The tested obstruction must be above the hall floor");
        boolean cleared = world.getBlockState(interior).isAir();
        boolean leveled = world.getBlockState(foundation).isOf(Blocks.DIRT);
        context.assertTrue(cleared && leveled,
                "The starter hall must clear overhanging leaves and level the low side of its foundation"
                        + " (cleared=" + cleared + ", leveled=" + leveled + ")");
        context.assertTrue(world.getBlockState(outside).isOf(Blocks.OAK_LEAVES),
                "Site preparation must keep canopy outside the hall footprint");
        for (BlockPos lantern : List.of(origin.add(5, 6, 4), origin.add(5, 6, 8), origin.add(5, 3, 13))) {
            var state = world.getBlockState(lantern);
            context.assertTrue(state.isOf(Blocks.LANTERN) && state.get(LanternBlock.HANGING)
                            && state.canPlaceAt(world, lantern),
                    "The starter hall lantern must hang from a support at " + lantern);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "starter_blueprints_only")
    public void villageWithoutBlueprintHousePlotLeavesTerrainUnchanged(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "starter_blueprints_only", 125);
        for (int x = -35; x <= 35; x++) {
            for (int z = -48; z <= 36; z++) {
                boolean hallPlot = x >= -5 && x <= 5 && z >= -20 && z <= -5;
                boolean hutPlot = x >= -2 && x <= 2 && z >= 6 && z <= 11;
                boolean wellPlot = Math.abs(x) <= 1 && Math.abs(z) <= 1;
                int elevation = hallPlot || hutPlot || wellPlot ? 0 : 3 * Math.floorMod(x + z, 2);
                world.setBlockState(center.add(x, elevation, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        BlockPos hall = TownHallBuilder.findVillageOrigin(world, center.getX(), center.getZ());
        context.assertTrue(hall != null, "The fixture must have a town hall plot");
        context.assertTrue(VillageTerrain.plot(world, center.getX() - 2, center.getZ() + 6, 5, 6) != null,
                "The fixture must have room for a legacy hut");
        context.assertTrue(VillageSiteFinder.suitableCenter(world, center.getX(), center.getZ()) == null,
                "A site without a blueprint house plot must be rejected");
        var result = VillageBuilder.generateVillage(world, center.getX(), center.getZ(), null);
        context.assertTrue(result.placedBuildings() == 0 && result.buildings().isEmpty(),
                "An unsuitable site must not use a non-blueprint fallback or place a hall alone");
        context.assertTrue(world.getBlockState(center).isOf(Blocks.STONE)
                        && world.getBlockState(center.south(8)).isOf(Blocks.STONE)
                        && world.getBlockState(hall.up()).isAir(),
                "A rejected village must leave its well, hut, and hall plots untouched");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "debug_village_ravine")
    public void debugVillageAvoidsBelowSeaLevelTerrain(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos start = IsolatedArea.center(context, "debug_village_ravine", 0);
        BlockPos surface = new BlockPos(start.getX(), world.getSeaLevel() + 6, start.getZ());
        for (int x = -48; x <= 48; x++) {
            for (int z = -52; z <= 48; z++) {
                if (Math.abs(x) > 8 || Math.abs(z) > 8) {
                    world.setBlockState(surface.add(x, 0, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
                }
            }
        }
        int bottom = world.getBottomY();
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                for (int y = bottom; y < surface.getY(); y++) {
                    world.setBlockState(new BlockPos(start.getX() + x, y, start.getZ() + z),
                            Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
                }
            }
        }
        BlockPos center = VillageBuilder.generateDebugVillage(world, start.getX(), start.getZ());
        context.assertTrue(center != null && center.getY() >= world.getSeaLevel()
                        && (center.getX() != start.getX() || center.getZ() != start.getZ()),
                "Debug generation must relocate the requested ravine site to solid ground above it");
        context.assertTrue(world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, start.getX(), start.getZ())
                        == bottom,
                "Debug generation must not build at the original ravine floor");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "starter_hall_wildlife", tickLimit = 400)
    public void starterVillageProtectsAnimalsAndClearsPlantsWithoutDrops(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "starter_hall_wildlife", 85);
        IsolatedArea.whenTicking(context, center, 3, () -> protectAnimalsAndClearPlants(context, world, center));
    }

    private static void protectAnimalsAndClearPlants(TestContext context, ServerWorld world, BlockPos center) {
        for (int x = -32; x <= 32; x++) {
            for (int z = -40; z <= 32; z++) {
                BlockPos ground = center.add(x, 0, z);
                world.setBlockState(ground, Blocks.GRASS_BLOCK.getDefaultState(), Block.NOTIFY_LISTENERS);
                world.setBlockState(ground.up(), Blocks.SHORT_GRASS.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        var plan = VillageBuilder.planVillage(world, center.getX(), center.getZ());
        context.assertTrue(plan != null && plan.well() != null, "Starter hall and well plots must exist under the short grass");
        BlockPos hallWall = plan.hallOrigin().south(5);
        var well = plan.well();
        BlockPos wellWall = well.template() == null ? well.plot()
                : well.template().getInfosForBlock(well.plot().add(1, -1, 1), new StructurePlacementData(),
                        Blocks.COBBLESTONE).stream()
                .map(info -> info.pos())
                .filter(pos -> pos.getY() == well.plot().getY())
                .findFirst().orElseThrow(() -> new IllegalStateException("Well template needs an above-ground wall"));
        CowEntity hallCow = spawnCow(world, hallWall);
        CowEntity wellCow = spawnCow(world, wellWall);
        context.assertTrue(!hallCow.isInsideWall() && !wellCow.isInsideWall(),
                "Both cows must start unobstructed");
        ItemEntity existingItem = new ItemEntity(world, hallWall.getX() + 2.5, hallWall.getY(),
                hallWall.getZ() + 0.5, new ItemStack(Items.DIAMOND));
        context.assertTrue(world.spawnEntity(existingItem), "The pre-existing item must spawn");
        Box site = new Box(center).expand(34, 8, 42);

        VillageBuilder.generateStarterVillage(world, center.getX(), center.getZ());
        context.assertTrue(existingItem.isAlive(), "Generation must not remove pre-existing dropped items");
        assertNoGenerationDrops(context, world, site, existingItem);
        context.assertTrue(world.getBlockState(hallWall).isOf(Blocks.STONE_BRICKS)
                        && world.getBlockState(wellWall).isOf(Blocks.COBBLESTONE),
                "Generation must place solid hall and well blocks at the cows' previous positions");
        for (CowEntity cow : List.of(hallCow, wellCow)) {
            context.assertTrue(world.isBlockSpaceEmpty(cow, cow.getBoundingBox()),
                    "Generation must move the cow out of newly placed solid blocks");
        }
        context.waitAndRun(105, () -> {
            for (CowEntity cow : List.of(hallCow, wellCow)) {
                context.assertTrue(cow.isAlive() && cow.getHealth() == cow.getMaxHealth(),
                        "The relocated cow must survive without suffocation damage");
            }
            assertNoGenerationDrops(context, world, site, existingItem);
            IsolatedArea.release(world, center, 3);
            context.complete();
        });
    }

    private static void assertNoGenerationDrops(TestContext context, ServerWorld world, Box site, ItemEntity existingItem) {
        var drops = world.getEntitiesByClass(ItemEntity.class, site, item -> item != existingItem);
        context.assertTrue(drops.isEmpty(), "Starter generation must not create item entities: "
                + drops.stream().map(ItemEntity::getStack).toList());
    }

    private static CowEntity spawnCow(ServerWorld world, BlockPos pos) {
        CowEntity cow = EntityType.COW.create(world);
        cow.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        cow.setAiDisabled(true);
        world.spawnEntity(cow);
        return cow;
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "starter_village_buildings")
    public void starterVillageBuildingsCountAsKingdomBuildings(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "starter_village_buildings", 95);
        for (int x = -32; x <= 32; x++) {
            for (int z = -40; z <= 32; z++) {
                world.setBlockState(center.add(x, 0, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        UUID uuid = UUID.randomUUID();
        ServerPlayerEntity player = new ServerPlayerEntity(world.getServer(), world,
                new GameProfile(uuid, "village_test"), SyncedClientOptions.createDefault()) {
            @Override
            public void sendMessage(Text message, boolean overlay) {
            }
        };
        KingdomData data = KingdomData.getOrCreate(world.getServer().getOverworld());
        data.put(uuid, new KingdomData.KingdomInfo(
                center.getX(), center.getZ(), 0, 10, 0, false, 0, true, 100, true, ""));
        try {
            assertStarterVillageBuildings(context, world, player, center, uuid);
        } finally {
            data.remove(uuid);
        }
        context.complete();
    }

    private static void assertStarterVillageBuildings(TestContext context, ServerWorld world,
                                                      ServerPlayerEntity player, BlockPos center, UUID uuid) {
        List<VillageBuilder.StarterBuilding> buildings =
                VillageBuilder.generateStarterVillage(world, center.getX(), center.getZ(), uuid);
        long houses = buildings.stream().filter(b -> b.type() == BuildingType.HOUSE).count();
        context.assertTrue(buildings.stream().anyMatch(b -> b.type() == BuildingType.TOWN_HALL),
                "The starter village must contain the town hall");
        context.assertTrue(houses == 3, "The starter village must build three blueprint houses, got " + houses);
        context.assertTrue(buildings.stream().anyMatch(b -> b.type() == BuildingType.BLACKSMITH),
                "The starter village must build the blueprint blacksmith");
        for (int a = 0; a < buildings.size(); a++) {
            BlockBox first = box(buildings.get(a));
            for (int b = a + 1; b < buildings.size(); b++) {
                BlockBox second = box(buildings.get(b));
                context.assertFalse(first.intersectsXZ(second.getMinX(), second.getMinZ(),
                        second.getMaxX(), second.getMaxZ()), "Starter buildings must not overlap");
            }
        }

        VillageBuilder.registerStarterBuildings(world, player, buildings, center);
        VillageBuilder.registerStarterBuildings(world, player, buildings, center);
        KingdomBuildingState state = KingdomBuildingState.get(world);
        context.assertTrue(state.hasCompletedBuilding(uuid, BuildingType.TOWN_HALL),
                "The starter town hall must satisfy the palace prerequisite");
        context.assertTrue(state.entries().stream()
                        .filter(b -> b.ownerUuid.equals(uuid) && b.type == BuildingType.HOUSE).count() == houses,
                "Every starter house must be registered once");
        int cap = KingdomManager.getOrCreate(player).populationCap();
        context.assertTrue(cap == 10, "Starter houses must not raise the population cap, got " + cap);
        int max = com.kingdomunique.kingdom.PopulationManager.calculateMaxPopulation(world, uuid);
        context.assertTrue(max == 10, "Starter houses must not count toward the growth cap, got " + max);
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "village_structure_overlap")
    public void starterVillageAvoidsSurfaceWorldgenStructuresButAllowsDeepOnes(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "village_structure_overlap", 180);
        for (int x = -40; x <= 40; x++) {
            for (int z = -44; z <= 40; z++) {
                world.setBlockState(center.add(x, 0, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        context.assertTrue(VillageSiteFinder.suitableCenter(world, center.getX(), center.getZ()) != null,
                "Flat stone site without worldgen structures must be suitable");

        var mansion = world.getRegistryManager().get(RegistryKeys.STRUCTURE).get(StructureKeys.MANSION);
        context.assertTrue(mansion != null, "Mansion structure definition must exist");
        BlockPos structureOrigin = center.add(24, 0, 24);
        var chunk = world.getChunk(structureOrigin);
        var section = ChunkSectionPos.from(structureOrigin);
        var accessor = world.getStructureAccessor();
        var savedStarts = new java.util.HashMap<>(chunk.getStructureStarts());
        var savedReferences = new java.util.HashMap<>(chunk.getStructureReferences());
        try {
            BlockBox deepBox = new BlockBox(
                    structureOrigin.getX(), center.getY() - 45, structureOrigin.getZ(),
                    structureOrigin.getX() + 12, center.getY() - 25, structureOrigin.getZ() + 12);
            var deepPiece = new NetherFortressGenerator.Bridge(0, world.random, deepBox, Direction.NORTH);
            var deepStart = new StructureStart(mansion, new ChunkPos(structureOrigin), 0,
                    new StructurePiecesList(List.of(deepPiece)));
            deepStart.getBoundingBox();
            accessor.setStructureStart(section, mansion, deepStart, chunk);
            accessor.addStructureReference(section, mansion, new ChunkPos(structureOrigin).toLong(), chunk);
            context.assertTrue(VillageSiteFinder.suitableCenter(world, center.getX(), center.getZ()) != null,
                    "Deep underground structures well below the village must not block placement");

            deepPiece.translate(0, 45, 0);
            context.assertTrue(VillageSiteFinder.suitableCenter(world, center.getX(), center.getZ()) == null,
                    "A piece shifted up onto the hill after start bounding box caching must reject the site");

            BlockBox surfaceBox = new BlockBox(
                    structureOrigin.getX(), center.getY() - 4, structureOrigin.getZ(),
                    structureOrigin.getX() + 24, center.getY() + 24, structureOrigin.getZ() + 24);
            var surfaceStart = new StructureStart(mansion, new ChunkPos(structureOrigin), 0,
                    new StructurePiecesList(List.of(
                            new NetherFortressGenerator.Bridge(0, world.random, surfaceBox, Direction.NORTH))));
            accessor.setStructureStart(section, mansion, surfaceStart, chunk);
            accessor.addStructureReference(section, mansion, new ChunkPos(structureOrigin).toLong(), chunk);
            context.assertTrue(VillageSiteFinder.suitableCenter(world, center.getX(), center.getZ()) == null,
                    "A surface woodland mansion overlapping the village clearance must reject the site");
            context.assertTrue(VillageBuilder.planVillage(world, center.getX(), center.getZ()) == null,
                    "Village planning must reject sites overlapping a surface worldgen structure");
            var result = VillageBuilder.generateVillage(world, center.getX(), center.getZ(), null);
            context.assertTrue(result.placedBuildings() == 0 && result.buildings().isEmpty(),
                    "Village generation must not place buildings on a site overlapping a woodland mansion");
        } finally {
            chunk.setStructureStarts(savedStarts);
            chunk.setStructureReferences(savedReferences);
        }
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "village_well_no_jigsaw")
    public void starterVillageWellReplacesJigsawBlocks(TestContext context) {
        ServerWorld world = context.getWorld();
        BlockPos center = IsolatedArea.center(context, "village_well_no_jigsaw", 100);
        for (int x = -32; x <= 32; x++) {
            for (int z = -40; z <= 32; z++) {
                world.setBlockState(center.add(x, 0, z), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        var plan = VillageBuilder.planVillage(world, center.getX(), center.getZ());
        context.assertTrue(plan != null && plan.well() != null && plan.well().template() != null,
                "Starter village must plan a template-based well");
        var well = plan.well();
        BlockPos wellOrigin = well.plot().add(1, -1, 1);
        var size = well.template().getSize();

        var result = VillageBuilder.generateVillage(world, center.getX(), center.getZ(), null);
        context.assertTrue(result.placedBuildings() > 0, "Starter village must place buildings");

        for (BlockPos pos : BlockPos.iterate(
                wellOrigin.getX(), wellOrigin.getY(), wellOrigin.getZ(),
                wellOrigin.getX() + size.getX() - 1, wellOrigin.getY() + size.getY() - 1,
                wellOrigin.getZ() + size.getZ() - 1)) {
            context.assertFalse(world.getBlockState(pos).isOf(Blocks.JIGSAW),
                    "Starter village well must not leave exposed jigsaw blocks at " + pos);
        }
        BlockPos replacedCorner = wellOrigin.add(3, 2, 0);
        context.assertTrue(world.getBlockState(replacedCorner).isOf(Blocks.COBBLESTONE),
                "The well_bottom jigsaw block must be replaced with its cobblestone final_state at " + replacedCorner);
        context.complete();
    }

    private static BlockBox box(VillageBuilder.StarterBuilding building) {
        return StructureRotationUtil.computeBoundingBox(building.origin(), building.type(), building.facing());
    }
}
