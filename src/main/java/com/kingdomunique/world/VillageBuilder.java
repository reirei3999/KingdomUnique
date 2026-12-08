package com.kingdomunique.world;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.Box;

import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.structure.processor.JigsawReplacementStructureProcessor;
import net.minecraft.util.Identifier;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;

import com.kingdomunique.building.BuildingManager;
import com.kingdomunique.building.BuildingType;
import com.kingdomunique.building.StructurePlacer;
import com.kingdomunique.building.StructureRotationUtil;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.PriorityQueue;
import java.util.Comparator;

/** 役場と民家を配置できる用地に、王国の設計図で村を生成する。 */
public final class VillageBuilder {

    public static final int VILLAGER_COUNT = 6;
    static final int MAX_VILLAGE_RADIUS = 96;
    private static final int RADIUS = 16;

    private static final Identifier WELL =
            Identifier.of("minecraft", "village/common/well_bottom");

    private VillageBuilder() {
    }

    /** 既存 API 互換のエントリ。 */
    public static void build(ServerWorld world, int centerX, int centerZ) {
        generateStarterVillage(world, centerX, centerZ);
    }

    /** 初期村で生成された王国の建物（設計図と同じ形・同じ原点）。 */
    public record StarterBuilding(BuildingType type, BlockPos origin, Direction facing) {
    }

    public record VillageResult(List<StarterBuilding> buildings, int placedBuildings) {
    }

    /** 井戸を囲む初期村の建物（井戸からの建物中心のずれ）。役場は井戸の北に建つ。 */
    private static final Object[][] STARTER_LAYOUT = {
            {BuildingType.HOUSE, 14, -2},
            {BuildingType.HOUSE, -14, -2},
            {BuildingType.BLACKSMITH, 13, 13},
            {BuildingType.HOUSE, -13, 13},
    };

    public static BlockPos generateDebugVillage(ServerWorld world, int x, int z) {
        BlockPos center = VillageSiteFinder.findNearby(world, x, z, 72, 24, candidate -> true);
        if (center == null || generateVillage(world, center.getX(), center.getZ(), null).placedBuildings() == 0) {
            return null;
        }
        return center;
    }

    /** 初期村／中立村を生成する（王国の設計図と同じ建物で構成）。 */
    public static List<StarterBuilding> generateStarterVillage(ServerWorld world, int centerX, int centerZ) {
        return generateStarterVillage(world, centerX, centerZ, null);
    }

    /** 所有者付きで初期村を生成し、村人を国民（建築士含む）として割り当てる。 */
    public static List<StarterBuilding> generateStarterVillage(ServerWorld world, int centerX, int centerZ,
                                                               java.util.UUID owner) {
        return generateVillage(world, centerX, centerZ, owner).buildings();
    }

    public static VillageResult generateVillage(ServerWorld world, int centerX, int centerZ,
                                                 java.util.UUID owner) {
        VillagePlan plan = planVillage(world, centerX, centerZ, owner != null);
        if (plan == null) {
            return new VillageResult(List.of(), 0);
        }
        forceLoadChunks(world, centerX, centerZ);
        List<AnimalEntity> animals = world.getEntitiesByClass(AnimalEntity.class,
                new Box(centerX - MAX_VILLAGE_RADIUS, world.getBottomY(), centerZ - MAX_VILLAGE_RADIUS,
                        centerX + MAX_VILLAGE_RADIUS + 1, world.getTopY(), centerZ + MAX_VILLAGE_RADIUS + 1),
                animal -> animal.isAlive() && !VillageTerrain.obstructed(world, animal));
        int baseY = surfaceY(world, centerX, centerZ);
        placeWell(world, plan.well());
        for (StarterBuilding building : plan.buildings()) {
            StructurePlacer.place(world, building.origin(), building.type(), building.facing());
        }
        if (plan.farm() != null) {
            placeFarm(world, plan.farm());
        }
        if (plan.warehouse() != null) {
            WarehouseBuilder.build(world, plan.warehouse(), owner);
        }
        buildRoads(world, plan, centerX, centerZ);
        VillageTerrain.freeObstructedAnimals(world, animals);
        ensureVillagers(world, centerX, baseY, centerZ, owner, plan.hallOrigin());
        com.kingdomunique.KingdomUniqueMod.LOGGER.info(
                "[KingdomUnique] Generated kingdom village with {} blueprint buildings at ({}, {}).",
                plan.buildings().size(), centerX, centerZ);
        return new VillageResult(plan.buildings(), plan.buildings().size());
    }

