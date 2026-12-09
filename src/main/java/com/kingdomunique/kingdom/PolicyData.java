package com.kingdomunique.kingdom;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.PersistentState;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 王国ごとの政策・大襲撃の状態を永続保存する。 */
public class PolicyData extends PersistentState {

    public static final String KEY = "kingdomunique_policy_data";

    public static final PersistentState.Type<PolicyData> TYPE = new PersistentState.Type<>(
            PolicyData::new,
            (nbt, lookup) -> new PolicyData(nbt),
            DataFixTypes.LEVEL
    );

    private final Map<UUID, PolicyState> states = new HashMap<>();
    /** 王国ごとの、まだ倒されていない大襲撃の敵 UUID（チャンク外に出た敵も含む）。 */
    private final Map<UUID, Set<UUID>> raiders = new HashMap<>();
    /** 記録中の敵が最後にいたチャンク。再起動後も未ロードの敵を読み込み直して進軍させるために使う。 */
    private final Map<UUID, ChunkPos> raiderChunks = new HashMap<>();

    public PolicyData() {
    }

    public PolicyData(NbtCompound nbt) {
        NbtCompound owners = nbt.getCompound("owners");
        for (String key : owners.getKeys()) {
            try {
                UUID uuid = UUID.fromString(key);
                NbtCompound c = owners.getCompound(key);
                String policy = c.getString("policy");
                states.put(uuid, new PolicyState(
                        policy.isEmpty() ? null : policy,
                        c.getInt("lastCycle"),
                        c.getBoolean("raidActive"),
                        c.getInt("lastRaidDay"),
                        c.getBoolean("rewardGiven"),
                        c.getBoolean("casualtyFreeRaid")
                ));
                NbtList list = c.getList("raiders", NbtElement.INT_ARRAY_TYPE);
                if (!list.isEmpty()) {
                    Set<UUID> set = new HashSet<>();
                    for (NbtElement element : list) {
                        set.add(NbtHelper.toUuid(element));
                    }
                    raiders.put(uuid, set);
                }
                NbtCompound chunks = c.getCompound("raiderChunks");
                for (String raider : chunks.getKeys()) {
                    UUID id = UUID.fromString(raider);
                    if (raiders.getOrDefault(uuid, Set.of()).contains(id)) {
                        raiderChunks.put(id, new ChunkPos(chunks.getLong(raider)));
                    }
                }
            } catch (IllegalArgumentException ignored) {
                // 壊れたエントリは無視する。
            }
        }
    }

    public static PolicyData getOrCreate(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, KEY);
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        NbtCompound owners = new NbtCompound();
        for (Map.Entry<UUID, PolicyState> entry : states.entrySet()) {
            NbtCompound c = new NbtCompound();
            PolicyState s = entry.getValue();
            c.putString("policy", s.policy() == null ? "" : s.policy());
            c.putInt("lastCycle", s.lastCycle());
            c.putBoolean("raidActive", s.raidActive());
            c.putInt("lastRaidDay", s.lastRaidDay());
            c.putBoolean("rewardGiven", s.rewardGiven());
            c.putBoolean("casualtyFreeRaid", s.casualtyFreeRaid());
            Set<UUID> tracked = raiders.get(entry.getKey());
            if (tracked != null && !tracked.isEmpty()) {
                NbtList list = new NbtList();
                for (UUID raider : tracked) {
                    list.add(NbtHelper.fromUuid(raider));
                }
                c.put("raiders", list);
                NbtCompound chunks = new NbtCompound();
                for (UUID raider : tracked) {
                    ChunkPos chunk = raiderChunks.get(raider);
                    if (chunk != null) {
                        chunks.putLong(raider.toString(), chunk.toLong());
                    }
                }
                if (!chunks.isEmpty()) {
                    c.put("raiderChunks", chunks);
                }
            }
            owners.put(entry.getKey().toString(), c);
        }
        nbt.put("owners", owners);
        return nbt;
    }

    public PolicyState get(UUID owner) {
        return states.get(owner);
    }

    public PolicyState getOrCreate(UUID owner) {
        return states.computeIfAbsent(owner, ignored -> {
            markDirty();
            return new PolicyState(null, -1, false, -1, false);
        });
    }

    public void put(UUID owner, PolicyState state) {
        states.put(owner, state);
        markDirty();
    }

    /** 大襲撃で出現させた敵を記録し直す（空なら記録を消す）。 */
    public void setRaiders(UUID owner, Collection<UUID> ids) {
        Set<UUID> previous = raiders.remove(owner);
        if (previous != null) {
            previous.forEach(raiderChunks::remove);
        }
        if (!ids.isEmpty()) {
            raiders.put(owner, new HashSet<>(ids));
        }
        markDirty();
    }

    /** 記録中の大襲撃の敵（変更不可のコピー）。 */
    public Set<UUID> raiders(UUID owner) {
        Set<UUID> set = raiders.get(owner);
        return set == null ? Set.of() : Set.copyOf(set);
    }

    public boolean hasTrackedRaiders() {
        return !raiders.isEmpty();
    }

    /** 倒された・離脱した敵を記録から外す。外したら true。 */
    public boolean removeRaider(UUID raider) {
        boolean removed = false;
        var it = raiders.values().iterator();
        while (it.hasNext()) {
            Set<UUID> set = it.next();
            if (set.remove(raider)) {
                removed = true;
                if (set.isEmpty()) {
                    it.remove();
                }
            }
        }
        raiderChunks.remove(raider);
        if (removed) {
            markDirty();
        }
        return removed;
    }

    /** 記録中の敵が最後にいたチャンク。不明なら null。 */
    public ChunkPos raiderChunk(UUID raider) {
        return raiderChunks.get(raider);
    }

    /** 記録中の敵の現在のチャンクを覚える（記録外の敵は無視する）。 */
    public void setRaiderChunk(UUID raider, ChunkPos chunk) {
        if (raiders.values().stream().noneMatch(set -> set.contains(raider))) {
            return;
        }
        if (!chunk.equals(raiderChunks.put(raider, chunk))) {
            markDirty();
        }
    }

    /** 政策・襲撃状態。policy は Policy#name()、未設定なら null。 */
    public record PolicyState(String policy, int lastCycle, boolean raidActive,
                              int lastRaidDay, boolean rewardGiven, boolean casualtyFreeRaid) {

        public PolicyState(String policy, int lastCycle, boolean raidActive, int lastRaidDay, boolean rewardGiven) {
            this(policy, lastCycle, raidActive, lastRaidDay, rewardGiven, false);
        }

        public PolicyState withPolicy(String value, int cycle) {
            return new PolicyState(value, cycle, raidActive, lastRaidDay, rewardGiven, casualtyFreeRaid);
        }

        public PolicyState withRaid(boolean active, int day) {
            return new PolicyState(policy, lastCycle, active, day, false, active);
        }

        public PolicyState withRaidCasualty() {
            return new PolicyState(policy, lastCycle, raidActive, lastRaidDay, rewardGiven, false);
        }

        public PolicyState withReward() {
            return new PolicyState(policy, lastCycle, false, lastRaidDay, true);
        }
    }
}
