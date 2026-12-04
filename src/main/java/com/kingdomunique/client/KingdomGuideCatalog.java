package com.kingdomunique.client;

import com.kingdomunique.client.ui.KuTextPanel;
import com.kingdomunique.client.ui.KuTheme;
import com.kingdomunique.network.GuideProgressPayload;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.item.Item;
import net.minecraft.item.Items;

/** Optional goals, not a quest chain. Completion labels always describe the measured condition. */
@Environment(EnvType.CLIENT)
final class KingdomGuideCatalog {
    enum Goal {
        FOOD(0, 0, "食料備蓄", "食料を国庫に備える", Items.BREAD, KuTheme.GOLD),
        HOUSE(0, 1, "民家建築", "民家を新しく建てる", Items.OAK_DOOR, KuTheme.GOLD),
        PEOPLE(0, 2, "国民15人", "国民15人で遺物の選択へ", Items.BELL, KuTheme.CYAN),
        ABILITY(1, 0, "追加能力", "ダイヤモンドで追加能力を得る", Items.DIAMOND, KuTheme.GOLD),
        CURSE(1, 1, "呪物", "ネザーで呪物を得る", Items.OBSIDIAN, KuTheme.PURPLE),
        SOLDIERS(2, 0, "兵士装備", "兵士の装備を整える", Items.IRON_SWORD, KuTheme.GOLD),
        RAID(2, 1, "大襲撃", "大襲撃に備える", Items.SHIELD, KuTheme.GOLD);

        final int lane, row, accent;
        final String label, title;
        final Item icon;

        Goal(int lane, int row, String label, String title, Item icon, int accent) {
            this.lane = lane;
            this.row = row;
            this.label = label;
            this.title = title;
            this.icon = icon;
            this.accent = accent;
        }
    }

    record State(String label, int color) {}

    static State state(Goal goal, GuideProgressPayload p) {
        if (p == null) return new State("同期中", KuTheme.SECONDARY);
        return switch (goal) {
            case FOOD -> p.bread() >= 4 ? new State("成長用あり", KuTheme.MERIT)
                    : new State("パン不足", KuTheme.DRAWBACK);
            case HOUSE -> new State(p.newHouses() > 0 ? "新築あり" : "建築しよう",
                    p.newHouses() > 0 ? KuTheme.MERIT : KuTheme.SECONDARY);
            case PEOPLE -> triggerState(p.populationTriggered(), p.relicsRemaining(), "目標15人");
            case ABILITY -> triggerState(p.diamondTriggered(), p.abilitiesRemaining(), "初ダイヤ");
            case CURSE -> triggerState(p.netherTriggered(), p.cursesRemaining(), "初ネザー");
            case SOLDIERS -> new State("現地で確認", KuTheme.SECONDARY);
            case RAID -> new State(p.raidActive() ? "襲撃中" : "装備と備蓄",
                    p.raidActive() ? KuTheme.DRAWBACK : KuTheme.SECONDARY);
        };
    }

    private static State triggerState(boolean triggered, int remaining, String next) {
        return triggered ? new State("条件達成", KuTheme.MERIT)
                : new State(remaining == 0 ? "候補なし" : next,
                remaining == 0 ? KuTheme.DRAWBACK : KuTheme.SECONDARY);
    }

