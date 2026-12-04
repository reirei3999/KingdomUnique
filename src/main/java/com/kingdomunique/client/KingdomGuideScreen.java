package com.kingdomunique.client;

import com.kingdomunique.client.KingdomGuideCatalog.Goal;
import com.kingdomunique.client.ui.KuButton;
import com.kingdomunique.client.ui.KuTextPanel;
import com.kingdomunique.client.ui.KuTheme;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.EnumMap;
import java.util.Map;

/** B: a player-chosen map of parallel goals, without an imposed HUD quest. */
@Environment(EnvType.CLIENT)
public final class KingdomGuideScreen extends Screen {
    private final Map<Goal, KuButton> cards = new EnumMap<>(Goal.class);
    private final KuTextPanel details = new KuTextPanel();
    private Goal selected = Goal.FOOD;
    private boolean showingDetails;
    private KuButton guideTab, journalTab, primary, closeButton;

    public KingdomGuideScreen() { super(Text.literal("王国の道しるべ")); }

    private int panelWidth() { return Math.min(680, width - 16); }
    private int panelHeight() { return Math.min(420, height - 16); }
    private int left() { return (width - panelWidth()) / 2; }
    private int top() { return (height - panelHeight()) / 2; }
    private int laneWidth() { return (panelWidth() - 32) / 3; }
    private int laneX(int lane) { return left() + 10 + lane * (laneWidth() + 6); }
    // Two text lines plus the focus inset need at least 32px, including in small windows.
    private int cardHeight() { return Math.max(32, (panelHeight() - 130) / 3); }
    private int cardY(int row) { return top() + 82 + row * (cardHeight() + 2); }

    @Override
    protected void init() {
        Element focused = getFocused();
        Goal focusedGoal = cards.entrySet().stream().filter(e -> e.getValue() == focused)
                .map(Map.Entry::getKey).findFirst().orElse(null);
        boolean guideFocused = focused != null && focused == guideTab;
        boolean journalFocused = focused != null && focused == journalTab;
        boolean primaryFocused = focused != null && focused == primary;
        boolean closeFocused = focused != null && focused == closeButton;
        cards.clear();
        guideTab = addDrawableChild(KuButton.themed(Text.literal("道しるべ"), button -> showMap())
                .accent(KuTheme.GOLD).card(ItemStack.EMPTY, null, () -> true)
                .dimensions(left() + 10, top() + 28, 94, 20).build());
        journalTab = addDrawableChild(KuButton.themed(Text.literal("ユニーク手帳"), button ->
                        client.setScreen(new StatusScreen(StatusClient.latest(), this)))
                .accent(KuTheme.GOLD).dimensions(left() + 110, top() + 28, 106, 20).build());
        if (!showingDetails) {
            // Tab order follows the visual rows, rather than jumping down one entire column.
            for (int row = 0; row < 3; row++) for (Goal goal : Goal.values()) {
                if (goal.row != row) continue;
                cards.put(goal, addDrawableChild(KuButton.themed(Text.literal(goal.label), button -> select(goal))
                        .accent(goal.accent).selectionBorder()
                        .card(new ItemStack(goal.icon), Text.empty(), () -> goal == selected)
                        .dimensions(laneX(goal.lane), cardY(goal.row), laneWidth(), cardHeight()).build()));
            }
        }
        primary = addDrawableChild(KuButton.themed(Text.empty(), button -> {
            if (showingDetails) showMap();
            else {
                showingDetails = true;
                details.reset();
                rebuild();
                setFocused(primary);
            }
        }).accent(KuTheme.GOLD).primary().dimensions(left() + 10, top() + panelHeight() - 36,
                Math.min(220, panelWidth() - 96), 20).build());
        closeButton = addDrawableChild(KuButton.themed(Text.literal("閉じる"), button -> close())
                .accent(KuTheme.GOLD).dimensions(left() + panelWidth() - 74, top() + panelHeight() - 36, 64, 20).build());
        updateLabels();
        if (guideFocused) setInitialFocus(guideTab);
        else if (journalFocused) setInitialFocus(journalTab);
        else if (closeFocused) setInitialFocus(closeButton);
        else if (showingDetails || primaryFocused) setInitialFocus(primary);
        else setInitialFocus(cards.get(focusedGoal == null ? selected : focusedGoal));
    }

    private void rebuild() { clearChildren(); init(); }

    private void showMap() {
        showingDetails = false;
        rebuild();
        setFocused(cards.get(selected));
    }

