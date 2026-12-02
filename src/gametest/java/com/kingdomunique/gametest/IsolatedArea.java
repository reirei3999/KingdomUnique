package com.kingdomunique.gametest;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 地形・高さマップ・広い範囲のエンティティに依存するテスト用の専用区画。
 *
 * <p>GameTest は実行ごとにランダムな原点から全テストを1つのワールドのグリッドに並べ、バッチ間で片付けない。
 * テスト構造物から数十ブロック離れた位置に地形を置くと、テストの追加や並び替えでグリッドがずれたときに
 * 他テストの区画や建造物と重なる。この区画はグリッドから z 方向に {@link #GRID_GAP} 離れ、
 * キーごとに {@link #SPACING} ずつ x 方向にずらすため、グリッドがずれても他テストと重ならない。
 * 原点が毎回ランダムなので、同じワールドを再利用しても前回の生成物は残っていない。
 */
public final class IsolatedArea {
    private static final int GRID_GAP = 10_000;
    private static final int SPACING = 2048;
    private static final Map<String, Integer> SLOTS = new HashMap<>();

    private IsolatedArea() {
    }

    /** {@code key} 専用の区画の中心。高さはテスト構造物からの相対高さ {@code relativeY} と同じにする。 */
    public static BlockPos center(TestContext context, String key, int relativeY) {
        int slot;
        synchronized (SLOTS) {
            slot = SLOTS.computeIfAbsent(key, k -> SLOTS.size());
        }
        return context.getAbsolutePos(new BlockPos(0, relativeY, 0)).add(slot * SPACING, 0, -GRID_GAP);
    }

    /**
     * 区画はグリッドから離れていて誰もチャンクを保持しないため、そのままではエンティティが検索・tick されず、
     * 時間経過を待つ間にチャンクごとアンロードされる。中心から {@code chunkRadius} チャンクの範囲を強制読み込みし、
     * 全体でエンティティが tick するようになってから {@code body} を実行する。終わったら {@link #release} を呼ぶ。
     */
    public static void whenTicking(TestContext context, BlockPos center, int chunkRadius, Runnable body) {
        ServerWorld world = context.getWorld();
        ChunkPos chunk = new ChunkPos(center);
        forEachChunk(chunk, chunkRadius, pos -> world.setChunkForced(pos.x, pos.z, true));
        awaitTicking(context, world, chunk, chunkRadius, body);
    }

    /** {@link #whenTicking} で強制読み込みした区画のチャンクを解放する。 */
    public static void release(ServerWorld world, BlockPos center, int chunkRadius) {
        forEachChunk(new ChunkPos(center), chunkRadius, pos -> world.setChunkForced(pos.x, pos.z, false));
    }

    private static void awaitTicking(TestContext context, ServerWorld world, ChunkPos chunk, int chunkRadius,
                                     Runnable body) {
        boolean[] ready = {true};
        forEachChunk(chunk, chunkRadius, pos -> ready[0] &= world.shouldTickEntity(pos.getStartPos()));
        if (ready[0]) {
            body.run();
        } else {
            context.waitAndRun(1, () -> awaitTicking(context, world, chunk, chunkRadius, body));
        }
    }

    private static void forEachChunk(ChunkPos chunk, int chunkRadius, Consumer<ChunkPos> action) {
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                action.accept(new ChunkPos(chunk.x + dx, chunk.z + dz));
            }
        }
    }
}