    /** 初期村の建物を所有者の王国の完成済み建物として登録する（同じ建物の再登録は加算しない）。 */
    public static void registerStarterBuildings(ServerWorld world, ServerPlayerEntity owner,
                                                List<StarterBuilding> buildings, BlockPos kingdomCenter) {
        for (StarterBuilding building : buildings) {
            BuildingManager.registerExisting(world, owner, building.type(), building.origin(), building.facing());
            if (building.type() == BuildingType.TOWN_HALL) {
                com.kingdomunique.kingdom.KingdomManager.markTownHall(owner, kingdomCenter);
            }
        }
        if (!buildings.isEmpty()) {
            com.kingdomunique.status.StatusManager.syncBuildingBoxesToWorld(world);
        }
    }

    record VillagePlan(BlockPos hallOrigin, WellPlot well, List<StarterBuilding> buildings,
                               BlockPos farm, BlockPos warehouse) {
    }

    record WellPlot(BlockPos plot, StructureTemplate template) {
    }

    static boolean hasStarterPlots(ServerWorld world, int x, int z) {
        return planVillage(world, x, z) != null;
    }

    static VillagePlan planVillage(ServerWorld world, int centerX, int centerZ) {
        return planVillage(world, centerX, centerZ, false);
    }

    private static VillagePlan planVillage(ServerWorld world, int centerX, int centerZ, boolean owned) {
        if (VillageTerrain.overlapsWorldgenStructure(world, centerX, surfaceY(world, centerX, centerZ), centerZ)) {
            return null;
        }
        BlockPos hallOrigin = TownHallBuilder.findVillageOrigin(world, centerX, centerZ);
        if (hallOrigin == null) {
            return null;
        }
        List<BlockBox> reserved = new ArrayList<>();
        reserved.add(TownHallBuilder.villageFootprint(hallOrigin));
        WellPlot well = reserveWell(world, centerX, centerZ, reserved);
        List<StarterBuilding> buildings = new ArrayList<>();
        buildings.add(new StarterBuilding(BuildingType.TOWN_HALL, hallOrigin.north(), Direction.SOUTH));
        for (Object[] slot : STARTER_LAYOUT) {
            BuildingType type = (BuildingType) slot[0];
            int dx = (Integer) slot[1];
            int dz = (Integer) slot[2];
            Direction facing = Math.abs(dx) > Math.abs(dz)
                    ? (dx > 0 ? Direction.WEST : Direction.EAST)
                    : (dz > 0 ? Direction.NORTH : Direction.SOUTH);
            BlockBox size = StructureRotationUtil.computeBoundingBox(BlockPos.ORIGIN, type, facing);
            int width = size.getBlockCountX();
            int depth = size.getBlockCountZ();
            BlockPos plot = VillageTerrain.findPlot(world, centerX + dx - width / 2 - 1,
                    centerZ + dz - depth / 2 - 1, width + 2, depth + 2, 8, reserved);
            if (plot == null) {
                continue;
            }
            reserved.add(VillageTerrain.footprint(plot, width + 2, depth + 2));
            buildings.add(new StarterBuilding(type, plot.add(1, 0, 1), facing));
        }
        if (buildings.stream().noneMatch(building -> building.type() == BuildingType.HOUSE)) {
            return null;
        }

        BlockPos farm = reservePlot(world, centerX - 3, centerZ + 12, 7, 5, reserved);
        if (VillageTerrain.overlapsWorldgenStructure(world, plannedStructureBounds(reserved))) {
            return null;
        }
        BlockPos warehouse = owned ? reserveStarterWarehouse(world, centerX, centerZ, reserved) : null;
        return new VillagePlan(hallOrigin, well, List.copyOf(buildings), farm, warehouse);
    }