    private void select(Goal goal) {
        selected = goal;
        updateLabels();
        setFocused(cards.get(goal));
    }

    private void updateLabels() {
        cards.forEach((goal, card) -> card.setMessage(Text.literal((goal == selected ? "> " : "") + goal.label)));
        primary.setMessage(Text.literal(showingDetails ? "目標一覧へ戻る" : selected.label + "の手順を見る"));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawTextWithShadow(textRenderer, title, left() + 10, top() + 9, KuTheme.GOLD);
        if (showingDetails) renderDetails(context);
        else renderMap(context);
        context.drawTextWithShadow(textRenderer, showingDetails ? details.hint()
                        : "矢印: 選択 / Tab・Enter: 操作 / Esc: 閉じる",
                left() + 10, top() + panelHeight() - 12, KuTheme.SECONDARY);
    }

    private void renderMap(DrawContext context) {
        context.drawTextWithShadow(textRenderer, "内政・探索・防衛は並行OK。目標を選ぼう。",
                left() + 10, top() + 54, KuTheme.PRIMARY);
        String[] lanes = {"内政", "探索", "防衛"};
        for (int lane = 0; lane < lanes.length; lane++) {
            context.drawCenteredTextWithShadow(textRenderer, lanes[lane],
                    laneX(lane) + laneWidth() / 2, top() + 69, lane == 1 ? KuTheme.CYAN : KuTheme.GOLD);
        }
        var progress = GuideClient.latest();
        cards.forEach((goal, card) -> {
            var state = KingdomGuideCatalog.state(goal, progress);
            context.drawTextWithShadow(textRenderer, state.label(), card.getX() + 26, card.getY() + 18, state.color());
        });
        // The third row also shows completed initial setup, rather than asking players to found a village again.
        int x = laneX(1), y = cardY(2), w = laneWidth() * 2 + 6;
        KuTheme.drawSlot(context, x, y, w, cardHeight());
        context.drawTextWithShadow(textRenderer, progress == null ? "王国の情報を同期中…"
                        : "初期村：" + (progress.villageReady() ? "建国済" : "未生成"),
                x + 6, y + 5, progress != null && progress.villageReady() ? KuTheme.MERIT : KuTheme.SECONDARY);
        if (progress != null) context.drawTextWithShadow(textRenderer,
                "国民 " + progress.population() + "人 / 上限 " + progress.populationCap() + "人",
                x + 6, y + 18, KuTheme.PRIMARY);
    }

    private void renderDetails(DrawContext context) {
        context.drawItem(new ItemStack(selected.icon), left() + 10, top() + 55);
        context.drawTextWithShadow(textRenderer, selected.title, left() + 32, top() + 59, selected.accent);
        int x = left() + 10, y = top() + 78, w = panelWidth() - 20, h = panelHeight() - 122;
        KuTheme.drawSlot(context, x, y, w, h);
        details.begin(x + 6, y + 5, w - 12, h - 10);
        KingdomGuideCatalog.describe(details, textRenderer, selected, GuideClient.latest());
        details.render(context, textRenderer);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, KuTheme.BACKDROP);
        KuTheme.drawPanel(context, left(), top(), panelWidth(), panelHeight(), KuTheme.GOLD);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (KeyBindings.isStatusKey(keyCode, scanCode)) { close(); return true; }
        if (showingDetails) {
            if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN
                    || keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
                details.scroll(keyCode == GLFW.GLFW_KEY_UP ? -1 : keyCode == GLFW.GLFW_KEY_DOWN ? 1
                        : keyCode == GLFW.GLFW_KEY_PAGE_UP ? -5 : 5);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_HOME) { details.reset(); return true; }
            if (keyCode == GLFW.GLFW_KEY_END) { details.end(); return true; }
        } else {
            int dx = keyCode == GLFW.GLFW_KEY_LEFT ? -1 : keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : 0;
            int dy = keyCode == GLFW.GLFW_KEY_UP ? -1 : keyCode == GLFW.GLFW_KEY_DOWN ? 1 : 0;
            if (dx != 0 || dy != 0) {
                int lane = Math.floorMod(selected.lane + dx, 3);
                int rows = lane == 0 ? 3 : 2;
                int row = Math.floorMod(Math.min(selected.row, rows - 1) + dy, rows);
                for (Goal goal : Goal.values()) if (goal.lane == lane && goal.row == row) select(goal);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (showingDetails && vertical != 0 && details.contains(mouseX, mouseY)) {
            details.scroll(vertical > 0 ? -2 : 2);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean shouldPause() { return false; }
}