    static void describe(KuTextPanel panel, TextRenderer renderer, Goal goal, GuideProgressPayload p) {
        var state = state(goal, p);
        panel.paragraph(renderer, "【いまの状態】 " + state.label(), state.color());
        if (p == null) panel.paragraph(renderer,
                "サーバーの情報を待っています。未同期のため達成判定はしていません。手順はそのまま読めます。", KuTheme.SECONDARY);
        switch (goal) {
            case FOOD -> {
                if (p != null) panel.paragraph(renderer,
                        "国庫：パン " + p.bread() + "個 / エメラルド " + p.emeralds() + "個", KuTheme.PRIMARY);
                line(panel, renderer, "1. 畑の小麦を集め、作業台で小麦3個を横に並べてパン1個を作る。農民との交易でもパンを買える。");
                line(panel, renderer, "2. 自分の王城・役場や王国倉庫などの国庫チェストへパンを入れる。まずは成長判定1回分の4個が目安。");
                line(panel, renderer, "3. 国民2人以上・人口上限に空きがある状態で、王が村の近くにいる夜の定期判定を待つ。判定ごとにパン4個を消費し、通常は2回の判定で国民が1人増える。入れた瞬間やパン4個だけで必ず増えるわけではない。");
                line(panel, renderer, "維持費は別枠：王がオンラインの間、約1日ごとに国民1人につきパン1個と、建物数に応じたエメラルドを使う。パン4個だけで維持まで十分とは限らない。");
                line(panel, renderer, "王立穀物庫は人口の成長を速める建物。最初の人口増加の必須条件ではない。");
            }
            case HOUSE -> {
                if (p != null) panel.paragraph(renderer,
                        "国民 " + p.population() + "人 / 人口上限 " + p.populationCap() + "人・新築の民家 " + p.newHouses() + "軒",
                        KuTheme.PRIMARY);
                line(panel, renderer, "初期村にはすでに民家と建築士がいる。この目標は『最初の村を作る』ではなく、民家を増築すること。");
                line(panel, renderer, "1. 建築士との交易で民家の設計図を買うか、作業台で下のレシピを作る。");
                panel.paragraph(renderer, "【設計図のレシピ】", KuTheme.GOLD);
                line(panel, renderer, "上段：オークの板材・オークの板材・オークの板材\n中段：紙・エメラルド・紙\n下段：丸石・丸石・丸石");
                line(panel, renderer, "2. 設計図を持ち、プレビューが建築可能になる平らな空き地に設置する。ほかの建物と重ねない。");
                panel.paragraph(renderer, "【設計図とは別に必要な基本建材】", KuTheme.GOLD);
                line(panel, renderer, "丸石32個 / オークの板材24個 / ガラス8個。能力・遺物などで必要数が変わる場合は、設置後の建材表示を優先する。");
                line(panel, renderer, "3. 建材を手に持って設計図ブロックを右クリックし、必要数を投入する。資材が揃うと自動で建築が始まる。近くの建築士の完成を待つと、人口上限が5人増える（王国の上限は40人）。");
                line(panel, renderer, "4. 次はパンを備えて人口を増やす。初期上限10人から国民15人を目指すなら、まず民家1軒の増築が目安。");
            }
            case PEOPLE -> {
                if (p != null) panel.paragraph(renderer,
                        "国民 " + p.population() + "人 / 目標15人・人口上限 " + p.populationCap() + "人", KuTheme.PRIMARY);
                line(panel, renderer, "1. 民家を増築して、人口上限を15人以上にする。");
                line(panel, renderer, "2. 国庫にパンを備え、王が村の近くにいる夜の定期判定を待つ。判定1回につきパン4個を使い、通常は2回の判定で国民が1人増える。");
                line(panel, renderer, "3. 初めて国民15人に到達すると、遺物の候補が最大3つ開く。効果を読み、1つ選んで確定する。");
                line(panel, renderer, "別の道：古代都市の宝箱を初めて開けても、別枠で遺物を1つ選べる。内政を先に終える必要はない。");
                if (p != null) panel.paragraph(renderer, "古代都市の初開封：" + (p.ancientCityTriggered() ? "条件達成" : "未達成"), KuTheme.SECONDARY);
                uniqueNote(panel, renderer, p == null ? -1 : p.relicsRemaining());
            }
            case ABILITY -> {
                line(panel, renderer, "1. 村の整備と並行して地下を探索し、ダイヤモンドを手に入れる。内政や防衛を先に終える必要はない。");
                line(panel, renderer, "2. 初めてダイヤモンドを所持すると、追加能力の候補が最大2つ開く。");
                line(panel, renderer, "3. カードを選んで効果を読み、確定ボタンで1つ選ぶ。手持ちの能力は『ユニーク手帳』から確認できる。");
                uniqueNote(panel, renderer, p == null ? -1 : p.abilitiesRemaining());
            }
            case CURSE -> {
                line(panel, renderer, "1. 黒曜石でネザーゲートを作り、火打石と打ち金などで点火する。装備と帰り道を用意してから入る。");
                line(panel, renderer, "2. 初めてネザーに入ると、呪物の候補が最大5つ開く。内政の達成を待つ必要はない。");
                line(panel, renderer, "3. 呪物は強い効果と引き換えに代償がある。効果・代償を最後まで読み、1つ選んで確定する。");
                uniqueNote(panel, renderer, p == null ? -1 : p.cursesRemaining());
            }
            case SOLDIERS -> {
                line(panel, renderer, "1. 自分の王国の『兵士』を探す。初期村にも兵士がいるので、新しく雇う前に装備を確かめよう。");
                line(panel, renderer, "2. 兵士を右クリックして、装備画面を開く。");
                line(panel, renderer, "3. 武器欄に剣や弓などを、防具欄に兜・胴・脚・足の装備を入れる。変更はその場で兵士へ反映される。");
                line(panel, renderer, "4. 兵士を守りたい場所へ配置し、自分の武器・防具と食料も用意する。");
                panel.paragraph(renderer, "この目標は現地で確認する準備ガイド。装備が十分かどうかを自動で『達成』にはしない。", KuTheme.SECONDARY);
            }
            case RAID -> {
                if (p != null && p.raidActive()) panel.paragraph(renderer,
                        "自分の王国で大襲撃が進行中。装備と食料を確認して村を守ろう。", KuTheme.DRAWBACK);
                line(panel, renderer, "大襲撃はワールドの7日目の夜に発生し、その後も7日ごとに訪れる。参加してからの日数ではないので、途中参加でも早めに備えよう。");
                line(panel, renderer, "1. 兵士の武器・防具を整え、自分も装備と食料を用意する。");
                line(panel, renderer, "2. 村の入口や周囲を見回り、兵士を配置する。国庫にもパンとエメラルドを残しておく。");
                line(panel, renderer, "3. 夜の襲撃が来たら村を守る。探索を後回しにする必要はないが、襲撃前には戻れるようにしておく。");
                panel.paragraph(renderer, "『装備と備蓄』は準備の案内で、襲撃が終わったことを示す達成表示ではない。", KuTheme.SECONDARY);
            }
        }
    }

    private static void line(KuTextPanel panel, TextRenderer renderer, String text) {
        // An ASCII space makes Minecraft wrap a long Japanese step after its number alone.
        // Keep the step label attached to its first word instead.
        panel.paragraph(renderer, text.replaceFirst("^([1-4])\\. ", "$1．"), KuTheme.BODY);
        panel.paragraph(renderer, " ", KuTheme.BODY);
    }

    private static void uniqueNote(KuTextPanel panel, TextRenderer renderer, int remaining) {
        panel.paragraph(renderer, "【世界で共有する候補】", KuTheme.GOLD);
        line(panel, renderer, "世界で取得済みの力は候補に出ない。残りが少ないと候補数も減り、候補がない場合は選択画面を開かずゲーム内で通知される。");
        if (remaining >= 0) panel.paragraph(renderer, "現在の未取得候補：" + remaining + "種類", remaining == 0 ? KuTheme.DRAWBACK : KuTheme.PRIMARY);
        panel.paragraph(renderer, "『条件達成』は初回条件の記録。選択済み・所持中という意味ではない。取得した力はユニーク手帳で確認できる。", KuTheme.SECONDARY);
    }
}