    private static BlockBox plannedStructureBounds(List<BlockBox> reserved) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (BlockBox box : reserved) {
            minX = Math.min(minX, box.getMinX());
            minY = Math.min(minY, box.getMinY());
            minZ = Math.min(minZ, box.getMinZ());
            maxX = Math.max(maxX, box.getMaxX());
            maxY = Math.max(maxY, box.getMaxY());
            maxZ = Math.max(maxZ, box.getMaxZ());
        }
        return new BlockBox(
                minX - VillageTerrain.STRUCTURE_MARGIN, minY - 16, minZ - VillageTerrain.STRUCTURE_MARGIN,
                maxX + VillageTerrain.STRUCTURE_MARGIN, maxY + 32, maxZ + VillageTerrain.STRUCTURE_MARGIN);
    }

    private static BlockPos reserveStarterWarehouse(ServerWorld world, int centerX, int centerZ,
                                                    List<BlockBox> reserved) {
        int size = WarehouseBuilder.SIZE;
        int[][] candidates = {{centerX + 8, centerZ - 3}, {centerX - 8 - size, centerZ - 3},
                {centerX - 3, centerZ + 8}};
        for (int[] candidate : candidates) {
            BlockPos plot = VillageTerrain.findPlot(world, candidate[0], candidate[1], size, size, 12, reserved);
            if (plot == null) {
                continue;
            }
            BlockBox footprint = VillageTerrain.footprint(plot, size, size);
            if (VillageTerrain.overlapsWorldgenStructure(world, plannedStructureBounds(List.of(footprint)))) {
                continue;
            }
            reserved.add(footprint);
            return plot;
        }
        com.kingdomunique.KingdomUniqueMod.LOGGER.warn(
                "[KingdomUnique] No room for the starter warehouse at ({}, {}).", centerX, centerZ);
        return null;
    }

    private static WellPlot reserveWell(ServerWorld world, int x, int z, List<BlockBox> reserved) {
        StructureTemplate template = world.getStructureTemplateManager().getTemplate(WELL).orElse(null);
        if (template != null) {
            var size = template.getSize();
            BlockPos plot = reservePlot(world, x - size.getX() / 2 - 1, z - size.getZ() / 2 - 1,
                    size.getX() + 2, size.getZ() + 2, reserved);
            if (plot != null) {
                return new WellPlot(plot, template);
            }
        }
        BlockPos plot = reservePlot(world, x - 1, z - 1, 3, 3, reserved);
        return plot == null ? null : new WellPlot(plot, null);
    }

    private static void placeWell(ServerWorld world, WellPlot well) {
        if (well == null) {
            return;
        }
        if (well.template() != null) {
            var size = well.template().getSize();
            BlockPos origin = well.plot().add(1, -1, 1);
            VillageTerrain.clearPlants(world, origin, size.getX(), Math.max(size.getY(), 3), size.getZ());
            placeTemplate(world, well.template(), origin);
        } else {
            BlockPos plot = well.plot();
            buildWell(world, plot.getX() + 1, plot.getY() - 1, plot.getZ() + 1);
        }
    }

    private record RoadNode(BlockPos pos, Direction direction, int cost, int estimate) {
    }

    private static void buildRoads(ServerWorld world, VillagePlan plan, int centerX, int centerZ) {
        if (plan.well() == null) {
            com.kingdomunique.KingdomUniqueMod.LOGGER.warn("[KingdomUnique] No well plot for village roads at ({}, {}).",
                    centerX, centerZ);
            return;
        }
        WellPlot well = plan.well();
        BlockPos wellMin = well.template() == null ? well.plot() : well.plot().add(1, 0, 1);
        int wellWidth = well.template() == null ? 3 : well.template().getSize().getX();
        int wellDepth = well.template() == null ? 3 : well.template().getSize().getZ();
        BlockBox wellBox = VillageTerrain.footprint(wellMin, wellWidth, wellDepth);
        List<BlockBox> blocked = new ArrayList<>();
        Map<BlockPos, BlockPos> surfaces = new HashMap<>();
        List<BlockPos> entrances = new ArrayList<>();
        for (StarterBuilding building : plan.buildings()) {
            blocked.add(StructureRotationUtil.computeBoundingBox(building.origin(), building.type(), building.facing()));
            int[] dims = StructureRotationUtil.getBuildingDimensions(building.type());
            int x = building.type() == BuildingType.TOWN_HALL ? 5 : building.type() == BuildingType.HOUSE ? 4 : 3;
            int frontZ = building.type() == BuildingType.TOWN_HALL ? 14 : 6;
            for (int z = frontZ; z < dims[2]; z++) {
                BlockPos surface = StructureRotationUtil.transformPos(building.origin(), x, -1, z,
                        dims[0], dims[2], building.facing());
                if (world.getBlockState(surface.up()).isReplaceable()
                        && world.getBlockState(surface.up(2)).isReplaceable()) {
                    surfaces.put(roadColumn(surface), surface);
                }
            }
            entrances.add(StructureRotationUtil.transformPos(building.origin(), x, -1, frontZ,
                    dims[0], dims[2], building.facing()));
        }
        if (plan.farm() != null) {
            blocked.add(VillageTerrain.footprint(plan.farm(), 7, 5));
        }
        Set<BlockPos> plaza = new HashSet<>();
        if (plan.warehouse() != null) {
            blocked.add(VillageTerrain.footprint(plan.warehouse(), WarehouseBuilder.SIZE, WarehouseBuilder.SIZE));
            BlockPos entrance = plan.warehouse().add(3, -1, WarehouseBuilder.SIZE);
            surfaces.put(roadColumn(entrance), entrance);
            entrances.add(entrance);
        }
        for (int x = wellBox.getMinX() - 1; x <= wellBox.getMaxX() + 1; x++) {
            for (int z = wellBox.getMinZ() - 1; z <= wellBox.getMaxZ() + 1; z++) {
                if (wellBox.intersectsXZ(x, z, x, z) || roadBlocked(blocked, x, z)) {
                    continue;
                }
                BlockPos surface = new BlockPos(x, well.plot().getY() - 1, z);
                plaza.add(surface);
                surfaces.put(roadColumn(surface), surface);
                placeRoadCell(world, surface);
            }
        }
        for (BlockPos entrance : entrances) {
            List<BlockPos> route = findRoad(world, entrance, plaza, surfaces, blocked, wellBox, centerX, centerZ);
            if (route.isEmpty()) {
                com.kingdomunique.KingdomUniqueMod.LOGGER.warn(
                        "[KingdomUnique] No village road route from entrance {} to well at {}.", entrance.up(), well.plot());
                continue;
            }
            for (BlockPos surface : route) {
                placeRoadCell(world, surface);
            }
        }
    }

    private static List<BlockPos> findRoad(ServerWorld world, BlockPos start, Set<BlockPos> goals,
                                           Map<BlockPos, BlockPos> surfaces, List<BlockBox> blocked,
                                           BlockBox well, int centerX, int centerZ) {
        PriorityQueue<RoadNode> queue = new PriorityQueue<>(Comparator.comparingInt(RoadNode::estimate)
                .thenComparingInt(RoadNode::cost));
        Map<BlockPos, Integer> costs = new HashMap<>();
        Map<BlockPos, BlockPos> previous = new HashMap<>();
        if (!start.equals(surfaces.get(roadColumn(start))) || goals.isEmpty()) {
            return List.of();
        }
        costs.put(start, 0);
        queue.add(new RoadNode(start, null, 0, roadDistance(start, goals)));
        while (!queue.isEmpty()) {
            RoadNode node = queue.remove();
            if (node.cost() != costs.getOrDefault(node.pos(), Integer.MAX_VALUE)) {
                continue;
            }
            if (goals.contains(node.pos())) {
                List<BlockPos> route = new ArrayList<>();
                for (BlockPos pos = node.pos(); pos != null; pos = previous.get(pos)) {
                    route.add(pos);
                }
                return route;
            }
            for (Direction direction : Direction.Type.HORIZONTAL) {
                BlockPos column = roadColumn(node.pos().offset(direction));
                int x = column.getX(), z = column.getZ();
                if (Math.abs(x - centerX) > MAX_VILLAGE_RADIUS || Math.abs(z - centerZ) > MAX_VILLAGE_RADIUS
                        || well.intersectsXZ(x, z, x, z)) {
                    continue;
                }
                BlockPos next = surfaces.get(column);
                if (next == null) {
                    if (roadBlocked(blocked, x, z)) {
                        continue;
                    }
                    next = new BlockPos(x, surfaceY(world, x, z) - 1, z);
                    if (next.getY() <= world.getBottomY() || next.getY() >= world.getTopY() - 2) {
                        continue;
                    }
                    surfaces.put(column, next);
                }
                if (Math.abs(next.getY() - node.pos().getY()) > 1) {
                    continue;
                }
                int cost = node.cost() + 10 + (node.direction() != null && node.direction() != direction ? 1 : 0);
                if (cost < costs.getOrDefault(next, Integer.MAX_VALUE)) {
                    costs.put(next, cost);
                    previous.put(next, node.pos());
                    queue.add(new RoadNode(next, direction, cost, cost + roadDistance(next, goals)));
                }
            }
        }
        return List.of();
    }

    private static int roadDistance(BlockPos pos, Set<BlockPos> goals) {
        return goals.stream().mapToInt(goal -> 10 * (Math.abs(pos.getX() - goal.getX())
                + Math.abs(pos.getZ() - goal.getZ()))).min().orElse(0);
    }

    private static BlockPos roadColumn(BlockPos pos) {
        return new BlockPos(pos.getX(), 0, pos.getZ());
    }

    private static boolean roadBlocked(List<BlockBox> blocked, int x, int z) {
        return blocked.stream().anyMatch(box -> box.intersectsXZ(x, z, x, z));
    }

    private static void placeRoadCell(ServerWorld world, BlockPos surface) {
        boolean needsSupport = !world.getBlockState(surface).isSideSolidFullSquare(world, surface, Direction.UP)
                && !world.getBlockState(surface).isOf(Blocks.DIRT_PATH);
        if (needsSupport) {
            for (BlockPos support = surface.down(); support.getY() >= world.getBottomY()
                    && !world.getBlockState(support).isSideSolidFullSquare(world, support, Direction.UP);
                    support = support.down()) {
                world.setBlockState(support, Blocks.COBBLESTONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        BlockState overhead = world.getBlockState(surface.up(3));
        if (overhead.isIn(net.minecraft.registry.tag.BlockTags.LEAVES) || overhead.isReplaceable()) {
            world.setBlockState(surface.up(3), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        }
        world.setBlockState(surface.up(2), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        world.setBlockState(surface.up(), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        world.setBlockState(surface, (needsSupport ? Blocks.GRAVEL : Blocks.DIRT_PATH).getDefaultState(),
                Block.NOTIFY_LISTENERS);
    }

    private static BlockPos reservePlot(ServerWorld world, int x, int z, int width, int depth,
                                        List<BlockBox> reserved) {
        BlockPos plot = VillageTerrain.findPlot(world, x, z, width, depth, 12, reserved);
        if (plot != null) {
            reserved.add(VillageTerrain.footprint(plot, width, depth));
        }
        return plot;
    }

    /**
     * バニラテンプレートを1つ配置する。テンプレートの実サイズから
     * 必要チャンクをすべてロードし、地表〜上空を空気でクリアし、
     * 建物下端から地面までの隙間を土／丸石で埋めてから配置する。
     */
    public static boolean placeTemplate(StructureTemplateManager manager, ServerWorld world,
                                         Identifier id, int centerX, int centerZ) {
        StructureTemplate template = manager.getTemplate(id).orElse(null);
        if (template == null) {
            return false;
        }
        net.minecraft.util.math.Vec3i size = template.getSize();
        int halfX = size.getX() / 2;
        int halfZ = size.getZ() / 2;
        int minX = centerX - halfX - 2;
        int maxX = centerX + halfX + 2;
        int minZ = centerZ - halfZ - 2;
        int maxZ = centerZ + halfZ + 2;

        // 構造物がまたがる全チャンクを確実にロード／生成する。
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                world.getChunk(cx, cz);
            }
        }

        int groundY = world.getTopY(Heightmap.Type.WORLD_SURFACE, centerX, centerZ) + 1;
        // 地表から上空までを空気でクリア（建物が途中で切れないように）。
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = groundY; y <= groundY + size.getY() + 4; y++) {
                    world.setBlockState(new BlockPos(x, y, z), Blocks.AIR.getDefaultState());
                }
            }
        }
        // 建物下端〜地面の隙間を自然な土／丸石で埋める（空中浮き・埋もれ防止）。
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = groundY - 4; y < groundY; y++) {
                    world.setBlockState(new BlockPos(x, y, z),
                            (y < groundY - 1) ? Blocks.COBBLESTONE.getDefaultState()
                                    : Blocks.DIRT.getDefaultState());
                }
            }
        }

        return placeTemplate(world, template, new BlockPos(centerX - halfX, groundY, centerZ - halfZ));
    }

    private static boolean placeTemplate(ServerWorld world, StructureTemplate template, BlockPos pos) {
        StructurePlacementData data = new StructurePlacementData()
                .setRotation(BlockRotation.NONE)
                .setMirror(BlockMirror.NONE)
                .setIgnoreEntities(true)
                .setInitializeMobs(false)
                .setUpdateNeighbors(true)
                .addProcessor(JigsawReplacementStructureProcessor.INSTANCE);
        return template.place(world, pos, BlockPos.ORIGIN, data, world.getRandom(), Block.NOTIFY_ALL);
    }

    /** 他クラスからバニラテンプレートを配置する簡易API。 */
    public static boolean placeTemplate(ServerWorld world, Identifier id, int centerX, int centerZ) {
        return placeTemplate(world.getStructureTemplateManager(), world, id, centerX, centerZ);
    }
    /** 村の範囲を含むチャンクを確実にロード／生成する。 */
    private static void forceLoadChunks(ServerWorld world, int centerX, int centerZ) {
        int minCX = (centerX - RADIUS - 16) >> 4;
        int maxCX = (centerX + RADIUS + 16) >> 4;
        int minCZ = (centerZ - RADIUS - 16) >> 4;
        int maxCZ = (centerZ + RADIUS + 16) >> 4;
        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                world.getChunk(cx, cz);
            }
        }
    }

    static void buildWell(ServerWorld world, int x, int y, int z) {
        VillageTerrain.clearPlants(world, new BlockPos(x - 1, y, z - 1), 3, 3, 3);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.setBlockState(new BlockPos(x + dx, y, z + dz),
                        (dx == 0 && dz == 0) ? Blocks.WATER.getDefaultState()
                                : Blocks.STONE_BRICKS.getDefaultState());
                if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
                    world.setBlockState(new BlockPos(x + dx, y + 1, z + dz),
                            Blocks.COBBLESTONE.getDefaultState());
                    world.setBlockState(new BlockPos(x + dx, y + 2, z + dz),
                            Blocks.OAK_PLANKS.getDefaultState());
                }
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.setBlockState(new BlockPos(x + dx, y + 2, z + dz), Blocks.OAK_PLANKS.getDefaultState());
            }
        }
        world.setBlockState(new BlockPos(x, y + 3, z), Blocks.BELL.getDefaultState());
    }

    static void buildFarm(ServerWorld world, int x, int y, int z) {
        BlockPos irrigation = new BlockPos(x, y, z + 2);
        for (int dz = 0; dz <= 4; dz++) {
            for (int dx = -3; dx <= 3; dx++) {
                BlockPos p = new BlockPos(x + dx, y, z + dz);
                if (p.equals(irrigation)) {
                    continue;
                }
                world.setBlockState(p, Blocks.FARMLAND.getDefaultState());
                world.setBlockState(p.up(), Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, 7));
            }
        }
        // 水源は耕地で囲み、段差や地面の空洞へ流れ出さないようにする。
        world.setBlockState(irrigation.down(), Blocks.COBBLESTONE.getDefaultState());
        world.setBlockState(irrigation, Blocks.WATER.getDefaultState());
    }

    private static void placeFarm(ServerWorld world, BlockPos plot) {
        VillageTerrain.clearPlants(world, plot.down(), 7, 3, 5);
        buildFarm(world, plot.getX() + 3, plot.getY() - 1, plot.getZ());
    }

    /** 初期村の役割割当（建築士を必ず2人含める）。 */
    private static final String[] VILLAGER_ROLES = {
            com.kingdomunique.entity.CitizenVillager.ROLE_BUILDER,
            com.kingdomunique.entity.CitizenVillager.ROLE_FARMER,
            com.kingdomunique.entity.CitizenVillager.ROLE_BUILDER,
            com.kingdomunique.entity.CitizenVillager.ROLE_SMITH,
            com.kingdomunique.entity.CitizenVillager.ROLE_SOLDIER,
            com.kingdomunique.entity.CitizenVillager.ROLE_FARMER
    };

    /** 村人をちょうど6人に調整し、王国民として役割を割り当てる（ホール未指定は村中央）。 */
    public static void ensureVillagers(ServerWorld world, int x, int y, int z, java.util.UUID owner) {
        ensureVillagers(world, x, y, z, owner, null);
    }

    /** 村人をちょうど6人に調整し、王国民として役割を割り当てる。hallOrigin 指定時はホール内に集合させる。 */
    public static void ensureVillagers(ServerWorld world, int x, int y, int z, java.util.UUID owner,
                                       BlockPos hallOrigin) {
        List<VillagerEntity> existing = world.getEntitiesByClass(VillagerEntity.class,
                new net.minecraft.util.math.Box(x - RADIUS, y - 4, z - RADIUS,
                        x + RADIUS, y + 10, z + RADIUS), v -> v.isAlive());
        int missing = VILLAGER_COUNT - existing.size();
        int spawned = 0;
        for (int i = 0; i < missing; i++) {
            VillagerEntity villager = EntityType.VILLAGER.create(world);
            if (villager == null) {
                continue;
            }
            float angle = (float) (i * Math.PI * 2.0D / Math.max(1, missing));
            double vx;
            double vz;
            int groundY;
            if (hallOrigin != null) {
                // タウンホール（11x13）の内部に円状に集合させる。
                vx = hallOrigin.getX() + 5.5D + Math.cos(angle) * 2.0D;
                vz = hallOrigin.getZ() + 6.5D + Math.sin(angle) * 2.0D;
                groundY = hallOrigin.getY();
            } else {
                vx = x + 2.5D + Math.cos(angle) * 2.5D;
                vz = z + 2.5D + Math.sin(angle) * 2.5D;
                groundY = surfaceY(world, (int) Math.floor(vx), (int) Math.floor(vz));
            }
            BlockPos safe = findSafeGround(world, (int) Math.floor(vx), (int) Math.floor(vz), groundY);
            villager.refreshPositionAndAngles(
                    safe == null ? vx : safe.getX() + 0.5D,
                    safe == null ? groundY : safe.getY(),
                    safe == null ? vz : safe.getZ() + 0.5D, 0.0F, 0.0F);
            villager.setPersistent();
            world.spawnEntity(villager);
            existing.add(villager);
            spawned++;
        }
        if (owner == null) {
            return;
        }
        com.kingdomunique.KingdomUniqueMod.LOGGER.info(
                "[KingdomUnique] Assigned village roles (incl. builders) for owner {}", owner);
        // 無所属の村人に王国民としての役割を割り当てる（建築士を必ず含める）。
        int index = 0;
        for (VillagerEntity villager : existing) {
            if (!(villager instanceof com.kingdomunique.entity.CitizenVillager citizen)
                    || !"".equals(citizen.ku$getOwnerUuid())) {
                continue;
            }
            String role = VILLAGER_ROLES[index % VILLAGER_ROLES.length];
            citizen.ku$setOwnerUuid(owner.toString());
            citizen.ku$setRole(role);
            com.kingdomunique.entity.VillagerProfessionUtil.applyRole(villager, role);
            villager.setCustomName(com.kingdomunique.kingdom.KingdomManager.citizenName(
                    world, owner, owner,
                    com.kingdomunique.kingdom.KingdomManager.getKingdomName(world, owner), role));
            villager.setCustomNameVisible(true);
            villager.setPersistent();
            index++;
        }
    }

    private static int surfaceY(ServerWorld world, int x, int z) {
        return world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** 村人の足元／頭上が空で、下が固体の安全な位置を探す。 */
    private static BlockPos findSafeGround(ServerWorld world, int cx, int cz, int baseY) {
        for (int r = 0; r <= 5; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    for (int y = baseY + 4; y >= baseY - 4; y--) {
                        BlockPos feet = new BlockPos(cx + dx, y, cz + dz);
                        net.minecraft.block.BlockState below = world.getBlockState(feet.down());
                        if (world.getBlockState(feet).isAir()
                                && world.getBlockState(feet.up()).isAir()
                                && !below.isAir()
                                && !below.isOf(net.minecraft.block.Blocks.WATER)
                                && !below.isOf(net.minecraft.block.Blocks.LAVA)) {
                            return feet;
                        }
                    }
                }
            }
        }
        return null;
    }
    /** 旧API互換（所有者なし）。 */
    public static void ensureVillagers(ServerWorld world, int x, int y, int z) {
        ensureVillagers(world, x, y, z, null);
    }

    private static String roleName(String role) {
        return switch (role) {
            case com.kingdomunique.entity.CitizenVillager.ROLE_BUILDER -> "建築士";
            case com.kingdomunique.entity.CitizenVillager.ROLE_SMITH -> "鍛冶屋";
            case com.kingdomunique.entity.CitizenVillager.ROLE_SOLDIER -> "兵士";
            default -> "農民";
        };
    }
}
