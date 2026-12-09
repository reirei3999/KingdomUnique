package com.kingdomunique.item.unique.awakening;

import com.kingdomunique.item.unique.awakening.WeaponAwakeningSpec.MaterialCost;
import net.minecraft.item.Items;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 神話武器の段階覚醒スペック登録所。
 * 既存10本を事前登録し、後から追加される神話武器も {@link #register(WeaponAwakeningSpec)} で差し込める。
 */
public final class MythicAwakeningRegistry {

    public static final List<List<MaterialCost>> DEFAULT_STAGE_COSTS = List.of(
            // 覚醒 I
            List.of(
                    new MaterialCost(Items.GOLD_INGOT, 8, "金インゴット"),
                    new MaterialCost(Items.DIAMOND, 2, "ダイヤモンド"),
                    new MaterialCost(Items.OBSIDIAN, 4, "黒曜石")
            ),
            // 覚醒 II
            List.of(
                    new MaterialCost(Items.GOLD_INGOT, 16, "金インゴット"),
                    new MaterialCost(Items.DIAMOND, 6, "ダイヤモンド"),
                    new MaterialCost(Items.BLAZE_ROD, 4, "ブレイズロッド")
            ),
            // 覚醒 III
            List.of(
                    new MaterialCost(Items.GOLD_BLOCK, 4, "金ブロック"),
                    new MaterialCost(Items.DIAMOND, 12, "ダイヤモンド"),
                    new MaterialCost(Items.NETHERITE_INGOT, 1, "ネザライトインゴット")
            )
    );

    private static final Map<String, WeaponAwakeningSpec> SPECS = new ConcurrentHashMap<>();

    static {
        registerDefaultSpecs();
    }

    private MythicAwakeningRegistry() {
    }

    public static void register(WeaponAwakeningSpec spec) {
        SPECS.put(spec.uniqueId(), spec);
    }

    public static boolean hasCustomSpec(String uniqueId) {
        return uniqueId != null && SPECS.containsKey(uniqueId);
    }

    /** 登録済みスペックを返す。未登録の新武器には汎用スペックを返す。 */
    public static WeaponAwakeningSpec getSpec(String uniqueId) {
        if (uniqueId != null) {
            WeaponAwakeningSpec found = SPECS.get(uniqueId);
            if (found != null) {
                return found;
            }
        }
        return new WeaponAwakeningSpec(
                uniqueId == null ? "unknown" : uniqueId,
                new int[]{30, 100, 250},
                "この武器で敵を討伐",
                "固有能力の数値が段階ごとに上昇",
                "神話の極み",
                "固有能力の真価を解放する。",
                DEFAULT_STAGE_COSTS
        );
    }

    private static void registerDefaultSpecs() {
        register(new WeaponAwakeningSpec(
                "excalibur",
                new int[]{30, 100, 250},
                "自国領地内で敵を討伐",
                "領地内攻撃倍率（1.8→2.55倍）・自国民バフ範囲（15→24m）が上昇",
                "王の聖域",
                "領地内の自国民オーラに耐性Iを追加付与",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "gae_bolg",
                new int[]{20, 60, 150},
                "ゲイボルグで敵を討伐",
                "近接倍率（2.5→3.4倍）・投擲威力（24→38.4）が上昇",
                "必殺の貫通",
                "投擲命中時に周囲4mへ衝撃波を与え、投擲キルCTが10秒に短縮",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "muramasa",
                new int[]{50, 150, 300},
                "ムラマサで敵を討伐",
                "HP吸収率（20→32%）・撃破成長（+0.35→+0.56）が上昇",
                "妖刀の渇き",
                "撃破時に移動速度II（3秒）を得て、攻撃時の空腹消耗が半減",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "apollo_bow",
                new int[]{20, 60, 150},
                "光の矢または太陽の爆発で敵を討伐",
                "光の矢威力（8→12.8）・起爆威力（15→24）・半径（5→8m）が上昇",
                "日輪の浄化",
                "起爆時に発光（10秒）と弱体化I（5秒）を追加し、光の矢CTが6秒に短縮",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "mjolnir",
                new int[]{10, 25, 50},
                "ミョルニルの雷撃で敵を討伐",
                "雷撃ダメージ（45→72）上昇・クールタイム短縮（25→17.5秒）",
                "連鎖雷撃",
                "落雷対象の周囲6m以内の敵（最大3体）に50%の連鎖雷撃が飛ぶ",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "chronos_dagger",
                new int[]{20, 60, 150},
                "時間停止を発動",
                "停止確率（20→32%）・停止時間（0.5→0.8秒）が上昇",
                "時空の追撃",
                "時間停止中の敵への与ダメージが+35%",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "kusanagi",
                new int[]{30, 100, 250},
                "風の斬撃を敵に命中",
                "斬撃威力（6/9→9.6/14.4）・射程（6→9m）が上昇",
                "叢雲の嵐",
                "斬撃命中時に敵を浮かせ移動速度低下II（3秒）、CTが7秒に短縮",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "poseidon_trident",
                new int[]{20, 60, 150},
                "渦潮で敵を拘束",
                "水中攻撃速度（+25→+40%）・渦潮の半径（5→8m）と持続時間（3→4.8秒）が上昇",
                "海神の奔流",
                "渦潮が1秒ごとに4ダメージを与え、水中保持中は水中呼吸を付与",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "twilight_scythe",
                new int[]{20, 60, 150},
                "地上の夜に敵を討伐",
                "最大HP割合追加ダメージ（5→8%）・夜間回復率（10→16%）が上昇",
                "黄昏の刈り取り",
                "体力25%以下の敵に対する割合追加ダメージが2倍",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "trishula",
                new int[]{30, 100, 250},
                "トリシューラで非プレイヤー敵を討伐",
                "非プレイヤー倍率（2.0→2.9倍）・保護時間（5→8秒）が上昇",
                "三界の烈火",
                "着弾爆発で周囲の敵を5秒燃焼させ、ワープ後に耐性I（5秒）を得る",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "aegis",
                new int[]{10, 25, 50},
                "アイギスで攻撃を防ぎ国民を守護",
                "守護範囲（8→14m）・耐性時間（3→6秒）・CT短縮（20→11秒）",
                "神域の加護",
                "ガード発動時に周囲の国民へ再生I（4秒）も付与",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "oriflamme",
                new int[]{15, 40, 80},
                "オリフラムで自国兵士を鼓舞（累計人数）",
                "鼓舞範囲（24→36m）・効果時間（10→16秒）・CT短縮（60→30秒）",
                "王軍の突撃",
                "鼓舞時に兵士へ再生I（6秒）、自身へ攻撃力上昇I（6秒）を付与",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "gleipnir",
                new int[]{10, 25, 50},
                "グレイプニルで敵を拘束",
                "射程（12→18m）・拘束時間（3→4.5秒 / 対人1.5→2.25秒）・CT短縮（30→18秒）",
                "神縛の重圧",
                "拘束した敵に弱体化I（5秒）と発光（5秒）を追加",
                DEFAULT_STAGE_COSTS
        ));
        register(new WeaponAwakeningSpec(
                "fragarach",
                new int[]{20, 50, 100},
                "フラガラッハの追尾弾を敵に命中",
                "追尾弾威力（2→5）・索敵および射程（12→18m）が上昇",
                "応える双刃",
                "追尾弾命中時に敵へ発光（4秒）と移動速度低下I（2秒）を付与",
                DEFAULT_STAGE_COSTS
        ));
    }
}
